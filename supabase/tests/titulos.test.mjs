// Migração 12: renomear grupo, títulos zoeiros e lendários, e quem cria não é avisado.
import { test, before, after, beforeEach, afterEach } from 'node:test';
import assert from 'node:assert/strict';
import { startDb, fails } from './harness.mjs';
let db, t, ana, beto, cris, g, lista;
const T0 = '2026-12-01T15:00:00Z'; // terça, meio-dia em São Paulo
const at = (min) => new Date(Date.parse(T0) + min * 60000).toISOString();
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
const tem = async (u, s) => (await t.one('select count(*) from user_titles where user_id=$1 and slug=$2', [u, s])) === 1;
const liberar = (u, now = T0) => t.one('select private.unlock_titles($1,$2)', [u, now]);
/** n realizadas no horário de São Paulo. */
const fez = (n, { quando = '2026-12-01T12:00', type = 'outros', points = 20, awarded = 20, resta = null, u = ana } = {}) => t.q(`insert into completions
  (user_id,title,type,points,awarded,remaining_ratio,completed_at,local_date)
  select $1,'x',$2,$3,$4,$5,$6::timestamp at time zone 'America/Sao_Paulo',$6::date from generate_series(1,$7)`, [u, type, points, awarded, resta, quando, n]);
/** Falta um: não libera. Com mais um: libera. */
const limite = async (slug, n, o) => {
  if (n > 1) { await fez(n - 1, o); await liberar(ana); assert.equal(await tem(ana, slug), false, `${slug} cedo demais`); }
  await fez(1, o); await liberar(ana); assert.equal(await tem(ana, slug), true, slug);
};

// Renomear
test('dono renomeia, com o nome limpo', async () => {
  await t.rpc(ana, 'rename_group', g, '  Nossa casa \n');
  assert.equal(await t.one('select name from groups where id=$1', [g]), 'Nossa casa');
});
test('membro, gente de fora e visitante não renomeiam', async () => {
  for (const u of [beto, cris]) await fails(t.rpc(u, 'rename_group', g, 'x'), 'nao_dono');
  await fails(t.rpc(ana, 'rename_group', '00000000-0000-0000-0000-000000000000', 'x'), 'nao_dono');
  await fails(t.rpc(ana, 'rename_group', null, 'x'), 'nao_dono');
  await fails(t.run(ana, "update groups set name='x'"), 'permission denied');
  await t.admin.query('set role anon');
  await fails(t.admin.query('select public.rename_group($1,$2)', [g, 'x']), 'permission denied');
  await t.admin.query('reset role');
  assert.equal(await t.one('select name from groups where id=$1', [g]), 'Nós');
});
test('nome inválido não passa', async () => {
  for (const n of ['', '   ', '\n\t', null, 'x'.repeat(61)]) await fails(t.rpc(ana, 'rename_group', g, n), 'nome_invalido');
  await t.rpc(ana, 'rename_group', g, 'x'.repeat(60));
});

// Catálogo
test('47 títulos, todo novo com condição escrita, e só a Lenda antiga subiu', async () => {
  assert.deepEqual(await t.q('select tier, count(*) as n from titles group by 1 order by 1'),
    [{ tier: 'comum', n: 19 }, { tier: 'lendario', n: 11 }, { tier: 'zoeiro', n: 17 }]);
  assert.equal(await t.one("select count(*) from titles where sort > 20 and hint is null"), 0);
  assert.equal(await t.one("select count(distinct sort) from titles"), 47);
  await fails(t.q("insert into titles(slug,name,rule,threshold,sort) values('x','x','inventada',1,99)"), 'titles_rule_check');
  await fails(t.q("insert into titles(slug,name,rule,threshold,sort,tier) values('x','x','total',1,99,'epico')"), 'tier');
});
test('conta nova não ganha nada de graça', async () => assert.deepEqual(await liberar(ana), []));

