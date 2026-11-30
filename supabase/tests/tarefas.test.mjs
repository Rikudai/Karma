import { test, before, after, beforeEach, afterEach } from 'node:test';
import assert from 'node:assert/strict';
import { startDb, fails } from './harness.mjs';
let db, t, ana, beto, cris, g, lista;
const T0 = '2026-12-01T12:00:00Z';
const at = (min, sec = 0) => new Date(Date.parse(T0) + (min * 60 + sec) * 1000).toISOString();
before(async () => { db = await startDb(); });
after(() => db.stop());
beforeEach(async () => {
  t = await db.fresh();
  ana = await t.newUser('ana@x.com'); beto = await t.newUser('beto@x.com'); cris = await t.newUser('cris@x.com');
  g = await t.rpc(ana, 'create_group', 'Nós');
  await t.rpc(beto, 'accept_invite', await t.rpc(ana, 'invite_member', g, 'beto@x.com'));
  lista = await t.one('select id from task_lists where group_id=$1', [g]);
  await t.q('delete from notification_outbox');
});
afterEach(() => t.close());

const criar = ({ u = ana, title = 'Lavar a louça', type = 'limpeza', e = 2, d = 3, un = 3, dl = null, now = T0, dono = u } = {}) =>
  t.one('select private.create_task_at($1,$2,$3,$4,$5,$6,$7,$8,$9,$10,null,null,$11)', [u, lista, title, type, e, d, un, 'regras', dl, now, dono]);
const concluir = (u, id, now = at(1)) => t.one('select private.complete_task_at($1,$2,$3)', [u, id, now]);
const cancelar = (u, id, now) => t.one('select private.cancel_task_at($1,$2,$3)', [u, id, now]);
const saldo = async (u) => { const [b] = await t.q('select positive, negative, category from karma_balances where user_id=$1', [u]); return [b.positive, b.negative, b.category]; };
const por = (u, p, n) => t.q('update karma_balances set positive=$2, negative=$3, category=private.category($2::numeric-$3::numeric) where user_id=$1', [u, p, n]);
const avisos = (kind) => t.q('select user_id, payload, silent from notification_outbox where kind=$1 order by id', [kind]);

