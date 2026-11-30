// Migração 13: tarefa sem responsável divide os pontos por igual entre todos do grupo.
import { test, before, after, beforeEach, afterEach } from 'node:test';
import assert from 'node:assert/strict';
import { startDb, fails } from './harness.mjs';
let db, t, ana, beto, cris, g, lista;
const T0 = '2026-12-01T15:00:00Z';
const at = (min) => new Date(Date.parse(T0) + min * 60000).toISOString();
before(async () => { db = await startDb(); });
after(() => db.stop());
beforeEach(async () => {
  t = await db.fresh();
  ana = await t.newUser('ana@x.com'); beto = await t.newUser('beto@x.com'); cris = await t.newUser('cris@x.com');
  g = await t.rpc(ana, 'create_group', 'Nós'); await entra(beto, 'beto@x.com');
  lista = await t.one('select id from task_lists where group_id=$1', [g]);
  await t.q('delete from notification_outbox');
});
afterEach(() => t.close());
const entra = async (u, email) => t.rpc(u, 'accept_invite', await t.rpc(ana, 'invite_member', g, email));
const criar = (dono = null, { e = 2, d = 3, un = 3, dl = null, u = ana } = {}) =>
  t.one("select private.create_task_at($1,$2,'Louça','cozinha',$3,$4,$5,'regras',$6,$7,null,null,$8)", [u, lista, e, d, un, dl, T0, dono]);
const concluir = (u, id, now = at(1)) => t.one('select private.complete_task_at($1,$2,$3)', [u, id, now]);
const pos = (u) => t.one('select positive from karma_balances where user_id=$1', [u]);
const neg = (u) => t.one('select negative from karma_balances where user_id=$1', [u]);
const todos = async (f) => [await f(ana), await f(beto), await f(cris)];

