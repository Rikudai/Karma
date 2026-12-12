// Migração 20: histórico do grupo, com quem ganhou ou perdeu pontos em cada tarefa e os títulos que ela desbloqueou.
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
});
afterEach(() => t.close());
const entra = async (u, email) => t.rpc(u, 'accept_invite', await t.rpc(ana, 'invite_member', g, email));
// 20 pontos.
const criar = (dono = null, { dl = null, title = 'Louça', u = ana } = {}) =>
  t.one("select private.create_task_at($1,$2,$3,'cozinha',2,3,3,'regras',$4,$5,null,null,$6)", [u, lista, title, dl, T0, dono]);
const concluir = (u, id, pessoas, now = at(1)) => t.one('select private.complete_task_at($1,$2,$3,$4)', [u, id, now, pessoas]);
const perder = (u, id, now = at(1)) => t.q('select private.lose_task_at($1,$2,$3)', [u, id, now]);
const historico = (u = ana) => t.q('select * from private.group_history($1)', [u]);
const pessoas = (item) => Object.fromEntries(item.people.map((p) => [p.user_id, [p.points, p.titles]]));

test('concluída em dupla: a tarefa, quem ganhou, quanto e o título que cada um desbloqueou', async () => {
  const id = await criar();
  await concluir(ana, id, [ana, beto]);
  const [h] = await historico();
  assert.deepEqual([h.task_id, h.group_id, h.title, h.type, h.status, h.bonus], [id, g, 'Louça', 'cozinha', 'concluida', false]);
  assert.deepEqual(pessoas(h), { [ana]: [10, ['primeira']], [beto]: [10, ['primeira']] }, '20 pontos divididos');
  assert.deepEqual(await t.q('select distinct task_id from user_titles'), [{ task_id: id }]);
});
test('o título fica só na tarefa que o desbloqueou', async () => {
  const a = await criar(ana); await concluir(ana, a, [ana], at(1));
  const b = await criar(ana); await concluir(ana, b, [ana], at(2));
  const h = await historico();
  assert.deepEqual(h.map((x) => x.task_id), [b, a], 'mais recente primeiro');
  assert.deepEqual(pessoas(h[0])[ana], [20, []]);
  assert.deepEqual(pessoas(h[1])[ana], [20, ['primeira']]);
});
test('perdida com responsável: só ele aparece, com o valor cheio', async () => {
  const id = await criar(beto);
  await perder(ana, id);
  const [h] = await historico(beto);
  assert.equal(h.status, 'perdida');
  assert.deepEqual(pessoas(h), { [beto]: [20, []] });
});
test('perdida sem responsável: o prejuízo dividido aparece para cada um', async () => {
  await perder(ana, await criar());
  assert.deepEqual(pessoas((await historico())[0]), { [ana]: [10, []], [beto]: [10, []] });
});
test('perda que desbloqueia título mostra o ícone nela', async () => {
  for (let i = 0; i < 5; i++) await perder(ana, await criar(beto, { title: `T${i}` }), at(i + 1));
  const h = await historico();
  assert.deepEqual(h.map((x) => pessoas(x)[beto][1]), [['socio_sofa'], [], [], [], []]);
});
test('vencidas juntas: o título vai para a tarefa que completou a conta, não para as outras', async () => {
  for (let i = 0; i < 3; i++) await perder(ana, await criar(beto, { title: `T${i}` }), at(i + 1));
  for (let i = 0; i < 3; i++) await criar(beto, { title: `V${i}`, dl: at(120) });
  assert.equal(await t.one('select private.process_expirations($1)', [at(121)]), 3);
  const vencidas = (await historico(beto)).filter((x) => x.title.startsWith('V'));
  assert.equal(vencidas.length, 3);
  assert.equal(vencidas.filter((x) => pessoas(x)[beto][1].includes('socio_sofa')).length, 1);
  const dono = await t.one("select task_id from user_titles where user_id=$1 and slug='socio_sofa'", [beto]);
  assert.ok(vencidas.some((x) => x.task_id === dono));
});
test('Bônus perdida e item sem eventos vêm sem pessoas, sem quebrar', async () => {
  const id = await criar(); await perder(ana, id);
  await t.q("update tasks set origin='bonus' where id=$1", [id]);
  await t.q('delete from karma_events where task_id=$1', [id]);
  const [h] = await historico();
  assert.deepEqual([h.bonus, h.people], [true, []]);
});
test('título sem tarefa (antigo ou dado à mão) não aparece em item nenhum', async () => {
  const id = await criar(ana); await concluir(ana, id, [ana]);
  await t.q("insert into user_titles (user_id, slug, unlocked_at) values ($1, 'lenda', '2020-01-01')", [ana]);
  assert.equal(await t.one("select task_id from user_titles where slug='lenda'"), null);
  assert.deepEqual(pessoas((await historico())[0])[ana], [20, ['primeira']]);
});
test('aberta e cancelada ficam de fora', async () => {
  await criar();
  await t.rpc(ana, 'cancel_task', await criar(ana));
  assert.deepEqual(await historico(), []);
});
test('só membros veem, e só dos próprios grupos', async () => {
  await concluir(ana, await criar(ana), [ana]);
  const g2 = await t.rpc(cris, 'create_group', 'Outro');
  const l2 = await t.one('select id from task_lists where group_id=$1', [g2]);
  const id2 = await t.one("select private.create_task_at($1,$2,'Lixo','limpeza',2,3,3,'regras',null,$3,null,null,$1)", [cris, l2, T0]);
  await concluir(cris, id2, [cris]);
  assert.equal((await t.run(beto, 'select * from group_history()')).length, 1);
  assert.deepEqual((await t.run(cris, 'select * from group_history()')).map((x) => x.task_id), [id2]);
  await t.rpc(beto, 'leave_group', g);
  assert.equal((await t.run(beto, 'select * from group_history()')).length, 0);
  await fails(t.run(beto, 'select * from private.group_history($1)', [ana]), 'permission denied');
  await fails(t.run(null, 'select * from group_history()'), 'nao_autenticado');
});
test('o limite vale', async () => {
  for (let i = 0; i < 3; i++) await concluir(ana, await criar(ana, { title: `T${i}` }), [ana], at(i + 1));
  assert.equal((await t.run(ana, 'select * from group_history(2)')).length, 2);
});
