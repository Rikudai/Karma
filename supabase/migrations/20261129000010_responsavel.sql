-- Responsável pela tarefa, marcar como perdida à mão e foto da pessoa.
-- Os parâmetros novos têm valor padrão: o app 0.1.0 continua funcionando.

alter table public.tasks add column assignee_id uuid references public.profiles (id) on delete set null;
alter table public.task_schedules add column assignee_id uuid references public.profiles (id) on delete set null;
create index tasks_assignee_idx on public.tasks (assignee_id);
create index task_schedules_assignee_idx on public.task_schedules (assignee_id);

create table public.member_photos (
  user_id uuid primary key references public.profiles (id) on delete cascade,
  jpeg text not null check (char_length(jpeg) <= 41000),
  updated_at timestamptz not null
);
alter table public.member_photos enable row level security;
revoke all on public.member_photos from anon, authenticated;
grant select on public.member_photos to authenticated;
create policy ler on public.member_photos for select to authenticated
  using (user_id = (select auth.uid()) or (select private.shares_group(user_id)));

-- Trava o grupo contra saída de membros e confere se a pessoa pode ser responsável.
create function private.check_assignee(p_group uuid, p_assignee uuid) returns void
language plpgsql security definer set search_path = '' as $$
begin
  if p_assignee is null then return; end if;
  perform 1 from public.groups where id = p_group for share;
  if not private.member_of(p_assignee, p_group) then raise exception 'responsavel_invalido'; end if;
end $$;

drop function public.create_task(uuid, text, text, int, int, int, text, timestamptz);
drop function private.rpc_create_task(uuid, text, text, int, int, int, text, timestamptz);
drop function private.create_task_at(uuid, uuid, text, text, int, int, int, text, timestamptz, timestamptz, uuid, date);

-- p_user nulo ou com agendamento: avisa todos. Quem chama confere a participação no grupo.
create function private.create_task_at(p_user uuid, p_list uuid, p_title text, p_type text, p_effort int,
  p_duration int, p_unpleasant int, p_engine text, p_deadline timestamptz, p_now timestamptz,
  p_schedule uuid, p_date date, p_assignee uuid default null) returns uuid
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
    starts_at, deadline_at, schedule_id, occurrence_date, assignee_id)
  values (p_list, v_group, p_user, v_title, p_type, p_effort, p_duration, p_unpleasant, v_points, p_engine,
    p_now, p_deadline, p_schedule, p_date, p_assignee) returning id into v_id;
  for m in insert into public.task_members (task_id, user_id)
    select v_id, user_id from public.group_members where group_id = v_group returning user_id
  loop
    if p_schedule is not null or m.user_id is distinct from p_user then
      perform private.enqueue(m.user_id, 'tarefa_nova', v_id, jsonb_build_object('title', v_title, 'points', v_points,
        'group', private.group_name(v_group), 'deadline_at', p_deadline, 'yours', m.user_id is not distinct from p_assignee),
        false, 'nova:' || v_id || ':' || m.user_id, p_now);
    end if;
  end loop;
  return v_id;
end $$;

create function private.rpc_create_task(p_list uuid, p_title text, p_type text, p_effort int, p_duration int,
  p_unpleasant int, p_engine text, p_deadline timestamptz, p_assignee uuid) returns uuid
language plpgsql security definer set search_path = '' as $$
declare v_group uuid := (select group_id from public.task_lists where id = p_list);
begin
  perform private.require_member(v_group);
  perform private.check_assignee(v_group, p_assignee);
  return private.create_task_at(private.uid(), p_list, p_title, p_type, p_effort, p_duration, p_unpleasant,
    p_engine, p_deadline, clock_timestamp(), null, null, p_assignee);
end $$;

create function private.assign_task_at(p_user uuid, p_task uuid, p_assignee uuid, p_now timestamptz) returns void
language plpgsql security definer set search_path = '' as $$
declare t public.tasks;
begin
  perform private.check_assignee((select group_id from public.tasks where id = p_task
    and private.member_of(p_user, group_id)), p_assignee);
  select * into t from public.tasks where id = p_task for update;
  if t.status <> 'aberta' or coalesce(p_now >= t.deadline_at, false) then raise exception 'tarefa_indisponivel'; end if;
  update public.tasks set assignee_id = p_assignee where id = p_task;
  if p_assignee is distinct from p_user then
    perform private.enqueue(p_assignee, 'tarefa_atribuida', p_task, jsonb_build_object('title', t.title,
      'points', t.points, 'deadline_at', t.deadline_at, 'by', (select name from public.profiles where id = p_user)),
      false, 'atribuida:' || p_task || ':' || p_assignee, p_now);
  end if;
