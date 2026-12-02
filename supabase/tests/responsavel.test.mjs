// Migração 10: responsável, perder à mão e foto.
import { test, before, after, beforeEach, afterEach } from 'node:test';
import assert from 'node:assert/strict';
import { startDb, fails } from './harness.mjs';
let db, t, ana, beto, cris, g, lista;
const T0 = '2026-12-01T12:00:00Z';
const at = (min) => new Date(Date.parse(T0) + min * 60000).toISOString();
before(async () => { db = await startDb(); });
after(() => db.stop());
beforeEach(async () => {
  t = await db.fresh();
  ana = await t.newUser('ana@x.com'); beto = await t.newUser('beto@x.com'); cris = await t.newUser('cris@x.com');
  g = await t.rpc(ana, 'create_group', 'Nós');
  await t.rpc(beto, 'accept_invite', await t.rpc(ana, 'invite_member', g, 'beto@x.com'));
  lista = await t.one('select id from task_lists where group_id=$1', [g]);
  await t.q("update profiles set quiet_start='00:00', quiet_end='00:00'");
  await t.q('delete from notification_outbox');
});
afterEach(() => t.close());
const criar = (u, dono = null, dl = null) => t.rpc(u, 'create_task', lista, 'Louça', 'cozinha', 2, 3, 3, 'litert', dl, dono);
const de = (id) => t.one('select assignee_id from tasks where id=$1', [id]);
const neg = (u) => t.one('select negative from karma_balances where user_id=$1', [u]);
const avisos = (kind, u) => t.q('select payload from notification_outbox where kind=$1 and user_id=$2', [kind, u]);
const agenda = (u, dono) => t.rpc(u, 'create_schedule', lista, 'Lixo', 'limpeza', 1, 1, 3, 'litert', 'diaria', null, null,
  '2026-12-01', null, '08:00', 'hora', '23:59', null, dono);

