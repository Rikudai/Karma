-- 0.6.0: pontos pelo banco de palavras (migração 15), sorteados no servidor ao criar a tarefa,
-- com chance de valor oculto (5%) ou de multiplicador (10%: x1,5, x2 ou x3), que acumula com o Bonus Rush.
-- Os apps 0.4 e 0.5 continuam funcionando: os parâmetros novos têm valor padrão e as notas continuam aceitas.

alter domain public.ai_engine drop constraint ai_engine_check;
alter domain public.ai_engine add constraint ai_engine_check
  check (value in ('gemini_nano', 'litert', 'regras', 'palavras', 'sorte'));

-- Frase sem palavra conhecida sorteia de 1 a 100. Multiplicador x3 com o Rush pode chegar a 300.
alter table public.tasks drop constraint tasks_points_check;
alter table public.tasks add constraint tasks_points_check check (points between 1 and 100);
alter table public.task_schedules drop constraint task_schedules_points_check;
alter table public.task_schedules add constraint task_schedules_points_check check (points between 1 and 100);
alter table public.completions drop constraint completions_awarded_check;
alter table public.completions add constraint completions_awarded_check check (awarded between 1 and 300);

-- words: o que o app reconheceu ({"objetos": [...], "verbo": ..., "mods": [{"id", "grau"}]}).
-- points é o valor sorteado ou, se oculto, o piso da faixa: é o que vaza para apps antigos e avisos, e o prejuízo.
-- revealed: o valor oculto, gravado só quando a tarefa fecha. origin 'bonus' é tarefa sugerida pelo servidor.
alter table public.tasks
  add column words jsonb,
  add column points_min int,
  add column points_max int,
  add column multiplier numeric(2,1) not null default 1 check (multiplier in (1, 1.5, 2, 3)),
  add column hidden boolean not null default false,
  add column revealed int,
  add column word_key text,
  add column origin text not null default 'pessoa' check (origin in ('pessoa', 'bonus')),
  add constraint tasks_range_check check ((points_min is null) = (points_max is null) and points_min <= points_max);
alter table public.task_schedules
  add column words jsonb,
  add column points_min int,
  add column points_max int,
  add constraint task_schedules_range_check check ((points_min is null) = (points_max is null) and points_min <= points_max);

-- O valor de verdade da tarefa oculta. O app não lê o esquema private.
create table private.hidden_points (
  task_id uuid primary key references public.tasks (id) on delete cascade,
  points int not null check (points between 1 and 100)
);
revoke all on private.hidden_points from public, anon, authenticated;

-- Minúsculas, sem acento e sem pontuação. lower() do Postgres com collation C só baixa ASCII.
create function private.normalize_text(p text) returns text
language sql immutable set search_path = '' as $$
  select btrim(regexp_replace(regexp_replace(translate(lower(p),
    'áàâãäéèêëíìîïóòôõöúùûüçñÁÀÂÃÄÉÈÊËÍÌÎÏÓÒÔÕÖÚÙÛÜÇÑ', 'aaaaaeeeeiiiiooooouuuucnaaaaaeeeeiiiiooooouuuucn'),
    '[^a-z0-9-]+', ' ', 'g'), ' +', ' ', 'g'))
$$;

update public.tasks set word_key = private.normalize_text(title);
create index tasks_key_idx on public.tasks (group_id, word_key);

-- A mesma conta de docs/catalogo/lexico.py e de palavras/Detector.kt. Recusa lema que não existe,
-- grau fora da lista e modificador de outra categoria. key agrupa a tarefa para as sugestões.
create function private.word_range(p_type text, p_words jsonb, out lo int, out hi int, out engine text, out key text)
language plpgsql stable security definer set search_path = '' as $$
declare
  v_objs text[];
  v_verb text := nullif(p_words ->> 'verbo', '');
  v_mods jsonb := coalesce(p_words -> 'mods', '[]');
  o private.words;
  v private.words;
  e private.words;
  m jsonb;
  g numeric;
  v_lo numeric;
  v_hi numeric;
  v_sum numeric := 0;
  v_fac numeric := 1;
