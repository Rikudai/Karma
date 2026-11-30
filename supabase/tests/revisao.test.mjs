// Regressões da revisão independente de 2026-11-29. Cada teste falhou antes da correção.
import { test, before, after, beforeEach, afterEach } from 'node:test';
import assert from 'node:assert/strict';
import { startDb, fails } from './harness.mjs';
let db, t, ana, beto, g, lista;
const T0 = '2026-12-01T12:00:00Z';
const at = (min) => new Date(Date.parse(T0) + min * 60000).toISOString();
const pausa = (ms) => new Promise((ok) => setTimeout(ok, ms));
before(async () => { db = await startDb(); });
after(() => db.stop());
beforeEach(async () => {
  t = await db.fresh();
  ana = await t.newUser('ana@x.com'); beto = await t.newUser('beto@x.com');
  g = await t.rpc(ana, 'create_group', 'Nós'); await entra(beto, 'beto@x.com');
  lista = await t.one('select id from task_lists where group_id=$1', [g]);
});
afterEach(() => t.close());
const entra = async (u, email) => t.rpc(u, 'accept_invite', await t.rpc(ana, 'invite_member', g, email));
const criar = (dl = null) => t.one("select private.create_task_at($1,$2,'x','outros',2,3,3,'regras',$3,$4,null,null)", [ana, lista, dl, T0]);
const deAna = async () => { const id = await criar(); await t.q('update tasks set assignee_id=$1 where id=$2', [ana, id]); return id; };
const agendar = (quem, o = {}) => t.rpc(quem, 'create_schedule', lista, 'x', 'outros', 2, 3, 3, 'regras', 'diaria', null, null,
  o.start ?? '2030-01-01', null, o.time ?? '08:00', o.end ?? 'hora', o.end_time ?? '23:59', null);