test('criar com responsável grava e avisa que é da pessoa', async () => {
  const id = await criar(ana, beto);
  assert.equal(await de(id), beto);
  assert.equal((await avisos('tarefa_nova', beto))[0].payload.yours, true);
  const id2 = await criar(beto, beto);
  assert.equal(await de(id2), beto);
  assert.equal((await avisos('tarefa_nova', ana))[0].payload.yours, false);
});
test('app antigo, sem o campo, continua criando tarefa', async () => {
  const id = await t.rpc(ana, 'create_task', lista, 'x', 'limpeza', 2, 3, 3, 'litert', null);
  assert.equal(await de(id), null);
  const [r] = await t.run(ana, `select create_task(p_list => $1, p_title => 'x', p_type => 'limpeza', p_effort => 1, p_duration => 1,
    p_unpleasant => 1, p_engine => 'regras', p_deadline => null) as id`, [lista]);
  assert.ok(r.id);
  await t.run(ana, `select create_schedule(p_list => $1, p_title => 'x', p_type => 'limpeza', p_effort => 1, p_duration => 1,
    p_unpleasant => 1, p_engine => 'regras', p_repeat => 'diaria', p_weekdays => null, p_month_day => null, p_start_date => '2026-12-01',
    p_until_date => null, p_start_time => '08:00', p_end_kind => 'hora', p_end_time => '23:59', p_end_hours => null)`, [lista]);
});
test('qualquer pessoa do grupo atribui, troca e tira; avisa só quem recebeu de outra', async () => {
  const id = await criar(ana);
  await t.rpc(beto, 'assign_task', id, ana);
  assert.equal(await de(id), ana);
  assert.deepEqual((await avisos('tarefa_atribuida', ana))[0].payload, { by: 'beto', title: 'Louça', points: 20, deadline_at: null });
  await t.rpc(ana, 'assign_task', id, null); assert.equal(await de(id), null);
  await t.rpc(beto, 'assign_task', id, beto); assert.equal(await de(id), beto);
  assert.equal((await avisos('tarefa_atribuida', beto)).length, 0);
  await t.rpc(beto, 'assign_task', id, ana);
  assert.equal((await avisos('tarefa_atribuida', ana)).length, 1); // trocar de ideia não vira enxurrada
});
test('responsável precisa ser do grupo, e quem atribui também', async () => {
  await fails(criar(ana, cris), 'responsavel_invalido');
  const id = await criar(ana);
  await fails(t.rpc(ana, 'assign_task', id, cris), 'responsavel_invalido');
  await fails(t.rpc(cris, 'assign_task', id, ana), 'nao_membro');
  await fails(t.rpc(ana, 'assign_task', '00000000-0000-0000-0000-000000000000', ana), 'nao_membro');
  await fails(agenda(ana, cris), 'responsavel_invalido');
  assert.equal(await de(id), null);
});
test('tarefa fechada não muda de responsável', async () => {
  const id = await criar(ana); await t.rpc(ana, 'complete_task', id);
  await fails(t.rpc(ana, 'assign_task', id, beto), 'tarefa_indisponivel');
});
test('responsável é um lembrete: outra pessoa pode concluir e ganha', async () => {
  const id = await criar(ana, beto);
  assert.equal((await t.rpc(ana, 'complete_task', id)).awarded, 20);
});
test('agendamento leva o responsável para cada ocorrência, e editar troca', async () => {
  const s = await agenda(ana, beto);
  await t.q("update task_schedules set active_from='2026-11-30'");
  await t.q('select private.process_schedules($1)', ['2026-12-01T11:00:30Z']);
  assert.equal(await t.one('select assignee_id from tasks where schedule_id=$1', [s]), beto);
  await t.rpc(ana, 'update_schedule', s, 'Lixo', 'limpeza', 1, 1, 3, 'litert', 'diaria', null, null, '2026-12-01', null, '08:00',
    'hora', '23:59', null, ana);
  assert.equal(await t.one('select assignee_id from task_schedules where id=$1', [s]), ana);
  await fails(t.rpc(ana, 'update_schedule', s, 'Lixo', 'limpeza', 1, 1, 3, 'litert', 'diaria', null, null, '2026-12-01', null, '08:00',
    'hora', '23:59', null, cris), 'responsavel_invalido');
});
test('quem sai ou é removido deixa de ser responsável', async () => {
  const id = await criar(ana, beto); const s = await agenda(ana, beto);
  await t.rpc(beto, 'leave_group', g);
  assert.equal(await de(id), null);
  assert.equal(await t.one('select assignee_id from task_schedules where id=$1', [s]), null);
  await t.rpc(beto, 'accept_invite', await t.rpc(ana, 'invite_member', g, 'beto@x.com'));
  await t.rpc(ana, 'assign_task', id, beto);
  await t.rpc(ana, 'remove_member', g, beto);
  assert.equal(await de(id), null);
});
test('sair de um grupo não mexe nas tarefas de outro', async () => {
  const g2 = await t.rpc(ana, 'create_group', 'Outro');
  await t.rpc(beto, 'accept_invite', await t.rpc(ana, 'invite_member', g2, 'beto@x.com'));
  const id = await criar(ana, beto);
  await t.rpc(beto, 'leave_group', g2);
  assert.equal(await de(id), beto);
});
test('sair e atribuir ao mesmo tempo nunca deixa responsável de fora', async () => {
  for (let i = 0; i < 8; i++) {
    const id = await criar(ana);
    const [a, b] = [await t.connect(), await t.connect()];
    await t.as(a, ana); await t.as(b, beto);
    await Promise.allSettled([a.query('select assign_task($1,$2)', [id, beto]), b.query('select leave_group($1)', [g])]);
    const fora = await t.one(`select count(*) from tasks k where k.assignee_id is not null and k.status = 'aberta' and not exists
      (select 1 from group_members m where m.group_id = k.group_id and m.user_id = k.assignee_id)`);
    assert.equal(fora, 0);
    if (!await t.one('select count(*) from group_members where group_id=$1 and user_id=$2', [g, beto]))
      await t.rpc(beto, 'accept_invite', await t.rpc(ana, 'invite_member', g, 'beto@x.com'));
  }
});

