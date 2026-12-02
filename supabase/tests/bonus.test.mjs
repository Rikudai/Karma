// Migração 17: tarefas Bônus sugeridas pelo histórico do grupo e placar mensal (temporadas).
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
  await t.rpc(beto, 'accept_invite', await t.rpc(ana, 'invite_member', g, 'beto@x.com'));
  lista = await t.one('select id from task_lists where group_id=$1', [g]);
  await t.q("update groups set created_at = '2026-10-01' where id=$1", [g]);
  await t.q('delete from notification_outbox');
});
afterEach(() => t.close());

// Horário de São Paulo. 2 de dezembro de 2026 é quarta-feira; 6 é domingo; 7, segunda.
const sp = (s) => new Date(`2026-${s}:00-03:00`).toISOString();
const LOUCA = { objetos: ['louca'], verbo: 'lavar', mods: [] };
const criar = ({ title = 'Lavar a louça', words = LOUCA, now, dl = null, origin = 'pessoa', type = 'cozinha' }) =>
  t.one(`select private.create_task_at($1,$2,$3,$4,3,3,3,'palavras',$5,$6,null,null,null,$7,$8,$9)`,
    [origin === 'bonus' ? null : ana, lista, title, type, dl, now, words, origin, [0.5, 0.5, 0.5]]);
const concluir = (id, now) => t.one('select private.complete_task_at($1,$2,$3,$4)', [ana, id, now, [ana]]);
// Lavou a louça em quatro quartas-feiras seguidas.
const historico = async (datas = ['11-04', '11-11', '11-18', '11-25']) => {
  for (const d of datas) await concluir(await criar({ now: sp(`${d}T19:00`) }), sp(`${d}T20:00`));
};
const sugerir = (now, r = [0.99, 0, 0.5, 0.5]) => t.one('select private.suggest_group($1,$2,$3)', [g, now, r]);
const bonus = () => t.q("select title, created_by, origin, deadline_at, status, word_key from tasks where origin='bonus'");

