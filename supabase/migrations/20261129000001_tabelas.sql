-- Tabelas do Karma. O cliente só lê; toda escrita passa por funções (migrações 3 a 7).
create schema private;
revoke all on schema private from public;

create domain public.task_type as text check (value in (
  'limpeza','cozinha','lavanderia','compras','organizacao','manutencao',
  'animais','familia','financas','saude','estudo','outros'));
create domain public.ai_engine as text check (value in ('gemini_nano','litert','regras'));
create domain public.karma_category as text check (value in (
  'profissional','gente_boa','indiferente','amador','preguicoso','desleixado'));
create domain public.task_title as text check (char_length(value) <= 120 and value ~ '\S');

create table public.titles (
  slug text primary key,
  name text not null,
  name_alt text,
  rule text not null check (rule in ('tipo','total','dia','sequencia','ultimo_minuto',
    'pontos_tarefa','pontos_total','volta','primeira')),
  type public.task_type,
  threshold int not null check (threshold > 0),
  sort int not null,
  check ((rule = 'tipo') = (type is not null))
);

create table public.profiles (
  id uuid primary key references auth.users (id) on delete cascade,
  name text not null check (char_length(name) between 1 and 60),
  email text not null default '',
  photo_url text check (char_length(photo_url) <= 500),
  tz text not null default 'America/Sao_Paulo',
  quiet_start time not null default '22:00',
  quiet_end time not null default '07:00',
  active_title text references public.titles (slug),
  active_title_alt boolean not null default false,
  created_at timestamptz not null default now()
);

create table public.karma_balances (
  user_id uuid primary key references public.profiles (id) on delete cascade,
  positive numeric(7,2) not null default 0 check (positive between 0 and 1500),
  negative numeric(7,2) not null default 0 check (negative between 0 and 1500),
  category public.karma_category not null default 'indiferente',
  hit_bottom boolean not null default false,
  last_day date not null
);

create table public.groups (
  id uuid primary key default gen_random_uuid(),
  name text not null check (char_length(name) between 1 and 60 and name ~ '\S'),
  owner_id uuid not null references public.profiles (id),
  created_at timestamptz not null default now()
);
create index groups_owner_idx on public.groups (owner_id);

create table public.group_members (
  group_id uuid not null references public.groups (id) on delete cascade,
  user_id uuid not null references public.profiles (id) on delete cascade,
  joined_at timestamptz not null default now(),
  primary key (group_id, user_id)
);
create index group_members_user_idx on public.group_members (user_id);

create table public.group_invites (
  id uuid primary key default gen_random_uuid(),
  group_id uuid not null references public.groups (id) on delete cascade,
  email text not null check (email = lower(email) and char_length(email) <= 254),
  invited_by uuid references public.profiles (id) on delete set null,
  status text not null default 'pendente' check (status in ('pendente','aceito','recusado','expirado')),
  expires_at timestamptz not null default now() + interval '7 days',
  email_sent_at timestamptz,
  created_at timestamptz not null default now()
);
create unique index group_invites_pending_idx on public.group_invites (group_id, email) where status = 'pendente';
create index group_invites_email_idx on public.group_invites (email) where status = 'pendente';
create index group_invites_by_idx on public.group_invites (invited_by, created_at);

-- Conta convites por pessoa. Não depende do grupo: apagar o grupo não zera o limite.
create table private.invite_quota (
  user_id uuid not null references public.profiles (id) on delete cascade,
  created_at timestamptz not null default now()
);
create index invite_quota_user_idx on private.invite_quota (user_id, created_at);
alter table private.invite_quota enable row level security;

create table public.task_lists (
  id uuid primary key default gen_random_uuid(),
  group_id uuid not null references public.groups (id) on delete cascade,
  name text not null check (char_length(name) between 1 and 60 and name ~ '\S'),
  created_at timestamptz not null default now()
);
create index task_lists_group_idx on public.task_lists (group_id);

