-- Tarefa perdida em grupo divide o prejuízo por igual, como a conclusão divide os pontos.
-- Com responsável, só ele perde e leva o valor cheio. Sem responsável, quem estava na tarefa divide o valor.
-- O aviso leva em "points" a parte de cada um, arredondada como na conclusão: o app 0.6.0 continua mostrando certo.

create or replace function private.close_as_lost(t public.tasks, p_by uuid, p_now timestamptz) returns void
language plpgsql security definer set search_path = '' as $$
declare
  m record;
  v_by text := (select name from public.profiles where id = p_by);
  v_who text := (select name from public.profiles where id = t.assignee_id);
  v_people int;
  v_share numeric;
  v_each int;
begin
  update public.tasks set status = 'perdida', closed_at = p_now, closed_by = p_by,
    revealed = case when t.hidden then private.real_points(t) end where id = t.id;
  if t.origin = 'bonus' then return; end if;
  select count(*) into v_people from public.group_members gm
    left join public.task_members tm on tm.task_id = t.id and tm.user_id = gm.user_id
    where gm.group_id = t.group_id and coalesce(gm.user_id = t.assignee_id, tm.user_id is not null);
  v_share := private.share(t.points, v_people);
  v_each := greatest(1, round(v_share))::int;
  -- Ordem fixa de pessoas: duas perdas ao mesmo tempo travam os saldos na mesma sequência.
  for m in select gm.user_id, coalesce(gm.user_id = t.assignee_id, tm.user_id is not null) as hit
    from public.group_members gm
    left join public.task_members tm on tm.task_id = t.id and tm.user_id = gm.user_id
    where gm.group_id = t.group_id order by gm.user_id
  loop
    if m.hit then
      perform private.apply_karma(m.user_id, 'perda', 0, v_share, t.id, 'perda:' || t.id || ':' || m.user_id, p_now);
      perform private.unlock_titles(m.user_id, p_now);
    end if;
    if m.user_id is distinct from p_by and (m.hit or v_who is not null) then
      perform private.enqueue(m.user_id, 'tarefa_perdida', t.id, jsonb_build_object('title', t.title, 'points', v_each,
        'total', t.points, 'people', v_people, 'by', v_by, 'who', v_who, 'mine', m.hit),
        false, 'perdida:' || t.id || ':' || m.user_id, p_now);
    end if;
  end loop;
end $$;

select private.apply_grants();