begin
  if jsonb_typeof(p_words) is distinct from 'object' or jsonb_typeof(coalesce(p_words -> 'objetos', '[]')) <> 'array'
    or jsonb_typeof(v_mods) <> 'array' or jsonb_array_length(v_mods) > 8 then
    raise exception 'palavras_invalidas';
  end if;
  -- Palavra ou adjetivo repetido conta uma vez só ("lixo lixo pesado pesado" = "lixo pesado").
  v_objs := array(select x from jsonb_array_elements_text(coalesce(p_words -> 'objetos', '[]')) with ordinality as a(x, i)
    group by x order by min(i));
  if cardinality(v_objs) > 3 then raise exception 'palavras_invalidas'; end if;
  if cardinality(v_objs) > 0 then
    select * into o from private.words where role = 'objeto' and lemma = v_objs[1];
    if not found then raise exception 'palavras_invalidas'; end if;
  end if;
  if v_verb is not null then
    select * into v from private.words where role = 'verbo' and lemma = v_verb;
    if not found then raise exception 'palavras_invalidas'; end if;
  end if;
  if o.lemma is not null then
    v_lo := o.vmin; v_hi := o.vmax;
    -- Verbo com valor próprio e objeto: a média das duas faixas. Verbo genérico não muda nada.
    if v.lemma is not null and not v.neutral then v_lo := (v_lo + v.vmin) / 2.0; v_hi := (v_hi + v.vmax) / 2.0; end if;
  elsif v.lemma is not null then
    v_lo := v.vmin; v_hi := v.vmax;
  elsif jsonb_array_length(v_mods) > 0 then
    v_lo := 5; v_hi := 40;
  else
    lo := 1; hi := 100; engine := 'sorte'; key := null;
    return;
  end if;
  for i in 2 .. least(cardinality(v_objs), 3) loop
    select * into e from private.words where role = 'objeto' and lemma = v_objs[i];
    if not found then raise exception 'palavras_invalidas'; end if;
    v_lo := v_lo + 0.3 * e.vmin; v_hi := v_hi + 0.3 * e.vmax;
  end loop;
  for m in select distinct on (x ->> 'id') x from jsonb_array_elements(v_mods) with ordinality as a(x, i)
    order by x ->> 'id', i loop
    select * into e from private.words where role = 'mod' and lemma = m ->> 'id';
    if not found then raise exception 'palavras_invalidas'; end if;
    begin
      g := coalesce((m ->> 'grau')::numeric, 1);
    exception when others then raise exception 'palavras_invalidas';
    end;
    if g not in (0.5, 1, 1.5, 2) or not ('*' = any (e.types) or p_type = any (e.types)) then
      raise exception 'palavras_invalidas';
    end if;
    v_sum := v_sum + coalesce(e.plus, 0) * g;
    v_fac := v_fac * (1 + (coalesce(e.factor, 1) - 1) * g);
  end loop;
  v_fac := least(greatest(v_fac, 0.25), 3);
  lo := least(100, greatest(5, floor((v_lo + v_sum) * v_fac + 0.5)));
  hi := least(100, greatest(5, floor((v_hi + v_sum) * v_fac + 0.5)));
  engine := 'palavras';
  key := concat_ws(' ', case when v.lemma is not null and not v.neutral then v.lemma end, coalesce(o.lemma, v.lemma));
  if o.lemma is null and v.lemma is null then key := null; end if;
end $$;

-- r[1] sorteia o valor; r[2], o evento (0-4 oculto, 5-14 multiplicador); r[3], qual multiplicador.
create function private.roll(p_lo int, p_hi int, r float8[], out points int, out multiplier numeric, out hidden boolean)
language plpgsql immutable set search_path = '' as $$
declare v_event int := floor(r[2] * 100)::int;
begin
  points := least(p_hi, p_lo + floor(r[1] * (p_hi - p_lo + 1))::int);
  hidden := v_event < 5;
  multiplier := case when v_event between 5 and 14 then
    case when r[3] < 0.60 then 1.5 when r[3] < 0.92 then 2 else 3 end else 1 end;
end $$;

-- Notas parecidas com o valor, para os apps antigos que ainda leem esforço, duração e desagrado.
-- Usa o meio da faixa: não revela o valor oculto.
create function private.notes_for(p_lo int, p_hi int) returns int
language sql immutable set search_path = '' as $$
  select case when (p_lo + p_hi) / 2.0 <= 8 then 1 when (p_lo + p_hi) / 2.0 <= 20 then 2
    when (p_lo + p_hi) / 2.0 <= 43 then 3 when (p_lo + p_hi) / 2.0 <= 79 then 4 else 5 end
$$;

