-- Cálculos puros das regras de karma e de agenda (spec, seções 3.1 a 3.5 e 3.8).

create function private.points(e int, d int, u int) returns int
language sql immutable set search_path = '' as $$
  select floor(5 + 95 * power((2 * (e - 1) + 2 * (d - 1) + (u - 1)) / 20.0, 2) + 0.5)::int
$$;

create function private.current_value(points int, starts timestamptz, deadline timestamptz, at timestamptz)
returns int language sql immutable set search_path = '' as $$
  select case
    when deadline is null or at <= starts then points
    when at >= deadline then 0
    else ceil(points * extract(epoch from deadline - at) / extract(epoch from deadline - starts))::int
  end
$$;

create function private.category(net numeric) returns text
language sql immutable set search_path = '' as $$
  select case
    when net > 1000 then 'profissional'
    when net > 300 then 'gente_boa'
    when net >= -100 then 'indiferente'
    when net >= -300 then 'amador'
    when net >= -600 then 'preguicoso'
    else 'desleixado'
  end
$$;

create function private.is_quiet(tz text, qs time, qe time, at timestamptz) returns boolean
language sql stable set search_path = '' as $$
  select case
    when qs = qe then false
    when qs < qe then (at at time zone tz)::time >= qs and (at at time zone tz)::time < qe
    else (at at time zone tz)::time >= qs or (at at time zone tz)::time < qe
  end
$$;

-- Primeira ocorrência em after_date ou depois. Nulo quando não há mais.
create function private.next_occurrence(s public.task_schedules, after_date date) returns date
language plpgsql stable set search_path = '' as $$
declare
  first date := greatest(after_date, s.start_date);
  month date;
  d date;
begin
  if s.repeat = 'uma_vez' then
    d := case when s.start_date >= after_date then s.start_date end;
  elsif s.repeat = 'diaria' then
    d := first;
  elsif s.repeat = 'semanal' then
    select min(first + i) into d from generate_series(0, 6) i
      where extract(isodow from first + i)::int = any (s.weekdays);
  else
    month := date_trunc('month', first::timestamp)::date;
    loop
      d := month + least(s.month_day,
        extract(day from month + interval '1 month' - interval '1 day')::int) - 1;
      exit when d >= first;
      month := (month + interval '1 month')::date;
    end loop;
  end if;
  return case when s.until_date is null or d <= s.until_date then d end;
end $$;

-- "23:59" vale até 23:59:59.
create function private.occurrence_window(s public.task_schedules, d date,
  out starts_at timestamptz, out deadline_at timestamptz)
language sql stable set search_path = '' as $$
  select (d + s.start_time) at time zone s.tz,
    case s.end_kind
      when 'hora' then (d + s.end_time +
        case when extract(second from s.end_time) = 0 then interval '59 seconds' else interval '0' end)
        at time zone s.tz
      when 'duracao' then (d + s.start_time) at time zone s.tz + make_interval(hours => s.end_hours)
    end
$$;
