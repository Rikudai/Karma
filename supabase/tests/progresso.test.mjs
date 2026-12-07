// Migração 19: progresso de cada título, para o anel em pedaços ao redor da medalha.
import { test, before, after, beforeEach, afterEach } from 'node:test';
import assert from 'node:assert/strict';
import { startDb, fails } from './harness.mjs';
let db, t, ana, beto;
const T0 = '2026-12-01T15:00:00Z'; // terça, meio-dia em São Paulo
before(async () => { db = await startDb(); });
after(() => db.stop());
beforeEach(async () => {
  t = await db.fresh();
  ana = await t.newUser('ana@x.com'); beto = await t.newUser('beto@x.com');
});
afterEach(() => t.close());
const fez = (n, { quando = '2026-12-01T12:00', type = 'outros', points = 20, awarded = 20, u = ana } = {}) => t.q(`insert into completions
  (user_id,title,type,points,awarded,completed_at,local_date)
  select $1,'x',$2,$3,$4,$5::timestamp at time zone 'America/Sao_Paulo',$5::date from generate_series(1,$6)`, [u, type, points, awarded, quando, n]);
const dias = async (n, fim = '2026-12-01') => {
  for (let i = 0; i < n; i++) await fez(1, { quando: new Date(Date.parse(fim) - i * 86400000).toISOString().slice(0, 10) + 'T12:00' });
};
const progresso = async (u = ana, now = T0) => Object.fromEntries((await t.q('select * from private.title_progress($1,$2)', [u, now]))
  .map((r) => [r.slug, [r.current, r.goal]]));

test('um por título, na ordem, e conta nova começa vazia', async () => {
  const rows = await t.q('select * from private.title_progress($1,$2)', [ana, T0]);
  assert.equal(rows.length, await t.one('select count(*) from titles'));
  assert.deepEqual(rows.map((r) => r.slug), (await t.q('select slug from titles order by sort')).map((r) => r.slug));
  assert.ok(rows.every((r) => r.current === 0 && r.goal > 0));
});
test('contagens por tipo, total e pontos', async () => {
  await fez(4, { type: 'cozinha' }); await fez(3, { type: 'limpeza', points: 10, awarded: 1 });
  const p = await progresso();
  assert.deepEqual(p.chef_casa, [4, 11]);
  assert.deepEqual(p.mestre_limpeza, [3, 11]);
  assert.deepEqual(p.cem, [7, 100]);
  assert.deepEqual(p.primeira, [1, 1]);
  assert.deepEqual(p.meio_caminho, [83, 500]);
  assert.deepEqual(p.migalhas, [3, 3]);
  assert.deepEqual(p.de_grao, [3, 20]);
});
test('nunca passa da meta', async () => {
  await fez(20, { type: 'cozinha' });
  assert.deepEqual((await progresso()).chef_casa, [11, 11]);
});
test('sim ou não vale um pedaço', async () => {
  await fez(1, { points: 79 });
  let p = await progresso();
  assert.deepEqual(p.peso_pesado, [0, 1]); assert.deepEqual(p.fundo_poco, [0, 1]); assert.deepEqual(p.ja_vou, [0, 1]);
  await fez(1, { points: 80 });
  p = await progresso();
  assert.deepEqual(p.peso_pesado, [1, 1]); assert.deepEqual(p.doze_trabalhos, [1, 12]);
});
test('sequência viva termina hoje ou ontem', async () => {
  await dias(5);
  assert.deepEqual((await progresso()).semana_perfeita, [5, 7]);
  assert.deepEqual((await progresso(ana, '2026-12-02T15:00:00Z')).semana_perfeita, [5, 7], 'ontem ainda conta');
  assert.deepEqual((await progresso(ana, '2026-12-03T15:00:00Z')).semana_perfeita, [0, 7], 'pulou um dia, zerou');
});
test('sequência conta só a ilha atual', async () => {
  await dias(3, '2026-11-25'); await dias(2);
  const p = await progresso();
  assert.deepEqual(p.semana_perfeita, [2, 7]);
  assert.deepEqual(p.mes_sem_falhar, [2, 30]);
});
test('dia conta só hoje', async () => {
  await fez(4, { quando: '2026-11-30T12:00' }); await fez(2);
  assert.deepEqual((await progresso()).maratonista, [2, 5]);
});
test('cada tipo usa o tipo mais fraco', async () => {
  const tipos = ['limpeza','cozinha','lavanderia','compras','organizacao','manutencao','animais','familia','financas','saude','estudo'];
  for (const type of tipos) await fez(5, { type });
  assert.deepEqual((await progresso()).dominio_total, [0, 30], 'falta um tipo');
  await fez(2, { type: 'outros' });
  assert.deepEqual((await progresso()).dominio_total, [2, 30]);
});
test('título ganho vem cheio, mesmo se a contagem de hoje caiu', async () => {
  await fez(5); await t.one('select private.unlock_titles($1,$2)', [ana, T0]);
  assert.deepEqual((await progresso(ana, '2026-12-05T15:00:00Z')).maratonista, [5, 5]);
});
test('karma perfeito conta o positivo só sem negativo', async () => {
  await t.q('update karma_balances set positive=320.6, negative=0 where user_id=$1', [ana]);
  assert.deepEqual((await progresso()).intocavel, [320, 1500]);
  await t.q('update karma_balances set negative=1 where user_id=$1', [ana]);
  assert.deepEqual((await progresso()).intocavel, [0, 1500]);
});
test('cada um vê só o próprio progresso', async () => {
  await fez(3, { type: 'cozinha', u: beto });
  const meu = await t.run(ana, 'select * from my_title_progress()');
  assert.equal(meu.find((r) => r.slug === 'chef_casa').current, 0);
  const dele = await t.run(beto, 'select * from my_title_progress()');
  assert.equal(dele.find((r) => r.slug === 'chef_casa').current, 3);
  await fails(t.run(ana, 'select * from private.title_progress($1,now())', [beto]), 'permission denied');
  await fails(t.run(null, 'select * from my_title_progress()'), 'nao_autenticado');
});
