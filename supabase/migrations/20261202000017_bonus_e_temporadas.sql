-- 0.6.0: tarefas Bônus sugeridas pelo servidor a partir do histórico do grupo, e placar mensal por grupo (temporadas).

-- Sugestão de tarefas: por grupo, qualquer membro liga ou desliga.
alter table public.groups add column suggestions boolean not null default true;

-- Cota da semana (domingo a sábado, no fuso do dono do grupo): 1 a 3 Bônus, sorteada na primeira rodada da semana.
create table private.suggestion_weeks (
  group_id uuid not null references public.groups (id) on delete cascade,
  week_start date not null,
  quota int not null check (quota between 1 and 3),
  used int not null default 0 check (used between 0 and quota),
  primary key (group_id, week_start)
);
-- Uma rodada por grupo por dia, com o que foi sorteado: serve de trava e de auditoria.
create table private.suggestion_runs (
  group_id uuid not null references public.groups (id) on delete cascade,
  local_date date not null,
  tasks_today int not null,
  chance numeric not null,
  roll float8 not null,
  fired boolean not null,
  task_id uuid references public.tasks (id) on delete set null,
  candidates jsonb,
  created_at timestamptz not null default now(),
  primary key (group_id, local_date)
);
revoke all on private.suggestion_weeks, private.suggestion_runs from public, anon, authenticated;
create index tasks_origin_idx on public.tasks (group_id, origin) where origin = 'bonus';

-- O grupo não tem fuso: vale o do dono.
create function private.group_tz(p_group uuid) returns text
language sql stable security definer set search_path = '' as $$
  select p.tz from public.groups g join public.profiles p on p.id = g.owner_id where g.id = p_group
$$;

-- Candidatas: tarefas que o grupo já repetiu (3 ou mais dias diferentes em 180 dias), que não estão abertas,
-- não foram feitas há pouco (60% do intervalo típico), nem sugeridas em max(14, intervalo) dias, nem dispensadas em 28.
-- Nota = raiz(frequência com meia-vida de 28 dias) x regularidade x atraso x abandono x raridade.
create function private.suggestion_candidates(p_group uuid, p_now timestamptz)
returns table (key text, score float8, title text, type text, list_id uuid, words jsonb,
  effort int, duration int, unpleasant int, engine text)
language sql stable security definer set search_path = '' as $$
  with cfg as (select private.group_tz(p_group) as tz),
  hist as (
    select t.*, (t.starts_at at time zone cfg.tz)::date as d, (p_now at time zone cfg.tz)::date as today
    from public.tasks t, cfg
    where t.group_id = p_group and coalesce(t.word_key, '') <> '' and t.starts_at > p_now - interval '180 days'
  ),
  dias as (select distinct key_, d, today from (select word_key as key_, d, today from hist where origin = 'pessoa') x),
  gaps as (select key_, d, today, d - lag(d) over (partition by key_ order by d) as gap from dias),
  stats as (
    select key_, today, count(*) as n,
      coalesce(percentile_cont(0.5) within group (order by gap), 7) as m,
      avg(gap) as media, coalesce(stddev_pop(gap), 0) as dp,
      sum(power(2, -((today - d)::float8 / 28))) as f
    from gaps group by key_, today
  ),
  semana as (
    select key_, max(c)::float8 / sum(c) as w
    from (select key_, extract(isodow from d) as dow, count(*) as c from dias group by key_, dow) x group by key_
  ),
  ultimo as (
    select word_key as key_, max(d) filter (where status <> 'cancelada') as feita,
      max(d) filter (where origin = 'bonus') as sugerida,
      max(d) filter (where origin = 'bonus' and status = 'cancelada') as dispensada,
      count(*) filter (where origin = 'bonus' and d > today - 60) as vezes,
      bool_or(status = 'aberta') as aberta
    from hist group by word_key
  ),
  modelo as (
    select distinct on (word_key) word_key as key_, list_id, type, words, effort, duration, unpleasant, engine
    from hist where origin = 'pessoa' order by word_key, starts_at desc
  ),
  nome as (
    select distinct on (word_key) word_key as key_, title
    from (select word_key, title, count(*) as c, max(starts_at) as ult from hist where origin = 'pessoa' group by 1, 2) x
    order by word_key, c desc, ult desc
  ),
  nota as (
    select s.key_, s.n, greatest(s.m, 1) as m, s.today - u.feita as desde,
      sqrt(s.f)
      * (0.5 * least(greatest(1 - case when s.media > 0 then s.dp / s.media else 1 end, 0), 1) + 0.5 * w.w)
      * least(1, (s.today - u.feita)::float8 / greatest(s.m, 1))
      * case when (s.today - u.feita)::float8 / greatest(s.m, 1) between 2 and 6 and s.n >= 4 then 1.5 else 1 end
      / (1 + u.vezes) as score,
      u.sugerida, u.dispensada, u.aberta
    from stats s join semana w using (key_) join ultimo u using (key_)
  )
  select n.key_, n.score, nm.title, md.type, md.list_id, md.words, md.effort, md.duration, md.unpleasant, md.engine
  from nota n join modelo md using (key_) join nome nm using (key_), cfg
  where n.n >= 3 and not n.aberta and n.desde >= 0.6 * n.m
    and (n.sugerida is null or (p_now at time zone cfg.tz)::date - n.sugerida >= greatest(14, n.m))
    and (n.dispensada is null or (p_now at time zone cfg.tz)::date - n.dispensada >= 28)
    and n.score > 0
  order by n.score desc, n.key_
