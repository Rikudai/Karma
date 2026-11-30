-- Renomear grupo, títulos zoeiros e lendários, e criação que não avisa quem criou.

create function private.rpc_rename_group(p_group uuid, p_name text) returns void
language plpgsql security definer set search_path = '' as $$
begin
  perform private.require_owner(p_group);
  update public.groups set name = private.clean_name(p_name) where id = p_group;
end $$;
create function public.rename_group(p_group uuid, p_name text) returns void
language sql set search_path = '' as $$ select private.rpc_rename_group(p_group, p_name) $$;

-- tier decide a medalha; hint é a condição escrita para a pessoa.
alter table public.titles add column tier text not null default 'comum' check (tier in ('comum','zoeiro','lendario'));
alter table public.titles add column hint text check (char_length(hint) <= 120);
do $$ declare c record; begin
  for c in select conname from pg_constraint where conrelid = 'public.titles'::regclass and contype = 'c'
    and pg_get_constraintdef(oid) like '%ultimo_minuto%' loop
    execute format('alter table public.titles drop constraint %I', c.conname);
  end loop;
end $$;
alter table public.titles add constraint titles_rule_check check (rule in ('tipo','total','dia','sequencia',
  'ultimo_minuto','pontos_tarefa','pontos_total','volta','primeira','madrugada','cedo','sexta','domingo','migalha',
  'rapidez','pequenas','perdas','fundo','grandes','cada_tipo','fenix','perfeito'));

insert into public.titles (sort, slug, name, name_alt, rule, type, threshold, tier, hint) values
  (21, 'nem_esquentou',  'Nem esquentou o sofá', null, 'rapidez', null, 95, 'zoeiro', 'Concluir com mais de 95% do prazo sobrando'),
  (22, 'ja_vou',         'Já vou, já vou!', null, 'ultimo_minuto', null, 1, 'zoeiro', 'Concluir com menos de 1% do prazo'),
  (23, 'migalhas',       'Vivendo de migalhas', null, 'migalha', null, 3, 'zoeiro', '3 tarefas concluídas valendo só 1 ponto'),
  (24, 'de_grao',        'De grão em grão', null, 'pequenas', null, 20, 'zoeiro', '20 tarefas de até 10 pontos'),
  (25, 'coruja',         'Coruja da faxina', null, 'madrugada', null, 3, 'zoeiro', '3 tarefas entre meia-noite e 5h'),
  (26, 'galo',           'Acordou o galo', null, 'cedo', null, 5, 'zoeiro', '5 tarefas entre 5h e 7h'),
  (27, 'sextou',         'Sextou de vassoura', null, 'sexta', null, 5, 'zoeiro', '5 tarefas de limpeza em sextas-feiras'),
  (28, 'domingo',        'Domingo cancelado', null, 'domingo', null, 10, 'zoeiro', '10 tarefas em domingos'),
  (29, 'fominha',        'Fominha de tarefa', null, 'dia', null, 10, 'zoeiro', '10 tarefas em um dia'),
  (30, 'refem_louca',    'Refém da louça', null, 'tipo', 'cozinha', 30, 'zoeiro', '30 tarefas de cozinha'),
  (31, 'meia_perdida',   'Detetive da meia perdida', null, 'tipo', 'lavanderia', 30, 'zoeiro', '30 tarefas de lavanderia'),
  (32, 'zelador',        'Zelador sem salário', 'Zeladora sem salário', 'tipo', 'limpeza', 50, 'zoeiro', '50 tarefas de limpeza'),
  (33, 'gambiarra',      'Rei da gambiarra', 'Rainha da gambiarra', 'tipo', 'manutencao', 25, 'zoeiro', '25 tarefas de manutenção'),
  (34, 'boletos',        'Sobrevivente dos boletos', null, 'tipo', 'financas', 25, 'zoeiro', '25 tarefas de finanças'),
  (35, 'estagio_pet',    'Estagiário do pet', 'Estagiária do pet', 'tipo', 'animais', 30, 'zoeiro', '30 tarefas de animais e plantas'),
  (36, 'socio_sofa',     'Sócio do sofá', 'Sócia do sofá', 'perdas', null, 5, 'zoeiro', 'Levar prejuízo em 5 tarefas'),
  (37, 'fundo_poco',     'Turista do fundo do poço', null, 'fundo', null, 1, 'zoeiro', 'Chegar a Desleixado'),
  (41, 'mes_sem_falhar', 'Mês sem falhar', null, 'sequencia', null, 30, 'lendario', '30 dias seguidos com tarefa'),
  (42, 'relogio_suico',  'Relógio suíço', null, 'sequencia', null, 100, 'lendario', '100 dias seguidos com tarefa'),
  (43, 'fora_de_si',     'Furacão doméstico', null, 'dia', null, 25, 'lendario', '25 tarefas em um dia'),
  (44, 'doze_trabalhos', 'Os doze trabalhos', null, 'grandes', null, 12, 'lendario', '12 tarefas de 80 pontos ou mais'),
  (45, 'mil_e_uma',      'Mil e uma tarefas', null, 'total', null, 1001, 'lendario', '1001 tarefas concluídas'),
  (46, 'imortal',        'Imortal da faxina', null, 'tipo', 'limpeza', 365, 'lendario', '365 tarefas de limpeza'),
  (47, 'dominio_total',  'Domínio total', null, 'cada_tipo', null, 30, 'lendario', '30 tarefas de cada um dos 12 tipos'),
  (48, 'fenix',          'Fênix', null, 'fenix', null, 1, 'lendario', 'De Desleixado a Profissional'),
  (49, 'intocavel',      'Intocável', null, 'perfeito', null, 1500, 'lendario', '1500 de karma positivo e nenhum negativo'),
  (50, 'divindade',      'Divindade do lar', null, 'pontos_total', null, 50000, 'lendario', '50000 pontos ganhos no total');