create table public.task_schedules (
  id uuid primary key default gen_random_uuid(),
  list_id uuid not null references public.task_lists (id) on delete cascade,
  group_id uuid not null references public.groups (id) on delete cascade,
  created_by uuid references public.profiles (id) on delete set null,
  title public.task_title not null,
  type public.task_type not null,
  effort int not null check (effort between 1 and 5),
  duration int not null check (duration between 1 and 5),
  unpleasant int not null check (unpleasant between 1 and 5),
  points int not null check (points between 5 and 100),
  engine public.ai_engine not null,
  tz text not null,
  repeat text not null check (repeat in ('uma_vez','diaria','semanal','mensal')),
  weekdays int[],
  month_day int,
  start_date date not null,
  until_date date,
  start_time time not null,
  end_kind text not null check (end_kind in ('hora','duracao','sem_prazo')),
  end_time time,
  end_hours int,
  paused boolean not null default false,
  skip_date date,
  -- Só nascem ocorrências que começam depois deste instante (criação, edição ou reativação).
  active_from timestamptz not null default now(),
  created_at timestamptz not null default now()
);
create index task_schedules_list_idx on public.task_schedules (list_id);
create index task_schedules_group_idx on public.task_schedules (group_id);
create index task_schedules_creator_idx on public.task_schedules (created_by);
create index task_schedules_active_idx on public.task_schedules (start_date) where not paused;

create table public.schedule_runs (
  schedule_id uuid not null references public.task_schedules (id) on delete cascade,
  occurrence_date date not null,
  result text not null check (result in ('criada','pulada')),
  created_at timestamptz not null default now(),
  primary key (schedule_id, occurrence_date)
);

create table public.tasks (
  id uuid primary key default gen_random_uuid(),
  list_id uuid not null references public.task_lists (id) on delete cascade,
  group_id uuid not null references public.groups (id) on delete cascade,
  created_by uuid references public.profiles (id) on delete set null,
  title public.task_title not null,
  type public.task_type not null,
  effort int not null check (effort between 1 and 5),
  duration int not null check (duration between 1 and 5),
  unpleasant int not null check (unpleasant between 1 and 5),
  points int not null check (points between 5 and 100),
  engine public.ai_engine not null,
  starts_at timestamptz not null,
  deadline_at timestamptz check (deadline_at > starts_at),
  status text not null default 'aberta' check (status in ('aberta','concluida','perdida','cancelada')),
  closed_at timestamptz,
  closed_by uuid references public.profiles (id) on delete set null,
  last_reminder int not null default 0,
  schedule_id uuid references public.task_schedules (id) on delete set null,
  occurrence_date date,
  created_at timestamptz not null default now(),
  unique (schedule_id, occurrence_date),
  check ((status = 'aberta') = (closed_at is null))
);
create index tasks_list_idx on public.tasks (list_id, status);
create index tasks_group_idx on public.tasks (group_id, status);
create index tasks_open_deadline_idx on public.tasks (deadline_at) where status = 'aberta';
create index tasks_creator_idx on public.tasks (created_by);
create index tasks_closed_by_idx on public.tasks (closed_by);

create table public.task_members (
  task_id uuid not null references public.tasks (id) on delete cascade,
  user_id uuid not null references public.profiles (id) on delete cascade,
  primary key (task_id, user_id)
);
create index task_members_user_idx on public.task_members (user_id);

-- Guarda cópia do título: sobrevive à exclusão do grupo ou da tarefa.
create table public.completions (
  id uuid primary key default gen_random_uuid(),
  task_id uuid unique references public.tasks (id) on delete set null,
  user_id uuid not null references public.profiles (id) on delete cascade,
  group_id uuid references public.groups (id) on delete set null,
  title text not null,
  type public.task_type not null,
  points int not null,
  awarded int not null check (awarded between 1 and 100),
  remaining_ratio numeric,
  completed_at timestamptz not null,
  local_date date not null
);
create index completions_user_idx on public.completions (user_id, local_date);
create index completions_group_idx on public.completions (group_id, completed_at desc);

