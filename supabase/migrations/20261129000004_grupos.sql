-- Perfis, grupos, listas e convites.

create function private.confirmed_email(p_user uuid) returns text
language sql stable security definer set search_path = '' as $$
  select lower(email) from auth.users where id = p_user and email_confirmed_at is not null
$$;

create function private.join_group(p_group uuid, p_user uuid) returns void
language sql security definer set search_path = '' as $$
  insert into public.group_members (group_id, user_id) values (p_group, p_user) on conflict do nothing
$$;

create function private.accept_pending(p_user uuid) returns void
language plpgsql security definer set search_path = '' as $$
declare i record;
begin
  -- Ordem de travas em todo o banco: grupo antes dos filhos.
  perform 1 from public.groups g where exists (select 1 from public.group_invites x
    where x.group_id = g.id and x.email = private.confirmed_email(p_user) and x.status = 'pendente')
    order by g.id for key share;
  for i in update public.group_invites set status = 'aceito'
    where email = private.confirmed_email(p_user) and status = 'pendente' and expires_at > now()
    returning group_id
  loop
    perform private.join_group(i.group_id, p_user);
  end loop;
end $$;

create function private.on_user_insert() returns trigger
language plpgsql security definer set search_path = '' as $$
declare
  v_name text := left(coalesce(
    nullif(btrim(new.raw_user_meta_data ->> 'full_name'), ''),
    nullif(btrim(new.raw_user_meta_data ->> 'name'), ''),
    nullif(split_part(new.email, '@', 1), ''), 'Pessoa'), 60);
  v_photo text := new.raw_user_meta_data ->> 'avatar_url';
begin
  insert into public.profiles (id, name, email, photo_url) values (new.id, v_name,
    coalesce(lower(new.email), ''), case when char_length(v_photo) <= 500 and v_photo like 'https://%' then v_photo end);
  insert into public.karma_balances (user_id, last_day)
    select new.id, (now() at time zone p.tz)::date from public.profiles p where p.id = new.id;
  perform private.accept_pending(new.id);
  return new;
end $$;
create trigger karma_on_user_insert after insert on auth.users
  for each row execute function private.on_user_insert();

create function private.on_user_update() returns trigger
language plpgsql security definer set search_path = '' as $$
begin
  update public.profiles set email = coalesce(lower(new.email), '') where id = new.id;
  -- Só o primeiro acesso confirmado entra sozinho; depois disso a pessoa aceita pelo app.
  if old.email_confirmed_at is null and new.email_confirmed_at is not null then
    perform private.accept_pending(new.id);
  end if;
  return new;
end $$;
create trigger karma_on_user_update after update of email, email_confirmed_at on auth.users
  for each row execute function private.on_user_update();

create function private.pause_schedules(p_group uuid, p_user uuid) returns void
language sql security definer set search_path = '' as $$
  update public.task_schedules set paused = true where group_id = p_group and created_by = p_user
$$;

-- Ao apagar a conta, o grupo passa ao membro mais antigo; sem outro membro, some.
create function private.on_profile_delete() returns trigger
language plpgsql security definer set search_path = '' as $$
declare g record; v_next uuid;
begin
  update public.task_schedules set paused = true where created_by = old.id;
  delete from public.group_invites where email = old.email;
  for g in select id from public.groups where owner_id = old.id order by id for update loop
    -- Pula quem também está apagando a conta neste instante.
    select gm.user_id into v_next from public.group_members gm join public.profiles p on p.id = gm.user_id
      where gm.group_id = g.id and gm.user_id <> old.id order by gm.joined_at, gm.user_id
      limit 1 for key share of p skip locked;
    if v_next is null then delete from public.groups where id = g.id;
    else update public.groups set owner_id = v_next where id = g.id;
    end if;
  end loop;
  return old;
end $$;
create trigger karma_on_profile_delete before delete on public.profiles
  for each row execute function private.on_profile_delete();

create function private.require_member(p_group uuid) returns void
language plpgsql stable security definer set search_path = '' as $$
begin
  if p_group is null or not private.is_member(p_group) then raise exception 'nao_membro'; end if;
end $$;

create function private.require_owner(p_group uuid) returns void
language plpgsql stable security definer set search_path = '' as $$
begin
  if not exists (select 1 from public.groups where id = p_group and owner_id = private.uid()) then
    raise exception 'nao_dono';
  end if;
end $$;

create function private.clean_name(p_name text) returns text
language plpgsql immutable set search_path = '' as $$
declare v text := btrim(p_name, E' \t\n\r');
begin
  if v is null or char_length(v) not between 1 and 60 or v !~ '\S' then raise exception 'nome_invalido'; end if;
  return v;
