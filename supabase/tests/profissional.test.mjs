// Migração 21: Profissional entra com 550 e só cai abaixo de 500.
import { test, before, after, beforeEach, afterEach } from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { startDb } from './harness.mjs';
let db, t, ana;
const T0 = '2026-12-13T12:00:00Z';
let n = 0;
before(async () => { db = await startDb(); });
after(() => db.stop());
beforeEach(async () => { t = await db.fresh(); ana = await t.newUser('ana@x.com'); await t.q('delete from notification_outbox'); });
afterEach(() => t.close());

const cat = (net, prev) => t.one('select private.category($1::numeric, $2::text)', [net, prev]);
const por = (p, neg, c) => t.q('update karma_balances set positive=$2, negative=$3, category=$4 where user_id=$1', [ana, p, neg, c]);
// Kinds válidos em karma_events: conclusao, perda, dia. Ganho entra como conclusao e perda como perda (como em tarefas.test.mjs).
const mudar = (pos, neg = 0) => t.one('select private.apply_karma($1,$2,$3,$4,null,$5,$6)',
  [ana, pos > 0 ? 'conclusao' : 'perda', pos, neg, `teste:${++n}`, T0]);
const nivel = () => t.one('select category from karma_balances where user_id=$1', [ana]);
const avisos = async () => (await t.q("select payload from notification_outbox where kind='categoria' order by id")).map((a) => `${a.payload.from}>${a.payload.to}`);

test('sem memória: Profissional a partir de 550', async () => {
  for (const [net, c] of [[550, 'profissional'], [549.99, 'gente_boa'], [500, 'gente_boa'], [1500, 'profissional'], [300.01, 'gente_boa']])
    assert.equal(await t.one('select private.category($1::numeric)', [net]), c, String(net));
});

test('com memória: quem é Profissional só cai abaixo de 500', async () => {
  for (const [net, prev, c] of [
    [549, 'profissional', 'profissional'], [500, 'profissional', 'profissional'], [499.99, 'profissional', 'gente_boa'],
    [250, 'profissional', 'indiferente'], [-700, 'profissional', 'desleixado'],
    [549.99, 'gente_boa', 'gente_boa'], [500, 'gente_boa', 'gente_boa'], [550, 'gente_boa', 'profissional'],
    [549.99, 'indiferente', 'gente_boa'], [549.99, null, 'gente_boa'], [550, null, 'profissional']])
    assert.equal(await cat(net, prev), c, `${net} vindo de ${prev}`);
});

test('subindo: 549 não entra, 550 entra', async () => {
  await por(540, 0, 'gente_boa');
  await mudar(9);
  assert.equal(await nivel(), 'gente_boa');
  await mudar(1);
  assert.equal(await nivel(), 'profissional');
  assert.deepEqual(await avisos(), ['gente_boa>profissional']);
});

test('descendo: continua em 549 e em 500, cai abaixo de 500', async () => {
  await por(560, 0, 'profissional');
  await mudar(-11);
  assert.equal(await nivel(), 'profissional', '549');
  await mudar(0, 49);
  assert.equal(await nivel(), 'profissional', '500 pelo karma negativo');
  assert.deepEqual(await avisos(), []);
  await mudar(-0.01);
  assert.equal(await nivel(), 'gente_boa', '499,99');
  assert.deepEqual(await avisos(), ['profissional>gente_boa']);
  // Depois de cair, precisa voltar a 550.
  await mudar(50);
  assert.equal(await nivel(), 'gente_boa', '549,99 depois de cair');
  await mudar(0.01);
  assert.equal(await nivel(), 'profissional', '550 de novo');
});

test('a migração reclassifica quem já tem 550 ou mais e deixa 500 a 549 como Gente Boa', async () => {
  const arquivo = path.join(path.dirname(fileURLToPath(import.meta.url)), '..', 'migrations', '20261213000021_profissional_550.sql');
  const update = fs.readFileSync(arquivo, 'utf8').match(/^update public\.karma_balances[\s\S]*?;$/m)[0];
  const beto = await t.newUser('beto@x.com'), cris = await t.newUser('cris@x.com'), davi = await t.newUser('davi@x.com');
  // Como a regra antiga deixou: Profissional só acima de 1000.
  for (const [u, p, neg, c] of [[ana, 700, 0, 'gente_boa'], [beto, 520, 0, 'gente_boa'], [cris, 1200, 100, 'profissional'], [davi, 0, 700, 'desleixado']])
    await t.q('update karma_balances set positive=$2, negative=$3, category=$4 where user_id=$1', [u, p, neg, c]);
  await t.q(update);
  const r = Object.fromEntries((await t.q('select user_id, category from karma_balances')).map((x) => [x.user_id, x.category]));
  assert.deepEqual([r[ana], r[beto], r[cris], r[davi]], ['profissional', 'gente_boa', 'profissional', 'desleixado']);
  assert.deepEqual(await avisos(), [], 'sem aviso na reclassificação');
});
