import { test, before, after, beforeEach, afterEach } from 'node:test';
import assert from 'node:assert/strict';
import { startDb, fails } from './harness.mjs';
let db, t, ana, beto, cris;
before(async () => { db = await startDb(); });
after(() => db.stop());
beforeEach(async () => {
  t = await db.fresh();
  ana = await t.newUser('ana@x.com'); beto = await t.newUser('beto@x.com'); cris = await t.newUser('cris@x.com');
});
afterEach(() => t.close());
const casal = async () => {
  const g = await t.rpc(ana, 'create_group', 'Nós');
  const i = await t.rpc(ana, 'invite_member', g, 'beto@x.com');
  await t.rpc(beto, 'accept_invite', i);
  return g;
};
const members = (g) => t.one('select count(*) from group_members where group_id=$1', [g]);

test('cadastro cria perfil e saldo', async () => {
  const [p] = await t.q('select p.name, b.positive, b.negative, b.category from profiles p join karma_balances b on b.user_id=p.id where p.id=$1', [ana]);
  assert.deepEqual(p, { name: 'ana', positive: 0, negative: 0, category: 'indiferente' });
});
test('cadastro sem nome, com nome enorme ou e-mail nulo não quebra', async () => {
  const id = (n) => `00000000-0000-0000-0000-00000000000${n}`;
  await t.q("insert into auth.users values ($1,null,null,'{}')", [id(1)]);
  await t.q("insert into auth.users values ($1,'z@x.com',null,$2)", [id(2), { full_name: 'x'.repeat(200) }]);
  await t.q("insert into auth.users values ($1,'w@x.com',null,$2)", [id(3), { full_name: '   ', avatar_url: 'y'.repeat(600) }]);
  assert.equal(await t.one('select char_length(name) from profiles where id=$1', [id(2)]), 60);
});
test('criar grupo torna a pessoa dona e membro, com a lista Casa', async () => {
  const g = await t.rpc(ana, 'create_group', 'Nós');
  assert.equal(await t.one('select owner_id from groups where id=$1', [g]), ana);
  assert.equal(await members(g), 1);
  assert.equal(await t.one('select name from task_lists where group_id=$1', [g]), 'Casa');
  await fails(t.rpc(ana, 'create_group', '   '), 'nome_invalido');
});
test('convidar e cadastrar depois entra sozinho; não confirmado, não', async () => {
  const g = await t.rpc(ana, 'create_group', 'Nós');
  await t.rpc(ana, 'invite_member', g, ' DUDA@x.com ');
  await t.rpc(ana, 'invite_member', g, 'eva@x.com');
  const duda = await t.newUser('Duda@X.com');
  assert.equal((await t.run(duda, 'select id from groups')).length, 1);
  const eva = await t.newUser('eva@x.com', { confirmed: false });
  assert.equal((await t.run(eva, 'select id from groups')).length, 0);
  await t.q('update auth.users set email_confirmed_at = now() where id=$1', [eva]);
  assert.equal((await t.run(eva, 'select id from groups')).length, 1);
});
test('quem já tem conta só entra ao aceitar', async () => {
  const g = await t.rpc(ana, 'create_group', 'Nós');
  const i = await t.rpc(ana, 'invite_member', g, 'beto@x.com');
  assert.equal(await members(g), 1);
  const inv = await t.run(beto, 'select * from my_invites()');
  assert.equal(inv.length, 1);
  assert.deepEqual([inv[0].id, inv[0].group_name, inv[0].inviter_name], [i, 'Nós', 'ana']);
  assert.equal(await t.one("select count(*) from notification_outbox where user_id=$1 and kind='convite'", [beto]), 1);
  await t.rpc(beto, 'accept_invite', i);
  assert.equal(await members(g), 2);
  await fails(t.rpc(beto, 'accept_invite', i), 'convite_invalido');
});
test('convite de outro e-mail, vencido, recusado ou de quem já é membro', async () => {
  const g = await t.rpc(ana, 'create_group', 'Nós');
  const i = await t.rpc(ana, 'invite_member', g, 'beto@x.com');
  await fails(t.rpc(cris, 'accept_invite', i), 'convite_invalido');
  await fails(t.rpc(cris, 'decline_invite', i), 'convite_invalido');
  await t.q("update group_invites set expires_at = now() - interval '1 second' where id=$1", [i]);
  await fails(t.rpc(beto, 'accept_invite', i), 'convite_invalido');
  const j = await t.rpc(ana, 'invite_member', g, 'beto@x.com');
  await t.rpc(beto, 'decline_invite', j);
  await fails(t.rpc(beto, 'accept_invite', j), 'convite_invalido');
  await fails(t.rpc(ana, 'invite_member', g, 'ana@x.com'), 'convite_invalido');
  for (const e of ['', 'semarroba', 'a b@x.com', null]) await fails(t.rpc(ana, 'invite_member', g, e), 'convite_invalido');
});
test('limite de 20 convites por dia e só o dono convida', async () => {
  const g = await casal();
  await fails(t.rpc(beto, 'invite_member', g, 'z@x.com'), 'nao_dono');
  await fails(t.rpc(cris, 'invite_member', g, 'z@x.com'), 'nao_dono');
  for (let k = 0; k < 19; k++) await t.rpc(ana, 'invite_member', g, `p${k}@x.com`);
  await fails(t.rpc(ana, 'invite_member', g, 'p20@x.com'), 'limite_convites');
});
test('sair, remover e excluir', async () => {
  const g = await casal();
  await fails(t.rpc(ana, 'leave_group', g), 'nao_dono');
  await fails(t.rpc(beto, 'remove_member', g, ana), 'nao_dono');
  await fails(t.rpc(ana, 'remove_member', g, ana), 'nao_dono');
  await fails(t.rpc(cris, 'leave_group', g), 'nao_membro');
  await t.rpc(beto, 'leave_group', g);
  assert.equal(await members(g), 1);
  await fails(t.rpc(beto, 'delete_group', g), 'nao_dono');
  await t.rpc(ana, 'delete_group', g);
  assert.equal(await t.one('select count(*) from groups'), 0);
});
test('apagar conta do dono passa o grupo adiante; sozinho, apaga o grupo', async () => {
  const g = await casal();
  const so = await t.rpc(ana, 'create_group', 'Só eu');
  await t.q('delete from auth.users where id=$1', [ana]);
  assert.equal(await t.one('select owner_id from groups where id=$1', [g]), beto);
  assert.equal(await t.one('select count(*) from groups where id=$1', [so]), 0);
});
test('quem é de fora não vê nada', async () => {
  const g = await casal();
  for (const tb of ['groups', 'group_members', 'group_invites', 'task_lists', 'tasks', 'task_members', 'task_schedules',
    'completions', 'karma_events', 'notification_outbox'])
    assert.equal((await t.run(cris, `select 1 from ${tb}`)).length, 0, tb);
  assert.equal((await t.run(cris, 'select id from profiles')).length, 1);
  assert.equal((await t.run(cris, 'select user_id from karma_balances')).length, 1);
  await fails(t.rpc(cris, 'create_list', g, 'x'), 'nao_membro');
});
test('membro vê nome e saldo do outro, nunca o e-mail', async () => {
  await casal();
  assert.equal((await t.run(beto, 'select id, name from profiles')).length, 2);
  assert.equal((await t.run(beto, 'select positive from karma_balances')).length, 2);
  await fails(t.run(beto, 'select email from profiles'), 'permission denied');
  await fails(t.run(beto, 'select * from profiles'), 'permission denied');
});
test('escrita direta e funções internas são negadas', async () => {
  const g = await casal();
  for (const sql of [`insert into groups(name,owner_id) values('x','${ana}')`, 'update karma_balances set positive = 1500',
    'delete from group_members', `insert into user_titles values('${ana}','lenda',now())`, "update tasks set points = 100",
    "update titles set name = 'x'", 'truncate tasks', 'select * from device_tokens', 'select * from schedule_runs',
    `select private.enqueue('${ana}','x',null,'{}',true,'k',now())`, `select private.join_group('${g}','${cris}')`])
    await fails(t.run(ana, sql), 'permission denied');
});
test('anon não lê nem executa nada', async () => {
  const c = await t.connect();
  await c.query('set role anon');
  const tabs = await t.q("select tablename n from pg_tables where schemaname='public'");
  for (const { n } of tabs) await fails(c.query(`select 1 from public.${n}`), 'permission denied');
  const fns = await t.q(`select p.oid::regprocedure::text f from pg_proc p where pronamespace='public'::regnamespace
    and has_function_privilege('anon', p.oid, 'execute')`);
  assert.deepEqual(fns, []);
});
test('toda tabela tem RLS, toda função tem search_path fixo', async () => {
  assert.deepEqual(await t.q("select relname from pg_class where relnamespace='public'::regnamespace and relkind='r' and not relrowsecurity"), []);
  assert.deepEqual(await t.q(`select proname from pg_proc where pronamespace in ('public'::regnamespace,'private'::regnamespace)
    and not coalesce(proconfig::text like '%search_path=%', false)`), []);
  assert.deepEqual(await t.q("select proname from pg_proc where pronamespace='public'::regnamespace and prosecdef"), []);
});
test('funções privadas liberadas ao usuário nunca recebem o id da pessoa que age', async () => {
  const f = await t.q(`select p.oid::regprocedure::text f, proargnames a from pg_proc p where pronamespace='private'::regnamespace
    and has_function_privilege('authenticated', p.oid, 'execute')`);
  assert.ok(f.length > 5);
  for (const { f: n, a } of f) assert.ok(!(a ?? []).includes('p_now') && !(a ?? []).includes('p_actor'), n);
});
test('perfil e aparelho', async () => {
  await t.rpc(ana, 'update_profile', 'Ana Ç', 'Asia/Tokyo', '23:00', '06:00');
  assert.deepEqual((await t.q('select name, tz, quiet_start from profiles where id=$1', [ana]))[0], { name: 'Ana Ç', tz: 'Asia/Tokyo', quiet_start: '23:00:00' });
  await fails(t.rpc(ana, 'update_profile', 'A', 'Marte/Olimpo', '23:00', '06:00'), 'perfil_invalido');
  await fails(t.rpc(ana, 'update_profile', '  ', 'Asia/Tokyo', '23:00', '06:00'), 'perfil_invalido');
  await t.rpc(ana, 'register_device', 'tok'); await t.rpc(beto, 'register_device', 'tok');
  assert.deepEqual(await t.q('select user_id from device_tokens'), [{ user_id: beto }]);
  await t.rpc(ana, 'unregister_device', 'tok');
  assert.equal(await t.one('select count(*) from device_tokens'), 1);
  await t.rpc(beto, 'unregister_device', 'tok');
  assert.equal(await t.one('select count(*) from device_tokens'), 0);
});
