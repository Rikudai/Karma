// Migração 14: ao concluir, a pessoa diz quem fez. Os pontos se dividem entre quem fez, e todos eles concluíram.
import { test, before, after, beforeEach, afterEach } from 'node:test';
import assert from 'node:assert/strict';
import { startDb, fails } from './harness.mjs';
let db, t, ana, beto, cris, fora, g, lista;
const T0 = '2026-12-01T15:00:00Z'; // terça
const at = (min) => new Date(Date.parse(T0) + min * 60000).toISOString();
before(async () => { db = await startDb(); });
after(() => db.stop());
beforeEach(async () => {
  t = await db.fresh();
  [ana, beto, cris, fora] = [await t.newUser('ana@x.com'), await t.newUser('beto@x.com'), await t.newUser('cris@x.com'), await t.newUser('fora@x.com')];
  g = await t.rpc(ana, 'create_group', 'Nós');
  for (const [u, e] of [[beto, 'beto@x.com'], [cris, 'cris@x.com']]) await t.rpc(u, 'accept_invite', await t.rpc(ana, 'invite_member', g, e));
  lista = await t.one('select id from task_lists where group_id=$1', [g]);
  await t.q('delete from notification_outbox');
});
afterEach(() => t.close());
const criar = (dono = null, dl = null) =>
  t.one("select private.create_task_at($1,$2,'Louça','cozinha',2,3,3,'regras',$3,$4,null,null,$5)", [ana, lista, dl, T0, dono]); // 20 pontos
const concluir = (u, id, quem, now = at(1)) => t.one('select private.complete_task_at($1,$2,$3,$4)', [u, id, now, quem]);
const col = (c) => async (u) => t.one(`select ${c} from karma_balances where user_id=$1`, [u]);
const trio = async (f) => [await f(ana), await f(beto), await f(cris)];
const avisos = async () => Object.fromEntries((await t.q(`select p.name, o.payload from notification_outbox o join profiles p on p.id = o.user_id
  where o.kind = 'tarefa_concluida'`)).map((r) => [r.name, r.payload]));

