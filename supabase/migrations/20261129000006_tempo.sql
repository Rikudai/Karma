-- Regras movidas pelo relógio. Chamadas a cada minuto por private.tick (migração 8).

create function private.process_expirations(p_now timestamptz) returns int
language plpgsql security definer set search_path = '' as $$
declare t public.tasks; m record; n int := 0;
begin
  for t in select * from public.tasks where status = 'aberta' and deadline_at <= p_now
    order by deadline_at limit 500 for update skip locked
  loop
    update public.tasks set status = 'perdida', closed_at = p_now where id = t.id;
    for m in select tm.user_id from public.task_members tm
      join public.group_members gm on gm.user_id = tm.user_id and gm.group_id = t.group_id
      where tm.task_id = t.id order by tm.user_id
    loop
      perform private.apply_karma(m.user_id, 'perda', 0, t.points, t.id, 'perda:' || t.id || ':' || m.user_id, p_now);
      perform private.enqueue(m.user_id, 'tarefa_perdida', t.id, jsonb_build_object('title', t.title,
        'points', t.points), false, 'perdida:' || t.id || ':' || m.user_id, p_now);
    end loop;
    n := n + 1;
  end loop;
  return n;
end $$;

-- last_day é o último dia já acertado; no cadastro, o próprio dia, que por isso não conta.
create function private.process_days(p_now timestamptz) returns int
language plpgsql security definer set search_path = '' as $$
declare u record; d date; n int := 0;
begin
  for u in select b.user_id, b.last_day, (p_now at time zone p.tz)::date - 1 as until
    from public.karma_balances b join public.profiles p on p.id = b.user_id
    where b.last_day < (p_now at time zone p.tz)::date - 1
    order by b.user_id for update of b skip locked
  loop
    d := u.last_day;
    while d < u.until loop
      d := d + 1;
      exit when (select positive from public.karma_balances where user_id = u.user_id) = 0;
      if not exists (select 1 from public.completions where user_id = u.user_id and local_date = d) then
        perform private.apply_karma(u.user_id, 'dia', -10, 0, null, 'dia:' || u.user_id || ':' || d, p_now);
      end if;
    end loop;
    update public.karma_balances set last_day = u.until where user_id = u.user_id;
    n := n + 1;
  end loop;
  return n;
end $$;

-- Aviso a cada 30 min. Com som só ao cruzar 50%, 25% e os últimos 30 min.
create function private.process_reminders(p_now timestamptz) returns int
language plpgsql security definer set search_path = '' as $$
declare t record; m record; n int := 0; v_loud boolean;
begin
  for t in
    select k.*, floor(extract(epoch from p_now - k.starts_at) / 1800)::int as step
    from public.tasks k
    where k.status = 'aberta' and k.deadline_at > p_now
      and floor(extract(epoch from p_now - k.starts_at) / 1800)::int > k.last_reminder
    order by k.deadline_at for update skip locked
  loop
    select exists (select 1 from unnest(array[
        t.starts_at + (t.deadline_at - t.starts_at) * 0.5,
        t.starts_at + (t.deadline_at - t.starts_at) * 0.75,
        t.deadline_at - interval '30 minutes']) mark
      -- Um minuto de folga: "até 9:00" termina às 9:00:59 e os marcos caem logo após o aviso.
      where mark > t.starts_at + t.last_reminder * interval '30 minutes' + interval '1 minute'
        and mark <= t.starts_at + t.step * interval '30 minutes' + interval '1 minute') into v_loud;
    update public.tasks set last_reminder = t.step where id = t.id;
    for m in select user_id from public.group_members where group_id = t.group_id loop
      perform private.enqueue(m.user_id, 'prazo', t.id, jsonb_build_object('title', t.title, 'n', t.step,
        'value', private.current_value(t.points, t.starts_at, t.deadline_at, p_now), 'deadline_at', t.deadline_at),
        not v_loud, 'aviso:' || t.id || ':' || m.user_id || ':' || t.step, p_now);
    end loop;
    n := n + 1;
  end loop;
  return n;
end $$;

select private.apply_grants();
