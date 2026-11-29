-- Tarefas agendadas e recorrentes (spec, seção 3.8).

create function private.valid_schedule(s public.task_schedules, p_now timestamptz) returns boolean
language plpgsql stable set search_path = '' as $$
declare w record; d date;
begin
  if s.repeat is null or s.repeat not in ('uma_vez','diaria','semanal','mensal')
    or s.end_kind is null or s.end_kind not in ('hora','duracao','sem_prazo')
    or s.start_time is null or s.start_date is null or not isfinite(s.start_date)
    or (s.until_date is not null and (not isfinite(s.until_date) or s.until_date < s.start_date)) then
    return false;
  end if;
  if s.repeat = 'semanal' and not coalesce(array_ndims(s.weekdays) = 1 and array_position(s.weekdays, null) is null
    and s.weekdays <@ array[1,2,3,4,5,6,7], false) then return false; end if;
  if s.repeat = 'mensal' and not coalesce(s.month_day between 1 and 31, false) then return false; end if;
  if s.end_kind = 'hora' and s.end_time is null then return false; end if;
  if s.end_kind = 'duracao' and not coalesce(s.end_hours between 1 and 720, false) then return false; end if;
  d := private.next_occurrence(s, s.start_date);
  if d is null then return false; end if;
  select * into w from private.occurrence_window(s, d);
  if w.deadline_at < w.starts_at + interval '1 hour' then return false; end if;
  return s.repeat <> 'uma_vez' or w.starts_at > p_now;
end $$;

-- Monta, valida e normaliza os campos que a pessoa escolhe.
create function private.build_schedule(p_title text, p_type text, p_effort int, p_duration int, p_unpleasant int,
  p_engine text, p_repeat text, p_weekdays int[], p_month_day int, p_start_date date, p_until_date date,
  p_start_time time, p_end_kind text, p_end_time time, p_end_hours int, p_tz text) returns public.task_schedules
language plpgsql stable set search_path = '' as $$
declare s public.task_schedules;
begin
  s.title := private.check_task(p_title, p_type, p_effort, p_duration, p_unpleasant, p_engine);
  s.type := p_type; s.engine := p_engine;
  s.effort := p_effort; s.duration := p_duration; s.unpleasant := p_unpleasant;
  s.points := private.points(p_effort, p_duration, p_unpleasant);
  s.tz := p_tz; s.repeat := p_repeat;
  s.weekdays := case when p_repeat = 'semanal' then p_weekdays end;
  s.month_day := case when p_repeat = 'mensal' then p_month_day end;
  s.start_date := p_start_date; s.until_date := p_until_date; s.start_time := p_start_time; s.end_kind := p_end_kind;
  s.end_time := case when p_end_kind = 'hora' then p_end_time end;
  s.end_hours := case when p_end_kind = 'duracao' then p_end_hours end;
  if not private.valid_schedule(s, now()) then raise exception 'agenda_invalida'; end if;
  return s;
end $$;

create function private.rpc_create_schedule(p_list uuid, p_title text, p_type text, p_effort int, p_duration int,
  p_unpleasant int, p_engine text, p_repeat text, p_weekdays int[], p_month_day int, p_start_date date,
  p_until_date date, p_start_time time, p_end_kind text, p_end_time time, p_end_hours int) returns uuid
language plpgsql security definer set search_path = '' as $$
declare
  v_group uuid := (select group_id from public.task_lists where id = p_list);
  s public.task_schedules;
  v_id uuid;
begin
  perform private.require_member(v_group);
  s := private.build_schedule(p_title, p_type, p_effort, p_duration, p_unpleasant, p_engine, p_repeat, p_weekdays,
    p_month_day, p_start_date, p_until_date, p_start_time, p_end_kind, p_end_time, p_end_hours,
    (select tz from public.profiles where id = private.uid()));
  insert into public.task_schedules (list_id, group_id, created_by, title, type, effort, duration, unpleasant, points,
    engine, tz, repeat, weekdays, month_day, start_date, until_date, start_time, end_kind, end_time, end_hours)
  values (p_list, v_group, private.uid(), s.title, s.type, s.effort, s.duration, s.unpleasant, s.points, s.engine,
    s.tz, s.repeat, s.weekdays, s.month_day, s.start_date, s.until_date, s.start_time, s.end_kind, s.end_time, s.end_hours)
  returning id into v_id;
  return v_id;
