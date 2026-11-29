-- Impressão digital do esquema do Karma. Deve dar o mesmo resultado no teste local e no Supabase.
select kind, count(*)::int as n, md5(string_agg(x, E'\n' order by x collate "C")) as md5 from (
  select 'funcoes' as kind, p.oid::regprocedure::text || ' ' || p.prosecdef::text || ' ' || p.provolatile::text || ' ' ||
    coalesce(p.proconfig::text, '') || ' ' || replace(p.prosrc, E'\r', '') as x
  from pg_proc p where p.pronamespace in (select oid from pg_namespace where nspname = 'private')
    or (p.pronamespace = 'public'::regnamespace and not p.prosecdef and p.prorettype <> 'event_trigger'::regtype)
  union all
  select 'colunas', format('%s.%s.%s %s %s %s', n.nspname, c.relname, a.attname, format_type(a.atttypid, a.atttypmod),
    a.attnotnull, coalesce(pg_get_expr(d.adbin, d.adrelid), ''))
  from pg_attribute a join pg_class c on c.oid = a.attrelid join pg_namespace n on n.oid = c.relnamespace
  left join pg_attrdef d on d.adrelid = c.oid and d.adnum = a.attnum
  where n.nspname in ('public', 'private') and c.relkind = 'r' and a.attnum > 0 and not a.attisdropped
  union all
  select 'restricoes', format('%s %s %s', coalesce(c.conrelid::regclass::text, c.contypid::regtype::text), c.conname, pg_get_constraintdef(c.oid))
  from pg_constraint c where c.connamespace in (select oid from pg_namespace where nspname in ('public', 'private')) and c.contype <> 'n'
  union all
  select 'indices', indexdef from pg_indexes where schemaname in ('public', 'private')
  union all
  select 'politicas', format('%s %s %s %s %s %s', tablename, policyname, roles, cmd, qual, with_check)
  from pg_policies where schemaname in ('public', 'private')
  union all
  select 'acessos', format('%s %s %s %s', table_schema, table_name, grantee, privilege_type)
  from information_schema.role_table_grants where table_schema in ('public', 'private') and grantee in ('anon', 'authenticated')
  union all
  select 'execucao', p.oid::regprocedure::text || ' ' || r.rolname from pg_proc p, pg_roles r
  where p.pronamespace in (select oid from pg_namespace where nspname in ('public', 'private')) and r.rolname in ('anon', 'authenticated')
    and has_function_privilege(r.oid, p.oid, 'execute')
    and not (p.pronamespace = 'public'::regnamespace and p.prorettype = 'event_trigger'::regtype)
  union all
  select 'titulos', t::text from public.titles t
  union all
  select 'gatilhos', pg_get_triggerdef(t.oid) from pg_trigger t where t.tgname like 'karma\_%'
) s group by kind order by kind;
