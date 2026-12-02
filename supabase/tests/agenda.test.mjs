import { test, before, after, beforeEach, afterEach } from 'node:test';
import assert from 'node:assert/strict';
import { startDb, fails } from './harness.mjs';
let db, t, ana, beto, cris, g, lista;
before(async () => { db = await startDb(); });
after(() => db.stop());
beforeEach(async () => {
  t = await db.fresh();
  ana = await t.newUser('ana@x.com'); beto = await t.newUser('beto@x.com'); cris = await t.newUser('cris@x.com');
  g = await t.rpc(ana, 'create_group', 'Nós');
  await entra(beto, 'beto@x.com');
  lista = await t.one('select id from task_lists where group_id=$1', [g]);
  await t.q('delete from notification_outbox');
});
afterEach(() => t.close());
const entra = async (u, email) => t.rpc(u, 'accept_invite', await t.rpc(ana, 'invite_member', g, email));
// Horário local de São Paulo (UTC-3).
const sp = (s) => new Date(`${s}-03:00`).toISOString();
const D = { title: 'Tirar o lixo', type: 'limpeza', e: 2, d: 3, u: 3, engine: 'regras', repeat: 'semanal', weekdays: [2], month_day: null,
  start: '2030-01-01', until: null, time: '08:00', end: 'hora', end_time: '23:59', hours: null };
// 2030-01-01 é terça-feira.
const args = (o) => { const x = { ...D, ...o }; return [x.title, x.type, x.e, x.d, x.u, x.engine, x.repeat, x.weekdays, x.month_day, x.start, x.until, x.time, x.end, x.end_time, x.hours]; };
const agendar = (o = {}, quem = ana, l = lista) => t.rpc(quem, 'create_schedule', l, ...args(o));
const tick = (s) => t.one('select private.process_schedules($1)', [sp(s)]);
const vencer = (s) => t.one('select private.process_expirations($1)', [sp(s)]);
const abertas = () => t.q("select id, occurrence_date d, starts_at, deadline_at, points, created_by from tasks where status='aberta' order by starts_at");
const runs = async () => (await t.q('select occurrence_date d, result r from schedule_runs order by 1')).map((x) => `${x.d} ${x.r}`);
const neg = (u) => t.one('select negative from karma_balances where user_id=$1', [u]);