update public.titles set tier = 'lendario' where slug = 'lenda';

create or replace function private.unlock_titles(p_user uuid, p_now timestamptz) returns text[]
language plpgsql security definer set search_path = '' as $$
declare
  v_tz text := (select tz from public.profiles where id = p_user);
  v_today date := (p_now at time zone v_tz)::date;
  v_new text[] := '{}';
  r record;
begin
  for r in
    with c as materialized (select type, points, awarded, remaining_ratio, local_date,
        extract(hour from completed_at at time zone v_tz) as h, extract(isodow from local_date) as dow
      from public.completions where user_id = p_user),
    s as (select count(*) as total, coalesce(sum(awarded), 0) as won, max(points) as best,
        count(*) filter (where local_date = v_today) as today,
        min(remaining_ratio) as tightest, max(remaining_ratio) as quickest,
        count(*) filter (where h < 5) as night, count(*) filter (where h >= 5 and h < 7) as early,
        count(*) filter (where dow = 5 and type = 'limpeza') as friday, count(*) filter (where dow = 7) as sunday,
        count(*) filter (where awarded = 1) as crumbs, count(*) filter (where points <= 10) as small,
        count(*) filter (where points >= 80) as big from c),
    k as (select type, count(*) as n from c group by type),
    e as (select case when count(*) = 12 then min(n) else 0 end as least from k),
    d as (select distinct local_date from c),
    l as (select count(*) as losses from public.karma_events where user_id = p_user and kind = 'perda'),
    b as (select hit_bottom, category, positive, negative from public.karma_balances where user_id = p_user),
    won as (insert into public.user_titles (user_id, slug, unlocked_at)
      select p_user, t.slug, p_now from public.titles t cross join s cross join e cross join l cross join b
        left join k on k.type = t.type
      where case t.rule
        when 'tipo' then coalesce(k.n, 0) >= t.threshold
        when 'primeira' then s.total >= t.threshold
        when 'total' then s.total >= t.threshold
        when 'dia' then s.today >= t.threshold
        when 'sequencia' then (select count(*) from d where local_date between v_today - t.threshold + 1 and v_today) >= t.threshold
        when 'ultimo_minuto' then coalesce(s.tightest < t.threshold / 100.0, false)
        when 'rapidez' then coalesce(s.quickest > t.threshold / 100.0, false)
        when 'pontos_tarefa' then s.best >= t.threshold
        when 'pontos_total' then s.won >= t.threshold
        when 'madrugada' then s.night >= t.threshold
        when 'cedo' then s.early >= t.threshold
        when 'sexta' then s.friday >= t.threshold
        when 'domingo' then s.sunday >= t.threshold
        when 'migalha' then s.crumbs >= t.threshold
        when 'pequenas' then s.small >= t.threshold
        when 'grandes' then s.big >= t.threshold
        when 'cada_tipo' then e.least >= t.threshold
        when 'perdas' then l.losses >= t.threshold
        when 'fundo' then b.hit_bottom
        when 'volta' then b.hit_bottom and b.category in ('gente_boa', 'profissional')
        when 'fenix' then b.hit_bottom and b.category = 'profissional'
        when 'perfeito' then b.positive >= t.threshold and b.negative = 0
      end
      on conflict do nothing returning slug)
    select won.slug, t.name, t.tier from won join public.titles t on t.slug = won.slug order by t.sort
  loop
    v_new := v_new || r.slug;
    perform private.enqueue(p_user, 'titulo', null, jsonb_build_object('slug', r.slug, 'name', r.name, 'tier', r.tier),
      false, 'titulo:' || p_user || ':' || r.slug, p_now);
  end loop;
  return v_new;
end $$;

-- Igual à da migração 10, e quem perde também pode ganhar título.
create or replace function private.close_as_lost(t public.tasks, p_by uuid, p_now timestamptz) returns void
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
      perform private.unlock_titles(m.user_id, p_now);
    end if;
    if m.user_id is distinct from p_by and (m.hit or v_who is not null) then
      perform private.enqueue(m.user_id, 'tarefa_perdida', t.id, jsonb_build_object('title', t.title, 'points', t.points,
        'by', v_by, 'who', v_who, 'mine', m.hit), false, 'perdida:' || t.id || ':' || m.user_id, p_now);
    end if;
  end loop;
end $$;

-- Igual à da migração 10, mas quem criou (ou agendou) não recebe aviso da própria criação.
create or replace function private.create_task_at(p_user uuid, p_list uuid, p_title text, p_type text, p_effort int,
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
    if m.user_id is distinct from p_user then
      perform private.enqueue(m.user_id, 'tarefa_nova', v_id, jsonb_build_object('title', v_title, 'points', v_points,
        'group', private.group_name(v_group), 'deadline_at', p_deadline, 'yours', m.user_id is not distinct from p_assignee),
        false, 'nova:' || v_id || ':' || m.user_id, p_now);
    end if;
  end loop;
  return v_id;
end $$;

select private.apply_grants();
