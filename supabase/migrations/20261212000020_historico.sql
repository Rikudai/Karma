-- Histórico do grupo: tarefas concluídas e perdidas, com quem ganhou ou perdeu pontos em cada uma e os títulos que ela
-- desbloqueou. O título passa a guardar a tarefa que o desbloqueou; os antigos são ligados pelo instante, quando não há
-- dúvida. Só acrescenta: o app 0.7.0 segue igual.

alter table public.user_titles add column task_id uuid references public.tasks (id) on delete set null;
create index user_titles_task_idx on public.user_titles (task_id);
create index tasks_closed_idx on public.tasks (group_id, closed_at desc) where status in ('concluida', 'perdida');

-- Conclusão e perda chamam private.unlock_titles logo depois de private.apply_karma, no mesmo instante: o último evento
-- da pessoa naquele instante é o da tarefa, mesmo quando o relógio vence várias de uma vez. Fora disso, fica sem tarefa.
create function private.title_task() returns trigger
language plpgsql set search_path = '' as $$
begin
  if new.task_id is null then
    new.task_id := (select e.task_id from public.karma_events e
      where e.user_id = new.user_id and e.at = new.unlocked_at and e.kind in ('conclusao', 'perda')
      order by e.id desc limit 1);
  end if;
  return new;
end $$;
create trigger user_titles_task before insert on public.user_titles
  for each row execute function private.title_task();

-- Títulos de antes: só quando uma única tarefa da pessoa fechou naquele instante. Vencidas juntas ficam sem tarefa.
update public.user_titles u set task_id = x.task_id
from (select u2.user_id, u2.slug, (array_agg(e.task_id))[1] as task_id
  from public.user_titles u2
  join public.karma_events e on e.user_id = u2.user_id and e.at = u2.unlocked_at
    and e.kind in ('conclusao', 'perda') and e.task_id is not null
  group by u2.user_id, u2.slug
  having count(distinct e.task_id) = 1) x
where u.user_id = x.user_id and u.slug = x.slug and u.task_id is null;

-- As últimas tarefas fechadas dos grupos da pessoa, da mais recente para a mais antiga. "people" traz quem ganhou (na
-- concluída) ou perdeu (na perdida) pontos, com quanto e os títulos que a tarefa desbloqueou para cada um. Os pontos são
-- os que a pessoa viu: na concluída, o que foi para as realizadas dela; na perdida, o que saiu do saldo. O abatimento de
-- 5% do negativo de quem conclui não aparece. Bônus perdida não tira nada de ninguém: vem com "people" vazio.
create function private.group_history(p_user uuid, p_limit int default 200)
returns table (task_id uuid, group_id uuid, title text, type text, status text, closed_at timestamptz, bonus boolean,
  people jsonb)
language sql stable security definer set search_path = '' as $$
  with k as (
    select t.id, t.group_id, t.title, t.type, t.status, t.closed_at, t.origin = 'bonus' as bonus
    from public.tasks t
    where t.status in ('concluida', 'perdida')
      and t.group_id in (select m.group_id from public.group_members m where m.user_id = p_user)
    order by t.closed_at desc, t.id
    limit least(greatest(coalesce(p_limit, 200), 1), 500))
  select k.id, k.group_id, k.title::text, k.type::text, k.status, k.closed_at, k.bonus,
    coalesce((select jsonb_agg(jsonb_build_object(
        'user_id', e.user_id,
        'points', case when e.kind = 'perda' then round(e.delta_negative)
          else coalesce(c.awarded, round(e.delta_positive)) end::int,
        'titles', coalesce((select jsonb_agg(u.slug order by tt.sort) from public.user_titles u
          join public.titles tt on tt.slug = u.slug where u.task_id = k.id and u.user_id = e.user_id), '[]'::jsonb))
        order by e.id)
      from public.karma_events e
      left join public.completions c on c.task_id = k.id and c.user_id = e.user_id
      where e.task_id = k.id and e.kind = case k.status when 'perdida' then 'perda' else 'conclusao' end), '[]'::jsonb)
  from k order by k.closed_at desc, k.id
$$;

create function private.rpc_group_history(p_limit int default 200)
returns table (task_id uuid, group_id uuid, title text, type text, status text, closed_at timestamptz, bonus boolean,
  people jsonb)
language sql stable security definer set search_path = '' as $$
  select * from private.group_history(private.uid(), p_limit)
$$;
create function public.group_history(p_limit int default 200)
returns table (task_id uuid, group_id uuid, title text, type text, status text, closed_at timestamptz, bonus boolean,
  people jsonb)
language sql stable set search_path = '' as $$ select * from private.rpc_group_history(p_limit) $$;

select private.apply_grants();
