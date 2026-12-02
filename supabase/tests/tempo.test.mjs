import { test, before, after, beforeEach, afterEach } from 'node:test';
import assert from 'node:assert/strict';
import { startDb } from './harness.mjs';
let db, t, ana, beto, g, lista;
const T0 = '2026-12-01T12:00:00Z'; // 09:00 em São Paulo
const at = (min, sec = 0, base = T0) => new Date(Date.parse(base) + (min * 60 + sec) * 1000).toISOString();
before(async () => { db = await startDb(); });
after(() => db.stop());
beforeEach(async () => {
  t = await db.fresh();
  ana = await t.newUser('ana@x.com'); beto = await t.newUser('beto@x.com');
  g = await t.rpc(ana, 'create_group', 'Nós');
  await entra(beto, 'beto@x.com');
  lista = await t.one('select id from task_lists where group_id=$1', [g]);
  await t.q("update karma_balances set last_day='2026-12-01'");
  await t.q("update profiles set quiet_start='00:00', quiet_end='00:00'");
  await t.q('delete from notification_outbox');
});
afterEach(() => t.close());
const entra = async (u, email) => t.rpc(u, 'accept_invite', await t.rpc(ana, 'invite_member', g, email));
const criar = (dl, { now = T0 } = {}) =>
  t.one("select private.create_task_at($1,$2,'Louça','cozinha',2,3,3,'regras',$3,$4,null,null)", [ana, lista, dl, now]);
const deAna = async () => { const id = await criar(null); await t.q('update tasks set assignee_id=$1 where id=$2', [ana, id]); return id; };
const vencer = (now) => t.one('select private.process_expirations($1)', [now]);
const dias = (now) => t.one('select private.process_days($1)', [now]);
const avisar = (now) => t.one('select private.process_reminders($1)', [now]);
const neg = (u) => t.one('select negative from karma_balances where user_id=$1', [u]);
const pos = (u) => t.one('select positive from karma_balances where user_id=$1', [u]);
const lembretes = (u = ana) => t.q("select payload, silent from notification_outbox where kind='prazo' and user_id=$1 order by id", [u]);

test('vencida: todos dividem os pontos originais, inclusive quem criou', async () => {
  const id = await criar(at(60));
  assert.equal(await vencer(at(59, 59)), 0);
  assert.equal(await vencer(at(60)), 1);
  assert.equal(await t.one('select status from tasks where id=$1', [id]), 'perdida');
  assert.deepEqual([await neg(ana), await neg(beto)], [10, 10]);
  assert.equal(await t.one("select count(*) from notification_outbox where kind='tarefa_perdida'"), 2);
});
test('quem entrou depois ou saiu antes não perde', async () => {
  await criar(at(60));
  const duda = await t.newUser('duda@x.com'); await entra(duda, 'duda@x.com');
  await t.rpc(beto, 'leave_group', g);
  await vencer(at(60));
  assert.deepEqual([await neg(ana), await neg(beto), await neg(duda)], [20, 0, 0]);
});
test('atrasado e repetido não duplica', async () => {
  await criar(at(60));
  assert.equal(await vencer(at(100)), 1); assert.equal(await vencer(at(100)), 0); assert.equal(await vencer(at(500)), 0);
  assert.deepEqual([await neg(ana), await neg(beto)], [10, 10]);
});
test('dois processos ao mesmo tempo não duplicam', async () => {
  for (let i = 0; i < 10; i++) await criar(at(60 + i));
  const [a, b] = [await t.connect(), await t.connect()];
  await Promise.all([a, b].map((c) => c.query('select private.process_expirations($1)', [at(200)])));
  await vencer(at(200));
  assert.deepEqual([await neg(ana), await neg(beto)], [100, 100]);
});
test('concluir e vencer ao mesmo tempo: só um vale', async () => {
  for (let i = 0; i < 6; i++) {
    const id = await criar(at(60));
    const [a, b] = [await t.connect(), await t.connect()];
    const [c, v] = await Promise.allSettled([a.query('select private.complete_task_at($1,$2,$3)', [ana, id, at(59, 59)]),
      b.query('select private.process_expirations($1)', [at(60)])]);
    assert.equal(v.status, 'fulfilled', v.reason?.message);
    if (c.status === 'rejected') assert.match(c.reason.message, /tarefa_indisponivel/);
    await vencer(at(60)); // o que estava travado na hora vence agora
    const kinds = (await t.q('select distinct kind from karma_events where task_id=$1', [id])).map((x) => x.kind);
    assert.deepEqual(kinds, [c.status === 'fulfilled' ? 'conclusao' : 'perda']);
  }
});
test('teto de 1500 no negativo', async () => {
  await t.q('update karma_balances set negative = 1495'); await criar(at(60)); await vencer(at(60));
  assert.equal(await neg(ana), 1500);
});
test('tarefa concluída, cancelada ou sem prazo não vence', async () => {
  const a = await criar(at(60)), b = await criar(at(60)); await criar(null);
  await t.q('select private.complete_task_at($1,$2,$3)', [beto, a, at(1)]);
  await t.q('select private.cancel_task_at($1,$2,$3)', [ana, b, at(1)]);
  assert.equal(await vencer(at(9999)), 0);
});