test('depois de lavar a louça toda quarta, sugere numa manhã, sem dono e com prazo no fim do dia', async () => {
  await historico();
  await t.q('delete from notification_outbox');
  const id = await sugerir(sp('12-07T08:00'));
  assert.ok(id);
  const [b] = await bonus();
  assert.deepEqual([b.title, b.created_by, b.origin, b.status, b.word_key], ['Lavar a louça', null, 'bonus', 'aberta', 'louca']);
  assert.equal(new Date(b.deadline_at).toISOString(), new Date('2026-12-07T23:59:59-03:00').toISOString());
  const [w] = await t.q('select quota, used from private.suggestion_weeks');
  assert.deepEqual([w.quota, w.used], [3, 1]);
  const [a] = await t.q("select payload from notification_outbox where kind='tarefa_nova'");
  assert.equal(a.payload.bonus, true);
});
test('não sugere o que foi feito há pouco, nem com menos de 3 dias de histórico', async () => {
  await historico(['11-04', '11-11']);
  assert.equal(await sugerir(sp('12-07T08:00')), null);
  await historico(['11-18', '12-06']);
  assert.equal(await sugerir(sp('12-08T08:00')), null);
  const runs = await t.q('select fired from private.suggestion_runs order by local_date');
  assert.deepEqual(runs.map((x) => x.fired), [false, false]);
  assert.equal(await t.one('select used from private.suggestion_weeks'), 0);
});
test('a chance cai com as tarefas do dia e com a cota que sobra', async () => {
  await historico();
  for (let i = 0; i < 3; i++) await criar({ title: `Outra ${i}`, words: { objetos: ['lixo'], verbo: null, mods: [] }, type: 'limpeza', now: sp('12-06T07:00'), dl: sp('12-06T22:00') });
  // Domingo: cota 3, 7 dias pela frente, 3 tarefas hoje: 0,7³ x 3/7.
  assert.equal(await sugerir(sp('12-06T08:00'), [0.99, 0.2, 0.5, 0.5]), null);
  const [r] = await t.q('select tasks_today, chance from private.suggestion_runs');
  assert.equal(r.tasks_today, 3);
  assert.ok(Math.abs(r.chance - 0.343 * 3 / 7) < 1e-9, `${r.chance}`);
});
test('a cota da semana vai de 1 a 3 e, gasta, não sugere mais', async () => {
  await historico();
  await sugerir(sp('12-07T08:00'), [0, 0, 0.5, 0.5]);
  assert.equal(await t.one('select quota from private.suggestion_weeks'), 1);
  await t.q("update tasks set status='concluida', closed_at=$1 where origin='bonus'", [sp('12-07T09:00')]);
  await t.q("update tasks set starts_at = starts_at - interval '30 days' where origin='bonus'");
  assert.equal(await sugerir(sp('12-09T08:00'), [0, 0, 0.5, 0.5]), null);
  assert.equal(Number(await t.one("select chance from private.suggestion_runs where local_date='2026-12-09'")), 0);
});
test('a rodada só acontece de manhã, uma vez por dia, em grupo com 3 semanas', async () => {
  await historico();
  await t.q('update groups set suggestions = true');
  const rodar = (s) => t.one('select private.process_suggestions($1)', [sp(s)]);
  await rodar('12-07T06:59'); await rodar('12-07T11:00');
  assert.equal(await t.one('select count(*) from private.suggestion_runs'), 0);
  await rodar('12-07T07:00'); await rodar('12-07T08:00');
  assert.equal(await t.one('select count(*) from private.suggestion_runs'), 1);
  await t.q("update groups set created_at = '2026-11-30'");
  await rodar('12-08T08:00');
  assert.equal(await t.one('select count(*) from private.suggestion_runs'), 1);
});
test('Bônus que zera não dá prejuízo nem aviso de perda', async () => {
  await historico();
  await sugerir(sp('12-07T08:00'));
  const antes = await t.one('select negative from karma_balances where user_id=$1', [ana]);
  await t.q('delete from notification_outbox');
  await t.q('select private.process_expirations($1)', [sp('12-08T00:00')]);
  assert.equal(await t.one("select status from tasks where origin='bonus'"), 'perdida');
  assert.equal(await t.one('select negative from karma_balances where user_id=$1', [ana]), antes);
  assert.equal(await t.one("select count(*) from notification_outbox where kind='tarefa_perdida'"), 0);
});
test('qualquer membro dispensa uma Bônus, e ela some das sugestões por 28 dias', async () => {
  await historico();
  const id = await sugerir(sp('12-07T08:00'));
  await fails(t.rpc(cris, 'dismiss_bonus', id), 'nao_membro');
  await t.rpc(beto, 'dismiss_bonus', id);
  assert.equal(await t.one('select status from tasks where id=$1', [id]), 'cancelada');
  await fails(t.rpc(beto, 'dismiss_bonus', id), 'tarefa_indisponivel');
  await fails(t.rpc(beto, 'dismiss_bonus', await criar({ now: sp('12-07T09:00') })), 'tarefa_indisponivel');
  assert.equal(await t.one("select count(*) from private.suggestion_candidates($1,$2)", [g, sp('12-30T08:00')]), 0);
});
test('qualquer membro liga e desliga, e desligar cancela as Bônus abertas', async () => {
  await historico();
  await sugerir(sp('12-07T08:00'));
  await fails(t.rpc(cris, 'set_suggestions', g, false), 'nao_membro');
  await t.rpc(beto, 'set_suggestions', g, false);
  assert.deepEqual([await t.one('select suggestions from groups'), await t.one("select status from tasks where origin='bonus'")], [false, 'cancelada']);
  assert.equal(await t.one("select count(*) from tasks where origin='pessoa' and status='cancelada'"), 0);
  await t.rpc(ana, 'set_suggestions', g, true);
  assert.equal(await t.one('select suggestions from groups'), true);
});
test('placar da temporada: conta só o mês, só o grupo, ganhos das conclusões e perdas', async () => {
  await concluir(await criar({ now: sp('11-30T10:00') }), sp('11-30T11:00')); // temporada de novembro
  await concluir(await criar({ now: sp('12-01T10:00') }), sp('12-01T11:00'));
  await t.one('select private.complete_task_at($1,$2,$3,$4)', [beto, await criar({ now: sp('12-02T10:00') }), sp('12-02T11:00'), [beto]]);
  await criar({ now: sp('12-02T10:00'), dl: sp('12-02T12:00') });
  await t.q('select private.process_expirations($1)', [sp('12-02T13:00')]);
  const p = await t.one('select private.season_board_at($1,$2,$3)', [ana, g, sp('12-15T10:00')]);
  assert.equal(p.month, '2026-12-01');
  assert.equal(new Date(p.ends_at).toISOString(), sp('01-01T00:00').replace('2026-01', '2027-01'));
  const linha = (u) => p.board.find((x) => x.user_id === u);
  assert.ok(linha(ana).positive > 0 && linha(beto).positive > 0);
  assert.ok(linha(ana).negative > 0 && linha(beto).negative > 0);
  const nov = await t.one("select private.season_board_at($1,$2,$3,'2026-11-01')", [ana, g, sp('12-15T10:00')]);
  assert.equal(nov.board.find((x) => x.user_id === beto).positive, 0);
  await fails(t.rpc(cris, 'season_board', g, null), 'nao_membro');
  assert.equal((await t.rpc(beto, 'season_board', g, null)).board.length, 2);
});