drop function public.create_task(uuid, text, text, int, int, int, text, timestamptz, uuid);
drop function private.rpc_create_task(uuid, text, text, int, int, int, text, timestamptz, uuid);
drop function private.create_task_at(uuid, uuid, text, text, int, int, int, text, timestamptz, timestamptz, uuid, date, uuid);

-- Com p_words, o servidor ignora notas e motor do app: calcula a faixa e sorteia aqui. Sem p_words é o app antigo.
-- Cancelou e criou a mesma tarefa de novo na mesma lista em 24 h: vale o sorteio anterior.
-- p_roll existe para os testes; nulo é sorteio de verdade.
create function private.create_task_at(p_user uuid, p_list uuid, p_title text, p_type text, p_effort int,
  p_duration int, p_unpleasant int, p_engine text, p_deadline timestamptz, p_now timestamptz,
  p_schedule uuid, p_date date, p_assignee uuid default null, p_words jsonb default null,
  p_origin text default 'pessoa', p_roll float8[] default null) returns uuid
language plpgsql security definer set search_path = '' as $$
declare
  w record;
  r record;
  v_prev public.tasks;
  v_engine text := p_engine;
  v_e int := p_effort;
  v_d int := p_duration;
  v_u int := p_unpleasant;
  v_min int;
  v_max int;
  v_real int;
  v_mult numeric := 1;
  v_hidden boolean := false;
  v_key text;
  v_title text;
  v_points int;
  v_group uuid;
  v_id uuid;
  m record;
begin
  if p_words is not null then
    select * into w from private.word_range(p_type, p_words);
    v_engine := w.engine; v_min := w.lo; v_max := w.hi; v_key := w.key;
    v_e := private.notes_for(v_min, v_max); v_d := v_e; v_u := v_e;
  end if;
  v_title := private.check_task(p_title, p_type, v_e, v_d, v_u, v_engine);
  v_key := coalesce(v_key, private.normalize_text(v_title));
  if p_words is null then
    v_real := private.points(v_e, v_d, v_u);
    if p_origin = 'bonus' then v_min := v_real; v_max := v_real; end if;
  end if;
  select group_id into v_group from public.task_lists where id = p_list;
  -- 30 s de folga para o tempo de rede. Ocorrência de agenda já foi validada.
  if p_schedule is null and p_deadline is not null and not (
    p_deadline >= p_now + interval '1 hour' - interval '30 seconds' and p_deadline <= p_now + interval '30 days') then
    raise exception 'prazo_invalido';
  end if;
  if v_min is not null then
    if p_schedule is null and p_origin = 'pessoa' then
      select * into v_prev from public.tasks where list_id = p_list and word_key = v_key and status = 'cancelada'
        and points_min = v_min and points_max = v_max and starts_at > p_now - interval '24 hours'
        order by starts_at desc limit 1;
    end if;
    if v_prev.id is not null then
      v_real := coalesce((select points from private.hidden_points where task_id = v_prev.id), v_prev.points);
      v_mult := v_prev.multiplier; v_hidden := v_prev.hidden;
    else
      select * into r from private.roll(v_min, v_max, coalesce(p_roll, array[random(), random(), random()]));
      v_real := r.points; v_mult := r.multiplier; v_hidden := r.hidden;
    end if;
  end if;
  v_points := case when v_hidden then v_min else v_real end;
  insert into public.tasks (list_id, group_id, created_by, title, type, effort, duration, unpleasant, points, engine,
    starts_at, deadline_at, schedule_id, occurrence_date, assignee_id, words, points_min, points_max, multiplier,
    hidden, word_key, origin)
  values (p_list, v_group, p_user, v_title, p_type, v_e, v_d, v_u, v_points, v_engine,
    p_now, p_deadline, p_schedule, p_date, p_assignee, p_words, v_min, v_max, v_mult, v_hidden, v_key, p_origin)
  returning id into v_id;
  if v_hidden then insert into private.hidden_points (task_id, points) values (v_id, v_real); end if;
  for m in insert into public.task_members (task_id, user_id)
    select v_id, user_id from public.group_members where group_id = v_group returning user_id
  loop
    if p_user is null or m.user_id is distinct from p_user then
      perform private.enqueue(m.user_id, 'tarefa_nova', v_id, jsonb_build_object('title', v_title, 'points', v_points,
        'group', private.group_name(v_group), 'deadline_at', p_deadline, 'yours', m.user_id is not distinct from p_assignee)
        || case when v_hidden then '{"hidden": true}'::jsonb else '{}'::jsonb end
        || case when v_mult > 1 then jsonb_build_object('multiplier', v_mult) else '{}'::jsonb end
        || case when p_origin = 'bonus' then '{"bonus": true}'::jsonb else '{}'::jsonb end,
        false, 'nova:' || v_id || ':' || m.user_id, p_now);
    end if;
  end loop;
  return v_id;
