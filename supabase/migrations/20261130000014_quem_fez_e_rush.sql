-- Quem fez a tarefa, perguntado ao concluir, e Bonus Rush: pontos em dobro em um horário sorteado do fim de semana.
-- O app 0.4.0 continua chamando complete_task(p_task), com a regra dele. O 0.5.0 chama complete_task_by.

-- Um rush por fim de semana (o sábado identifica). O horário só aparece para as pessoas depois que começa.
create table public.bonus_rushes (
  weekend date primary key,
  starts_at timestamptz not null,
  ends_at timestamptz not null,
  announced boolean not null default false,
  check (ends_at > starts_at)
);
alter table public.bonus_rushes enable row level security;
revoke all on public.bonus_rushes from anon, authenticated;
grant select on public.bonus_rushes to authenticated;
create policy ler on public.bonus_rushes for select to authenticated using (starts_at <= now());

create function private.rush_factor(p_now timestamptz) returns int
language sql stable security definer set search_path = '' as $$
  select case when exists (select 1 from public.bonus_rushes where p_now >= starts_at and p_now < ends_at) then 2 else 1 end
$$;

-- Duração de 2 a 12 horas, entre sábado às 8h e a meia-noite de domingo, no horário de São Paulo. Sorteado uma vez só.
-- Se o servidor voltar no meio do fim de semana, sorteia do momento em diante; sem 2 horas livres, fica sem rush.
create function private.plan_rush(p_now timestamptz, p_r1 float8 default random(), p_r2 float8 default random()) returns void
language plpgsql security definer set search_path = '' as $$
declare
  v_day date := (p_now at time zone 'America/Sao_Paulo')::date;
  v_sat date := v_day - (extract(isodow from v_day)::int - 6);
  v_from timestamptz := greatest(p_now, (v_sat + time '08:00') at time zone 'America/Sao_Paulo');
  v_to timestamptz := (v_sat + 2)::timestamp at time zone 'America/Sao_Paulo';
  v_max int := least(12, floor(extract(epoch from v_to - v_from) / 3600))::int;
  v_hours int;
  v_slack int;
begin
  if extract(isodow from v_day) < 6 or v_max < 2 or exists (select 1 from public.bonus_rushes where weekend = v_sat) then return; end if;
  v_hours := 2 + floor(p_r1 * (v_max - 1))::int;
  v_slack := floor(extract(epoch from v_to - v_from) / 60)::int - v_hours * 60;
  v_from := v_from + floor(p_r2 * (v_slack + 1)) * interval '1 minute';
  insert into public.bonus_rushes (weekend, starts_at, ends_at) values (v_sat, v_from, v_from + v_hours * interval '1 hour')
  on conflict do nothing;
end $$;

-- Sorteia o do fim de semana e avisa quem tem grupo quando ele começa. Devolve quantos começaram agora.
create function private.process_rush(p_now timestamptz) returns int
language plpgsql security definer set search_path = '' as $$
declare r public.bonus_rushes; m record; n int := 0;
begin
  perform private.plan_rush(p_now);
  for r in select * from public.bonus_rushes where not announced and p_now >= starts_at and p_now < ends_at for update skip locked loop
    update public.bonus_rushes set announced = true where weekend = r.weekend;
    for m in select distinct user_id from public.group_members loop
      perform private.enqueue(m.user_id, 'rush', null, jsonb_build_object('ends_at', r.ends_at,
        'hours', round(extract(epoch from r.ends_at - r.starts_at) / 3600)), false, 'rush:' || r.weekend || ':' || m.user_id, p_now);
    end loop;
    n := n + 1;
  end loop;
  return n;
end $$;

create or replace function private.tick(p_now timestamptz) returns jsonb
language plpgsql security definer set search_path = '' as $$
declare r jsonb := '{}';
begin
  begin r := r || jsonb_build_object('vencidas', private.process_expirations(p_now));
  exception when others then r := r || jsonb_build_object('erro_vencidas', sqlerrm); end;
  begin r := r || jsonb_build_object('agenda', private.process_schedules(p_now));
  exception when others then r := r || jsonb_build_object('erro_agenda', sqlerrm); end;
  -- Um minuto de folga: conclusão das 23:59:59 ainda sendo gravada conta para o dia dela.
  begin r := r || jsonb_build_object('dias', private.process_days(p_now - interval '1 minute'));
  exception when others then r := r || jsonb_build_object('erro_dias', sqlerrm); end;
  begin r := r || jsonb_build_object('avisos', private.process_reminders(p_now));
  exception when others then r := r || jsonb_build_object('erro_avisos', sqlerrm); end;
  begin r := r || jsonb_build_object('rush', private.process_rush(p_now));
  exception when others then r := r || jsonb_build_object('erro_rush', sqlerrm); end;
  if r ?| array['erro_vencidas','erro_agenda','erro_dias','erro_avisos','erro_rush'] then raise warning 'karma tick: %', r; end if;
  return r;
end $$;

-- A mesma tarefa pode estar nas realizadas de várias pessoas, uma vez em cada. Em dobro, 100 vira 200.
alter table public.completions drop constraint completions_task_id_key;
alter table public.completions add constraint completions_task_user_key unique (task_id, user_id);
alter table public.completions drop constraint completions_awarded_check;
alter table public.completions add constraint completions_awarded_check check (awarded between 1 and 200);

