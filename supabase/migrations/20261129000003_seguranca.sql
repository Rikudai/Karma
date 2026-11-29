-- Acesso: o cliente só lê, com RLS. Escrita só por funções.
-- Convenção: public.x (invoker) chama private.rpc_x (definer, usa auth.uid()).

revoke all on all tables in schema public from anon, authenticated;
revoke all on all sequences in schema public from anon, authenticated;
alter default privileges in schema public revoke all on tables from anon, authenticated;
alter default privileges in schema public revoke all on sequences from anon, authenticated;
alter default privileges in schema public revoke execute on functions from public, anon, authenticated;
alter default privileges revoke execute on functions from public;
grant usage on schema private to authenticated;

create function private.uid() returns uuid
language plpgsql stable set search_path = '' as $$
declare u uuid := (select auth.uid());
begin
  if u is null then raise exception 'nao_autenticado'; end if;
  return u;
end $$;

create function private.is_member(g uuid) returns boolean
language sql stable security definer set search_path = '' as $$
  select exists (select 1 from public.group_members m
    where m.group_id = g and m.user_id = (select auth.uid()))
$$;

create function private.shares_group(other uuid) returns boolean
language sql stable security definer set search_path = '' as $$
  select exists (select 1 from public.group_members a
    join public.group_members b on b.group_id = a.group_id
    where a.user_id = (select auth.uid()) and b.user_id = other)
$$;

do $$ declare t text; begin
  for t in select tablename from pg_tables where schemaname = 'public' loop
    execute format('alter table public.%I enable row level security', t);
  end loop;
end $$;

grant select on public.titles, public.groups, public.group_members, public.group_invites, public.task_lists,
  public.task_schedules, public.tasks, public.task_members, public.completions, public.karma_balances,
  public.karma_events, public.user_titles, public.notification_outbox to authenticated;
grant select (id, name, photo_url, tz, quiet_start, quiet_end, active_title, active_title_alt, created_at)
  on public.profiles to authenticated;

create policy ler on public.titles for select to authenticated using (true);
create policy ler on public.profiles for select to authenticated
  using (id = (select auth.uid()) or (select private.shares_group(id)));
create policy ler on public.karma_balances for select to authenticated
  using (user_id = (select auth.uid()) or (select private.shares_group(user_id)));
create policy ler on public.user_titles for select to authenticated
  using (user_id = (select auth.uid()) or (select private.shares_group(user_id)));
create policy ler on public.karma_events for select to authenticated using (user_id = (select auth.uid()));
create policy ler on public.notification_outbox for select to authenticated using (user_id = (select auth.uid()));
create policy ler on public.groups for select to authenticated using ((select private.is_member(id)));
create policy ler on public.group_members for select to authenticated using ((select private.is_member(group_id)));
-- Só o dono vê e-mails de convidados. Quem foi convidado usa my_invites().
create policy ler on public.group_invites for select to authenticated using (exists (
  select 1 from public.groups g where g.id = group_id and g.owner_id = (select auth.uid())));
create policy ler on public.task_lists for select to authenticated using ((select private.is_member(group_id)));
create policy ler on public.task_schedules for select to authenticated using ((select private.is_member(group_id)));
create policy ler on public.tasks for select to authenticated using ((select private.is_member(group_id)));
create policy ler on public.task_members for select to authenticated using (exists (
  select 1 from public.tasks t where t.id = task_id));
create policy ler on public.completions for select to authenticated
  using (user_id = (select auth.uid()) or (select private.is_member(group_id)));

-- Fila de avisos. No horário de silêncio da pessoa, o aviso vai sem som.
create function private.enqueue(p_user uuid, p_kind text, p_task uuid, p_payload jsonb, p_silent boolean,
  p_key text, p_now timestamptz) returns void
language sql security definer set search_path = '' as $$
  insert into public.notification_outbox (user_id, kind, task_id, payload, silent, dedupe_key, created_at)
  select p.id, p_kind, p_task, p_payload,
    p_silent or private.is_quiet(p.tz, p.quiet_start, p.quiet_end, p_now), p_key, p_now
  from public.profiles p where p.id = p_user
  on conflict (dedupe_key) do nothing
$$;