end $$;

create function private.rpc_create_task(p_list uuid, p_title text, p_type text, p_effort int, p_duration int,
  p_unpleasant int, p_engine text, p_deadline timestamptz, p_assignee uuid, p_words jsonb) returns uuid
language plpgsql security definer set search_path = '' as $$
declare v_group uuid := (select group_id from public.task_lists where id = p_list);
begin
  perform private.require_member(v_group);
  perform private.check_assignee(v_group, p_assignee);
  return private.create_task_at(private.uid(), p_list, p_title, p_type, p_effort, p_duration, p_unpleasant,
    p_engine, p_deadline, clock_timestamp(), null, null, p_assignee, p_words);
end $$;

create function public.create_task(p_list uuid, p_title text, p_type text, p_effort int, p_duration int,
  p_unpleasant int, p_engine text, p_deadline timestamptz default null, p_assignee uuid default null,
  p_words jsonb default null) returns uuid
language sql set search_path = '' as $$
  select private.rpc_create_task(p_list, p_title, p_type, p_effort, p_duration, p_unpleasant, p_engine, p_deadline,
    p_assignee, p_words)
$$;

-- Agenda guarda a receita e a faixa; cada ocorrência sorteia de novo.
create function private.schedule_words(s public.task_schedules, p_words jsonb) returns public.task_schedules
language plpgsql stable set search_path = '' as $$
declare w record;
begin
  s.words := p_words; s.points_min := null; s.points_max := null;
  if p_words is null then return s; end if;
  select * into w from private.word_range(s.type, p_words);
  s.engine := w.engine; s.points_min := w.lo; s.points_max := w.hi; s.points := w.lo;
  s.effort := private.notes_for(w.lo, w.hi); s.duration := s.effort; s.unpleasant := s.effort;
  return s;
end $$;

drop function public.create_schedule(uuid, text, text, int, int, int, text, text, int[], int, date, date, time, text, time, int, uuid);
drop function private.rpc_create_schedule(uuid, text, text, int, int, int, text, text, int[], int, date, date, time, text, time, int, uuid);
drop function public.update_schedule(uuid, text, text, int, int, int, text, text, int[], int, date, date, time, text, time, int, uuid);
drop function private.rpc_update_schedule(uuid, text, text, int, int, int, text, text, int[], int, date, date, time, text, time, int, uuid);

create function private.rpc_create_schedule(p_list uuid, p_title text, p_type text, p_effort int, p_duration int,
  p_unpleasant int, p_engine text, p_repeat text, p_weekdays int[], p_month_day int, p_start_date date,
  p_until_date date, p_start_time time, p_end_kind text, p_end_time time, p_end_hours int, p_assignee uuid,
  p_words jsonb) returns uuid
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
  s := private.schedule_words(s, p_words);
  insert into public.task_schedules (list_id, group_id, created_by, title, type, effort, duration, unpleasant, points,
    engine, tz, repeat, weekdays, month_day, start_date, until_date, start_time, end_kind, end_time, end_hours, assignee_id,
    words, points_min, points_max)
  values (p_list, v_group, private.uid(), s.title, s.type, s.effort, s.duration, s.unpleasant, s.points, s.engine,
    s.tz, s.repeat, s.weekdays, s.month_day, s.start_date, s.until_date, s.start_time, s.end_kind, s.end_time, s.end_hours,
    p_assignee, s.words, s.points_min, s.points_max)
  returning id into v_id;
  return v_id;
end $$;

create function private.rpc_update_schedule(p_id uuid, p_title text, p_type text, p_effort int, p_duration int,
  p_unpleasant int, p_engine text, p_repeat text, p_weekdays int[], p_month_day int, p_start_date date,
  p_until_date date, p_start_time time, p_end_kind text, p_end_time time, p_end_hours int, p_assignee uuid,
  p_words jsonb) returns void
