import { test, before, after } from 'node:test';
import assert from 'node:assert/strict';
import { startDb, fails } from './harness.mjs';
let db; before(async () => { db = await startDb(); }); after(() => db.stop());

test('aplica migrações e trava valores inválidos', async () => {
  const t = await db.fresh();
  assert.equal(await t.one('select count(*) from titles'), 47);
  const u = await t.newUser('a@x.com');
  await t.q("insert into profiles(id,name,email) values($1,'A','a@x.com') on conflict do nothing", [u]);
  await t.q('insert into karma_balances(user_id,last_day) values($1,current_date) on conflict do nothing', [u]);
  await fails(t.q('update karma_balances set positive = 1500.01'), 'check');
  await fails(t.q('update karma_balances set negative = -0.01'), 'check');
  const g = await t.one("insert into groups(name,owner_id) values('G',$1) returning id", [u]);
  const l = await t.one("insert into task_lists(group_id,name) values($1,'L') returning id", [g]);
  const ins = (title, points = 20) => t.one(`insert into tasks
    (list_id,group_id,created_by,title,type,effort,duration,unpleasant,points,engine,starts_at)
    values($1,$2,$3,$4,'limpeza',2,3,3,$5,'regras',now()) returning title`, [l, g, u, title, points]);
  await fails(ins('x', 0), 'check'); // o sorteio livre vai de 1 a 100 (migração 16)
  await fails(ins('x', 101), 'check');
  await fails(ins('   '), 'check');
  await fails(ins('x'.repeat(121)), 'check');
  assert.equal(await ins('Lavar "a" louça 🧽'), 'Lavar "a" louça 🧽');
  await t.close();
});