test('perder à mão sem responsável: o grupo divide o valor e só os outros são avisados', async () => {
  const id = await criar(ana, null, new Date(Date.now() + 7200e3).toISOString());
  await t.rpc(ana, 'lose_task', id);
  assert.deepEqual(await t.q('select status, closed_by from tasks where id=$1', [id]), [{ status: 'perdida', closed_by: ana }]);
  assert.deepEqual([await neg(ana), await neg(beto)], [10, 10]);
  assert.deepEqual((await avisos('tarefa_perdida', beto))[0].payload,
    { title: 'Louça', points: 10, total: 20, people: 2, by: 'ana', who: null, mine: true });
  assert.equal((await avisos('tarefa_perdida', ana)).length, 0);
});
const vencer = async (dono, { apos = async () => {} } = {}) => {
  const id = await t.one("select private.create_task_at($1,$2,'Louça','cozinha',2,3,3,'regras',$3,$4,null,null,$5)",
    [ana, lista, at(60), T0, dono]);
  await apos(id);
  await t.q('select private.process_expirations($1)', [at(60)]);
  return id;
};
test('zerada com responsável: só essa pessoa perde, o valor cheio; todos ficam sabendo', async () => {
  const id = await vencer(beto);
  assert.equal(await t.one('select status from tasks where id=$1', [id]), 'perdida');
  assert.deepEqual([await neg(ana), await neg(beto)], [0, 20]);
  assert.deepEqual((await avisos('tarefa_perdida', beto))[0].payload,
    { title: 'Louça', points: 20, total: 20, people: 1, by: null, who: 'beto', mine: true });
  assert.deepEqual((await avisos('tarefa_perdida', ana))[0].payload,
    { title: 'Louça', points: 20, total: 20, people: 1, by: null, who: 'beto', mine: false });
  assert.equal(await t.one("select count(*) from karma_events where kind='perda'"), 1);
});
test('perda em três: 6,66 para cada, sem criar karma negativo a mais, e o aviso diz a parte de cada um', async () => {
  await t.rpc(cris, 'accept_invite', await t.rpc(ana, 'invite_member', g, 'cris@x.com'));
  await vencer(null);
  assert.deepEqual([await neg(ana), await neg(beto), await neg(cris)], [6.66, 6.66, 6.66]);
  const p = (await avisos('tarefa_perdida', cris))[0].payload;
  assert.deepEqual([p.points, p.total, p.people, p.mine], [7, 20, 3, true]);
});
test('zerada sem responsável: o grupo divide o valor cheio por igual', async () => {
  await vencer(null);
  assert.deepEqual([await neg(ana), await neg(beto)], [10, 10]);
});
test('quase zerada e marcada como perdida custa o valor cheio, não o que restava', async () => {
  const id = await t.one("select private.create_task_at($1,$2,'Louça','cozinha',2,3,3,'regras',$3,$4,null,null,$5)", [ana, lista, at(60), T0, beto]);
  await t.q('select private.lose_task_at($1,$2,$3)', [ana, id, at(59)]);
  assert.deepEqual([await neg(ana), await neg(beto)], [0, 20]);
});
test('perdida à mão com responsável: só a pessoa perde, mesmo que outra marque', async () => {
  await t.rpc(ana, 'lose_task', await criar(ana, beto));
  assert.deepEqual([await neg(ana), await neg(beto)], [0, 20]);
  await t.rpc(ana, 'lose_task', await criar(beto, ana));
  assert.deepEqual([await neg(ana), await neg(beto)], [20, 20]);
});
test('vale quem é responsável na hora da perda', async () => {
  await vencer(beto, { apos: (id) => t.q('update tasks set assignee_id=$2 where id=$1', [id, ana]) });
  assert.deepEqual([await neg(ana), await neg(beto)], [20, 0]);
  await vencer(beto, { apos: (id) => t.q('update tasks set assignee_id=null where id=$1', [id]) });
  assert.deepEqual([await neg(ana), await neg(beto)], [30, 10]);
});
test('responsável que entrou no grupo depois da criação perde do mesmo jeito', async () => {
  const id = await criar(ana);
  await t.rpc(cris, 'accept_invite', await t.rpc(ana, 'invite_member', g, 'cris@x.com'));
  await t.rpc(ana, 'assign_task', id, cris);
  await t.rpc(ana, 'lose_task', id);
  assert.deepEqual([await neg(ana), await neg(beto), await neg(cris)], [0, 0, 20]);
  assert.equal((await avisos('tarefa_perdida', cris))[0].payload.mine, true);
});
test('responsável que saiu do grupo não perde: volta a ser de todos', async () => {
  const id = await criar(ana, beto);
  await t.rpc(beto, 'leave_group', g);
  await t.rpc(ana, 'lose_task', id);
  assert.deepEqual([await neg(ana), await neg(beto)], [20, 0]);
});
test('ocorrência de agenda com responsável: só a pessoa perde ao zerar', async () => {
  const s = await agenda(ana, beto);
  await t.q("update task_schedules set active_from='2026-11-30'");
  await t.q('select private.process_schedules($1)', ['2026-12-01T11:00:30Z']);
  await t.q('select private.process_expirations($1)', ['2026-12-02T03:00:00Z']);
  assert.equal(await t.one('select status from tasks where schedule_id=$1', [s]), 'perdida');
  assert.deepEqual([await neg(ana), await neg(beto)], [0, 6]);
});
test('perder vale também para tarefa sem prazo, e só uma vez', async () => {
  const id = await criar(ana);
  await t.rpc(beto, 'lose_task', id);
  await fails(t.rpc(beto, 'lose_task', id), 'tarefa_indisponivel');
  await fails(t.rpc(ana, 'complete_task', id), 'tarefa_indisponivel');
  assert.equal(await neg(ana), 10);
});
test('perder: só membro, só tarefa aberta, e vencida fica para o relógio', async () => {
  const id = await criar(ana);
  await fails(t.rpc(cris, 'lose_task', id), 'nao_membro');
  await fails(t.rpc(ana, 'lose_task', '00000000-0000-0000-0000-000000000000'), 'nao_membro');
  const v = await t.one("select private.create_task_at($1,$2,'x','cozinha',2,3,3,'regras',$3,$4,null,null)", [ana, lista, at(60), T0]);
  await fails(t.one('select private.lose_task_at($1,$2,$3)', [ana, v, at(60)]), 'tarefa_indisponivel');
  await t.q('select private.process_expirations($1)', [at(60)]);
  assert.equal(await neg(ana), 10);
});
test('quem entrou depois não perde quando marcam como perdida', async () => {
  const id = await criar(ana);
  await t.rpc(cris, 'accept_invite', await t.rpc(ana, 'invite_member', g, 'cris@x.com'));
  await t.rpc(ana, 'lose_task', id);
  assert.deepEqual([await neg(ana), await neg(cris)], [10, 0]);
});
test('perder e concluir ao mesmo tempo: só um vale', async () => {
  for (let i = 0; i < 6; i++) {
    const id = await criar(ana);
    const [a, b] = [await t.connect(), await t.connect()];
    await t.as(a, ana); await t.as(b, beto);
    const r = await Promise.allSettled([a.query('select complete_task($1)', [id]), b.query('select lose_task($1)', [id])]);
    assert.equal(r.filter((x) => x.status === 'fulfilled').length, 1, r.map((x) => x.reason?.message).join());
    assert.equal((await t.q('select distinct kind from karma_events where task_id=$1', [id])).length, 1);
  }
});
test('duas pessoas marcando como perdida não duplicam o prejuízo', async () => {
  const id = await criar(ana);
  const [a, b] = [await t.connect(), await t.connect()];
  await t.as(a, ana); await t.as(b, beto);
  await Promise.allSettled([a.query('select lose_task($1)', [id]), b.query('select lose_task($1)', [id])]);
  assert.deepEqual([await neg(ana), await neg(beto)], [10, 10]);
});