end $$;

-- Quem chama já travou a tarefa. O prejuízo é sempre o valor cheio. Com responsável, só essa pessoa perde;
-- sem responsável, perde quem estava no grupo na criação e ainda está. Todos do grupo ficam sabendo.
create function private.close_as_lost(t public.tasks, p_by uuid, p_now timestamptz) returns void
language plpgsql security definer set search_path = '' as $$
declare
  m record;
  v_by text := (select name from public.profiles where id = p_by);
  v_who text := (select name from public.profiles where id = t.assignee_id);
begin
  update public.tasks set status = 'perdida', closed_at = p_now, closed_by = p_by where id = t.id;
  -- Ordem fixa de pessoas: duas perdas ao mesmo tempo travam os saldos na mesma sequência.
  for m in select gm.user_id, coalesce(gm.user_id = t.assignee_id, tm.user_id is not null) as hit
    from public.group_members gm
    left join public.task_members tm on tm.task_id = t.id and tm.user_id = gm.user_id
    where gm.group_id = t.group_id order by gm.user_id
  loop
    if m.hit then
      perform private.apply_karma(m.user_id, 'perda', 0, t.points, t.id, 'perda:' || t.id || ':' || m.user_id, p_now);
    end if;
    if m.user_id is distinct from p_by and (m.hit or v_who is not null) then
      perform private.enqueue(m.user_id, 'tarefa_perdida', t.id, jsonb_build_object('title', t.title, 'points', t.points,
        'by', v_by, 'who', v_who, 'mine', m.hit), false, 'perdida:' || t.id || ':' || m.user_id, p_now);
    end if;
  end loop;
end $$;

create or replace function private.process_expirations(p_now timestamptz) returns int
language plpgsql security definer set search_path = '' as $$
declare t public.tasks; n int := 0;
begin
  for t in select * from public.tasks where status = 'aberta' and deadline_at <= p_now
    order by deadline_at limit 500 for update skip locked
  loop
    perform private.close_as_lost(t, null, p_now);
    n := n + 1;
  end loop;
  return n;
end $$;

create function private.lose_task_at(p_user uuid, p_task uuid, p_now timestamptz) returns void
language plpgsql security definer set search_path = '' as $$
declare t public.tasks;
begin
  perform 1 from public.groups g join public.tasks k on k.group_id = g.id where k.id = p_task for key share of g;
  select * into t from public.tasks where id = p_task for update;
  if not found or not private.member_of(p_user, t.group_id) then raise exception 'nao_membro'; end if;
  if t.status <> 'aberta' or coalesce(p_now >= t.deadline_at, false) then raise exception 'tarefa_indisponivel'; end if;
  perform private.close_as_lost(t, p_user, p_now);
end $$;

-- Quem sai deixa de ser responsável. Agenda antes das tarefas: uma ocorrência nascendo agora é vista depois.
create or replace function private.pause_schedules(p_group uuid, p_user uuid) returns void
language sql security definer set search_path = '' as $$
  update public.task_schedules set paused = paused or created_by is not distinct from p_user,
    assignee_id = nullif(assignee_id, p_user)
    where group_id = p_group and (created_by = p_user or assignee_id = p_user);
  update public.tasks set assignee_id = null where group_id = p_group and assignee_id = p_user and status = 'aberta';
$$;

drop function public.create_schedule(uuid, text, text, int, int, int, text, text, int[], int, date, date, time, text, time, int);
drop function private.rpc_create_schedule(uuid, text, text, int, int, int, text, text, int[], int, date, date, time, text, time, int);
drop function public.update_schedule(uuid, text, text, int, int, int, text, text, int[], int, date, date, time, text, time, int);
drop function private.rpc_update_schedule(uuid, text, text, int, int, int, text, text, int[], int, date, date, time, text, time, int);