end $$;

create function private.rpc_create_group(p_name text) returns uuid
language plpgsql security definer set search_path = '' as $$
declare v_user uuid := private.uid(); v_id uuid;
begin
  insert into public.groups (name, owner_id) values (private.clean_name(p_name), v_user) returning id into v_id;
  perform private.join_group(v_id, v_user);
  insert into public.task_lists (group_id, name) values (v_id, 'Casa');
  return v_id;
end $$;

create function private.rpc_create_list(p_group uuid, p_name text) returns uuid
language plpgsql security definer set search_path = '' as $$
declare v_id uuid;
begin
  perform private.require_member(p_group);
  insert into public.task_lists (group_id, name) values (p_group, private.clean_name(p_name)) returning id into v_id;
  return v_id;
end $$;

create function private.rpc_invite_member(p_group uuid, p_email text) returns uuid
language plpgsql security definer set search_path = '' as $$
declare
  v_user uuid := private.uid();
  v_email text := lower(btrim(p_email));
  v_guest uuid;
  v_id uuid;
begin
  perform private.require_owner(p_group);
  if v_email is null or char_length(v_email) > 254 or v_email !~ '^[^@[:space:]]+@[^@[:space:]]+\.[^@[:space:]]+$' then
    raise exception 'convite_invalido';
  end if;
  perform 1 from public.profiles where id = v_user for no key update; -- serializa a contagem do limite
  if (select count(*) from private.invite_quota
      where user_id = v_user and created_at > now() - interval '1 day') >= 20 then
    raise exception 'limite_convites';
  end if;
  select u.id into v_guest from auth.users u join public.profiles p on p.id = u.id
    where lower(u.email) = v_email and u.email_confirmed_at is not null limit 1;
  if exists (select 1 from public.group_members where group_id = p_group and user_id = v_guest) then
    raise exception 'convite_invalido';
  end if;
  update public.group_invites set status = 'expirado'
    where group_id = p_group and email = v_email and status = 'pendente';
  insert into private.invite_quota (user_id) values (v_user);
  insert into public.group_invites (group_id, email, invited_by) values (p_group, v_email, v_user) returning id into v_id;
  if v_guest is not null then
    perform private.enqueue(v_guest, 'convite', null, jsonb_build_object('invite_id', v_id,
      'group', (select name from public.groups where id = p_group),
      'from', (select name from public.profiles where id = v_user)), false, 'convite:' || v_id, now());
  end if;
  return v_id;
end $$;

-- Trava o convite e confere que é da pessoa.
create function private.take_invite(p_invite uuid, p_status text) returns uuid
language plpgsql security definer set search_path = '' as $$
declare v_group uuid;
begin
  perform 1 from public.groups g join public.group_invites i on i.group_id = g.id
    where i.id = p_invite for key share of g;
  update public.group_invites set status = p_status
    where id = p_invite and status = 'pendente' and expires_at > now()
      and email = private.confirmed_email(private.uid())
    returning group_id into v_group;
  if v_group is null then raise exception 'convite_invalido'; end if;
  return v_group;
end $$;

create function private.rpc_accept_invite(p_invite uuid) returns uuid
language plpgsql security definer set search_path = '' as $$
declare v_group uuid := private.take_invite(p_invite, 'aceito');
begin
  perform private.join_group(v_group, private.uid());
  return v_group;
end $$;

create function private.rpc_decline_invite(p_invite uuid) returns void
language plpgsql security definer set search_path = '' as $$
begin
  perform private.take_invite(p_invite, 'recusado');
end $$;

create function private.rpc_my_invites()
returns table (id uuid, group_name text, inviter_name text, expires_at timestamptz)
language sql stable security definer set search_path = '' as $$
  select i.id, g.name, p.name, i.expires_at
  from public.group_invites i
  join public.groups g on g.id = i.group_id
  left join public.profiles p on p.id = i.invited_by
  where i.email = private.confirmed_email((select auth.uid())) and i.status = 'pendente' and i.expires_at > now()
  order by i.created_at
$$;

create function private.rpc_leave_group(p_group uuid) returns void
language plpgsql security definer set search_path = '' as $$
declare v_user uuid := private.uid();
begin
  perform 1 from public.groups where id = p_group for no key update;
  perform private.require_member(p_group);
  if exists (select 1 from public.groups where id = p_group and owner_id = v_user) then raise exception 'nao_dono'; end if;
  perform private.pause_schedules(p_group, v_user);
  delete from public.group_members where group_id = p_group and user_id = v_user;
end $$;