// Zoeiros
test('madrugada: de 0h a 4h59', async () => { await fez(5, { quando: '2026-12-01T05:00' }); await limite('coruja', 3, { quando: '2026-12-01T04:59' }); });
test('madrugada vale no fuso da pessoa', async () => {
  await t.q("update profiles set tz='Asia/Tokyo' where id=$1", [ana]); // 4h em SP = 16h em Tóquio
  await fez(5, { quando: '2026-12-01T04:00' }); await liberar(ana); assert.equal(await tem(ana, 'coruja'), false);
});
test('cedo: de 5h a 6h59', async () => {
  await fez(5, { quando: '2026-12-01T04:59' }); await fez(5, { quando: '2026-12-01T07:00' });
  await limite('galo', 5, { quando: '2026-12-01T06:59' });
});
test('sexta só com limpeza', async () => {
  await fez(9, { quando: '2026-11-27T12:00' }); await fez(9, { quando: '2026-11-28T12:00', type: 'limpeza' });
  await limite('sextou', 5, { quando: '2026-11-27T12:00', type: 'limpeza' });
});
test('domingo', async () => { await fez(20, { quando: '2026-11-28T23:59' }); await limite('domingo', 10, { quando: '2026-11-29T00:00' }); });
test('migalhas', async () => { await fez(5, { awarded: 2 }); await limite('migalhas', 3, { awarded: 1 }); });
test('de grão em grão', async () => { await fez(25, { points: 11 }); await limite('de_grao', 20, { points: 10 }); });
test('fominha e furacão contam só hoje', async () => {
  await fez(60, { quando: '2026-11-30T12:00' }); await limite('fominha', 10);
  await fez(14); await liberar(ana); assert.equal(await tem(ana, 'fora_de_si'), false);
  await fez(1); await liberar(ana); assert.equal(await tem(ana, 'fora_de_si'), true);
});
test('rapidez precisa passar de 95%', async () => {
  await fez(1, { resta: 0.95 }); await fez(1); await liberar(ana); assert.equal(await tem(ana, 'nem_esquentou'), false);
  await limite('nem_esquentou', 1, { resta: 0.951 });
});
test('já vou: menos de 1%', async () => {
  await fez(1, { resta: 0.01 }); await liberar(ana); assert.equal(await tem(ana, 'ja_vou'), false);
  await limite('ja_vou', 1, { resta: 0.0099 });
});
for (const [slug, type, n] of [['refem_louca', 'cozinha', 30], ['meia_perdida', 'lavanderia', 30], ['zelador', 'limpeza', 50],
  ['gambiarra', 'manutencao', 25], ['boletos', 'financas', 25], ['estagio_pet', 'animais', 30], ['imortal', 'limpeza', 365]])
  test(`${slug}: ${n} de ${type}`, async () => { await fez(n, { type: 'outros' }); await limite(slug, n, { type }); });

const perder = async (u, dono) => t.one('select private.lose_task_at($1,$2,$3)', [u,
  await t.one('select private.create_task_at($1,$2,$3,$4,1,1,3,$5,null,$6,null,null,$7)', [u, lista, 'x', 'limpeza', 'regras', T0, dono]), at(1)]);
test('sócio do sofá na quinta perda, na hora, com aviso e só para quem perdeu', async () => {
  for (let i = 0; i < 4; i++) await perder(beto, ana);
  assert.equal(await tem(ana, 'socio_sofa'), false);
  await perder(beto, ana);
  assert.deepEqual([await tem(ana, 'socio_sofa'), await tem(beto, 'socio_sofa')], [true, false]);
  const a = await t.q("select user_id, payload from notification_outbox where kind='titulo'");
  assert.deepEqual(a, [{ user_id: ana, payload: { slug: 'socio_sofa', name: 'Sócio do sofá', tier: 'zoeiro' } }]);
  await perder(beto, ana);
  assert.equal(await t.one("select count(*) from notification_outbox where kind='titulo'"), 1);
});
test('fundo do poço ao cair para Desleixado por prazo vencido', async () => {
  await t.q("update karma_balances set negative=599, category='preguicoso' where user_id=$1", [ana]);
  await t.one('select private.create_task_at($1,$2,$3,$4,1,1,3,$5,$6,$7,null,null,$8)', [beto, lista, 'x', 'limpeza', 'regras', at(60), T0, ana]);
  await t.one('select private.process_expirations($1)', [at(61)]);
  assert.deepEqual([await tem(ana, 'fundo_poco'), await tem(beto, 'fundo_poco')], [true, false]);
});