create function private.rpc_create_schedule(p_list uuid, p_title text, p_type text, p_effort int, p_duration int,
  p_unpleasant int, p_engine text, p_repeat text, p_weekdays int[], p_month_day int, p_start_date date,
  p_until_date date, p_start_time time, p_end_kind text, p_end_time time, p_end_hours int, p_assignee uuid) returns uuid
language plpgsql security definer set search_path = '' as $$
declare
  v_group uuid := (select group_id from public.task_lists where id = p_list);
  s public.task_schedules;
  v_id uuid;
begin
  perform private.require_member(v_group);
  perform private.check_assignee(v_group, p_assignee);
  s := private.build_schedule(p_title, p_type, p_effort, p_duration, p_unpleasant, p_engine, p_repeat, p_weekdays,
    p_month_day, p_start_date, p_until_date, p_start_time, p_end_kind, p_end_time, p_end_hours,
    (select tz from public.profiles where id = private.uid()));
  insert into public.task_schedules (list_id, group_id, created_by, title, type, effort, duration, unpleasant, points,
    engine, tz, repeat, weekdays, month_day, start_date, until_date, start_time, end_kind, end_time, end_hours, assignee_id)
  values (p_list, v_group, private.uid(), s.title, s.type, s.effort, s.duration, s.unpleasant, s.points, s.engine,
    s.tz, s.repeat, s.weekdays, s.month_day, s.start_date, s.until_date, s.start_time, s.end_kind, s.end_time, s.end_hours,
    p_assignee)
  returning id into v_id;
  return v_id;
end $$;

create function private.rpc_update_schedule(p_id uuid, p_title text, p_type text, p_effort int, p_duration int,
  p_unpleasant int, p_engine text, p_repeat text, p_weekdays int[], p_month_day int, p_start_date date,
  p_until_date date, p_start_time time, p_end_kind text, p_end_time time, p_end_hours int, p_assignee uuid) returns void
language plpgsql security definer set search_path = '' as $$
declare old public.task_schedules; s public.task_schedules;
begin
  -- Grupo antes do agendamento, a mesma ordem de sair do grupo.
  perform 1 from public.groups g join public.task_schedules k on k.group_id = g.id where k.id = p_id for share of g;
  old := private.take_schedule(p_id);
  perform private.check_assignee(old.group_id, p_assignee);
  s := private.build_schedule(p_title, p_type, p_effort, p_duration, p_unpleasant, p_engine, p_repeat, p_weekdays,
    p_month_day, p_start_date, p_until_date, p_start_time, p_end_kind, p_end_time, p_end_hours, old.tz);
  update public.task_schedules set title = s.title, type = s.type, effort = s.effort, duration = s.duration,
    unpleasant = s.unpleasant, points = s.points, engine = s.engine, repeat = s.repeat, weekdays = s.weekdays,
    month_day = s.month_day, start_date = s.start_date, until_date = s.until_date, start_time = s.start_time,
    end_kind = s.end_kind, end_time = s.end_time, end_hours = s.end_hours, assignee_id = p_assignee,
    skip_date = null, active_from = now()
  where id = p_id;
end $$;

create or replace function private.run_schedule(s public.task_schedules, p_now timestamptz) returns int
language plpgsql security definer set search_path = '' as $$
declare
  v_today date := (p_now at time zone s.tz)::date;
  d date;
  w record;
  v_result text;
  n int := 0;
begin
  foreach d in array array[v_today - 1, v_today] loop
    continue when private.next_occurrence(s, d) is distinct from d;
    select * into w from private.occurrence_window(s, d);
    continue when w.starts_at > p_now or w.starts_at <= s.active_from;
    -- Sem prazo e velha demais: deixa para a próxima.
    continue when w.deadline_at is null and p_now >= w.starts_at + interval '1 day';
    continue when exists (select 1 from public.schedule_runs r where r.schedule_id = s.id and r.occurrence_date = d);
    v_result := case
      when d = s.skip_date then 'pulada'
      when w.deadline_at is null and exists (
        select 1 from public.tasks t where t.schedule_id = s.id and t.status = 'aberta') then 'pulada'
      -- Até 5 min de atraso é o ritmo normal do cron.
      when w.deadline_at < w.starts_at + interval '1 hour' then 'pulada' -- horário de verão encolheu a janela
      when p_now > w.starts_at + interval '5 minutes' and w.deadline_at < p_now + interval '1 hour' then 'pulada'
      else 'criada'
    end;
    insert into public.schedule_runs (schedule_id, occurrence_date, result) values (s.id, d, v_result);
    if v_result = 'criada' then
      perform private.create_task_at(s.created_by, s.list_id, s.title, s.type, s.effort, s.duration, s.unpleasant,
        s.engine, w.deadline_at, p_now, s.id, d, s.assignee_id);
      n := n + 1;
    end if;
  end loop;
  return n;
