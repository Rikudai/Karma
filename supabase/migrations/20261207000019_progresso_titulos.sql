-- Progresso de cada título para quem pergunta: as mesmas contas de private.unlock_titles (migração 12), sem desbloquear
-- nada. O app desenha um anel em pedaços ao redor da medalha: "goal" pedaços, "current" pintados.
-- Condição de sim ou não (último minuto, fundo do poço, uma tarefa grande...) vale 1 pedaço.
-- Sequência é a que está viva: termina hoje ou ontem, porque ainda dá para continuar hoje.
-- "dia" conta só hoje, como o desbloqueio. Título já ganho vem cheio.

create function private.title_progress(p_user uuid, p_now timestamptz)
returns table (slug text, current int, goal int)
language sql stable security definer set search_path = '' as $$
  with z as (select (p_now at time zone p.tz)::date as today, p.tz from public.profiles p where p.id = p_user),
  c as materialized (select type, points, awarded, remaining_ratio, local_date,
      extract(hour from completed_at at time zone (select tz from z)) as h, extract(isodow from local_date) as dow
    from public.completions where user_id = p_user),
  s as (select count(*) as total, coalesce(sum(awarded), 0) as won, coalesce(max(points), 0) as best,
      count(*) filter (where local_date = (select today from z)) as today,
      min(remaining_ratio) as tightest, max(remaining_ratio) as quickest,
      count(*) filter (where h < 5) as night, count(*) filter (where h >= 5 and h < 7) as early,
      count(*) filter (where dow = 5 and type = 'limpeza') as friday, count(*) filter (where dow = 7) as sunday,
      count(*) filter (where awarded = 1) as crumbs, count(*) filter (where points <= 10) as small,
      count(*) filter (where points >= 80) as big from c),
  k as (select type, count(*) as n from c group by type),
  e as (select case when count(*) = 12 then min(n) else 0 end as least from k),
  -- Ilhas de dias seguidos: dia menos a posição é igual dentro de cada ilha.
  d as (select local_date, local_date - (row_number() over (order by local_date))::int as island
    from (select distinct local_date from c where local_date <= (select today from z)) x),
  run as (select count(*) as streak from d where island = (select island from d
    where local_date >= (select today from z) - 1 order by local_date desc limit 1)),
  l as (select count(*) as losses from public.karma_events where user_id = p_user and kind = 'perda'),
  b as (select coalesce(bool_or(hit_bottom), false) as hit_bottom, max(category) as category,
      coalesce(max(positive), 0) as positive, coalesce(max(negative), 0) as negative
    from public.karma_balances where user_id = p_user),
  v as (select t.slug, t.sort, case when t.rule in ('ultimo_minuto','rapidez','pontos_tarefa','fundo','volta','fenix')
        then 1 else t.threshold end as goal,
      case t.rule
        when 'tipo' then coalesce(k.n, 0)
        when 'primeira' then s.total
        when 'total' then s.total
        when 'dia' then s.today
        when 'sequencia' then run.streak
        when 'ultimo_minuto' then coalesce(s.tightest < t.threshold / 100.0, false)::int
        when 'rapidez' then coalesce(s.quickest > t.threshold / 100.0, false)::int
        when 'pontos_tarefa' then (s.best >= t.threshold)::int
        when 'pontos_total' then s.won
        when 'madrugada' then s.night
        when 'cedo' then s.early
        when 'sexta' then s.friday
        when 'domingo' then s.sunday
        when 'migalha' then s.crumbs
        when 'pequenas' then s.small
        when 'grandes' then s.big
        when 'cada_tipo' then e.least
        when 'perdas' then l.losses
        when 'fundo' then b.hit_bottom::int
        when 'volta' then (b.hit_bottom and b.category in ('gente_boa', 'profissional'))::int
        when 'fenix' then (b.hit_bottom and b.category = 'profissional')::int
        when 'perfeito' then case when b.negative = 0 then floor(b.positive) else 0 end
        else 0
      end as cur,
      exists (select 1 from public.user_titles u where u.user_id = p_user and u.slug = t.slug) as mine
    from public.titles t cross join s cross join e cross join run cross join l cross join b
      left join k on k.type = t.type)
  select v.slug, (case when v.mine then v.goal else least(v.cur, v.goal) end)::int, v.goal::int
  from v where exists (select 1 from z) order by v.sort
$$;

create function private.rpc_my_title_progress()
returns table (slug text, current int, goal int)
language sql stable security definer set search_path = '' as $$
  select * from private.title_progress(private.uid(), clock_timestamp())
$$;
create function public.my_title_progress()
returns table (slug text, current int, goal int)
language sql stable set search_path = '' as $$ select * from private.rpc_my_title_progress() $$;

select private.apply_grants();