test('o pedido: toda terça de manhã, tirar o lixo até 23:59', async () => {
  await agendar();
  await tick('2030-01-01T07:59:59'); assert.equal((await abertas()).length, 0);
  await tick('2030-01-01T08:00:00');
  const [k] = await abertas();
  assert.deepEqual([k.d, k.points, k.created_by, k.starts_at.toISOString(), k.deadline_at.toISOString()],
    ['2030-01-01', 20, ana, sp('2030-01-01T08:00:00'), sp('2030-01-01T23:59:59')]);
  await tick('2030-01-01T08:01:00'); await tick('2030-01-01T20:00:00'); assert.equal((await abertas()).length, 1);
  await vencer('2030-01-01T23:59:58'); assert.equal((await abertas()).length, 1);
  await vencer('2030-01-02T00:00:00'); assert.equal((await abertas()).length, 0);
  assert.deepEqual([await neg(ana), await neg(beto)], [10, 10]); // o grupo divide os 20
  for (let d = 2; d <= 7; d++) await tick(`2030-01-0${d}T12:00:00`);
  assert.equal((await abertas()).length, 0);
  await tick('2030-01-08T08:00:00'); assert.equal((await abertas())[0].d, '2030-01-08');
});
test('concluída no meio do dia vale o proporcional', async () => {
  await agendar(); await tick('2030-01-01T08:00:00');
  const r = await t.one('select private.complete_task_at($1,$2,$3)', [beto, (await abertas())[0].id, sp('2030-01-01T18:00:00')]);
  assert.deepEqual([r.awarded, r.total, r.people], [4, 8, 2]); // sem responsável, divide
  await vencer('2030-01-02T00:00:00'); assert.deepEqual([await neg(ana), await neg(beto)], [0, 0]);
});
test('quando nasce avisa os outros, menos quem agendou', async () => {
  await agendar(); await tick('2030-01-01T08:00:00');
  assert.deepEqual((await t.q("select user_id from notification_outbox where kind='tarefa_nova'")).map((x) => x.user_id), [beto]);
});
test('dois processos ao mesmo tempo criam uma só', async () => {
  for (let i = 0; i < 5; i++) await agendar();
  const [a, b] = [await t.connect(), await t.connect()];
  await Promise.all([a, b].map((c) => c.query('select private.process_schedules($1)', [sp('2030-01-01T08:00:00')])));
  await tick('2030-01-01T08:01:00');
  assert.equal((await abertas()).length, 5);
});
test('uma vez nasce e nunca repete', async () => {
  await agendar({ repeat: 'uma_vez', weekdays: null, start: '2030-01-05', time: '19:00' });
  await tick('2030-01-04T19:00:00'); assert.equal((await abertas()).length, 0);
  await tick('2030-01-05T19:00:00'); assert.equal((await abertas()).length, 1);
  for (const d of ['06', '07', '12']) await tick(`2030-01-${d}T20:00:00`);
  assert.equal((await abertas()).length, 1);
});
test('mensal no dia 31 cai no dia 28 de fevereiro', async () => {
  await agendar({ repeat: 'mensal', weekdays: null, month_day: 31, start: '2030-02-01' });
  await tick('2030-02-27T09:00:00'); assert.equal((await abertas()).length, 0);
  await tick('2030-02-28T08:00:00'); assert.equal((await abertas())[0].d, '2030-02-28');
});
test('diária, janela que passa da meia-noite', async () => {
  await agendar({ repeat: 'diaria', weekdays: null, time: '22:00', end: 'duracao', end_time: null, hours: 6 });
  await tick('2030-01-01T22:00:00');
  assert.equal((await abertas())[0].deadline_at.toISOString(), sp('2030-01-02T04:00:00'));
});
test('cron que pulou a meia-noite ainda cria a da véspera', async () => {
  await agendar({ repeat: 'diaria', weekdays: null, time: '23:58', end: 'duracao', end_time: null, hours: 6 });
  await tick('2030-01-02T00:01:00'); assert.equal((await abertas())[0].d, '2030-01-01');
});
test('servidor parado 10 dias: nada antigo, nenhum prejuízo', async () => {
  await agendar({ repeat: 'diaria', weekdays: null });
  await tick('2030-01-11T06:00:00'); await vencer('2030-01-11T06:00:00');
  assert.equal((await abertas()).length, 0); assert.deepEqual([await neg(ana), await neg(beto)], [0, 0]);
  await tick('2030-01-11T08:00:00'); assert.deepEqual((await abertas()).map((x) => x.d), ['2030-01-11']);
  assert.equal(await t.one("select count(*) from tasks"), 1);
});
test('atraso de 3 h: pontos cheios e queda a partir de agora', async () => {
  await agendar(); await tick('2030-01-01T11:00:00');
  const [k] = await abertas();
  assert.deepEqual([k.starts_at.toISOString(), k.deadline_at.toISOString(), k.points], [sp('2030-01-01T11:00:00'), sp('2030-01-01T23:59:59'), 20]);
});
test('atrasada e faltando menos de 1 h: pulada', async () => {
  await agendar(); await tick('2030-01-01T23:01:00');
  assert.deepEqual([await runs(), (await abertas()).length], [['2030-01-01 pulada'], 0]);
});
test('janela de 1 h nasce mesmo com o cron alguns segundos atrasado', async () => {
  await agendar({ end: 'duracao', end_time: null, hours: 1 });
  await tick('2030-01-01T08:00:40'); assert.equal((await abertas()).length, 1);
});
test('sem prazo não acumula', async () => {
  await agendar({ repeat: 'diaria', weekdays: null, end: 'sem_prazo', end_time: null });
  await tick('2030-01-01T08:00:00'); await tick('2030-01-02T08:00:00');
  assert.equal((await abertas()).length, 1); assert.deepEqual(await runs(), ['2030-01-01 criada', '2030-01-02 pulada']);
  await t.q('select private.complete_task_at($1,$2,$3)', [ana, (await abertas())[0].id, sp('2030-01-02T09:00:00')]);
  await tick('2030-01-03T08:00:00'); assert.deepEqual((await abertas()).map((x) => x.d), ['2030-01-03']);
});
test('sem prazo após longa parada cria só a de hoje', async () => {
  await agendar({ repeat: 'diaria', weekdays: null, end: 'sem_prazo', end_time: null });
  await tick('2030-01-11T09:00:00'); assert.deepEqual((await abertas()).map((x) => x.d), ['2030-01-11']);
});
test('pausar, reativar e data final', async () => {
  const s = await agendar({ repeat: 'diaria', weekdays: null, until: '2030-01-03' });
  await t.rpc(ana, 'set_schedule_paused', s, true);
  await tick('2030-01-01T08:00:00'); assert.equal((await abertas()).length, 0);
  await t.rpc(ana, 'set_schedule_paused', s, false);
  await t.q("update task_schedules set active_from = $1", [sp('2030-01-01T12:00:00')]);
  await tick('2030-01-01T12:01:00'); assert.equal((await abertas()).length, 0, 'não nasce a que já tinha começado');
  await tick('2030-01-02T08:00:00'); await tick('2030-01-03T08:00:00'); await tick('2030-01-04T08:00:00');
  assert.deepEqual(await runs(), ['2030-01-02 criada', '2030-01-03 criada']);
});
test('criar depois da hora não cria a de hoje', async () => {
  await agendar({ repeat: 'diaria', weekdays: null });
  await t.q("update task_schedules set active_from = $1", [sp('2030-01-01T10:00:00')]);
  await tick('2030-01-01T10:01:00'); assert.equal((await abertas()).length, 0);
  await tick('2030-01-02T08:00:00'); assert.equal((await abertas()).length, 1);
});
test('pular a próxima pula só uma', async () => {
  const s = await agendar();
  assert.equal(await t.rpc(ana, 'skip_next', s), '2030-01-01');
  await tick('2030-01-01T08:00:00'); await tick('2030-01-08T08:00:00');
  assert.deepEqual(await runs(), ['2030-01-01 pulada', '2030-01-08 criada']);
});
test('quem entrou entre duas ocorrências só responde pela segunda', async () => {
  await agendar(); await tick('2030-01-01T08:00:00');
  const duda = await t.newUser('duda@x.com'); await entra(duda, 'duda@x.com');
  await vencer('2030-01-02T00:00:00'); assert.equal(await neg(duda), 0);
  await tick('2030-01-08T08:00:00'); await vencer('2030-01-09T00:00:00');
  // Primeira: Ana e Beto dividem 20. Segunda: os três dividem 20, 6,66 para cada.
  assert.deepEqual([await neg(duda), await neg(ana)], [6.66, 16.66]);
});
test('editar vale só para as próximas', async () => {
  const s = await agendar(); await tick('2030-01-01T08:00:00');
  await t.rpc(ana, 'update_schedule', s, ...args({ title: 'Novo', e: 5, d: 5, u: 5 }));
  assert.equal((await abertas())[0].points, 20);
  await tick('2030-01-08T08:00:00');
  assert.deepEqual((await t.q('select title, points from tasks order by starts_at')).map((x) => [x.title, x.points]), [['Tirar o lixo', 20], ['Novo', 100]]);
});
test('editar o horário no mesmo dia não cria duas', async () => {
  const s = await agendar(); await tick('2030-01-01T08:00:00');
  await t.rpc(ana, 'update_schedule', s, ...args({ time: '10:00' }));
  await tick('2030-01-01T10:00:00'); assert.equal((await abertas()).length, 1);
});
test('excluir mantém a ocorrência aberta', async () => {
  const s = await agendar(); await tick('2030-01-01T08:00:00');
  await t.rpc(ana, 'delete_schedule', s);
  await tick('2030-01-08T08:00:00'); assert.equal((await abertas()).length, 1);
});
test('agendamentos inválidos', async () => {
  for (const o of [{ weekdays: [] }, { weekdays: null }, { weekdays: [0] }, { weekdays: [8] }, { weekdays: [1, null] },
    { weekdays: [[1, 2], [3, 4]] }, { repeat: 'anual' }, { repeat: null },
    { repeat: 'mensal', weekdays: null, month_day: 0 }, { repeat: 'mensal', weekdays: null, month_day: 32 }, { repeat: 'mensal', weekdays: null },
    { end_time: '08:30' }, { end_time: '07:00' }, { end_time: null }, { end: 'duracao', hours: 0 }, { end: 'duracao', hours: 721 },
    { end: 'duracao', hours: null }, { end: 'nunca' }, { time: null }, { start: null }, { until: '2029-12-31' },
    { repeat: 'uma_vez', weekdays: null, start: '2020-01-01' }, { start: 'infinity' }])
    await fails(agendar(o), 'agenda_invalida');
  await fails(agendar({ title: '  ' }), 'titulo_invalido');
  await fails(agendar({ e: 9 }), 'notas_invalidas');
  await agendar({ end_time: '09:00' }); await agendar({ end: 'duracao', end_time: null, hours: 720 });
});
test('permissões', async () => {
  const s = await agendar({}, beto);
  await fails(agendar({}, cris), 'nao_membro');
  const duda = await t.newUser('duda@x.com'); await entra(duda, 'duda@x.com');
  for (const f of [(u) => t.rpc(u, 'set_schedule_paused', s, true), (u) => t.rpc(u, 'skip_next', s),
    (u) => t.rpc(u, 'update_schedule', s, ...args({})), (u) => t.rpc(u, 'delete_schedule', s)]) {
    await fails(f(cris), 'nao_membro'); await fails(f(duda), 'nao_dono');
  }
  await t.rpc(ana, 'set_schedule_paused', s, true); // dono do grupo pode
  await fails(t.run(cris, 'select * from upcoming($1, 7)', [g]), 'nao_membro');
});
test('quem criou sai do grupo: pausa; dono reativa e segue funcionando', async () => {
  const s = await agendar({}, beto);
  await t.rpc(beto, 'leave_group', g);
  await tick('2030-01-01T08:00:00'); assert.equal((await abertas()).length, 0);
  await t.rpc(ana, 'set_schedule_paused', s, false);
  await tick('2030-01-08T08:00:00'); assert.equal((await abertas()).length, 1);
  await t.q('delete from auth.users where id=$1', [beto]);
  await t.rpc(ana, 'set_schedule_paused', s, false);
  await tick('2030-01-15T08:00:00'); assert.equal((await abertas()).length, 2);
});
test('próximas ocorrências', async () => {
  const hoje = new Date(Date.now() - 3 * 3600e3), dia = (n) => new Date(hoje.getTime() + n * 864e5).toISOString().slice(0, 10);
  const s = await agendar({ repeat: 'diaria', weekdays: null, start: dia(1) });
  const lista7 = await t.run(beto, 'select * from upcoming($1, 3)', [g]);
  assert.deepEqual(lista7.map((x) => x.starts_at.toISOString()), [1, 2, 3].map((n) => sp(`${dia(n)}T08:00:00`)));
  assert.deepEqual([lista7[0].title, lista7[0].points], ['Tirar o lixo', 20]);
  await t.rpc(ana, 'skip_next', s);
  assert.equal((await t.run(beto, 'select * from upcoming($1, 3)', [g])).length, 2);
  await t.rpc(ana, 'set_schedule_paused', s, true);
  assert.equal((await t.run(beto, 'select * from upcoming($1, 3)', [g])).length, 0);
});
test('um agendamento com erro não impede os outros', async () => {
  const s = await agendar(); await agendar();
  await t.q("update task_schedules set tz = 'Marte/Olimpo' where id = $1", [s]);
  await tick('2030-01-01T08:00:00'); assert.equal((await abertas()).length, 1);
});
