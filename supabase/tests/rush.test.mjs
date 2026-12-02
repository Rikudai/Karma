// Migração 14: Bonus Rush. Um por fim de semana, em horário e duração sorteados, com pontos em dobro.
import { test, before, after, beforeEach, afterEach } from 'node:test';
import assert from 'node:assert/strict';
import { startDb, fails } from './harness.mjs';
let db, t, ana, beto, so, g, lista;
before(async () => { db = await startDb(); });
after(() => db.stop());
beforeEach(async () => {
  t = await db.fresh();
  [ana, beto, so] = [await t.newUser('ana@x.com'), await t.newUser('beto@x.com'), await t.newUser('so@x.com')];
  g = await t.rpc(ana, 'create_group', 'Nós'); await t.rpc(beto, 'accept_invite', await t.rpc(ana, 'invite_member', g, 'beto@x.com'));
  lista = await t.one('select id from task_lists where group_id=$1', [g]);
  await t.q('delete from notification_outbox');
});
afterEach(() => t.close());
// Horários de São Paulo (UTC-3). 5 e 6 de dezembro de 2026 são sábado e domingo.
const sp = (s) => new Date(`2026-12-${s}:00-03:00`).toISOString();
const sortear = (now, r1 = 0, r2 = 0) => t.q('select private.plan_rush($1,$2,$3)', [now, r1, r2]);
const rush = async () => (await t.q('select weekend, starts_at, ends_at from bonus_rushes'))[0];
const iso = (d) => new Date(d).toISOString();
const abrir = (de, ate) => t.q('insert into bonus_rushes (weekend, starts_at, ends_at) values ($1,$2,$3)', ['2026-12-05', de, ate]);
const criar = (inicio = sp('05T09:00'), dl = null) =>
  t.one("select private.create_task_at($1,$2,'Louça','cozinha',2,3,3,'regras',$3,$4,null,null,null)", [ana, lista, dl, inicio]);
const concluir = (id, now, quem = [ana], u = ana) => t.one('select private.complete_task_at($1,$2,$3,$4)', [u, id, now, quem]);
const pos = (u) => t.one('select positive from karma_balances where user_id=$1', [u]);