test('dia sem conclusão tira 10; com conclusão às 23:59:59 local, nada', async () => {
  await t.q('update karma_balances set positive = 100');
  await t.q('select private.complete_task_at($1,$2,$3)', [ana, await deAna(), '2026-12-03T02:59:59Z']);
  await dias('2026-12-03T02:59:59Z'); assert.deepEqual([await pos(ana), await pos(beto)], [120, 100]);
  await dias('2026-12-03T03:00:00Z'); assert.deepEqual([await pos(ana), await pos(beto)], [120, 90]);
  await dias('2026-12-03T03:00:00Z'); assert.deepEqual([await pos(ana), await pos(beto)], [120, 90]);
});
test('positivo 4 vai a zero; zero não gera evento', async () => {
  await t.q('update karma_balances set positive = 4 where user_id=$1', [ana]);
  await dias('2026-12-03T03:00:00Z');
  assert.equal(await pos(ana), 0);
  assert.deepEqual(await t.q('select user_id, delta_positive from karma_events'), [{ user_id: ana, delta_positive: -4 }]);
});
test('dia do cadastro não conta', async () => {
  await t.q("update karma_balances set positive = 50, last_day='2026-12-01'");
  await dias('2026-12-02T03:00:00Z'); assert.equal(await pos(ana), 50);
  await dias('2026-12-03T03:00:00Z'); assert.equal(await pos(ana), 40);
});
test('três dias pendentes descontam 30; um com conclusão desconta 20', async () => {
  await t.q('update karma_balances set positive = 100');
  await t.q("insert into completions(user_id,title,type,points,awarded,completed_at,local_date) values($1,'x','outros',20,20,now(),'2026-12-03')", [beto]);
  await dias('2026-12-05T03:00:00Z');
  assert.deepEqual([await pos(ana), await pos(beto)], [70, 80]);
});
test('anos parado não trava nem passa de zero', async () => {
  await t.q("update karma_balances set positive = 1500, last_day='2020-01-01'");
  await dias('2026-12-05T03:00:00Z'); assert.equal(await pos(ana), 0);
  assert.equal(await t.one('select count(*) from karma_events where user_id=$1', [ana]), 150);
});
test('cada fuso vira o dia na sua hora', async () => {
  await t.q('update karma_balances set positive = 100');
  await t.rpc(beto, 'update_profile', 'Beto', 'Asia/Tokyo', '00:00', '00:00');
  await dias('2026-12-02T15:00:00Z'); // 03/12 00:00 em Tóquio, 02/12 12:00 em São Paulo
  assert.deepEqual([await pos(ana), await pos(beto)], [100, 90]);
});

test('2 h: avisos 1, 2 e 3; som no 2 e no 3', async () => {
  await criar(at(120));
  for (let m = 0; m <= 125; m++) { if (m === 120) await vencer(at(m)); await avisar(at(m)); }
  const l = await lembretes();
  assert.deepEqual(l.map((x) => [x.payload.n, x.payload.value, x.silent]), [[1, 15, true], [2, 10, false], [3, 5, false]]);
  assert.equal((await lembretes(beto)).length, 3);
});
test('16 h: 31 avisos, exatamente 3 com som', async () => {
  await criar(at(16 * 60));
  for (let m = 0; m < 16 * 60; m += 30) { await avisar(at(m, 5)); await avisar(at(m, 50)); }
  const l = await lembretes();
  assert.equal(l.length, 31);
  assert.deepEqual(l.filter((x) => !x.silent).map((x) => x.payload.n), [16, 24, 31]);
});
test('no silêncio da pessoa, tudo sem som', async () => {
  await t.rpc(beto, 'update_profile', 'Beto', 'America/Sao_Paulo', '22:00', '07:00');
  await criar(at(60, 0, '2026-12-02T01:30Z'), { now: '2026-12-02T01:30Z' }); // 22:30
  await avisar('2026-12-02T02:00Z');
  assert.equal((await lembretes(ana))[0].silent, false);
  assert.equal((await lembretes(beto))[0].silent, true);
});
test('depois de um atraso sai só o aviso mais recente, com o som que faltou', async () => {
  await criar(at(240)); await avisar(at(30)); await avisar(at(190));
  assert.deepEqual((await lembretes()).map((x) => [x.payload.n, x.silent]), [[1, true], [6, false]]);
});
test('concluída, cancelada, vencida ou sem prazo não avisa', async () => {
  const a = await criar(at(120)), b = await criar(at(120)); await criar(null); await criar(at(60));
  await t.q('select private.complete_task_at($1,$2,$3)', [beto, a, at(1)]);
  await t.q('select private.cancel_task_at($1,$2,$3)', [ana, b, at(1)]);
  await avisar(at(60));
  assert.equal((await lembretes()).length, 0);
});