language plpgsql security definer set search_path = '' as $$
declare old public.task_schedules; s public.task_schedules;
begin
  -- Grupo antes do agendamento, a mesma ordem de sair do grupo.
  perform 1 from public.groups g join public.task_schedules k on k.group_id = g.id where k.id = p_id for share of g;
  old := private.take_schedule(p_id);
  perform private.check_assignee(old.group_id, p_assignee);
  s := private.build_schedule(p_title, p_type, p_effort, p_duration, p_unpleasant, p_engine, p_repeat, p_weekdays,
    p_month_day, p_start_date, p_until_date, p_start_time, p_end_kind, p_end_time, p_end_hours, old.tz);
  s := private.schedule_words(s, p_words);
  update public.task_schedules set title = s.title, type = s.type, effort = s.effort, duration = s.duration,
    unpleasant = s.unpleasant, points = s.points, engine = s.engine, repeat = s.repeat, weekdays = s.weekdays,
    month_day = s.month_day, start_date = s.start_date, until_date = s.until_date, start_time = s.start_time,
    end_kind = s.end_kind, end_time = s.end_time, end_hours = s.end_hours, assignee_id = p_assignee,
    words = s.words, points_min = s.points_min, points_max = s.points_max, skip_date = null, active_from = now()
  where id = p_id;
end $$;

create function public.create_schedule(p_list uuid, p_title text, p_type text, p_effort int, p_duration int,
  p_unpleasant int, p_engine text, p_repeat text, p_weekdays int[], p_month_day int, p_start_date date,
  p_until_date date, p_start_time time, p_end_kind text, p_end_time time, p_end_hours int, p_assignee uuid default null,
  p_words jsonb default null)
returns uuid language sql set search_path = '' as $$
  select private.rpc_create_schedule(p_list, p_title, p_type, p_effort, p_duration, p_unpleasant, p_engine, p_repeat,
    p_weekdays, p_month_day, p_start_date, p_until_date, p_start_time, p_end_kind, p_end_time, p_end_hours, p_assignee,
    p_words)
$$;
create function public.update_schedule(p_id uuid, p_title text, p_type text, p_effort int, p_duration int,
  p_unpleasant int, p_engine text, p_repeat text, p_weekdays int[], p_month_day int, p_start_date date,
  p_until_date date, p_start_time time, p_end_kind text, p_end_time time, p_end_hours int, p_assignee uuid default null,
  p_words jsonb default null)
returns void language sql set search_path = '' as $$
  select private.rpc_update_schedule(p_id, p_title, p_type, p_effort, p_duration, p_unpleasant, p_engine, p_repeat,
    p_weekdays, p_month_day, p_start_date, p_until_date, p_start_time, p_end_kind, p_end_time, p_end_hours, p_assignee,
    p_words)
$$;

-- Igual à da migração 10, levando a receita da agenda para a ocorrência.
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
        s.engine, w.deadline_at, p_now, s.id, d, s.assignee_id, s.words);
      n := n + 1;
    end if;
  end loop;
  return n;
end $$;

-- O valor real da tarefa (o oculto vem da tabela privada).
create function private.real_points(t public.tasks) returns int
language sql stable security definer set search_path = '' as $$
  select case when t.hidden then coalesce((select points from private.hidden_points where task_id = t.id), t.points)
    else t.points end
$$;

-- Igual à da migração 12, mas a tarefa oculta revela o valor e a Bônus não dá prejuízo nem aviso de perda.
-- O prejuízo da oculta é o piso da faixa, que é o que está em t.points.
create or replace function private.close_as_lost(t public.tasks, p_by uuid, p_now timestamptz) returns void
language plpgsql security definer set search_path = '' as $$
declare
  m record;
  v_by text := (select name from public.profiles where id = p_by);
  v_who text := (select name from public.profiles where id = t.assignee_id);
begin
  update public.tasks set status = 'perdida', closed_at = p_now, closed_by = p_by,
    revealed = case when t.hidden then private.real_points(t) end where id = t.id;
  if t.origin = 'bonus' then return; end if;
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

-- Igual à da migração 14, com o valor real (revelado se oculto) e o multiplicador da tarefa, que acumula com o Rush.
-- O total tem teto de 300 antes de dividir.
create or replace function private.complete_task_at(p_user uuid, p_task uuid, p_now timestamptz, p_people uuid[] default null)
returns jsonb
language plpgsql security definer set search_path = '' as $$
declare
  t public.tasks;
  b public.karma_balances;
  v_factor int := private.rush_factor(p_now);
  v_doers uuid[] := coalesce(p_people, array[p_user]);
  v_earners uuid[];
  v_people int;
  v_real int;
  v_total int;
  v_share numeric;
  v_awarded int;
  v_new text[];
  v_titles text[] := '{}';
  v_by text;
  m record;
