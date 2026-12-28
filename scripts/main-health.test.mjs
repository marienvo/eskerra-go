import assert from 'node:assert/strict';
import fs from 'node:fs';
import {describe, it} from 'node:test';
import {VERIFY_JOB, decidePrStatus, planMainPublish, resolveMainHealth} from './main-health.mjs';

const run = (id, conclusion, extra = {}) => ({
  id, status: conclusion ? 'completed' : 'in_progress', conclusion, run_attempt: 1, ...extra,
});
const noAggregate = () => null;

describe('resolveMainHealth', () => {
  it('follows the newest finished run', () => {
    assert.deepEqual(resolveMainHealth([run(2, 'success'), run(1, 'failure')], noAggregate), {healthy: true, runId: 2});
    assert.deepEqual(resolveMainHealth([run(2, 'failure'), run(1, 'success')], noAggregate), {healthy: false, runId: 2});
    assert.equal(resolveMainHealth([run(2, 'timed_out')], noAggregate).healthy, false);
  });

  it('ignores cancelled runs and a first attempt that is still running', () => {
    assert.deepEqual(
      resolveMainHealth([run(4, null), run(3, 'cancelled'), run(2, 'failure'), run(1, 'success')], noAggregate),
      {healthy: false, runId: 2},
    );
  });

  it('stays red while a failed run is being re-run', () => {
    assert.deepEqual(
      resolveMainHealth([run(2, null, {run_attempt: 2}), run(1, 'success')], noAggregate),
      {healthy: false, runId: 2},
    );
  });

  it('stays green when only a job after the aggregate failed', () => {
    assert.equal(resolveMainHealth([run(2, 'failure')], () => 'success').healthy, true);
    assert.equal(resolveMainHealth([run(2, 'failure')], () => 'failure').healthy, false);
  });

  it('looks for a job that exists in the CI workflow', () => {
    const workflow = fs.readFileSync(new URL('../.github/workflows/android-ci.yml', import.meta.url), 'utf8');
    assert.ok(workflow.includes(`name: ${VERIFY_JOB}\n`));
  });

  it('does not freeze without any verdict', () => {
    assert.deepEqual(resolveMainHealth([], noAggregate), {healthy: true, runId: null});
  });
});

describe('decidePrStatus', () => {
  it('blocks ordinary PRs while main is red, even when their own CI passed', () => {
    assert.equal(decidePrStatus({healthy: false, labels: [], ciPassed: true}).state, 'failure');
    assert.equal(decidePrStatus({healthy: true, labels: [], ciPassed: false}).state, 'success');
  });

  it('lets a fix PR through only when its full suite passed', () => {
    assert.equal(decidePrStatus({healthy: false, labels: ['fixes-main'], ciPassed: false}).state, 'failure');
    assert.equal(decidePrStatus({healthy: false, labels: ['fixes-main'], ciPassed: true}).state, 'success');
  });

  it('freezes on blocking alerts while main CI is green', () => {
    const status = overrides => decidePrStatus({healthy: true, blockingAlerts: 2, labels: [], ciPassed: true, ...overrides});
    assert.equal(status().state, 'failure');
    assert.match(status().description, /blocking Dependabot alerts \(2\)/);
    assert.equal(status({labels: ['fixes-main']}).state, 'success');
    assert.equal(status({labels: ['fixes-main'], ciPassed: false}).state, 'failure');
    assert.equal(status({blockingAlerts: 0}).state, 'success');
  });

  it('keeps descriptions within the GitHub limit', () => {
    for (const healthy of [true, false]) for (const labels of [[], ['fixes-main']]) for (const ciPassed of [true, false]) {
      for (const blockingAlerts of [0, 9999]) {
        assert.ok(decidePrStatus({healthy, blockingAlerts, labels, ciPassed}).description.length <= 140);
      }
    }
  });
});

describe('planMainPublish', () => {
  const pulls = [
    {headRefOid: 'a', isDraft: false, labels: []},
    {headRefOid: 'b', isDraft: true, labels: []},
    {headRefOid: 'c', isDraft: false, labels: [{name: 'fixes-main'}]},
  ];

  it('freezes ready PRs but leaves drafts and fix PRs alone', () => {
    assert.deepEqual(planMainPublish(pulls, false).map(({sha, state}) => [sha, state]), [['a', 'failure']]);
  });

  it('keeps ready PRs frozen after a green main run while alerts block', () => {
    assert.deepEqual(planMainPublish(pulls, true, 1).map(({sha, state}) => [sha, state]), [['a', 'failure']]);
  });

  it('unfreezes every ready PR when main recovers', () => {
    assert.deepEqual(planMainPublish(pulls, true).map(({sha, state}) => [sha, state]), [['a', 'success'], ['c', 'success']]);
  });
});
