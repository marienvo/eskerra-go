#!/usr/bin/env node
/**
 * Publishes the `main-health` commit status that freezes merging while main CI is red or a
 * Dependabot alert blocks main.
 *
 *   --pr       called by a PR run: judge the latest finished main run for this PR's head SHA.
 *   --main     called by a main run: push its own result to every open, ready PR, because a PR
 *              that was green yesterday would otherwise stay mergeable after a red nightly.
 *   --refresh  called by the nightly dependency check: judge the latest finished main run and
 *              push to every open, ready PR, because alerts also appear without commits.
 *
 * `--refresh` also writes the `release_allowed` step output.
 *
 * Policy: specs/rules/change-safety.md § Red main freeze and § Dependency alert freeze.
 */
import {execFileSync} from 'node:child_process';
import fs from 'node:fs';
import path from 'node:path';
import {fileURLToPath} from 'node:url';
import {classifyAlerts, readOpenAlerts, summarizeAlerts} from './dependency-alert-gate.mjs';

export const STATUS_CONTEXT = 'main-health';
export const FIX_LABEL = 'fixes-main';
/** Job name in android-ci.yml that says whether the code itself passed. */
export const VERIFY_JOB = 'Verify Android app';
const FAILED_CONCLUSIONS = new Set(['failure', 'timed_out', 'startup_failure']);

/**
 * @param {Array<{id: number, status: string, conclusion: string | null, run_attempt?: number}>} runs
 *   main CI runs, newest first
 * @param {(runId: number) => string | null} readAggregateConclusion conclusion of the run's verify job
 * @returns {{healthy: boolean, runId: number | null}}
 */
export function resolveMainHealth(runs, readAggregateConclusion) {
  if (!Array.isArray(runs)) throw new Error('runs must be an array');
  for (const run of runs) {
    if (run.status !== 'completed') {
      // A re-run hides its previous conclusion. Only failed runs are normally
      // re-run, so stay frozen until the new attempt is finished.
      if ((run.run_attempt ?? 1) > 1) return {healthy: false, runId: run.id};
      continue;
    }
    if (run.conclusion === 'success') return {healthy: true, runId: run.id};
    if (FAILED_CONCLUSIONS.has(run.conclusion)) {
      // A failed follow-up job (publishing main-health) also fails the run; only the
      // verify job says whether the checks themselves are red.
      return {healthy: readAggregateConclusion(run.id) === 'success', runId: run.id};
    }
  }
  // No verdict yet (new repository, or only cancelled runs): nothing to freeze on.
  return {healthy: true, runId: null};
}

/** Decide the status for one PR run. */
export function decidePrStatus({healthy, blockingAlerts = 0, labels, ciPassed}) {
  if (healthy && blockingAlerts === 0) return {state: 'success', description: 'main CI is green'};
  const cause = healthy ? `main has blocking Dependabot alerts (${blockingAlerts})` : 'main CI is red';
  if (!labels.includes(FIX_LABEL)) {
    return {
      state: 'failure',
      description: `${cause}; only a ${FIX_LABEL} PR may merge`,
    };
  }
  return ciPassed
    ? {state: 'success', description: `${cause}; this fix passed the full suite`}
    : {state: 'failure', description: `${cause} and this fix has not passed the full suite`};
}

/** Decide which open PR heads must be updated for the current state of main. */
export function planMainPublish(pulls, mainPassed, blockingAlerts = 0) {
  const frozen = !mainPassed || blockingAlerts > 0;
  return pulls
    .filter(pull => !pull.isDraft)
    // A fix PR proves itself in its own run; a main that is still frozen must not revoke that.
    .filter(pull => !frozen || !pull.labels.some(label => label.name === FIX_LABEL))
    .map(pull => ({
      sha: pull.headRefOid,
      ...decidePrStatus({healthy: mainPassed, blockingAlerts, labels: [], ciPassed: false}),
    }));
}

function gh(args) {
  return execFileSync('gh', args, {encoding: 'utf8', stdio: ['ignore', 'pipe', 'inherit']});
}

function requiredEnv(name) {
  const value = process.env[name];
  if (!value) throw new Error(`${name} is required`);
  return value;
}

function publish(repo, {sha, state, description}) {
  const targetUrl = process.env.TARGET_URL;
  gh([
    'api', '--method', 'POST', `repos/${repo}/statuses/${sha}`,
    '-f', `state=${state}`,
    '-f', `context=${STATUS_CONTEXT}`,
    '-f', `description=${description}`,
    ...(targetUrl ? ['-f', `target_url=${targetUrl}`] : []),
    '--silent',
  ]);
  console.log(`${STATUS_CONTEXT} ${sha}: ${state} (${description})`);
}

function readMainHealthy(repo) {
  const {workflow_runs: runs} = JSON.parse(gh([
    'api', `repos/${repo}/actions/workflows/android-ci.yml/runs?branch=main&event=push&per_page=50`,
  ]));
  return resolveMainHealth(runs, runId => {
    const {jobs} = JSON.parse(gh(['api', `repos/${repo}/actions/runs/${runId}/jobs?per_page=100`]));
    return jobs.find(job => job.name === VERIFY_JOB)?.conclusion ?? null;
  }).healthy;
}

function main() {
  const repo = requiredEnv('GH_REPO');
  const mode = process.argv[2];
  if (!['--pr', '--main', '--refresh'].includes(mode)) {
    throw new Error('Usage: main-health.mjs --pr | --main | --refresh');
  }
  const alerts = classifyAlerts(readOpenAlerts(repo), Date.now());
  const blockingAlerts = alerts.blocking.length;
  if (mode !== '--pr') {
    fs.appendFileSync(requiredEnv('GITHUB_STEP_SUMMARY'), summarizeAlerts(alerts));
    if (mode === '--refresh') {
      fs.appendFileSync(requiredEnv('GITHUB_OUTPUT'), `release_allowed=${blockingAlerts === 0}\n`);
    }
    const mainPassed = mode === '--main' ? requiredEnv('CI_OUTCOME') === 'success' : readMainHealthy(repo);
    const pulls = JSON.parse(gh([
      'pr', 'list', '--base', 'main', '--state', 'open', '--limit', '500',
      '--json', 'headRefOid,isDraft,labels',
    ]));
    for (const update of planMainPublish(pulls, mainPassed, blockingAlerts)) publish(repo, update);
    return;
  }
  // Read live, so that re-running this job is enough after adding the label.
  const {labels} = JSON.parse(gh(['pr', 'view', requiredEnv('PR_NUMBER'), '--json', 'labels']));
  publish(repo, {
    sha: requiredEnv('HEAD_SHA'),
    ...decidePrStatus({
      healthy: readMainHealthy(repo),
      blockingAlerts,
      labels: labels.map(label => label.name),
      ciPassed: requiredEnv('CI_OUTCOME') === 'success',
    }),
  });
}

if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) main();