begin
  -- Grupo antes da tarefa, a mesma ordem de excluir o grupo. Ninguém entra nem sai no meio da conta.
  perform 1 from public.groups g join public.tasks k on k.group_id = g.id where k.id = p_task for share of g;
  select * into t from public.tasks where id = p_task for update;
  if not found or not private.member_of(p_user, t.group_id) then raise exception 'nao_membro'; end if;
  if t.status <> 'aberta' or coalesce(p_now >= t.deadline_at, false) then raise exception 'tarefa_indisponivel'; end if;
  if cardinality(v_doers) = 0 or exists (select 1 from unnest(v_doers) as d(id)
    where d.id is null or not private.member_of(d.id, t.group_id)) then
    raise exception 'pessoas_invalidas';
  end if;
  v_doers := array(select distinct d.id from unnest(v_doers) as d(id) order by d.id);
  v_earners := case when p_people is null and t.assignee_id is null
    then array(select user_id from public.group_members where group_id = t.group_id) else v_doers end;
  v_people := cardinality(v_earners);
  v_real := private.real_points(t);
  v_total := least(300, greatest(1, floor(private.current_value(v_real, t.starts_at, t.deadline_at, p_now)
    * v_factor * t.multiplier + 0.5)))::int;
  v_share := private.share(v_total, v_people);
  v_awarded := greatest(1, round(v_share))::int;
  -- Quem fechou é quem fez, mesmo que outra pessoa tenha apertado o botão.
  update public.tasks set status = 'concluida', closed_at = p_now,
    closed_by = case when p_user = any (v_doers) then p_user else v_doers[1] end,
    revealed = case when t.hidden then v_real end where id = p_task;
  insert into public.completions (task_id, user_id, group_id, title, type, points, awarded, remaining_ratio,
    completed_at, local_date)
  select p_task, p.id, t.group_id, t.title, t.type, v_real, v_awarded,
    extract(epoch from t.deadline_at - p_now) / extract(epoch from t.deadline_at - t.starts_at),
    p_now, (p_now at time zone p.tz)::date from public.profiles p where p.id = any (v_doers);
  -- Ordem fixa de pessoas: duas conclusões ao mesmo tempo travam os saldos na mesma sequência.
  for m in select e.id, e.id = any (v_doers) as did from unnest(v_earners) as e(id) order by e.id loop
    select * into b from public.karma_balances where user_id = m.id for update;
    perform private.apply_karma(m.id, 'conclusao', v_share,
      case when m.did then trunc(b.negative * 0.95, 2) - b.negative else 0 end,
      p_task, 'conclusao:' || p_task || case when m.id = p_user then '' else ':' || m.id end, p_now);
    v_new := private.unlock_titles(m.id, p_now);
    if m.id = p_user then v_titles := v_new; end if;
  end loop;
  v_by := case when p_people is null then (select name from public.profiles where id = p_user) else private.names(v_doers) end;
  for m in select user_id from public.group_members where group_id = t.group_id and user_id <> p_user loop
    perform private.enqueue(m.user_id, 'tarefa_concluida', p_task, jsonb_build_object('title', t.title,
      'awarded', v_awarded, 'by', v_by, 'shared', v_people > 1 and m.user_id = any (v_earners))
      || case when p_people is null then '{}'::jsonb else jsonb_build_object('mine', m.user_id = any (v_doers), 'people', v_people,
        'marker', (select name from public.profiles where id = p_user)) end
      || case when v_factor > 1 then '{"bonus": true}'::jsonb else '{}'::jsonb end,
      false, 'concluida:' || p_task || ':' || m.user_id, p_now);
  end loop;
  select * into b from public.karma_balances where user_id = p_user;
  return jsonb_build_object('awarded', v_awarded, 'positive', b.positive, 'negative', b.negative,
    'category', b.category, 'new_titles', to_jsonb(v_titles), 'total', v_total, 'people', v_people,
    'mine', p_user = any (v_earners), 'bonus', v_factor > 1, 'points', v_real, 'multiplier', t.multiplier,
    'hidden', t.hidden);
end $$;

select private.apply_grants();
