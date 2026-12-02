import { test, before, after } from 'node:test';
import assert from 'node:assert/strict';
import { startDb, fails } from './harness.mjs';
let db, t; before(async () => { db = await startDb(); t = await db.fresh(); });
after(async () => { await t?.close(); await db.stop(); });

test('tick roda as seis etapas, vence e aplica o prejuízo', async () => {
  const ana = await t.newUser('ana@x.com');
  const g = await t.rpc(ana, 'create_group', 'Nós');
  const l = await t.one('select id from task_lists where group_id=$1', [g]);
  await t.q("select private.create_task_at($1,$2,'x','outros',2,3,3,'regras',now()+interval '1 hour',now(),null,null)", [ana, l]);
  const { rush, ...r } = await t.one("select private.tick(now()+interval '61 minutes')");
  assert.deepEqual(r, { vencidas: 1, agenda: 0, dias: 0, avisos: 0, bonus: 0 });
  assert.ok(Number.isInteger(rush)); // no fim de semana o sorteio pode começar na hora
  assert.equal(await t.one('select negative from karma_balances'), 20);
});
test('uma etapa com erro não impede as outras', async () => {
  await t.q("create or replace function private.process_schedules(p_now timestamptz) returns int language plpgsql as $$ begin raise exception 'quebrou'; end $$");
  const r = await t.one('select private.tick(now())');
  assert.equal(r.erro_agenda, 'quebrou');
  assert.deepEqual([r.vencidas, r.dias, r.avisos].every(Number.isInteger), true);
});
test('a pessoa não consegue chamar o tick', async () => {
  const u = await t.newUser('z@x.com');
  await fails(t.run(u, 'select private.tick(now())'), 'permission denied');
});
