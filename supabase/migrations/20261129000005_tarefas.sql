-- Tarefas, karma e títulos. As funções *_at recebem o relógio e não são acessíveis ao cliente.

create function private.group_name(p_group uuid) returns text
language sql stable security definer set search_path = '' as $$
  select name from public.groups where id = p_group
$$;

create function private.check_task(p_title text, p_type text, p_effort int, p_duration int, p_unpleasant int,
  p_engine text) returns text
language plpgsql immutable set search_path = '' as $$
declare v_title text := btrim(p_title, E' \t\n\r');
begin
  if v_title is null or v_title !~ '\S' or char_length(v_title) > 120 then raise exception 'titulo_invalido'; end if;
  if p_type is null or p_engine is null
    or not coalesce(p_effort between 1 and 5 and p_duration between 1 and 5 and p_unpleasant between 1 and 5, false) then
    raise exception 'notas_invalidas';
  end if;
  begin
    perform p_type::public.task_type, p_engine::public.ai_engine;
  exception when check_violation then raise exception 'notas_invalidas';
  end;
  return v_title;
end $$;

-- p_user nulo ou com agendamento: avisa todos. Quem chama confere a participação no grupo.
create function private.create_task_at(p_user uuid, p_list uuid, p_title text, p_type text, p_effort int,
  p_duration int, p_unpleasant int, p_engine text, p_deadline timestamptz, p_now timestamptz,
  p_schedule uuid, p_date date) returns uuid
language plpgsql security definer set search_path = '' as $$
declare
  v_title text := private.check_task(p_title, p_type, p_effort, p_duration, p_unpleasant, p_engine);
  v_points int := private.points(p_effort, p_duration, p_unpleasant);
  v_group uuid;
  v_id uuid;
  m record;
begin
  select group_id into v_group from public.task_lists where id = p_list;
  -- 30 s de folga para o tempo de rede. Ocorrência de agenda já foi validada.
  if p_schedule is null and p_deadline is not null and not (
    p_deadline >= p_now + interval '1 hour' - interval '30 seconds' and p_deadline <= p_now + interval '30 days') then
    raise exception 'prazo_invalido';
  end if;
  insert into public.tasks (list_id, group_id, created_by, title, type, effort, duration, unpleasant, points, engine,
    starts_at, deadline_at, schedule_id, occurrence_date)
  values (p_list, v_group, p_user, v_title, p_type, p_effort, p_duration, p_unpleasant, v_points, p_engine,
    p_now, p_deadline, p_schedule, p_date) returning id into v_id;
  for m in insert into public.task_members (task_id, user_id)
    select v_id, user_id from public.group_members where group_id = v_group returning user_id
  loop
    if p_schedule is not null or m.user_id is distinct from p_user then
      perform private.enqueue(m.user_id, 'tarefa_nova', v_id, jsonb_build_object('title', v_title, 'points', v_points,
        'group', private.group_name(v_group), 'deadline_at', p_deadline), false, 'nova:' || v_id || ':' || m.user_id, p_now);
    end if;
  end loop;
  return v_id;
end $$;

-- Único lugar que muda saldos. Falso se a chave já foi aplicada.
create function private.apply_karma(p_user uuid, p_kind text, p_pos numeric, p_neg numeric, p_task uuid,
  p_key text, p_now timestamptz) returns boolean
language plpgsql security definer set search_path = '' as $$
declare
  b public.karma_balances;
  v_pos numeric;
  v_neg numeric;
  v_cat text;
begin
  select * into b from public.karma_balances where user_id = p_user for update;
  if not found or exists (select 1 from public.karma_events where event_key = p_key) then return false; end if;
  v_pos := least(1500, greatest(0, b.positive + p_pos));
  v_neg := least(1500, greatest(0, b.negative + p_neg));
  v_cat := private.category(v_pos - v_neg);
  insert into public.karma_events (user_id, kind, delta_positive, delta_negative, task_id, event_key, at)
    values (p_user, p_kind, v_pos - b.positive, v_neg - b.negative, p_task, p_key, p_now);
  update public.karma_balances set positive = v_pos, negative = v_neg, category = v_cat,
    hit_bottom = hit_bottom or v_cat = 'desleixado' where user_id = p_user;
  if v_cat <> b.category then
    perform private.enqueue(p_user, 'categoria', null, jsonb_build_object('from', b.category, 'to', v_cat),
      false, 'categoria:' || p_key, p_now);
  end if;
  return true;