test('criar grava pontos do servidor, membros e avisa os outros', async () => {
  const id = await criar();
  const [k] = await t.q('select points, status, group_id from tasks where id=$1', [id]);
  assert.deepEqual(k, { points: 20, status: 'aberta', group_id: g });
  assert.equal(await t.one('select count(*) from task_members where task_id=$1', [id]), 2);
  const a = await avisos('tarefa_nova');
  assert.deepEqual(a.map((x) => x.user_id), [beto]);
  assert.deepEqual([a[0].payload.title, a[0].payload.points, a[0].payload.group], ['Lavar a louça', 20, 'Nós']);
});
test('RPC create_task usa a pessoa logada', async () => {
  const id = await t.rpc(beto, 'create_task', lista, 'x', 'limpeza', 2, 3, 3, 'litert', null);
  assert.equal(await t.one('select created_by from tasks where id=$1', [id]), beto);
  await fails(t.rpc(cris, 'create_task', lista, 'x', 'limpeza', 2, 3, 3, 'litert', null), 'nao_membro');
  await fails(t.rpc(cris, 'create_task', '00000000-0000-0000-0000-000000000000', 'x', 'limpeza', 2, 3, 3, 'litert', null), 'nao_membro');
});
test('prazos, notas e títulos inválidos', async () => {
  for (const m of [59, 31 * 1440, -5, 0]) await fails(criar({ dl: at(m) }), 'prazo_invalido');
  await criar({ dl: at(60) }); await criar({ dl: at(30 * 1440) });
  await criar({ dl: at(59, 45) }); // folga de rede de 30 s
  await fails(criar({ dl: 'infinity' }), 'prazo_invalido');
  for (const o of [{ e: 0 }, { e: 6 }, { d: 0 }, { un: 9 }, { e: null }, { type: 'voar' }, { type: null }]) await fails(criar(o), 'notas_invalidas');
  for (const title of ['', '   ', ' \n\t ', 'x'.repeat(121), null]) await fails(criar({ title }), 'titulo_invalido');
  const id = await criar({ title: '  "Lavar" a \'louça\' 🧽; drop table tasks--  ' });
  assert.equal(await t.one('select title from tasks where id=$1', [id]), '"Lavar" a \'louça\' 🧽; drop table tasks--');
});
test('metade do prazo vale metade e o negativo cai 5%', async () => {
  await por(ana, 0, 200);
  const r = await concluir(ana, await criar({ dl: at(120) }), at(60));
  assert.deepEqual([r.awarded, r.positive, r.negative, r.category], [10, 10, 190, 'amador']);
  assert.deepEqual(await saldo(ana), [10, 190, 'amador']);
  const [c] = await t.q('select user_id, title, type, points, awarded, completed_at, local_date from completions');
  assert.deepEqual([c.user_id, c.title, c.points, c.awarded, c.completed_at.toISOString(), c.local_date],
    [ana, 'Lavar a louça', 20, 10, at(60), '2026-12-01']);
  assert.deepEqual((await avisos('tarefa_concluida')).map((x) => x.user_id), [beto]);
});
test('negativo minúsculo chega a zero', async () => {
  await por(ana, 0, 0.01); await concluir(ana, await criar());
  assert.deepEqual((await saldo(ana)).slice(0, 2), [20, 0]);
});
test('teto de 1500 registra o ganho real', async () => {
  await por(ana, 1495, 0); await concluir(ana, await criar());
  assert.equal((await saldo(ana))[0], 1500);
  assert.equal(await t.one('select delta_positive from karma_events'), 5);
});
test('data local da conclusão segue o fuso da pessoa', async () => {
  await t.rpc(ana, 'update_profile', 'Ana', 'Asia/Tokyo', '22:00', '07:00');
  await concluir(ana, await criar({ now: '2026-12-01T16:00Z' }), '2026-12-01T16:30Z');
  assert.equal(await t.one('select local_date from completions'), '2026-12-02');
});
test('duas pessoas ao mesmo tempo: só uma ganha', async () => {
  for (let i = 0; i < 8; i++) {
    const id = await criar();
    const [a, b] = [await t.connect(), await t.connect()];
    await t.as(a, ana); await t.as(b, beto);
    const r = await Promise.allSettled([a, b].map((c) => c.query('select complete_task($1)', [id])));
    assert.equal(r.filter((x) => x.status === 'fulfilled').length, 1);
    assert.match(r.find((x) => x.status === 'rejected').reason.message, /tarefa_indisponivel/);
    assert.equal(await t.one('select count(*) from completions where task_id=$1', [id]), 1);
    assert.equal(await t.one('select count(*) from karma_events where task_id=$1', [id]), 1);
  }
});
test('no segundo do prazo ou depois não vale, mesmo ainda aberta', async () => {
  const id = await criar({ dl: at(60) });
  await fails(concluir(ana, id, at(60)), 'tarefa_indisponivel');
  await fails(concluir(ana, id, at(100)), 'tarefa_indisponivel');
  assert.equal((await concluir(ana, id, at(59, 59))).awarded, 1);
});
test('de fora, inexistente, repetida', async () => {
  const id = await criar();
  await fails(concluir(cris, id), 'nao_membro');
  await fails(concluir(ana, '00000000-0000-0000-0000-000000000000'), 'nao_membro');
  await concluir(ana, id);
  await fails(concluir(ana, id), 'tarefa_indisponivel');
  await fails(cancelar(ana, id, at(2)), 'tarefa_indisponivel');
});
test('quem saiu do grupo não conclui nem cancela', async () => {
  const id = await criar({ u: beto });
  await t.rpc(beto, 'leave_group', g);
  await fails(concluir(beto, id), 'nao_membro');
  await fails(cancelar(beto, id, at(1)), 'nao_membro');
});
test('cancelar', async () => {
  const p = await criar({ dl: at(120) });
  await fails(cancelar(beto, p, at(1)), 'nao_membro');
  await fails(cancelar(ana, p, at(10, 1)), 'cancelamento_expirado');
  await cancelar(ana, p, at(9, 59));
  await fails(concluir(ana, p, at(10)), 'tarefa_indisponivel');
  await cancelar(ana, await criar(), at(60 * 24 * 90));
  assert.equal(await t.one('select count(*) from karma_events'), 0);
});
test('mudar de categoria avisa a pessoa', async () => {
  await por(ana, 290, 0); await concluir(ana, await criar());
  const a = await avisos('categoria');
  assert.deepEqual([a[0].user_id, a[0].payload.from, a[0].payload.to], [ana, 'indiferente', 'gente_boa']);
});

const fez = (u, n, { type = 'limpeza', dia = '2026-11-01', awarded = 5 } = {}) => t.q(`insert into completions
  (user_id,title,type,points,awarded,completed_at,local_date) select $1,'x',$2,20,$5,$4::date,$4::date from generate_series(1,$3)`, [u, type, n, dia, awarded]);
const tem = async (u, s) => (await t.one('select count(*) from user_titles where user_id=$1 and slug=$2', [u, s])) === 1;