test('não há sorteio em dia de semana, do primeiro ao último minuto', async () => {
  for (const d of ['01T12:00', '04T23:59', '07T00:00']) await sortear(sp(d));
  assert.equal(await t.one('select count(*) from bonus_rushes'), 0);
});
test('sábado e domingo sorteiam o mesmo fim de semana, uma vez só', async () => {
  await sortear(sp('05T00:00')); const a = await rush();
  await sortear(sp('05T00:01'), 0.9, 0.9); await sortear(sp('06T10:00'), 0.5, 0.5);
  assert.equal(await t.one('select count(*) from bonus_rushes'), 1);
  assert.deepEqual(await rush(), a); assert.equal(a.weekend, '2026-12-05');
});
test('a duração vai de 2 a 12 horas inteiras', async () => {
  const vistas = new Set();
  for (let i = 0; i < 110; i++) {
    await t.q('delete from bonus_rushes'); await sortear(sp('05T00:00'), i / 110, 0.5);
    const r = await rush(); vistas.add((new Date(r.ends_at) - new Date(r.starts_at)) / 3600000);
  }
  assert.deepEqual([...vistas].sort((a, b) => a - b), [2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12]);
});
test('os extremos do sorteio ficam entre sábado 8h e o fim do domingo', async () => {
  await sortear(sp('05T00:00'), 0, 0); let r = await rush();
  assert.deepEqual([iso(r.starts_at), iso(r.ends_at)], [sp('05T08:00'), sp('05T10:00')]);
  for (const r1 of [0, 0.5, 0.9999999]) {
    await t.q('delete from bonus_rushes'); await sortear(sp('05T00:00'), r1, 0.9999999); r = await rush();
    assert.ok(new Date(r.ends_at) <= new Date(sp('07T00:00')), iso(r.ends_at));
    assert.ok(new Date(r.ends_at) > new Date(sp('06T23:58')), iso(r.ends_at));
  }
});
test('sorteio de verdade: 300 vezes dentro do fim de semana e nem sempre igual', async () => {
  const inicios = new Set();
  for (let i = 0; i < 300; i++) {
    await t.q('delete from bonus_rushes'); await t.q('select private.plan_rush($1)', [sp('05T00:00')]);
    const r = await rush(); inicios.add(iso(r.starts_at));
    assert.ok(new Date(r.starts_at) >= new Date(sp('05T08:00')) && new Date(r.ends_at) <= new Date(sp('07T00:00')));
  }
  assert.ok(inicios.size > 100, `${inicios.size}`);
});
test('servidor que volta no meio do fim de semana sorteia daqui para a frente', async () => {
  await sortear(sp('06T20:00'), 0.9999, 0); const r = await rush();
  assert.deepEqual([iso(r.starts_at), iso(r.ends_at)], [sp('06T20:00'), sp('07T00:00')]);
});
test('com menos de 2 horas de domingo, não há rush', async () => {
  await sortear(sp('06T22:30'));
  assert.equal(await t.one('select count(*) from bonus_rushes'), 0);
});
test('durante o rush, dobra; um instante antes e no fim exato, não', async () => {
  await abrir(sp('05T14:00'), sp('05T17:00'));
  const v = []; for (const h of ['05T13:59', '05T14:00', '05T16:59', '05T17:00']) v.push((await concluir(await criar(), sp(h))).total);
  assert.deepEqual(v, [20, 40, 40, 20]); assert.equal(await pos(ana), 120);
});
test('dobra a tarefa criada antes, pelo valor do momento', async () => {
  await abrir(sp('05T14:00'), sp('05T17:00'));
  const r = await concluir(await criar(sp('05T13:00'), sp('05T17:00')), sp('05T15:00'));
  assert.deepEqual([r.total, r.awarded, r.bonus], [20, 20, true]);
});
test('fora do rush, a resposta diz que não houve bônus', async () => {
  assert.equal((await concluir(await criar(), sp('05T12:00'))).bonus, false);
});
test('dobra e depois divide entre quem fez', async () => {
  await abrir(sp('05T14:00'), sp('05T17:00'));
  const r = await concluir(await criar(), sp('05T15:00'), [ana, beto]);
  assert.deepEqual([r.total, r.awarded, await pos(ana), await pos(beto)], [40, 20, 20, 20]);
});
test('tarefa de 100 pontos vale 200 e cabe na realizada', async () => {
  await abrir(sp('05T14:00'), sp('05T17:00'));
  const id = await t.one("select private.create_task_at($1,$2,'Mudança','outros',5,5,5,'regras',null,$3,null,null,null)", [ana, lista, sp('05T09:00')]);
  await concluir(id, sp('05T15:00'));
  assert.deepEqual(await t.q('select points, awarded from completions'), [{ points: 100, awarded: 200 }]);
});
test('o app 0.4.0 também ganha em dobro', async () => {
  await abrir(sp('05T14:00'), sp('05T17:00'));
  const r = await t.one('select private.complete_task_at($1,$2,$3)', [ana, await criar(), sp('05T15:00')]);
  assert.deepEqual([r.total, r.people, r.awarded], [40, 2, 20]);
});
test('perder durante o rush custa o valor normal', async () => {
  await abrir(sp('05T14:00'), sp('05T17:00'));
  await t.q('select private.lose_task_at($1,$2,$3)', [ana, await criar(), sp('05T15:00')]);
  assert.equal(await t.one('select negative from karma_balances where user_id=$1', [ana]), 10); // 20 sem dobro, dividido por dois
});
test('avisa todos que têm grupo, uma vez, só quando começa', async () => {
  await abrir(sp('05T14:00'), sp('05T17:00'));
  const avisos = () => t.q("select p.name, o.payload, o.silent from notification_outbox o join profiles p on p.id=o.user_id where o.kind='rush' order by 1");
  await t.q('select private.process_rush($1)', [sp('05T13:59')]); assert.deepEqual(await avisos(), []);
  assert.equal(await t.one('select private.process_rush($1)', [sp('05T14:00')]), 1);
  assert.equal(await t.one('select private.process_rush($1)', [sp('05T14:01')]), 0);
  const a = await avisos();
  assert.deepEqual(a.map((x) => x.name), ['ana', 'beto']);
  assert.equal(iso(a[0].payload.ends_at), sp('05T17:00')); assert.equal(a[0].payload.hours, 3); assert.equal(a[0].silent, false);
});
test('se o relógio só volta depois do fim, não avisa atrasado', async () => {
  await abrir(sp('05T14:00'), sp('05T17:00'));
  assert.equal(await t.one('select private.process_rush($1)', [sp('05T17:00')]), 0);
  assert.equal(await t.one("select count(*) from notification_outbox where kind='rush'"), 0);
});
test('process_rush também sorteia, e o tick o executa', async () => {
  const r = await t.one('select private.tick($1)', [sp('05T00:00')]);
  assert.equal(r.rush, 0); assert.equal(await t.one('select count(*) from bonus_rushes'), 1);
});
test('erro no rush não derruba o resto do relógio', async () => {
  await t.q("create or replace function private.process_rush(p_now timestamptz) returns int language plpgsql as $$ begin raise exception 'quebrou'; end $$");
  const r = await t.one('select private.tick($1)', [sp('05T00:00')]);
  assert.equal(r.erro_rush, 'quebrou'); assert.ok([r.vencidas, r.agenda, r.dias, r.avisos].every(Number.isInteger));
});
test('o horário é segredo até começar', async () => {
  await t.q("insert into bonus_rushes values ('2026-12-05', now() + interval '1 hour', now() + interval '3 hours')");
  assert.deepEqual(await t.run(ana, 'select * from bonus_rushes'), []);
  await t.q("update bonus_rushes set starts_at = now() - interval '1 minute'");
  assert.equal((await t.run(ana, 'select weekend, starts_at, ends_at from bonus_rushes')).length, 1);
});
test('ninguém cria, muda, apaga nem sorteia rush', async () => {
  await abrir(sp('05T14:00'), sp('05T17:00'));
  for (const s of ["insert into bonus_rushes values ('2026-12-12', now(), now() + interval '9 hours')", "update bonus_rushes set ends_at = now()",
    'delete from bonus_rushes', 'select private.plan_rush(now())', 'select private.process_rush(now())', 'select private.rush_factor(now())'])
    await fails(t.run(ana, s), 'permission denied');
});
test('fim antes do início é recusado', async () => { await fails(abrir(sp('05T17:00'), sp('05T14:00')), 'violates check'); });