// Lendários
const dias = (n, fim = '2026-12-01') => t.q(`insert into completions (user_id,title,type,points,awarded,completed_at,local_date)
  select $1,'x','outros',20,20,$2::date - i + time '12:00', $2::date - i from generate_series(0,$3::int - 1) i`, [ana, fim, n]);
test('30 e 100 dias seguidos', async () => {
  await dias(29); await liberar(ana); assert.deepEqual([await tem(ana, 'semana_perfeita'), await tem(ana, 'mes_sem_falhar')], [true, false]);
  await dias(1, '2026-11-02'); await liberar(ana); assert.equal(await tem(ana, 'mes_sem_falhar'), true);
  await dias(69, '2026-11-01'); await liberar(ana); assert.equal(await tem(ana, 'relogio_suico'), false);
  await dias(1, '2026-08-24'); await liberar(ana); assert.equal(await tem(ana, 'relogio_suico'), true);
});
test('um dia de buraco ou várias tarefas no mesmo dia não completam o mês', async () => {
  await dias(15); await dias(30, '2026-11-15'); await fez(50); await liberar(ana);
  assert.equal(await tem(ana, 'mes_sem_falhar'), false);
});
test('doze trabalhos', async () => { await fez(20, { points: 79 }); await limite('doze_trabalhos', 12, { points: 80 }); });
test('mil e uma', async () => limite('mil_e_uma', 1001));
test('domínio total exige os 12 tipos', async () => {
  const tipos = ['limpeza', 'cozinha', 'lavanderia', 'compras', 'organizacao', 'manutencao', 'animais', 'familia', 'financas', 'saude', 'estudo'];
  for (const type of tipos) await fez(30, { type });
  await liberar(ana); assert.equal(await tem(ana, 'dominio_total'), false);
  await limite('dominio_total', 30, { type: 'outros' });
});
test('divindade', async () => { await fez(499, { awarded: 100 }); await fez(1, { awarded: 99 }); await liberar(ana);
  assert.equal(await tem(ana, 'divindade'), false); await limite('divindade', 1, { awarded: 1 }); });
const saldo = (p, n, fundo = false) => t.q(`update karma_balances set positive=$2, negative=$3, hit_bottom=$4,
  category=private.category($2::numeric-$3::numeric) where user_id=$1`, [ana, p, n, fundo]);
test('fênix: só quem já caiu', async () => {
  await saldo(1200, 0); await liberar(ana); assert.equal(await tem(ana, 'fenix'), false);
  await saldo(549.99, 0, true); await liberar(ana); assert.equal(await tem(ana, 'fenix'), false);
  await saldo(550, 0, true); await liberar(ana); assert.equal(await tem(ana, 'fenix'), true);
});
test('intocável: teto e zero', async () => {
  await saldo(1499.99, 0); await liberar(ana); await saldo(1500, 0.01); await liberar(ana); assert.equal(await tem(ana, 'intocavel'), false);
  await saldo(1500, 0); await liberar(ana); assert.equal(await tem(ana, 'intocavel'), true);
});
test('o app antigo continua concluindo e recebendo os títulos', async () => {
  const id = await t.rpc(ana, 'create_task', lista, 'x', 'limpeza', 2, 3, 3, 'regras', null);
  const r = await t.rpc(ana, 'complete_task', id);
  assert.deepEqual(r.new_titles.filter((s) => s === 'primeira'), ['primeira']);
});

// Quem cria não é avisado
test('tarefa que eu crio para mim ou para outra pessoa não me avisa', async () => {
  for (const dono of [null, ana, beto]) await t.rpc(ana, 'create_task', lista, 'x', 'limpeza', 2, 3, 3, 'regras', null, dono);
  const r = await t.q("select user_id, payload->>'yours' as meu from notification_outbox where kind='tarefa_nova' order by id");
  assert.deepEqual(r, [{ user_id: beto, meu: 'false' }, { user_id: beto, meu: 'false' }, { user_id: beto, meu: 'true' }]);
});