test('Mestre da limpeza só na 11ª, uma vez, com aviso', async () => {
  await fez(ana, 9);
  await concluir(ana, await criar()); assert.equal(await tem(ana, 'mestre_limpeza'), false);
  const r = await concluir(ana, await criar()); assert.equal(await tem(ana, 'mestre_limpeza'), true);
  assert.ok(r.new_titles.includes('mestre_limpeza'));
  assert.ok(!(await concluir(ana, await criar())).new_titles.includes('mestre_limpeza'));
  assert.equal((await avisos('titulo')).filter((x) => x.payload.slug === 'mestre_limpeza').length, 1);
  assert.equal(await tem(beto, 'mestre_limpeza'), false);
});
test('cada tipo tem o seu título', async () => {
  for (const { slug, type } of await t.q("select slug, type from titles where rule='tipo' and threshold=11")) {
    await fez(beto, 10, { type }); await concluir(beto, await criar({ type }));
    assert.equal(await tem(beto, slug), true, slug);
  }
});
test('primeira e centésima', async () => {
  await concluir(ana, await criar()); assert.equal(await tem(ana, 'primeira'), true);
  await fez(ana, 97, { type: 'outros' });
  await concluir(ana, await criar()); assert.equal(await tem(ana, 'cem'), false);
  await concluir(ana, await criar()); assert.equal(await tem(ana, 'cem'), true);
});
test('cinco no dia', async () => {
  for (let i = 0; i < 4; i++) await concluir(ana, await criar());
  assert.equal(await tem(ana, 'maratonista'), false);
  await concluir(ana, await criar()); assert.equal(await tem(ana, 'maratonista'), true);
});
test('sete dias seguidos', async () => {
  for (const dia of ['2026-11-24', '2026-11-26', '2026-11-27', '2026-11-28', '2026-11-29', '2026-11-30']) await fez(ana, 2, { dia });
  await concluir(ana, await criar()); assert.equal(await tem(ana, 'semana_perfeita'), false);
  await fez(ana, 1, { dia: '2026-11-25' });
  await concluir(ana, await criar()); assert.equal(await tem(ana, 'semana_perfeita'), true);
});
test('no último minuto', async () => {
  await concluir(ana, await criar()); // sem prazo não conta
  await concluir(ana, await criar({ dl: at(100) }), at(95)); assert.equal(await tem(ana, 'ultimo_minuto'), false);
  await concluir(ana, await criar({ dl: at(100) }), at(95, 1)); assert.equal(await tem(ana, 'ultimo_minuto'), true);
});
test('peso pesado', async () => {
  await concluir(ana, await criar({ e: 4, d: 5, un: 4 })); assert.equal(await tem(ana, 'peso_pesado'), false);
  await concluir(ana, await criar({ e: 5, d: 5, un: 4 })); assert.equal(await tem(ana, 'peso_pesado'), true);
});
test('500 e 5000 pontos ganhos', async () => {
  await fez(ana, 4, { awarded: 100 }); await fez(ana, 1, { awarded: 79 });
  await concluir(ana, await criar()); assert.equal(await tem(ana, 'meio_caminho'), false);
  await concluir(ana, await criar()); assert.equal(await tem(ana, 'meio_caminho'), true);
  await fez(ana, 45, { awarded: 100 });
  await concluir(ana, await criar()); assert.equal(await tem(ana, 'lenda'), true);
});
test('volta por cima: de desleixado a gente boa', async () => {
  await por(ana, 290, 0); await concluir(ana, await criar()); assert.equal(await tem(ana, 'volta_por_cima'), false);
  await por(ana, 0, 590);
  await t.one("select private.apply_karma($1,'perda',0,20,null,'k1',$2)", [ana, T0]);
  assert.equal((await saldo(ana))[2], 'desleixado');
  await por(ana, 295, 0); await concluir(ana, await criar());
  assert.equal(await tem(ana, 'volta_por_cima'), true);
});
test('apply_karma não repete a mesma chave', async () => {
  const f = () => t.one("select private.apply_karma($1,'perda',0,20,null,'mesma',$2)", [ana, T0]);
  assert.equal(await f(), true); assert.equal(await f(), false);
  assert.equal((await saldo(ana))[1], 20);
});
test('título ativo', async () => {
  await fails(t.rpc(ana, 'set_active_title', 'lenda', false), 'titulo_bloqueado');
  await fails(t.rpc(ana, 'set_active_title', 'nao_existe', false), 'titulo_bloqueado');
  await concluir(ana, await criar());
  await t.rpc(ana, 'set_active_title', 'primeira', true);
  assert.deepEqual((await t.q('select active_title, active_title_alt from profiles where id=$1', [ana]))[0], { active_title: 'primeira', active_title_alt: true });
  await t.rpc(ana, 'set_active_title', null, false);
  assert.equal(await t.one('select active_title from profiles where id=$1', [ana]), null);
});
test('realizadas sobrevivem à exclusão do grupo, e só a dona vê depois', async () => {
  await concluir(ana, await criar());
  assert.equal((await t.run(beto, 'select title from completions')).length, 1);
  await t.rpc(ana, 'delete_group', g);
  assert.deepEqual(await t.run(ana, 'select title from completions'), [{ title: 'Lavar a louça' }]);
  assert.equal((await t.run(beto, 'select title from completions')).length, 0);
});