end $$;

create function private.unlock_titles(p_user uuid, p_now timestamptz) returns text[]
language plpgsql security definer set search_path = '' as $$
declare
  v_today date := (select (p_now at time zone tz)::date from public.profiles where id = p_user);
  v_new text[] := '{}';
  r record;
begin
  for r in
    with c as (select type, points, awarded, remaining_ratio, local_date
      from public.completions where user_id = p_user),
    s as (select count(*) as total, coalesce(sum(awarded), 0) as won, max(points) as best,
        count(*) filter (where local_date = v_today) as today,
        count(distinct local_date) filter (where local_date between v_today - 6 and v_today) as week,
        min(remaining_ratio) as tightest from c),
    k as (select type, count(*) as n from c group by type),
    b as (select hit_bottom and category in ('gente_boa', 'profissional') as back
      from public.karma_balances where user_id = p_user),
    won as (insert into public.user_titles (user_id, slug, unlocked_at)
      select p_user, t.slug, p_now from public.titles t cross join s cross join b left join k on k.type = t.type
      where case t.rule
        when 'tipo' then coalesce(k.n, 0) >= t.threshold
        when 'primeira' then s.total >= t.threshold
        when 'total' then s.total >= t.threshold
        when 'dia' then s.today >= t.threshold
        when 'sequencia' then s.week >= t.threshold
        when 'ultimo_minuto' then coalesce(s.tightest < t.threshold / 100.0, false)
        when 'pontos_tarefa' then s.best >= t.threshold
        when 'pontos_total' then s.won >= t.threshold
        when 'volta' then b.back
      end
      on conflict do nothing returning slug)
    select won.slug, t.name from won join public.titles t on t.slug = won.slug order by t.sort
  loop
    v_new := v_new || r.slug;
    perform private.enqueue(p_user, 'titulo', null, jsonb_build_object('slug', r.slug, 'name', r.name),
      false, 'titulo:' || p_user || ':' || r.slug, p_now);
  end loop;
  return v_new;
end $$;

create function private.member_of(p_user uuid, p_group uuid) returns boolean
language sql stable security definer set search_path = '' as $$
  select exists (select 1 from public.group_members where group_id = p_group and user_id = p_user)
$$;

create function private.complete_task_at(p_user uuid, p_task uuid, p_now timestamptz) returns jsonb
language plpgsql security definer set search_path = '' as $$
declare
  t public.tasks;
  b public.karma_balances;
  v_awarded int;
  v_titles text[];
  m record;
begin
  -- Grupo antes da tarefa, a mesma ordem de excluir o grupo.
  perform 1 from public.groups g join public.tasks k on k.group_id = g.id where k.id = p_task for key share of g;
  select * into t from public.tasks where id = p_task for update;
  if not found or not private.member_of(p_user, t.group_id) then raise exception 'nao_membro'; end if;
  if t.status <> 'aberta' or coalesce(p_now >= t.deadline_at, false) then raise exception 'tarefa_indisponivel'; end if;
  v_awarded := private.current_value(t.points, t.starts_at, t.deadline_at, p_now);
  update public.tasks set status = 'concluida', closed_at = p_now, closed_by = p_user where id = p_task;
  insert into public.completions (task_id, user_id, group_id, title, type, points, awarded, remaining_ratio,
    completed_at, local_date)
  select p_task, p_user, t.group_id, t.title, t.type, t.points, v_awarded,
    extract(epoch from t.deadline_at - p_now) / extract(epoch from t.deadline_at - t.starts_at),
    p_now, (p_now at time zone p.tz)::date from public.profiles p where p.id = p_user;
  select * into b from public.karma_balances where user_id = p_user for update;
  perform private.apply_karma(p_user, 'conclusao', v_awarded, trunc(b.negative * 0.95, 2) - b.negative,
    p_task, 'conclusao:' || p_task, p_now);
  v_titles := private.unlock_titles(p_user, p_now);
  for m in select user_id from public.group_members where group_id = t.group_id and user_id <> p_user loop
    perform private.enqueue(m.user_id, 'tarefa_concluida', p_task, jsonb_build_object('title', t.title,
      'awarded', v_awarded, 'by', (select name from public.profiles where id = p_user)),
      false, 'concluida:' || p_task || ':' || m.user_id, p_now);
  end loop;
  select * into b from public.karma_balances where user_id = p_user;
  return jsonb_build_object('awarded', v_awarded, 'positive', b.positive, 'negative', b.negative,
    'category', b.category, 'new_titles', to_jsonb(v_titles));