create function private.rpc_remove_member(p_group uuid, p_user uuid) returns void
language plpgsql security definer set search_path = '' as $$
begin
  perform 1 from public.groups where id = p_group for no key update;
  perform private.require_owner(p_group);
  if p_user = private.uid() then raise exception 'nao_dono'; end if;
  perform private.pause_schedules(p_group, p_user);
  delete from public.group_members where group_id = p_group and user_id = p_user;
end $$;

create function private.rpc_delete_group(p_group uuid) returns void
language plpgsql security definer set search_path = '' as $$
begin
  perform private.require_owner(p_group);
  delete from public.groups where id = p_group;
end $$;

create function private.rpc_update_profile(p_name text, p_tz text, p_quiet_start time, p_quiet_end time) returns void
language plpgsql security definer set search_path = '' as $$
declare v_user uuid := private.uid(); v_name text := btrim(p_name, E' \t\n\r');
begin
  if v_name is null or char_length(v_name) not between 1 and 60 or p_quiet_start is null or p_quiet_end is null
    or not exists (select 1 from pg_catalog.pg_timezone_names where name = p_tz) then
    raise exception 'perfil_invalido';
  end if;
  update public.profiles set name = v_name, tz = p_tz, quiet_start = p_quiet_start, quiet_end = p_quiet_end
    where id = v_user;
end $$;

create function private.rpc_register_device(p_token text) returns void
language sql security definer set search_path = '' as $$
  insert into public.device_tokens (token, user_id) values (p_token, private.uid())
  on conflict (token) do update set user_id = excluded.user_id
$$;

create function private.rpc_unregister_device(p_token text) returns void
language sql security definer set search_path = '' as $$
  delete from public.device_tokens where token = p_token and user_id = private.uid()
$$;

create function public.create_group(p_name text) returns uuid
language sql set search_path = '' as $$ select private.rpc_create_group(p_name) $$;
create function public.create_list(p_group uuid, p_name text) returns uuid
language sql set search_path = '' as $$ select private.rpc_create_list(p_group, p_name) $$;
create function public.invite_member(p_group uuid, p_email text) returns uuid
language sql set search_path = '' as $$ select private.rpc_invite_member(p_group, p_email) $$;
create function public.accept_invite(p_invite uuid) returns uuid
language sql set search_path = '' as $$ select private.rpc_accept_invite(p_invite) $$;
create function public.decline_invite(p_invite uuid) returns void
language sql set search_path = '' as $$ select private.rpc_decline_invite(p_invite) $$;
create function public.my_invites()
returns table (id uuid, group_name text, inviter_name text, expires_at timestamptz)
language sql stable set search_path = '' as $$ select * from private.rpc_my_invites() $$;
create function public.leave_group(p_group uuid) returns void
language sql set search_path = '' as $$ select private.rpc_leave_group(p_group) $$;
create function public.remove_member(p_group uuid, p_user uuid) returns void
language sql set search_path = '' as $$ select private.rpc_remove_member(p_group, p_user) $$;
create function public.delete_group(p_group uuid) returns void
language sql set search_path = '' as $$ select private.rpc_delete_group(p_group) $$;
create function public.update_profile(p_name text, p_tz text, p_quiet_start time, p_quiet_end time) returns void
language sql set search_path = '' as $$ select private.rpc_update_profile(p_name, p_tz, p_quiet_start, p_quiet_end) $$;
create function public.register_device(p_token text) returns void
language sql set search_path = '' as $$ select private.rpc_register_device(p_token) $$;
create function public.unregister_device(p_token text) returns void
language sql set search_path = '' as $$ select private.rpc_unregister_device(p_token) $$;

-- Aplica a convenção de acesso. Chamada ao fim de cada migração que cria funções.
create function private.apply_grants() returns void
language plpgsql set search_path = '' as $$
declare f record;
begin
  for f in select p.oid::regprocedure as sig, n.nspname, p.proname from pg_catalog.pg_proc p
    join pg_catalog.pg_namespace n on n.oid = p.pronamespace
    where n.nspname in ('public', 'private') and p.prokind = 'f'
      -- Só as nossas: o Supabase pode ter gatilhos próprios em public.
      and p.proowner = current_user::regrole
      and (n.nspname = 'private' or p.prorettype not in ('trigger'::regtype, 'event_trigger'::regtype))
      and not exists (select 1 from pg_catalog.pg_depend d where d.objid = p.oid and d.deptype = 'e')
  loop
    execute format('revoke execute on function %s from public, anon, authenticated', f.sig);
    if f.nspname = 'public' or f.proname like 'rpc\_%' or f.proname in ('is_member', 'shares_group') then
      execute format('grant execute on function %s to authenticated', f.sig);
    end if;
  end loop;
end $$;
select private.apply_grants();
