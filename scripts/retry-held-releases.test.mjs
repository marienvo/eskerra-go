import assert from 'node:assert/strict';
import fs from 'node:fs';
import {describe, it} from 'node:test';
import {HOLD_STEP, selectHeldRuns} from './retry-held-releases.mjs';

const NOW = Date.parse('2026-12-28T12:00:00Z');
const run = (id, createdAt, conclusion = 'failure') => ({id, created_at: createdAt, conclusion});
const jobs = (name, conclusion) => [{steps: [{name: 'Resolve', conclusion: 'success'}, {name, conclusion}]}];
const held = () => jobs(HOLD_STEP, 'failure');
const ids = runs => runs.map(({id}) => id);

describe('selectHeldRuns', () => {
  it('returns held runs oldest first', () => {
    const runs = [run(3, '2026-12-27T00:00:00Z'), run(1, '2026-12-20T00:00:00Z'), run(2, '2026-12-25T00:00:00Z')];
    assert.deepEqual(ids(selectHeldRuns(runs, held, NOW)), [1, 2, 3]);
  });

  it('skips runs that failed elsewhere, succeeded, or are too old to re-run', () => {
    const recent = '2026-12-27T00:00:00Z';
    assert.deepEqual(selectHeldRuns([run(1, recent)], () => jobs('Generate', 'failure'), NOW), []);
    assert.deepEqual(selectHeldRuns([run(1, recent)], () => jobs(HOLD_STEP, 'success'), NOW), []);
    assert.deepEqual(selectHeldRuns([run(1, recent)], () => [{}], NOW), []);
    assert.deepEqual(selectHeldRuns([run(1, recent, 'success')], held, NOW), []);
    assert.deepEqual(selectHeldRuns([run(1, '2026-11-20T00:00:00Z')], held, NOW), []);
  });

  it('looks for a step that exists in the release workflow', () => {
    const workflow = fs.readFileSync(new URL('../.github/workflows/release-version-after-merge.yml', import.meta.url), 'utf8');
    assert.ok(workflow.includes(`- name: ${HOLD_STEP}\n`));
  });
});
