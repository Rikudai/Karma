-- Gancho "Before User Created" do Supabase Auth: conta nova só nasce por login Google.
-- O provedor vem de app_metadata, que o cliente não consegue escrever. Qualquer dúvida recusa.
create function private.before_user_created(event jsonb) returns jsonb
language sql immutable set search_path = '' as $$
  select case
    when event #>> '{user,app_metadata,provider}' = 'google'
      and coalesce(event #>> '{user,is_anonymous}', 'false') = 'false' then '{}'::jsonb
    else '{"error": {"http_code": 403, "message": "cadastro_so_google"}}'::jsonb
  end
$$;

select private.apply_grants();
grant usage on schema private to supabase_auth_admin;
grant execute on function private.before_user_created(jsonb) to supabase_auth_admin;