test('uma pessoa marcada ganha tudo, mesmo que outra tenha apertado o botão', async () => {
  const r = await concluir(ana, await criar(), [beto]);
  assert.deepEqual([r.awarded, r.total, r.people, r.mine, r.positive], [20, 20, 1, false, 0]);
  assert.deepEqual(await trio(col('positive')), [0, 20, 0]);
});
test('quem fez vale mais que o responsável', async () => {
  await concluir(ana, await criar(cris), [beto]);
  assert.deepEqual(await trio(col('positive')), [0, 20, 0]);
});
test('duas pessoas dividem por igual', async () => {
  const r = await concluir(ana, await criar(), [ana, beto]);
  assert.deepEqual([r.awarded, r.people, r.mine], [10, 2, true]);
  assert.deepEqual(await trio(col('positive')), [10, 10, 0]);
});
test('todos: divisão cortada no centavo, sem criar ponto', async () => {
  await concluir(ana, await criar(), [cris, ana, beto]);
  assert.deepEqual(await trio(col('positive')), [6.66, 6.66, 6.66]);
});
test('a mesma pessoa repetida conta uma vez', async () => {
  const r = await concluir(ana, await criar(), [beto, beto, beto]);
  assert.deepEqual([r.people, r.awarded], [1, 20]); assert.equal(await col('positive')(beto), 20);
});
test('todos os que fizeram ganham a realizada, e quem não fez não ganha', async () => {
  const id = await criar(); await concluir(ana, id, [beto, cris]);
  const r = await t.q('select user_id, points, awarded from completions where task_id=$1', [id]);
  assert.deepEqual(r.map((x) => x.user_id).sort(), [beto, cris].sort());
  assert.ok(r.every((x) => x.points === 20 && x.awarded === 10));
});
test('todos os que fizeram abatem 5% do negativo, e quem não fez não', async () => {
  await t.q('update karma_balances set negative = 100');
  await concluir(ana, await criar(), [beto, cris]);
  assert.deepEqual(await trio(col('negative')), [100, 95, 95]);
});
test('todos os que fizeram contam o dia, e quem só apertou o botão não', async () => {
  await t.q("update karma_balances set positive=100, last_day='2026-12-01'");
  await concluir(ana, await criar(), [beto, cris], '2026-12-02T15:00:00Z');
  await t.q("select private.process_days('2026-12-03T03:00:00Z')");
  assert.deepEqual(await trio(col('positive')), [90, 110, 110]);
});
test('o dia de cada um é o do próprio fuso', async () => {
  await t.q("update profiles set tz='Asia/Tokyo' where id=$1", [beto]);
  await concluir(ana, await criar(), [ana, beto], '2026-12-01T20:00:00Z');
  const r = await t.q('select user_id, local_date from completions');
  assert.equal(r.find((x) => x.user_id === ana).local_date, '2026-12-01');
  assert.equal(r.find((x) => x.user_id === beto).local_date, '2026-12-02');
});
test('títulos vão para quem fez; a resposta só conta os de quem apertou', async () => {
  const r = await concluir(ana, await criar(), [beto]);
  assert.deepEqual(r.new_titles, []);
  assert.deepEqual(await t.q("select user_id from user_titles where slug='primeira'"), [{ user_id: beto }]);
  assert.deepEqual((await concluir(ana, await criar(), [ana, cris])).new_titles, ['primeira']);
  assert.equal(await t.one("select count(*) from user_titles where slug='primeira'"), 3);
});
test('lista vazia, nula, com nulo ou com gente de fora é recusada e nada muda', async () => {
  const id = await criar();
  for (const quem of [[], [null], [ana, null], [fora], [ana, fora]]) await fails(concluir(ana, id, quem), 'pessoas_invalidas');
  await fails(t.run(ana, 'select complete_task_by($1, null)', [id]), 'pessoas_invalidas');
  assert.equal(await t.one('select status from tasks where id=$1', [id]), 'aberta');
  assert.deepEqual(await trio(col('positive')), [0, 0, 0]);
});
test('quem saiu do grupo não pode ser marcado', async () => {
  const id = await criar(); await t.rpc(cris, 'leave_group', g);
  await fails(concluir(ana, id, [cris]), 'pessoas_invalidas');
});
test('de fora não conclui, nem marcando alguém do grupo', async () => {
  await fails(concluir(fora, await criar(), [ana]), 'nao_membro');
});
test('concluída não paga de novo', async () => {
  const id = await criar(); await concluir(ana, id, [beto]);
  await fails(concluir(cris, id, [cris]), 'tarefa_indisponivel');
  await fails(concluir(ana, await criar(null, at(120)), [ana], at(120)), 'tarefa_indisponivel');
  assert.deepEqual(await trio(col('positive')), [0, 20, 0]);
});
test('quem fechou é quem fez: a foto do aviso fica certa', async () => {
  const a = await criar(); await concluir(ana, a, [beto]);
  const b = await criar(); await concluir(ana, b, [beto, ana]);
  assert.equal(await t.one('select closed_by from tasks where id=$1', [a]), beto);
  assert.equal(await t.one('select closed_by from tasks where id=$1', [b]), ana);
});
test('os avisos dizem quem fez, quem marcou e quem dividiu', async () => {
  await concluir(ana, await criar(), [beto, cris]);
  const a = await avisos();
  assert.deepEqual(Object.keys(a).sort(), ['beto', 'cris']);
  assert.deepEqual(a.beto, { title: 'Louça', awarded: 10, by: 'beto e cris', shared: true, mine: true, marker: 'ana', people: 2 });
});
test('quem não fez fica sabendo, sem ser chamado de participante', async () => {
  await concluir(ana, await criar(), [ana]);
  const a = await avisos();
  assert.deepEqual(a.cris, { title: 'Louça', awarded: 20, by: 'ana', shared: false, mine: false, marker: 'ana', people: 1 });
});
test('dois dividem: quem ficou de fora não recebe "dividido com você"', async () => {
  await concluir(ana, await criar(), [ana, beto]);
  const a = await avisos();
  assert.deepEqual([a.beto.shared, a.beto.mine, a.cris.shared, a.cris.mine], [true, true, false, false]);
});
test('três nomes saem com vírgula e "e"', async () => {
  await concluir(ana, await criar(), [cris, beto, ana]);
  assert.equal((await avisos()).beto.by, 'ana, beto e cris');
});
test('teto de 1500 de uma pessoa não passa o resto para a outra', async () => {
  await t.q('update karma_balances set positive = 1495 where user_id=$1', [beto]);
  await concluir(ana, await criar(), [ana, beto]);
  assert.deepEqual(await trio(col('positive')), [10, 1500, 0]);
});
test('o app 0.4.0 continua com a regra dele', async () => {
  const r = await t.rpc(ana, 'complete_task', await t.rpc(ana, 'create_task', lista, 'x', 'cozinha', 2, 3, 3, 'regras', null));
  assert.equal(r.people, 3);
  assert.equal(await t.one('select count(*) from completions'), 1);
});
test('pela função pública, como o app chama', async () => {
  const id = await t.rpc(ana, 'create_task', lista, 'x', 'cozinha', 2, 3, 3, 'regras', null);
  const r = await t.rpc(beto, 'complete_task_by', id, [ana, beto]);
  assert.equal(r.people, 2); assert.equal(r.total % 20, 0);
});
test('os três concluem ao mesmo tempo: paga uma vez só', async () => {
  for (let i = 0; i < 5; i++) {
    const id = await criar();
    const cs = [await t.connect(), await t.connect(), await t.connect()];
    const r = await Promise.allSettled(cs.map((c, k) => c.query('select private.complete_task_at($1,$2,$3,$4)', [[ana, beto, cris][k], id, at(1), [cris, ana]])));
    assert.equal(r.filter((x) => x.status === 'fulfilled').length, 1);
  }
  assert.deepEqual(await trio(col('positive')), [50, 0, 50]);
});
test('duas tarefas com as mesmas pessoas em ordem trocada não travam uma à outra', async () => {
  for (let i = 0; i < 8; i++) {
    const ids = [await criar(), await criar()];
    const [a, b] = [await t.connect(), await t.connect()];
    const r = await Promise.allSettled([a.query('select private.complete_task_at($1,$2,$3,$4)', [ana, ids[0], at(1), [ana, beto, cris]]),
      b.query('select private.complete_task_at($1,$2,$3,$4)', [beto, ids[1], at(1), [cris, beto, ana]])]);
    assert.deepEqual(r.map((x) => x.status), ['fulfilled', 'fulfilled'], r.map((x) => x.reason?.message).join());
  }
});
test('visitante não chama as funções internas', async () => {
  await fails(t.run(ana, 'select private.complete_task_at($1,$2,now(),$3)', [beto, await criar(), [ana]]), 'permission denied');
  await fails(t.run(ana, 'select private.names($1)', [[ana]]), 'permission denied');
});