end $$;

-- Trava o agendamento. Só quem criou ou o dono do grupo pode mexer.
create function private.take_schedule(p_id uuid) returns public.task_schedules
language plpgsql security definer set search_path = '' as $$
declare s public.task_schedules;
begin
  select * into s from public.task_schedules where id = p_id for update;
  perform private.require_member(s.group_id);
  if s.created_by is distinct from private.uid() then perform private.require_owner(s.group_id); end if;
  return s;
end $$;

create function private.rpc_update_schedule(p_id uuid, p_title text, p_type text, p_effort int, p_duration int,
  p_unpleasant int, p_engine text, p_repeat text, p_weekdays int[], p_month_day int, p_start_date date,
  p_until_date date, p_start_time time, p_end_kind text, p_end_time time, p_end_hours int) returns void
language plpgsql security definer set search_path = '' as $$
declare old public.task_schedules := private.take_schedule(p_id); s public.task_schedules;
begin
  s := private.build_schedule(p_title, p_type, p_effort, p_duration, p_unpleasant, p_engine, p_repeat, p_weekdays,
    p_month_day, p_start_date, p_until_date, p_start_time, p_end_kind, p_end_time, p_end_hours, old.tz);
  update public.task_schedules set title = s.title, type = s.type, effort = s.effort, duration = s.duration,
    unpleasant = s.unpleasant, points = s.points, engine = s.engine, repeat = s.repeat, weekdays = s.weekdays,
    month_day = s.month_day, start_date = s.start_date, until_date = s.until_date, start_time = s.start_time,
    end_kind = s.end_kind, end_time = s.end_time, end_hours = s.end_hours, skip_date = null, active_from = now()
  where id = p_id;
end $$;

create function private.rpc_set_schedule_paused(p_id uuid, p_paused boolean) returns void
language plpgsql security definer set search_path = '' as $$
begin
  perform private.take_schedule(p_id);
  -- Se quem criou não está mais no grupo, quem reativa assume, para poder cancelar ocorrências.
  update public.task_schedules set paused = coalesce(p_paused, true),
    active_from = case when paused and not p_paused then now() else active_from end,
    created_by = case when paused and not p_paused
      and (created_by is null or not private.member_of(created_by, group_id)) then private.uid() else created_by end
  where id = p_id;
end $$;

-- Próximas datas que ainda vão nascer. Ignora as já tratadas e a que a pessoa mandou pular.
create function private.future_dates(s public.task_schedules, p_now timestamptz, p_days int) returns setof date
language plpgsql stable set search_path = '' as $$
declare
  v_today date := (p_now at time zone s.tz)::date;
  d date := private.next_occurrence(s, v_today);
begin
  while d is not null and d <= v_today + p_days loop
    if (select w.starts_at from private.occurrence_window(s, d) w) > greatest(p_now, s.active_from)
      and d is distinct from s.skip_date
      and not exists (select 1 from public.schedule_runs r where r.schedule_id = s.id and r.occurrence_date = d) then
      return next d;
    end if;
    d := private.next_occurrence(s, d + 1);
  end loop;
end $$;

create function private.rpc_skip_next(p_id uuid) returns date
language plpgsql security definer set search_path = '' as $$
declare
  s public.task_schedules := private.take_schedule(p_id);
  d date := private.next_occurrence(s, (now() at time zone s.tz)::date);
begin
  while d is not null and ((select w.starts_at from private.occurrence_window(s, d) w) <= greatest(now(), s.active_from)
    or exists (select 1 from public.schedule_runs r where r.schedule_id = s.id and r.occurrence_date = d)) loop
    d := private.next_occurrence(s, d + 1);
  end loop;
  update public.task_schedules set skip_date = d where id = p_id;
  return d;
