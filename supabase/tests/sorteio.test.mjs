// Migrações 15 e 16: banco de palavras, sorteio no servidor, valor oculto e multiplicador.
import { test, before, after, beforeEach, afterEach } from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { startDb, fails } from './harness.mjs';

const vetores = JSON.parse(fs.readFileSync(path.join(path.dirname(fileURLToPath(import.meta.url)),
  '..', '..', 'docs', 'catalogo', 'vetores.json'), 'utf8'));
let db, t, ana, beto, g, lista;
const T0 = '2026-12-01T12:00:00Z';
const at = (min) => new Date(Date.parse(T0) + min * 60000).toISOString();
before(async () => { db = await startDb(); });
after(() => db.stop());
beforeEach(async () => {
  t = await db.fresh();
  ana = await t.newUser('ana@x.com'); beto = await t.newUser('beto@x.com');
  g = await t.rpc(ana, 'create_group', 'Nós');
  await t.rpc(beto, 'accept_invite', await t.rpc(ana, 'invite_member', g, 'beto@x.com'));
  lista = await t.one('select id from task_lists where group_id=$1', [g]);
  await t.q('delete from notification_outbox');
});
afterEach(() => t.close());

const LIXO = { objetos: ['lixo'], verbo: 'tirar', mods: [] };
const NADA = { objetos: [], verbo: null, mods: [] };
// r = [valor, evento, multiplicador]: evento < 0,05 é oculto; de 0,05 a 0,15, multiplicador.
const criar = ({ words = LIXO, type = 'limpeza', r = [0.5, 0.5, 0.5], now = T0, dl = at(24 * 60), title = 'Retirar o lixo', origin = 'pessoa' } = {}) =>
  t.one(`select private.create_task_at($1,$2,$3,$4,3,3,3,'palavras',$5,$6,null,null,null,$7,$8,$9)`,
    [ana, lista, title, type, dl, now, words, origin, r]);
const tarefa = async (id) => (await t.q('select * from tasks where id=$1', [id]))[0];
const concluir = (id, now = at(1), quem = [ana]) => t.one('select private.complete_task_at($1,$2,$3,$4)', [ana, id, now, quem]);