create table public.karma_events (
  id bigint generated always as identity primary key,
  user_id uuid not null references public.profiles (id) on delete cascade,
  kind text not null check (kind in ('conclusao','perda','dia')),
  delta_positive numeric(7,2) not null,
  delta_negative numeric(7,2) not null,
  task_id uuid references public.tasks (id) on delete set null,
  event_key text not null unique,
  at timestamptz not null
);
create index karma_events_user_idx on public.karma_events (user_id, at desc);
create index karma_events_task_idx on public.karma_events (task_id);

create table public.user_titles (
  user_id uuid not null references public.profiles (id) on delete cascade,
  slug text not null references public.titles (slug),
  unlocked_at timestamptz not null,
  primary key (user_id, slug)
);
create index user_titles_slug_idx on public.user_titles (slug);

create table public.device_tokens (
  token text primary key check (char_length(token) between 1 and 4096),
  user_id uuid not null references public.profiles (id) on delete cascade,
  created_at timestamptz not null default now()
);
create index device_tokens_user_idx on public.device_tokens (user_id);

create table public.notification_outbox (
  id bigint generated always as identity primary key,
  user_id uuid not null references public.profiles (id) on delete cascade,
  kind text not null,
  task_id uuid references public.tasks (id) on delete cascade,
  payload jsonb not null default '{}',
  silent boolean not null,
  dedupe_key text not null unique,
  sent_at timestamptz,
  created_at timestamptz not null default now()
);
create index notification_outbox_user_idx on public.notification_outbox (user_id, id desc);
create index notification_outbox_unsent_idx on public.notification_outbox (id) where sent_at is null;
create index notification_outbox_task_idx on public.notification_outbox (task_id);

insert into public.titles (sort, slug, name, name_alt, rule, type, threshold) values
  (1,  'mestre_limpeza',   'Mestre da limpeza',   null, 'tipo', 'limpeza', 11),
  (2,  'chef_casa',        'Chef da casa',        null, 'tipo', 'cozinha', 11),
  (3,  'varal',            'Rei do varal', 'Rainha do varal', 'tipo', 'lavanderia', 11),
  (4,  'cacador_ofertas',  'Caçador de ofertas',  'Caçadora de ofertas', 'tipo', 'compras', 11),
  (5,  'tudo_no_lugar',    'Tudo no lugar',       null, 'tipo', 'organizacao', 11),
  (6,  'faz_tudo',         'Faz-tudo',            null, 'tipo', 'manutencao', 11),
  (7,  'melhor_amigo',     'Melhor amigo',        'Melhor amiga', 'tipo', 'animais', 11),
  (8,  'coracao_familia',  'Coração da família',  null, 'tipo', 'familia', 11),
  (9,  'dono_contas',      'Dono das contas',     'Dona das contas', 'tipo', 'financas', 11),
  (10, 'corpo_sao',        'Corpo são',           null, 'tipo', 'saude', 11),
  (11, 'cabeca_feita',     'Cabeça feita',        null, 'tipo', 'estudo', 11),
  (12, 'primeira',         'Primeira de muitas',  null, 'primeira', null, 1),
  (13, 'cem',              'Cem por cento',       null, 'total', null, 100),
  (14, 'maratonista',      'Maratonista',         null, 'dia', null, 5),
  (15, 'semana_perfeita',  'Semana perfeita',     null, 'sequencia', null, 7),
  (16, 'ultimo_minuto',    'No último minuto',    null, 'ultimo_minuto', null, 5),
  (17, 'peso_pesado',      'Peso pesado',         null, 'pontos_tarefa', null, 80),
  (18, 'meio_caminho',     'Meio caminho',        null, 'pontos_total', null, 500),
  (19, 'lenda',            'Lenda',               null, 'pontos_total', null, 5000),
  (20, 'volta_por_cima',   'Volta por cima',      null, 'volta', null, 1);
