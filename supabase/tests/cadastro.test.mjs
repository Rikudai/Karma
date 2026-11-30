// Migração 11: conta nova só nasce por login Google.
import { test, before, after, beforeEach, afterEach } from 'node:test';
import assert from 'node:assert/strict';
import { startDb, fails } from './harness.mjs';
let db, t;
before(async () => { db = await startDb(); });
after(() => db.stop());
beforeEach(async () => { t = await db.fresh(); });
afterEach(() => t.close());
const comoAuth = async (user) => {
  await t.q('set role supabase_auth_admin');
  try { return await t.one('select private.before_user_created($1::jsonb)', [JSON.stringify({ metadata: { name: 'before-user-created' }, user })]); }
  finally { await t.q('reset role'); }
};
const via = (provider, extra = {}) => ({ email: 'a@x.com', app_metadata: { provider, providers: [provider] }, is_anonymous: false, ...extra });

test('Google entra', async () => assert.deepEqual(await comoAuth(via('google')), {}));
test('e-mail, telefone, outro provedor e anônimo são recusados com 403', async () => {
  for (const u of [via('email'), via('phone'), via('github'), via('GOOGLE'), via(''), via(null), { is_anonymous: true }, {},
    { app_metadata: {} }, { app_metadata: 'google' }, via('email', { user_metadata: { provider: 'google' } }), via('google', { is_anonymous: true })]) {
    const r = await comoAuth(u);
    assert.equal(r.error?.http_code, 403, JSON.stringify(u));
    assert.equal(r.error.message, 'cadastro_so_google');
  }
});
test('evento vazio ou nulo é recusado', async () => {
  for (const e of ['{}', 'null', '[]']) {
    const r = await t.one('select private.before_user_created($1::jsonb)', [e]);
    assert.equal(r.error.http_code, 403);
  }
  assert.equal((await t.one('select private.before_user_created(null)')).error.http_code, 403);
});
test('cliente não chama a função', async () => {
  const ana = await t.newUser('ana@x.com');
  await fails(t.run(ana, "select private.before_user_created('{}')"), 'permission denied');
});
test('o serviço de login só ganhou essa função: não lê tabelas nem chama as outras', async () => {
  await t.q('set role supabase_auth_admin');
  await fails(t.q('select * from public.profiles'), 'permission denied');
  await fails(t.q("select private.lose_task_at(gen_random_uuid(), gen_random_uuid(), now())"), 'permission denied');
  await t.q('reset role');
});