-- "ana", "ana e beto", "ana, beto e cris".
create function private.names(p_people uuid[]) returns text
language sql stable security definer set search_path = '' as $$
  with n as (select array_agg(name order by name, id) as a from public.profiles where id = any (p_people))
  select case when cardinality(a) < 2 then a[1]
    else array_to_string(a[1:cardinality(a) - 1], ', ') || ' e ' || a[cardinality(a)] end from n
$$;

-- p_people é quem fez: cada um registra a realizada, abate 5% do negativo e recebe a mesma parte do valor.
-- Nulo é o app 0.4.0: só quem apertou concluiu e, sem responsável, o valor se divide entre todos do grupo.
drop function private.complete_task_at(uuid, uuid, timestamptz);
create function private.complete_task_at(p_user uuid, p_task uuid, p_now timestamptz, p_people uuid[] default null) returns jsonb
language plpgsql security definer set search_path = '' as $$
declare
  t public.tasks;
  b public.karma_balances;
  v_factor int := private.rush_factor(p_now);
  v_doers uuid[] := coalesce(p_people, array[p_user]);
  v_earners uuid[];
  v_people int;
  v_total int;
  v_share numeric;
  v_awarded int;
  v_new text[];
  v_titles text[] := '{}';
  v_by text;
  m record;
begin
  -- Grupo antes da tarefa, a mesma ordem de excluir o grupo. Ninguém entra nem sai no meio da conta.
  perform 1 from public.groups g join public.tasks k on k.group_id = g.id where k.id = p_task for share of g;
  select * into t from public.tasks where id = p_task for update;
  if not found or not private.member_of(p_user, t.group_id) then raise exception 'nao_membro'; end if;
  if t.status <> 'aberta' or coalesce(p_now >= t.deadline_at, false) then raise exception 'tarefa_indisponivel'; end if;
  if cardinality(v_doers) = 0 or exists (select 1 from unnest(v_doers) as d(id)
    where d.id is null or not private.member_of(d.id, t.group_id)) then
    raise exception 'pessoas_invalidas';
  end if;
  v_doers := array(select distinct d.id from unnest(v_doers) as d(id) order by d.id);
  v_earners := case when p_people is null and t.assignee_id is null
    then array(select user_id from public.group_members where group_id = t.group_id) else v_doers end;
  v_people := cardinality(v_earners);
  v_total := private.current_value(t.points, t.starts_at, t.deadline_at, p_now) * v_factor;
  v_share := private.share(v_total, v_people);
  v_awarded := greatest(1, round(v_share))::int;
  -- Quem fechou é quem fez, mesmo que outra pessoa tenha apertado o botão.
  update public.tasks set status = 'concluida', closed_at = p_now,
    closed_by = case when p_user = any (v_doers) then p_user else v_doers[1] end where id = p_task;
  insert into public.completions (task_id, user_id, group_id, title, type, points, awarded, remaining_ratio,
    completed_at, local_date)
  select p_task, p.id, t.group_id, t.title, t.type, t.points, v_awarded,
    extract(epoch from t.deadline_at - p_now) / extract(epoch from t.deadline_at - t.starts_at),
    p_now, (p_now at time zone p.tz)::date from public.profiles p where p.id = any (v_doers);
  -- Ordem fixa de pessoas: duas conclusões ao mesmo tempo travam os saldos na mesma sequência.
  for m in select e.id, e.id = any (v_doers) as did from unnest(v_earners) as e(id) order by e.id loop
    select * into b from public.karma_balances where user_id = m.id for update;
    perform private.apply_karma(m.id, 'conclusao', v_share,
      case when m.did then trunc(b.negative * 0.95, 2) - b.negative else 0 end,
      p_task, 'conclusao:' || p_task || case when m.id = p_user then '' else ':' || m.id end, p_now);
    v_new := private.unlock_titles(m.id, p_now);
    if m.id = p_user then v_titles := v_new; end if;
  end loop;
  v_by := case when p_people is null then (select name from public.profiles where id = p_user) else private.names(v_doers) end;
  for m in select user_id from public.group_members where group_id = t.group_id and user_id <> p_user loop
    perform private.enqueue(m.user_id, 'tarefa_concluida', p_task, jsonb_build_object('title', t.title,
      'awarded', v_awarded, 'by', v_by, 'shared', v_people > 1 and m.user_id = any (v_earners))
      || case when p_people is null then '{}'::jsonb else jsonb_build_object('mine', m.user_id = any (v_doers), 'people', v_people,
        'marker', (select name from public.profiles where id = p_user)) end
      || case when v_factor > 1 then '{"bonus": true}'::jsonb else '{}'::jsonb end,
      false, 'concluida:' || p_task || ':' || m.user_id, p_now);
  end loop;
  select * into b from public.karma_balances where user_id = p_user;
  return jsonb_build_object('awarded', v_awarded, 'positive', b.positive, 'negative', b.negative,
    'category', b.category, 'new_titles', to_jsonb(v_titles), 'total', v_total, 'people', v_people,
    'mine', p_user = any (v_earners), 'bonus', v_factor > 1);
end $$;

create function private.rpc_complete_task_by(p_task uuid, p_people uuid[]) returns jsonb
language sql security definer set search_path = '' as $$
  -- Nulo aqui não pode virar a regra antiga: vira lista vazia, que é recusada.
  select private.complete_task_at(private.uid(), p_task, clock_timestamp(), coalesce(p_people, '{}'))
$$;
create function public.complete_task_by(p_task uuid, p_people uuid[]) returns jsonb
language sql set search_path = '' as $$ select private.rpc_complete_task_by(p_task, p_people) $$;

select private.apply_grants();
