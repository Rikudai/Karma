-- Tarefa sem responsável: ao ser concluída, o valor é dividido por igual entre todos do grupo.
-- Só quem concluiu registra a realizada e abate 5% do negativo. Com responsável, nada muda: ganha quem conclui.

-- Parte de cada pessoa, em centavos de ponto. O resto da divisão não vai para ninguém: todos recebem o mesmo.
create function private.share(p_value int, p_people int) returns numeric
language sql immutable set search_path = '' as $$
  select trunc(p_value::numeric / greatest(p_people, 1), 2)
$$;

create or replace function private.complete_task_at(p_user uuid, p_task uuid, p_now timestamptz) returns jsonb
language plpgsql security definer set search_path = '' as $$
declare
  t public.tasks;
  b public.karma_balances;
  v_total int;
  v_people int := 1;
  v_share numeric;
  v_awarded int;
  v_titles text[];
  v_by text := (select name from public.profiles where id = p_user);
  m record;
begin
  -- Grupo antes da tarefa, a mesma ordem de excluir o grupo. Dividindo, ninguém entra nem sai no meio da conta.
  perform 1 from public.groups g join public.tasks k on k.group_id = g.id where k.id = p_task for share of g;
  select * into t from public.tasks where id = p_task for update;
  if not found or not private.member_of(p_user, t.group_id) then raise exception 'nao_membro'; end if;
  if t.status <> 'aberta' or coalesce(p_now >= t.deadline_at, false) then raise exception 'tarefa_indisponivel'; end if;
  v_total := private.current_value(t.points, t.starts_at, t.deadline_at, p_now);
  if t.assignee_id is null then
    select count(*) into v_people from public.group_members where group_id = t.group_id;
  end if;
  v_share := private.share(v_total, v_people);
  v_awarded := greatest(1, round(v_share))::int;
  update public.tasks set status = 'concluida', closed_at = p_now, closed_by = p_user where id = p_task;
  insert into public.completions (task_id, user_id, group_id, title, type, points, awarded, remaining_ratio,
    completed_at, local_date)
  select p_task, p_user, t.group_id, t.title, t.type, t.points, v_awarded,
    extract(epoch from t.deadline_at - p_now) / extract(epoch from t.deadline_at - t.starts_at),
    p_now, (p_now at time zone p.tz)::date from public.profiles p where p.id = p_user;
  -- Ordem fixa de pessoas: duas conclusões ao mesmo tempo travam os saldos na mesma sequência.
  for m in select user_id from public.group_members
    where group_id = t.group_id and (user_id = p_user or t.assignee_id is null) order by user_id
  loop
    select * into b from public.karma_balances where user_id = m.user_id for update;
    perform private.apply_karma(m.user_id, 'conclusao', v_share,
      case when m.user_id = p_user then trunc(b.negative * 0.95, 2) - b.negative else 0 end,
      p_task, 'conclusao:' || p_task || case when m.user_id = p_user then '' else ':' || m.user_id end, p_now);
    if m.user_id = p_user then
      v_titles := private.unlock_titles(p_user, p_now);
    else
      perform private.unlock_titles(m.user_id, p_now);
    end if;
  end loop;
  for m in select user_id from public.group_members where group_id = t.group_id and user_id <> p_user loop
    perform private.enqueue(m.user_id, 'tarefa_concluida', p_task, jsonb_build_object('title', t.title,
      'awarded', v_awarded, 'by', v_by, 'shared', v_people > 1), false, 'concluida:' || p_task || ':' || m.user_id, p_now);
  end loop;
  select * into b from public.karma_balances where user_id = p_user;
  return jsonb_build_object('awarded', v_awarded, 'positive', b.positive, 'negative', b.negative,
    'category', b.category, 'new_titles', to_jsonb(v_titles), 'total', v_total, 'people', v_people);
end $$;

select private.apply_grants();