$$;

-- Rodada da manhã de um grupo. r = [cota da semana, sorteio do dia, escolha, exploração].
-- Chance do dia: 0,7 elevado ao número de tarefas do dia, vezes a cota restante sobre os dias que faltam.
create function private.suggest_group(p_group uuid, p_now timestamptz, r float8[] default null) returns uuid
language plpgsql security definer set search_path = '' as $$
declare
  v_tz text := private.group_tz(p_group);
  v_today date := (p_now at time zone v_tz)::date;
  v_week date := v_today - extract(dow from v_today)::int;
  v_left int := 7 - extract(dow from v_today)::int;
  w private.suggestion_weeks;
  v_n int;
  v_p float8;
  v_fired boolean;
  v_total float8;
  v_acc float8 := 0;
  v_pick float8;
  c record;
  v_cands jsonb;
  v_task uuid;
begin
  r := coalesce(r, array[random(), random(), random(), random()]);
  insert into private.suggestion_weeks (group_id, week_start, quota)
  values (p_group, v_week, 1 + least(2, floor(r[1] * 3)::int)) on conflict do nothing;
  select * into w from private.suggestion_weeks where group_id = p_group and week_start = v_week for update;
  v_n := (select count(*) from public.tasks t where t.group_id = p_group and t.status = 'aberta'
      and t.deadline_at is not null and (t.deadline_at at time zone v_tz)::date = v_today)
    + (select count(*) from public.task_schedules s where s.group_id = p_group and not s.paused
      and private.next_occurrence(s, v_today) = v_today
      and not exists (select 1 from public.schedule_runs x where x.schedule_id = s.id and x.occurrence_date = v_today));
  v_p := least(1, power(0.7, v_n) * (w.quota - w.used)::float8 / v_left);
  v_fired := r[2] < v_p;
  select coalesce(jsonb_agg(jsonb_build_object('key', k.key, 'score', round(k.score::numeric, 4)) order by k.score desc), '[]')
    into v_cands from (select * from private.suggestion_candidates(p_group, p_now) limit 10) k;
  if v_fired and jsonb_array_length(v_cands) > 0 then
    -- Sorteio ponderado pela nota; em 10% das vezes, uniforme entre as candidatas.
    select sum(score) into v_total from private.suggestion_candidates(p_group, p_now);
    v_pick := r[3] * case when r[4] < 0.1 then (select count(*) from private.suggestion_candidates(p_group, p_now)) else v_total end;
    for c in select * from private.suggestion_candidates(p_group, p_now) loop
      v_acc := v_acc + case when r[4] < 0.1 then 1 else c.score end;
      if v_pick < v_acc then
        v_task := private.create_task_at(null, c.list_id, c.title, c.type, c.effort, c.duration, c.unpleasant,
          c.engine, ((v_today + 1)::timestamp at time zone v_tz) - interval '1 second', p_now, null, null, null,
          c.words, 'bonus');
        exit;
      end if;
    end loop;
    if v_task is not null then
      update private.suggestion_weeks set used = used + 1 where group_id = p_group and week_start = v_week;
    end if;
  end if;
  insert into private.suggestion_runs (group_id, local_date, tasks_today, chance, roll, fired, task_id, candidates)
  values (p_group, v_today, v_n, v_p, r[2], v_task is not null, v_task, v_cands);
  return v_task;
end $$;

