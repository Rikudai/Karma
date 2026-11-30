// Postgres real e descartável. Imita só o que o Supabase fornece: papéis, auth e grants padrão.
import EmbeddedPostgres from 'embedded-postgres';
import pg from 'pg';
import net from 'node:net';
import fs from 'node:fs';
import path from 'node:path';
import { randomUUID } from 'node:crypto';
import { fileURLToPath } from 'node:url';

const here = path.dirname(fileURLToPath(import.meta.url));
const migrations = path.join(here, '..', 'migrations');
pg.types.setTypeParser(20, Number);
pg.types.setTypeParser(1700, Number);
pg.types.setTypeParser(1082, (v) => v);

const STUB = `
  create role anon nologin; create role authenticated nologin; create role service_role nologin bypassrls;
  create role supabase_auth_admin nologin;`;
const STUB_DB = `
  create schema auth;
  grant usage on schema auth to anon, authenticated, service_role;
  create table auth.users (
    id uuid primary key, email text, email_confirmed_at timestamptz,
    raw_user_meta_data jsonb not null default '{}');
  create function auth.uid() returns uuid language sql stable as
    $$ select (nullif(current_setting('request.jwt.claims', true), '')::jsonb ->> 'sub')::uuid $$;
  grant usage on schema public to anon, authenticated, service_role;
  alter default privileges in schema public grant all on tables to anon, authenticated, service_role;
  alter default privileges in schema public grant all on sequences to anon, authenticated, service_role;
  alter default privileges in schema public grant all on functions to anon, authenticated, service_role;`;

const freePort = () => new Promise((ok, no) => {
  const s = net.createServer().once('error', no).listen(0, '127.0.0.1', () => {
    const { port } = s.address();
    s.close(() => ok(port));
  });
});

export async function startDb() {
  const port = await freePort();
  const dir = path.join(here, '.pg', randomUUID());
  const server = new EmbeddedPostgres({
    databaseDir: dir, user: 'postgres', password: 'local', port, persistent: false,
    initdbFlags: ['--encoding=UTF8', '--locale=C'], onLog: () => {}, onError: () => {},
  });
  await server.initialise();
  await server.start();
  const open = async (database) => {
    const c = new pg.Client({ host: '127.0.0.1', port, user: 'postgres', password: 'local', database });
    c.on('error', () => {});
    await c.connect();
    return c;
  };
  const root = await open('postgres');
  await root.query(STUB);
  await root.query('create database base');
  const base = await open('base');
  await base.query(STUB_DB);
  const files = fs.readdirSync(migrations).filter((f) => f.endsWith('.sql') && !f.includes('_cron')).sort();
  for (const f of files) await base.query(fs.readFileSync(path.join(migrations, f), 'utf8'));
  await base.end();

  let n = 0;
  async function fresh() {
    const name = `t${++n}`;
    await root.query(`create database ${name} template base`);
    const clients = [];
    const connect = async () => {
      const c = await open(name);
      clients.push(c);
      return c;
    };
    const admin = await connect();
    const as = async (client, uid) => {
      await client.query('reset role');
      await client.query("select set_config('request.jwt.claims', $1, false)",
        [uid ? JSON.stringify({ sub: uid, role: 'authenticated' }) : '']);
      if (uid) await client.query('set role authenticated');
    };
    const q = async (sql, args = []) => (await admin.query(sql, args)).rows;
    const one = async (sql, args = []) => Object.values((await q(sql, args))[0] ?? {})[0];
    const newUser = async (email, { confirmed = true, name: full = email.split('@')[0] } = {}) => {
      const id = randomUUID();
      await admin.query('insert into auth.users values ($1,$2,$3,$4)',
        [id, email, confirmed ? new Date() : null, { full_name: full }]);
      return id;
    };
    // Executa como a pessoa, em conexão própria, e devolve as linhas.
    const user = await connect();
    const run = async (uid, sql, args = []) => {
      await as(user, uid);
      return (await user.query(sql, args)).rows;
    };
    const rpc = async (uid, fn, ...args) => {
      const rows = await run(uid, `select ${fn}(${args.map((_, i) => `$${i + 1}`).join(',')}) as r`, args);
      return rows[0].r;
    };
    const close = async () => { for (const c of clients) await c.end(); };
    return { admin, connect, as, q, one, newUser, run, rpc, close };
  }
  const stop = async () => { await root.end(); await server.stop(); };
  return { fresh, stop };
}

/** Espera que a promessa falhe com o código de erro do Karma ou com texto do Postgres. */
export async function fails(promise, expected) {
  try { await promise; } catch (e) {
    if (!String(e.message).includes(expected)) throw new Error(`esperava "${expected}", veio "${e.message}"`);
    return;
  }
  throw new Error(`esperava falha "${expected}", mas deu certo`);
}