const JPEG = (n = 500) => Buffer.concat([Buffer.from([0xff, 0xd8, 0xff, 0xe0]), Buffer.alloc(n)]).toString('base64');
test('foto: grava, troca e apaga; só quem divide grupo vê', async () => {
  await t.rpc(ana, 'set_photo', JPEG());
  const ver = (u) => t.run(u, 'select user_id, jpeg from member_photos');
  assert.deepEqual((await ver(beto)).map((x) => x.user_id), [ana]);
  assert.equal((await ver(ana)).length, 1);
  assert.equal((await ver(cris)).length, 0);
  const antes = await t.one('select updated_at from member_photos');
  await t.rpc(ana, 'set_photo', JPEG(900));
  assert.ok(await t.one('select updated_at from member_photos') > antes);
  await t.rpc(ana, 'set_photo', null);
  assert.equal((await ver(ana)).length, 0);
});
test('foto: recusa o que não é JPEG pequeno', async () => {
  for (const x of ['', 'isto não é base64', Buffer.from('<svg onload=x>'.repeat(20)).toString('base64'), JPEG(30001), JPEG(5)])
    await fails(t.rpc(ana, 'set_photo', x), 'foto_invalida');
  assert.equal(await t.one('select count(*) from member_photos'), 0);
});
test('foto: cliente não escreve na tabela nem chama as funções internas', async () => {
  await fails(t.run(ana, "insert into member_photos values ($1,'x',now())", [ana]), 'permission denied');
  for (const f of ['lose_task_at($1,$1,now())', 'assign_task_at($1,$1,$1,now())', 'close_as_lost(null,$1,now())'])
    await fails(t.run(ana, `select private.${f}`, [ana]), 'permission denied');
});
test('foto some com a conta', async () => {
  await t.rpc(cris, 'set_photo', JPEG());
  await t.q('delete from auth.users where id=$1', [cris]);
  assert.equal(await t.one('select count(*) from member_photos'), 0);
});