test('20 pontos em dupla: 10 para cada', async () => {
  const r = await concluir(ana, await criar());
  assert.deepEqual([r.awarded, r.total, r.people, r.positive], [10, 20, 2, 10]);
  assert.deepEqual(await todos(pos), [10, 10, 0]);
});
test('não importa quem conclui nem quem criou', async () => {
  await concluir(beto, await criar());
  assert.deepEqual(await todos(pos), [10, 10, 0]);
});
test('com responsável, nada muda: ganha só quem conclui', async () => {
  assert.equal((await concluir(ana, await criar(ana))).awarded, 20);
  assert.equal((await concluir(ana, await criar(beto))).people, 1);
  assert.deepEqual(await todos(pos), [40, 0, 0]);
});
test('sozinho no grupo recebe tudo', async () => {
  await t.rpc(beto, 'leave_group', g);
  const r = await concluir(ana, await criar());
  assert.deepEqual([r.awarded, r.people], [20, 1]); assert.equal(await pos(ana), 20);
});
test('divisão que não é exata dá o mesmo a todos e não cria ponto', async () => {
  await entra(cris, 'cris@x.com');
  const r = await concluir(ana, await criar()); // 20 / 3
  assert.deepEqual(await todos(pos), [6.66, 6.66, 6.66]);
  assert.deepEqual([r.awarded, r.total, r.people], [7, 20, 3]);
});
test('valor 1 dividido por três: 0,33 para cada e a realizada registra 1', async () => {
  await entra(cris, 'cris@x.com');
  const id = await criar(null, { e: 1, d: 1, un: 3, dl: at(100) }); // 6 pontos
  const r = await concluir(beto, id, at(99));
  assert.deepEqual([r.total, r.awarded], [1, 1]);
  assert.deepEqual(await todos(pos), [0.33, 0.33, 0.33]);
});
test('divide o valor do momento, não o original', async () => {
  const r = await concluir(ana, await criar(null, { dl: at(120) }), at(60));
  assert.deepEqual([r.total, r.awarded], [10, 5]); assert.deepEqual(await todos(pos), [5, 5, 0]);
});
test('só quem conclui abate 5% do negativo', async () => {
  await t.q('update karma_balances set negative = 100');
  await concluir(ana, await criar());
  assert.deepEqual([await neg(ana), await neg(beto)], [95, 100]);
});
test('só quem conclui ganha a realizada', async () => {
  const id = await criar(); await concluir(beto, id);
  assert.deepEqual(await t.q('select user_id, points, awarded from completions'), [{ user_id: beto, points: 20, awarded: 10 }]);
  assert.equal(await t.one("select count(*) from karma_events where task_id=$1 and kind='conclusao'", [id]), 2);
});
test('quem entra depois de criada participa; quem saiu não', async () => {
  const id = await criar();
  await entra(cris, 'cris@x.com'); await t.rpc(beto, 'leave_group', g);
  await concluir(ana, id);
  assert.deepEqual(await todos(pos), [10, 0, 10]);
});
test('responsável que saiu do grupo: a tarefa volta a dividir', async () => {
  await entra(cris, 'cris@x.com');
  const id = await criar(beto); await t.rpc(beto, 'leave_group', g);
  await concluir(ana, id);
  assert.deepEqual(await todos(pos), [10, 0, 10]);
});
test('teto de 1500 de uma pessoa não passa o resto para a outra', async () => {
  await t.q('update karma_balances set positive = 1495 where user_id=$1', [beto]);
  await concluir(ana, await criar());
  assert.deepEqual([await pos(ana), await pos(beto)], [10, 1500]);
});
test('a parte recebida muda a categoria, avisa e pode dar título a quem não concluiu', async () => {
  await t.q("update karma_balances set positive=295, category='indiferente', hit_bottom=true where user_id=$1", [beto]);
  await concluir(ana, await criar());
  assert.equal(await t.one('select category from karma_balances where user_id=$1', [beto]), 'gente_boa');
  assert.equal(await t.one("select count(*) from notification_outbox where user_id=$1 and kind='categoria'", [beto]), 1);
  assert.equal(await t.one("select count(*) from user_titles where user_id=$1 and slug='volta_por_cima'", [beto]), 1);
  assert.equal(await t.one("select count(*) from user_titles where user_id=$1 and slug='primeira'", [beto]), 0);
});
test('o aviso conta que a pessoa também ganhou', async () => {
  const aviso = () => t.q("select payload from notification_outbox where kind='tarefa_concluida' order by id");
  await concluir(ana, await criar());
  assert.deepEqual((await aviso())[0].payload, { title: 'Louça', awarded: 10, by: 'ana', shared: true });
  await concluir(ana, await criar(ana));
  assert.deepEqual((await aviso())[1].payload, { title: 'Louça', awarded: 20, by: 'ana', shared: false });
});
test('ganhar a parte não conta como tarefa do dia', async () => {
  await t.q("update karma_balances set positive=100, last_day='2026-12-01'");
  await concluir(ana, await criar(), '2026-12-02T15:00:00Z');
  await t.q("select private.process_days('2026-12-03T03:00:00Z')");
  assert.deepEqual([await pos(ana), await pos(beto)], [110, 100]);
});
test('de fora não conclui, e concluída não paga duas vezes', async () => {
  const id = await criar();
  await fails(concluir(cris, id), 'nao_membro');
  await concluir(ana, id); await fails(concluir(beto, id), 'tarefa_indisponivel');
  assert.deepEqual(await todos(pos), [10, 10, 0]);
});
test('os dois concluem ao mesmo tempo: paga uma vez só', async () => {
  for (let i = 0; i < 5; i++) {
    const id = await t.rpc(ana, 'create_task', lista, 'x', 'limpeza', 2, 3, 3, 'regras', null);
    const [a, b] = [await t.connect(), await t.connect()];
    await t.as(a, ana); await t.as(b, beto);
    const r = await Promise.allSettled([a, b].map((c) => c.query('select complete_task($1)', [id])));
    assert.equal(r.filter((x) => x.status === 'fulfilled').length, 1);
  }
  assert.deepEqual([await pos(ana), await pos(beto)], [50, 50]);
});
test('duas tarefas diferentes concluídas ao mesmo tempo não travam uma à outra', async () => {
  for (let i = 0; i < 8; i++) {
    const ids = [await criar(), await criar()];
    const [a, b] = [await t.connect(), await t.connect()];
    const r = await Promise.allSettled([a.query('select private.complete_task_at($1,$2,$3)', [ana, ids[0], at(1)]),
      b.query('select private.complete_task_at($1,$2,$3)', [beto, ids[1], at(1)])]);
    assert.deepEqual(r.map((x) => x.status), ['fulfilled', 'fulfilled'], r.map((x) => x.reason?.message).join());
  }
  assert.deepEqual([await pos(ana), await pos(beto)], [160, 160]);
});
test('concluir enquanto alguém sai: ou divide por dois ou fica com um, nunca metade perdida', async () => {
  for (let i = 0; i < 6; i++) {
    await t.q('update karma_balances set positive = 0');
    const id = await criar();
    const [a, b] = [await t.connect(), await t.connect()]; await t.as(b, beto);
    const [c] = await Promise.allSettled([a.query('select private.complete_task_at($1,$2,$3) as r', [ana, id, at(1)]), b.query('select leave_group($1)', [g])]);
    const n = c.value.rows[0].r.people;
    assert.deepEqual([await pos(ana), await pos(beto)], n === 2 ? [10, 10] : [20, 0]);
    await entra(beto, 'beto@x.com');
  }
});
test('visitante não chama as funções internas', async () => {
  await fails(t.run(ana, 'select private.share(10,2)'), 'permission denied');
  await fails(t.run(ana, 'select private.complete_task_at($1,$2,now())', [beto, await criar()]), 'permission denied');
});