test('a faixa do servidor é a mesma do lexico.py em todos os vetores', async () => {
  for (const v of vetores) {
    const [r] = await t.q('select lo, hi, engine from private.word_range($1,$2)', [v.tipo, v.receita]);
    assert.deepEqual([r.lo, r.hi, r.engine], [...v.faixa, v.motor], v.frase);
  }
});
test('retirar o lixo sorteia de 5 a 60, e o sorteio de verdade varia', async () => {
  const [r] = await t.q('select lo, hi, engine, key from private.word_range($1,$2)', ['limpeza', LIXO]);
  assert.deepEqual([r.lo, r.hi, r.engine, r.key], [5, 60, 'palavras', 'lixo']);
  const vistos = new Set();
  for (let i = 0; i < 120; i++) {
    const id = await t.rpc(ana, 'create_task', lista, 'Retirar o lixo', 'limpeza', 3, 3, 3, 'palavras', null, null, LIXO);
    const k = await tarefa(id);
    const real = k.hidden ? await t.one('select points from private.hidden_points where task_id=$1', [id]) : k.points;
    assert.ok(real >= 5 && real <= 60, `${real}`);
    assert.deepEqual([k.points_min, k.points_max, k.engine, k.word_key], [5, 60, 'palavras', 'lixo']);
    vistos.add(real);
  }
  assert.ok(vistos.size > 25, `${vistos.size}`);
});
test('os extremos do sorteio são o mínimo e o máximo da faixa', async () => {
  assert.equal((await tarefa(await criar({ r: [0, 0.5, 0] }))).points, 5);
  assert.equal((await tarefa(await criar({ r: [0.9999999, 0.5, 0] }))).points, 60);
});
test('frase sem palavra conhecida sorteia de 1 a 100', async () => {
  const id = await criar({ words: NADA, type: 'outros', title: 'xyzzy', r: [0, 0.5, 0] });
  const k = await tarefa(id);
  assert.deepEqual([k.points, k.points_min, k.points_max, k.engine, k.word_key], [1, 1, 100, 'sorte', 'xyzzy']);
  assert.equal((await tarefa(await criar({ words: NADA, type: 'outros', title: 'y', r: [0.9999999, 0.5, 0] }))).points, 100);
});
test('só adjetivo vale de 5 a 40 com os adjetivos aplicados', async () => {
  const [r] = await t.q('select lo, hi from private.word_range($1,$2)', ['outros', { objetos: [], verbo: null, mods: [{ id: 'pesado', grau: 1.5 }] }]);
  assert.deepEqual([r.lo, r.hi], [20, 55]);
});
test('palavra que não existe, grau estranho e adjetivo de outra categoria são recusados', async () => {
  for (const w of [{ objetos: ['nao_existe'] }, { objetos: [], verbo: 'voar_baixo' }, { objetos: ['lixo'], mods: [{ id: 'pesado', grau: 3 }] },
    { objetos: ['lixo'], mods: [{ id: 'x' }] }, { objetos: ['lixo'], mods: [{ id: 'pesado', grau: 'a' }] }, { objetos: ['a', 'b', 'c', 'd'] },
    '[]', '"lixo"', { objetos: 'lixo' }]) {
    await fails(criar({ words: w }), 'palavras_invalidas');
  }
  await fails(criar({ words: { objetos: ['lixo'], mods: [{ id: 'online', grau: 1 }] } }), 'palavras_invalidas');
});
test('valor oculto: a tarefa mostra o piso, o valor fica no esquema privado e o aviso não conta', async () => {
  const id = await criar({ r: [0.5, 0.02, 0] });
  const k = await tarefa(id);
  assert.deepEqual([k.hidden, k.points, k.multiplier, k.revealed], [true, 5, 1, null]);
  assert.equal(await t.one('select points from private.hidden_points where task_id=$1', [id]), 33);
  await fails(t.run(beto, 'select * from private.hidden_points'), 'permission denied');
  const [a] = await t.q("select payload from notification_outbox where kind='tarefa_nova'");
  assert.deepEqual([a.payload.points, a.payload.hidden], [5, true]);
});
test('ao concluir, a oculta paga o valor real e revela', async () => {
  const id = await criar({ r: [0.5, 0.02, 0], dl: null });
  const r = await concluir(id);
  assert.deepEqual([r.total, r.points, r.hidden], [33, 33, true]);
  assert.equal((await tarefa(id)).revealed, 33);
});
test('ao perder, a oculta cobra só o piso da faixa e revela', async () => {
  const id = await criar({ r: [0.5, 0.02, 0] });
  await t.q('select private.process_expirations($1)', [at(24 * 60)]);
  assert.equal(await t.one('select negative from karma_balances where user_id=$1', [ana]), 2.5); // piso 5, dividido por dois
  assert.equal((await tarefa(id)).revealed, 33);
});
test('multiplicador x1,5, x2 e x3 pelos pesos, e paga multiplicado', async () => {
  const esperado = [[0.5, 1.5], [0.7, 2], [0.95, 3]];
  for (const [r3, m] of esperado) {
    const id = await criar({ r: [0.5, 0.10, r3], dl: null });
    assert.deepEqual([(await tarefa(id)).multiplier, (await tarefa(id)).hidden], [m, false]);
    assert.equal((await concluir(id)).total, Math.floor(33 * m + 0.5));
  }
  assert.equal((await tarefa(await criar({ r: [0.5, 0.15, 0] }))).multiplier, 1);
  assert.equal((await tarefa(await criar({ r: [0.5, 0.0499, 0] }))).hidden, true);
  assert.equal((await tarefa(await criar({ r: [0.5, 0.05, 0] }))).hidden, false);
});
test('multiplicador acumula com o Bonus Rush, com teto de 300', async () => {
  await t.q('insert into bonus_rushes (weekend, starts_at, ends_at) values ($1,$2,$3)', ['2026-12-05', at(-60), at(600)]);
  const id = await criar({ r: [0.5, 0.10, 0.7], dl: null });
  assert.deepEqual([(await concluir(id)).total, (await concluir(await criar({ r: [0.9999999, 0.10, 0.99], dl: null }))).total], [132, 300]);
  // 300 entre duas pessoas: 150 para cada.
  const r = await concluir(await criar({ r: [0.9999999, 0.10, 0.99], dl: null }), at(1), [ana, beto]);
  assert.equal(r.awarded, 150);
});
test('cancelar e criar de novo a mesma tarefa repete o sorteio', async () => {
  const a = await criar({ r: [0.2, 0.10, 0.7], dl: at(120) });
  await t.q('select private.cancel_task_at($1,$2,$3)', [ana, a, at(2)]);
  const b = await criar({ r: [0.9, 0.9, 0.9], now: at(3), dl: at(180) });
  const [ka, kb] = [await tarefa(a), await tarefa(b)];
  assert.deepEqual([kb.points, kb.multiplier], [ka.points, ka.multiplier]);
  // Outra lista, outra tarefa ou depois de 24 h, sorteia de novo.
  const c = await criar({ r: [0.9, 0.9, 0.9], now: at(25 * 60), dl: at(26 * 60) });
  assert.notEqual((await tarefa(c)).points, ka.points);
});
test('app antigo, sem palavras: valor pela fórmula, sem sorteio', async () => {
  const id = await t.rpc(ana, 'create_task', lista, 'Louça', 'cozinha', 2, 3, 3, 'litert', null);
  const k = await tarefa(id);
  assert.deepEqual([k.points, k.points_min, k.multiplier, k.hidden, k.engine, k.word_key], [20, null, 1, false, 'litert', 'louca']);
});
test('agenda com palavras guarda a faixa e cada ocorrência sorteia', async () => {
  const sp = (s) => new Date(`${s}-03:00`).toISOString();
  const s = await t.rpc(ana, 'create_schedule', lista, 'Tirar o lixo', 'limpeza', 3, 3, 3, 'palavras', 'diaria', null, null,
    '2030-01-01', null, '08:00', 'hora', '23:59', null, null, LIXO);
  const [k] = await t.q('select points, points_min, points_max, engine, words from task_schedules where id=$1', [s]);
  assert.deepEqual([k.points, k.points_min, k.points_max, k.engine, k.words], [5, 5, 60, 'palavras', LIXO]);
  for (const d of ['01', '02', '03', '04', '05', '06']) await t.q('select private.process_schedules($1)', [sp(`2030-01-${d}T09:00:00`)]);
  const ts = await t.q('select points_min, points_max, words from tasks where schedule_id=$1', [s]);
  assert.equal(ts.length, 6);
  for (const x of ts) assert.deepEqual([x.points_min, x.points_max, x.words], [5, 60, LIXO]);
});
