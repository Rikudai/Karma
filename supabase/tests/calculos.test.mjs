import { test, before, after } from 'node:test';
import assert from 'node:assert/strict';
import { startDb } from './harness.mjs';
let db, t;
before(async () => { db = await startDb(); t = await db.fresh(); });
after(async () => { await t?.close(); await db.stop(); });

const base = { tz: 'America/Sao_Paulo', start_date: '2026-11-01', start_time: '08:00', end_kind: 'hora',
  end_time: '23:59', repeat: 'diaria' };
const rec = (o) => JSON.stringify({ ...base, ...o });
const R = 'jsonb_populate_record(null::public.task_schedules, $1::jsonb)';

test('pontos', async () => {
  for (const [e, d, u, p] of [[1,1,1,5],[1,1,3,6],[2,3,3,20],[3,3,5,39],[3,5,2,45],[4,5,4,74],[5,5,5,100]])
    assert.equal(await t.one('select private.points($1,$2,$3)', [e, d, u]), p, `${e},${d},${u}`);
});

test('valor atual cai em linha reta', async () => {
  const v = (p, h, dl = '2026-12-01T24:00') => t.one(
    "select private.current_value($1,'2026-12-01T08:00Z',$2::timestamp at time zone 'utc', '2026-12-01Z'::timestamptz + $3 * interval '1 hour')",
    [p, dl, h]);
  for (const [h, x] of [[7, 20], [8, 20], [12, 15], [18, 8], [20, 5], [23, 2], [24, 0], [25, 0]])
    assert.equal(await v(20, h), x, `${h}h`);
  assert.equal(await v(20, 99, null), 20);
});

test('categorias', async () => {
  for (const [n, c] of [[1000.01,'profissional'],[1000,'gente_boa'],[300.01,'gente_boa'],[300,'indiferente'],
    [0,'indiferente'],[-100,'indiferente'],[-100.01,'amador'],[-300,'amador'],[-300.01,'preguicoso'],
    [-600,'preguicoso'],[-600.01,'desleixado']])
    assert.equal(await t.one('select private.category($1)', [n]), c, String(n));
});

test('próxima ocorrência', async () => {
  const n = (o, d) => t.one(`select private.next_occurrence(${R}, $2)`, [rec(o), d]);
  const terca = { repeat: 'semanal', weekdays: [2] };
  assert.equal(await n(terca, '2026-11-29'), '2026-12-01');
  assert.equal(await n(terca, '2026-12-01'), '2026-12-01');
  assert.equal(await n({ repeat: 'semanal', weekdays: [1, 7] }, '2026-12-01'), '2026-12-06');
  assert.equal(await n({ repeat: 'mensal', month_day: 31 }, '2027-02-01'), '2027-02-28');
  assert.equal(await n({ repeat: 'mensal', month_day: 31 }, '2027-03-01'), '2027-03-31');
  assert.equal(await n({ repeat: 'mensal', month_day: 5 }, '2026-12-06'), '2027-01-05');
  assert.equal(await n({ repeat: 'uma_vez', start_date: '2026-12-05' }, '2026-12-01'), '2026-12-05');
  assert.equal(await n({ repeat: 'uma_vez', start_date: '2026-12-05' }, '2026-12-06'), null);
  assert.equal(await n({ start_date: '2026-12-10' }, '2026-12-01'), '2026-12-10');
  assert.equal(await n({ until_date: '2026-12-01' }, '2026-12-02'), null);
});

test('janela da ocorrência', async () => {
  const w = async (o) => Object.values((await t.q(`select * from private.occurrence_window(${R}, '2026-12-01')`,
    [rec(o)]))[0]).map((x) => x && x.toISOString());
  assert.deepEqual(await w({}), ['2026-12-01T11:00:00.000Z', '2026-12-02T02:59:59.000Z']);
  assert.deepEqual(await w({ end_kind: 'duracao', end_hours: 20 }),
    ['2026-12-01T11:00:00.000Z', '2026-12-02T07:00:00.000Z']);
  assert.deepEqual(await w({ end_kind: 'sem_prazo' }), ['2026-12-01T11:00:00.000Z', null]);
});

test('horário de silêncio', async () => {
  const s = (a, b, at) => t.one("select private.is_quiet('America/Sao_Paulo',$1,$2,$3)", [a, b, at]);
  assert.equal(await s('22:00', '07:00', '2026-12-01T02:00Z'), true);
  assert.equal(await s('22:00', '07:00', '2026-12-01T09:59Z'), true);
  assert.equal(await s('22:00', '07:00', '2026-12-01T10:00Z'), false);
  assert.equal(await s('13:00', '14:00', '2026-12-01T16:30Z'), true);
  assert.equal(await s('08:00', '08:00', '2026-12-01T11:00Z'), false);
});