-- Grupos com sugestão ligada, criados há 21 dias ou mais, entre 7h e 11h no fuso do dono, uma vez por dia.
create function private.process_suggestions(p_now timestamptz) returns int
language plpgsql security definer set search_path = '' as $$
declare g record; n int := 0;
begin
  for g in select k.id, private.group_tz(k.id) as tz from public.groups k
    where k.suggestions and k.created_at <= p_now - interval '21 days'
  loop
    continue when (p_now at time zone g.tz)::time not between time '07:00' and time '10:59:59';
    continue when exists (select 1 from private.suggestion_runs x where x.group_id = g.id
      and x.local_date = (p_now at time zone g.tz)::date);
    begin
      if private.suggest_group(g.id, p_now) is not null then n := n + 1; end if;
    exception when others then
      raise warning 'sugestão do grupo % falhou: %', g.id, sqlerrm;
    end;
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
  begin r := r || jsonb_build_object('bonus', private.process_suggestions(p_now));
  exception when others then r := r || jsonb_build_object('erro_bonus', sqlerrm); end;
  if r ?| array['erro_vencidas','erro_agenda','erro_dias','erro_avisos','erro_rush','erro_bonus'] then
    raise warning 'karma tick: %', r;
  end if;
  return r;
end $$;

-- Desligar cancela as Bônus abertas do grupo.
create function private.rpc_set_suggestions(p_group uuid, p_on boolean) returns void
language plpgsql security definer set search_path = '' as $$
begin
  perform private.require_member(p_group);
  update public.groups set suggestions = coalesce(p_on, true) where id = p_group;
  if not coalesce(p_on, true) then
    update public.tasks set status = 'cancelada', closed_at = clock_timestamp(), closed_by = private.uid()
    where group_id = p_group and origin = 'bonus' and status = 'aberta';
  end if;
end $$;

-- Qualquer membro dispensa uma Bônus aberta. A dispensa tira a tarefa das sugestões por 28 dias.
create function private.dismiss_bonus_at(p_user uuid, p_task uuid, p_now timestamptz) returns void
language plpgsql security definer set search_path = '' as $$
declare t public.tasks;
begin
  select * into t from public.tasks where id = p_task for update;
  if not found or not private.member_of(p_user, t.group_id) then raise exception 'nao_membro'; end if;
  if t.origin <> 'bonus' or t.status <> 'aberta' then raise exception 'tarefa_indisponivel'; end if;
  update public.tasks set status = 'cancelada', closed_at = p_now, closed_by = p_user where id = p_task;
end $$;
create function private.rpc_dismiss_bonus(p_task uuid) returns void
language sql security definer set search_path = '' as $$
  select private.dismiss_bonus_at(private.uid(), p_task, clock_timestamp())
$$;

-- Temporada: o mês no horário de São Paulo, como o Bonus Rush. O placar do grupo soma o karma positivo das
-- conclusões e o negativo das perdas de tarefas do grupo na temporada. O saldo de karma de cada pessoa não muda.
create function private.season_board_at(p_user uuid, p_group uuid, p_now timestamptz, p_month date default null)
returns jsonb
language plpgsql stable security definer set search_path = '' as $$
declare
  v_month date := date_trunc('month', coalesce(p_month, (p_now at time zone 'America/Sao_Paulo')::date))::date;
  v_from timestamptz := v_month::timestamp at time zone 'America/Sao_Paulo';
  v_to timestamptz := (v_month + interval '1 month')::timestamp at time zone 'America/Sao_Paulo';
begin
  if not private.member_of(p_user, p_group) then raise exception 'nao_membro'; end if;
  return jsonb_build_object('month', v_month, 'starts_at', v_from, 'ends_at', v_to, 'board', coalesce((
    select jsonb_agg(jsonb_build_object('user_id', x.user_id, 'positive', x.pos, 'negative', x.neg)
      order by x.pos - x.neg desc, x.pos desc, x.user_id)
    from (
      select gm.user_id,
        coalesce(sum(e.delta_positive) filter (where e.kind = 'conclusao'), 0) as pos,
        coalesce(sum(e.delta_negative) filter (where e.kind = 'perda'), 0) as neg
      from public.group_members gm
      left join public.karma_events e on e.user_id = gm.user_id and e.at >= v_from and e.at < v_to
        and e.kind in ('conclusao', 'perda')
        and exists (select 1 from public.tasks t where t.id = e.task_id and t.group_id = p_group)
      where gm.group_id = p_group
      group by gm.user_id
    ) x), '[]'));
end $$;
create function private.rpc_season_board(p_group uuid, p_month date) returns jsonb
language sql stable security definer set search_path = '' as $$
  select private.season_board_at(private.uid(), p_group, clock_timestamp(), p_month)
$$;

create function public.set_suggestions(p_group uuid, p_on boolean) returns void
language sql set search_path = '' as $$ select private.rpc_set_suggestions(p_group, p_on) $$;
create function public.dismiss_bonus(p_task uuid) returns void
language sql set search_path = '' as $$ select private.rpc_dismiss_bonus(p_task) $$;
create function public.season_board(p_group uuid, p_month date default null) returns jsonb
language sql stable set search_path = '' as $$ select private.rpc_season_board(p_group, p_month) $$;

select private.apply_grants();