test('1. membro comum não lê e-mails de convidados', async () => {
  await t.rpc(ana, 'invite_member', g, 'segredo@x.com');
  assert.equal((await t.run(beto, 'select email from group_invites')).length, 0);
  assert.equal((await t.run(ana, 'select email from group_invites')).length, 2);
});
test('2. apagar o grupo não zera o limite de convites', async () => {
  for (let i = 0; i < 19; i++) await t.rpc(ana, 'invite_member', g, `p${i}@x.com`);
  await t.rpc(ana, 'delete_group', g);
  const h = await t.rpc(ana, 'create_group', 'Outro');
  await fails(t.rpc(ana, 'invite_member', h, 'z@x.com'), 'limite_convites');
});
test('3a. sair do grupo enquanto o dono apaga a conta não deixa grupo órfão', async () => {
  const [a, b] = [await t.connect(), await t.connect()];
  await a.query('begin'); await a.query('delete from auth.users where id=$1', [ana]);
  await t.as(b, beto);
  const sai = b.query('select leave_group($1)', [g]).catch((e) => e.message);
  await pausa(300); await a.query('commit'); await sai;
  const [r] = await t.q('select owner_id o, exists(select 1 from group_members where group_id=g.id and user_id=g.owner_id) m from groups g where id=$1', [g]);
  assert.deepEqual(r, { o: beto, m: true });
});
test('3b. as duas pessoas apagam a conta ao mesmo tempo', async () => {
  const [a, b] = [await t.connect(), await t.connect()];
  await b.query('begin'); await b.query('delete from auth.users where id=$1', [beto]);
  const apaga = a.query('delete from auth.users where id=$1', [ana]).then(() => 'ok', (e) => e.message);
  await pausa(300); await b.query('commit');
  assert.equal(await apaga, 'ok');
  assert.equal(await t.one('select count(*) from groups'), 0);
});
test('4a. concluir trava o grupo antes da tarefa (sem impasse com excluir grupo)', async () => {
  const id = await criar(); const [a, b] = [await t.connect(), await t.connect()];
  await a.query('begin'); await a.query('select 1 from groups where id=$1 for update', [g]);
  await t.as(b, beto); const c = b.query('select complete_task($1)', [id]).catch(() => {});
  await pausa(300);
  await a.query('select 1 from tasks where id=$1 for update nowait', [id]);
  await a.query('rollback'); await c;
});
test('4b. a agenda não segura o agendamento esperando o grupo', async () => {
  const s = await agendar(ana); const [a, b] = [await t.connect(), await t.connect()];
  await a.query('begin'); await a.query('select 1 from groups where id=$1 for update', [g]);
  const c = b.query("select private.process_schedules('2030-01-01T11:00:00Z')").catch(() => {});
  await pausa(300);
  await a.query('select 1 from task_schedules where id=$1 for update nowait', [s]);
  await a.query('rollback'); await c;
});
test('4c. aceitar convite trava o grupo antes do convite', async () => {
  await t.newUser('duda@x.com'); const duda = await t.one("select id from auth.users where email='duda@x.com'");
  const i = await t.rpc(ana, 'invite_member', g, 'duda@x.com'); const [a, b] = [await t.connect(), await t.connect()];
  await a.query('begin'); await a.query('select 1 from groups where id=$1 for update', [g]);
  await t.as(b, duda); const c = b.query('select accept_invite($1)', [i]).catch(() => {});
  await pausa(300);
  await a.query('select 1 from group_invites where id=$1 for update nowait', [i]);
  await a.query('rollback'); await c;
});
test('5. horário de verão: janela que encolhe é pulada, sem prejuízo', async () => {
  await t.q("update profiles set tz='America/New_York'");
  await agendar(ana, { start: '2030-03-01', time: '02:00', end_time: '03:00' }); // 10/03/2030 adianta às 2h
  for (const s of ['07:00:05', '07:01:30']) await t.one(`select private.process_schedules('2030-03-10T${s}Z')`);
  assert.equal(await t.one('select count(*) from tasks'), 0);
  assert.deepEqual(await t.q("select result from schedule_runs where occurrence_date='2030-03-10'"), [{ result: 'pulada' }]);
});
test('6. anon e authenticated sem acesso às sequências', async () => {
  assert.deepEqual(await t.q(`select c.relname, r.rolname from pg_class c, pg_roles r where c.relkind='S'
    and c.relnamespace='public'::regnamespace and r.rolname in ('anon','authenticated')
    and (has_sequence_privilege(r.oid,c.oid,'usage') or has_sequence_privilege(r.oid,c.oid,'select'))`), []);
});
test('7. tarefa de 1 h e 59 s toca som no aviso de 30 min', async () => {
  await t.q("update profiles set quiet_start='00:00', quiet_end='00:00'");
  await criar(new Date(Date.parse(at(60)) + 59000).toISOString());
  await t.q('select private.process_reminders($1)', [at(30)]);
  assert.deepEqual(await t.q("select silent from notification_outbox where kind='prazo' and user_id=$1", [ana]), [{ silent: false }]);
});
test('8. quem reativa agendamento de quem saiu passa a ser o criador e pode cancelar', async () => {
  const s = await agendar(beto); await t.rpc(beto, 'leave_group', g);
  await t.rpc(ana, 'set_schedule_paused', s, false);
  await t.q("select private.process_schedules('2030-01-01T11:00:00Z')");
  const id = await t.one('select id from tasks');
  await t.q("select private.cancel_task_at($1,$2,'2030-01-01T11:05:00Z')", [ana, id]);
  assert.equal(await t.one('select status from tasks'), 'cancelada');
});
test('8b. reativar o de quem continua no grupo não muda o criador', async () => {
  const s = await agendar(beto); await t.rpc(ana, 'set_schedule_paused', s, true); await t.rpc(ana, 'set_schedule_paused', s, false);
  assert.equal(await t.one('select created_by from task_schedules'), beto);
});
test('9. o fuso da sessão não esconde agendamento', async () => {
  await t.q("update profiles set tz='Pacific/Kiritimati'");
  await agendar(ana, { start: '2030-01-03', time: '00:15' });
  const c = await t.connect(); await c.query("set timezone='Pacific/Niue'");
  await c.query("select private.process_schedules('2030-01-02T10:16:00Z')");
  assert.equal(await t.one('select count(*) from tasks'), 1);
});
test('10. só rpc_*, is_member e shares_group são executáveis pelo cliente', async () => {
  const f = (await t.q(`select proname from pg_proc where pronamespace='private'::regnamespace
    and has_function_privilege('authenticated', oid, 'execute')`)).map((x) => x.proname);
  assert.deepEqual(f.filter((n) => !/^rpc_|^(is_member|shares_group)$/.test(n)), []);
  const p = (await t.q(`select proname from pg_proc where pronamespace='private'::regnamespace and proname like 'rpc\\_%'
    and proargnames && array['p_user','p_actor','p_now']`)).map((x) => x.proname);
  assert.deepEqual(p, ['rpc_remove_member']); // aqui p_user é a pessoa removida; quem age vem de auth.uid()
});
test('11. apagar a conta apaga o e-mail dos convites', async () => {
  await t.q('delete from auth.users where id=$1', [beto]);
  assert.equal(await t.one("select count(*) from group_invites where email like '%beto%'"), 0);
});
test('12. conclusão no último instante do dia, ainda não gravada, não perde os 10', async () => {
  await t.q("update karma_balances set positive = 100, last_day='2026-12-01'");
  const id = await deAna();
  assert.equal((await t.one("select private.tick('2026-12-03T03:00:30Z')")).dias, 0);
  await t.q('select private.complete_task_at($1,$2,$3)', [ana, id, '2026-12-03T02:59:59.950Z']);
  await t.q("select private.tick('2026-12-03T03:01:00Z')");
  assert.deepEqual(await t.q('select user_id, positive from karma_balances where positive <> 120'), [{ user_id: beto, positive: 90 }]);
});
test('13. com todas as tabelas cheias, quem é de fora não vê nada; o par não vê extrato nem avisos do outro', async () => {
  const cris = await t.newUser('cris@x.com');
  await agendar(ana); await t.q("select private.process_schedules('2030-01-01T11:00:00Z')");
  const id = await deAna(); await t.q('select private.complete_task_at($1,$2,$3)', [ana, id, at(1)]);
  await t.rpc(ana, 'register_device', 'tok');
  const cheias = ['groups', 'group_members', 'group_invites', 'task_lists', 'tasks', 'task_members', 'task_schedules',
    'completions', 'karma_events', 'notification_outbox', 'user_titles'];
  for (const tb of cheias) {
    assert.ok(await t.one(`select count(*) from ${tb}`) > 0, `${tb} vazia`);
    assert.equal((await t.run(cris, `select 1 from ${tb}`)).length, 0, tb);
  }
  assert.equal((await t.run(beto, 'select 1 from karma_events')).length, 0);
  assert.equal((await t.run(beto, 'select 1 from notification_outbox where user_id=$1', [ana])).length, 0);
  assert.equal((await t.run(ana, 'select 1 from karma_events')).length, 1);
});