end $$;

create function private.rpc_assign_task(p_task uuid, p_assignee uuid) returns void
language plpgsql security definer set search_path = '' as $$
begin
  perform private.require_member((select group_id from public.tasks where id = p_task));
  perform private.assign_task_at(private.uid(), p_task, p_assignee, clock_timestamp());
end $$;

create function private.rpc_lose_task(p_task uuid) returns void
language sql security definer set search_path = '' as $$
  select private.lose_task_at(private.uid(), p_task, clock_timestamp())
$$;

-- Foto pequena, já reduzida pelo app. Só JPEG: nada que um navegador execute.
create function private.rpc_set_photo(p_jpeg text) returns void
language plpgsql security definer set search_path = '' as $$
declare v_user uuid := private.uid(); v bytea;
begin
  if p_jpeg is null then delete from public.member_photos where user_id = v_user; return; end if;
  if char_length(p_jpeg) > 41000 then raise exception 'foto_invalida'; end if;
  begin
    v := decode(p_jpeg, 'base64');
  exception when others then raise exception 'foto_invalida';
  end;
  if length(v) not between 100 and 30000 or substring(v from 1 for 3) <> '\xffd8ff'::bytea then
    raise exception 'foto_invalida';
  end if;
  insert into public.member_photos (user_id, jpeg, updated_at) values (v_user, encode(v, 'base64'), clock_timestamp())
  on conflict (user_id) do update set jpeg = excluded.jpeg, updated_at = excluded.updated_at;
end $$;

create function public.create_task(p_list uuid, p_title text, p_type text, p_effort int, p_duration int,
  p_unpleasant int, p_engine text, p_deadline timestamptz default null, p_assignee uuid default null) returns uuid
language sql set search_path = '' as $$
  select private.rpc_create_task(p_list, p_title, p_type, p_effort, p_duration, p_unpleasant, p_engine, p_deadline, p_assignee)
$$;
create function public.assign_task(p_task uuid, p_assignee uuid) returns void
language sql set search_path = '' as $$ select private.rpc_assign_task(p_task, p_assignee) $$;
create function public.lose_task(p_task uuid) returns void
language sql set search_path = '' as $$ select private.rpc_lose_task(p_task) $$;
create function public.set_photo(p_jpeg text) returns void
language sql set search_path = '' as $$ select private.rpc_set_photo(p_jpeg) $$;
create function public.create_schedule(p_list uuid, p_title text, p_type text, p_effort int, p_duration int,
  p_unpleasant int, p_engine text, p_repeat text, p_weekdays int[], p_month_day int, p_start_date date,
  p_until_date date, p_start_time time, p_end_kind text, p_end_time time, p_end_hours int, p_assignee uuid default null)
returns uuid language sql set search_path = '' as $$
  select private.rpc_create_schedule(p_list, p_title, p_type, p_effort, p_duration, p_unpleasant, p_engine, p_repeat,
    p_weekdays, p_month_day, p_start_date, p_until_date, p_start_time, p_end_kind, p_end_time, p_end_hours, p_assignee)
$$;
create function public.update_schedule(p_id uuid, p_title text, p_type text, p_effort int, p_duration int,
  p_unpleasant int, p_engine text, p_repeat text, p_weekdays int[], p_month_day int, p_start_date date,
  p_until_date date, p_start_time time, p_end_kind text, p_end_time time, p_end_hours int, p_assignee uuid default null)
returns void language sql set search_path = '' as $$
  select private.rpc_update_schedule(p_id, p_title, p_type, p_effort, p_duration, p_unpleasant, p_engine, p_repeat,
    p_weekdays, p_month_day, p_start_date, p_until_date, p_start_time, p_end_kind, p_end_time, p_end_hours, p_assignee)
$$;

select private.apply_grants();