end $$;

create function private.rpc_delete_schedule(p_id uuid) returns void
language plpgsql security definer set search_path = '' as $$
begin
  perform private.take_schedule(p_id);
  delete from public.task_schedules where id = p_id;
end $$;

create function private.rpc_upcoming(p_group uuid, p_days int)
returns table (schedule_id uuid, title text, points int, starts_at timestamptz, deadline_at timestamptz)
language plpgsql stable security definer set search_path = '' as $$
begin
  perform private.require_member(p_group);
  return query
    select s.id, s.title::text, s.points, w.starts_at, w.deadline_at
    from public.task_schedules s
    cross join lateral private.future_dates(s, now(), least(greatest(p_days, 0), 60)) d
    cross join lateral private.occurrence_window(s, d) w
    where s.group_id = p_group and not s.paused
    order by w.starts_at, s.id;
end $$;

create function private.run_schedule(s public.task_schedules, p_now timestamptz) returns int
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
        s.engine, w.deadline_at, p_now, s.id, d);
      n := n + 1;
    end if;
  end loop;
  return n;
end $$;

create function private.process_schedules(p_now timestamptz) returns int
language plpgsql security definer set search_path = '' as $$
declare s public.task_schedules; n int := 0;
begin
  for s in select k.* from public.task_schedules k join public.groups g on g.id = k.group_id
    where not k.paused and k.start_date <= (p_now at time zone 'utc')::date + 1
      and (k.until_date is null or k.until_date >= (p_now at time zone 'utc')::date - 2)
    order by k.id for key share of g skip locked for update of k skip locked
  loop
    begin
      n := n + private.run_schedule(s, p_now);
    exception when others then
      raise warning 'agendamento % falhou: %', s.id, sqlerrm;
    end;
  end loop;
  return n;
end $$;

create function public.create_schedule(p_list uuid, p_title text, p_type text, p_effort int, p_duration int,
  p_unpleasant int, p_engine text, p_repeat text, p_weekdays int[], p_month_day int, p_start_date date,
  p_until_date date, p_start_time time, p_end_kind text, p_end_time time, p_end_hours int) returns uuid
language sql set search_path = '' as $$
  select private.rpc_create_schedule(p_list, p_title, p_type, p_effort, p_duration, p_unpleasant, p_engine, p_repeat,
    p_weekdays, p_month_day, p_start_date, p_until_date, p_start_time, p_end_kind, p_end_time, p_end_hours)
$$;
create function public.update_schedule(p_id uuid, p_title text, p_type text, p_effort int, p_duration int,
  p_unpleasant int, p_engine text, p_repeat text, p_weekdays int[], p_month_day int, p_start_date date,
  p_until_date date, p_start_time time, p_end_kind text, p_end_time time, p_end_hours int) returns void
language sql set search_path = '' as $$
  select private.rpc_update_schedule(p_id, p_title, p_type, p_effort, p_duration, p_unpleasant, p_engine, p_repeat,
    p_weekdays, p_month_day, p_start_date, p_until_date, p_start_time, p_end_kind, p_end_time, p_end_hours)
$$;
create function public.set_schedule_paused(p_id uuid, p_paused boolean) returns void
language sql set search_path = '' as $$ select private.rpc_set_schedule_paused(p_id, p_paused) $$;
create function public.skip_next(p_id uuid) returns date
language sql set search_path = '' as $$ select private.rpc_skip_next(p_id) $$;
create function public.delete_schedule(p_id uuid) returns void
language sql set search_path = '' as $$ select private.rpc_delete_schedule(p_id) $$;
create function public.upcoming(p_group uuid, p_days int)
returns table (schedule_id uuid, title text, points int, starts_at timestamptz, deadline_at timestamptz)
language sql stable set search_path = '' as $$ select * from private.rpc_upcoming(p_group, p_days) $$;

select private.apply_grants();