end $$;

create function private.cancel_task_at(p_user uuid, p_task uuid, p_now timestamptz) returns void
language plpgsql security definer set search_path = '' as $$
declare t public.tasks;
begin
  select * into t from public.tasks where id = p_task for update;
  if not found or t.created_by is distinct from p_user or not private.member_of(p_user, t.group_id) then
    raise exception 'nao_membro';
  end if;
  if t.status <> 'aberta' or coalesce(p_now >= t.deadline_at, false) then raise exception 'tarefa_indisponivel'; end if;
  if t.deadline_at is not null and p_now > t.starts_at + interval '10 minutes' then
    raise exception 'cancelamento_expirado';
  end if;
  update public.tasks set status = 'cancelada', closed_at = p_now, closed_by = p_user where id = p_task;
end $$;

create function private.rpc_create_task(p_list uuid, p_title text, p_type text, p_effort int, p_duration int,
  p_unpleasant int, p_engine text, p_deadline timestamptz) returns uuid
language plpgsql security definer set search_path = '' as $$
begin
  perform private.require_member((select group_id from public.task_lists where id = p_list));
  return private.create_task_at(private.uid(), p_list, p_title, p_type, p_effort, p_duration, p_unpleasant,
    p_engine, p_deadline, clock_timestamp(), null, null);
end $$;

create function private.rpc_complete_task(p_task uuid) returns jsonb
language sql security definer set search_path = '' as $$
  select private.complete_task_at(private.uid(), p_task, clock_timestamp())
$$;

create function private.rpc_cancel_task(p_task uuid) returns void
language sql security definer set search_path = '' as $$
  select private.cancel_task_at(private.uid(), p_task, clock_timestamp())
$$;

create function private.rpc_set_active_title(p_slug text, p_alt boolean) returns void
language plpgsql security definer set search_path = '' as $$
begin
  if p_slug is not null and not exists (
    select 1 from public.user_titles where user_id = private.uid() and slug = p_slug) then
    raise exception 'titulo_bloqueado';
  end if;
  update public.profiles set active_title = p_slug, active_title_alt = coalesce(p_alt, false) where id = private.uid();
end $$;

create function public.create_task(p_list uuid, p_title text, p_type text, p_effort int, p_duration int,
  p_unpleasant int, p_engine text, p_deadline timestamptz default null) returns uuid
language sql set search_path = '' as $$
  select private.rpc_create_task(p_list, p_title, p_type, p_effort, p_duration, p_unpleasant, p_engine, p_deadline)
$$;
create function public.complete_task(p_task uuid) returns jsonb
language sql set search_path = '' as $$ select private.rpc_complete_task(p_task) $$;
create function public.cancel_task(p_task uuid) returns void
language sql set search_path = '' as $$ select private.rpc_cancel_task(p_task) $$;
create function public.set_active_title(p_slug text, p_alt boolean default false) returns void
language sql set search_path = '' as $$ select private.rpc_set_active_title(p_slug, p_alt) $$;

select private.apply_grants();
