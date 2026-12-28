#!/usr/bin/env node
/**
 * Re-runs the release runs that the Dependabot alert gate held back, oldest first and one at a
 * time: the release workflow keeps only one waiting run and cancels the others. A run that
 * failed for another reason is left alone.
 *
 * Policy: specs/rules/release-versioning.md § Held releases.
 */
import {execFileSync} from 'node:child_process';
import path from 'node:path';
import {setTimeout as sleep} from 'node:timers/promises';
import {fileURLToPath} from 'node:url';

/** Step name in release-version-after-merge.yml. */
export const HOLD_STEP = 'Hold while a Dependabot alert blocks main';
// GitHub refuses to re-run anything older than 30 days.
const MAX_AGE_DAYS = 29;
const DAY_MS = 24 * 60 * 60 * 1000;
const POLL_MS = 10_000;
const MAX_POLLS = 60;

export function wasHeld(jobs) {
  return jobs.some(job => job.steps?.some(step => step.name === HOLD_STEP && step.conclusion === 'failure'));
}

/** Failed runs that can still be re-run and were held, oldest first. */
export function selectHeldRuns(runs, readJobs, now) {
  return runs
    .filter(run => run.conclusion === 'failure' && now - Date.parse(run.created_at) < MAX_AGE_DAYS * DAY_MS)
    .filter(run => wasHeld(readJobs(run.id)))
    .sort((a, b) => Date.parse(a.created_at) - Date.parse(b.created_at));
}

function gh(args) {
  return execFileSync('gh', args, {encoding: 'utf8', stdio: ['ignore', 'pipe', 'inherit']});
}

async function rerunAndWait(repo, run) {
  gh(['api', '--method', 'POST', `repos/${repo}/actions/runs/${run.id}/rerun`, '--silent']);
  for (let poll = 0; poll < MAX_POLLS; poll += 1) {
    await sleep(POLL_MS);
    const current = JSON.parse(gh(['api', `repos/${repo}/actions/runs/${run.id}`]));
    if (current.run_attempt > run.run_attempt && current.status === 'completed') return current.conclusion;
  }
  return 'timed_out';
}

async function main() {
  const repo = process.env.GH_REPO;
  if (!repo) throw new Error('GH_REPO is required');
  const {workflow_runs: runs} = JSON.parse(gh([
    'api', `repos/${repo}/actions/workflows/release-version-after-merge.yml/runs?status=failure&per_page=100`,
  ]));
  const readJobs = id => JSON.parse(gh(['api', `repos/${repo}/actions/runs/${id}/jobs?per_page=100`])).jobs;
  const held = selectHeldRuns(runs, readJobs, Date.now());
  console.log(`Held releases: ${held.length}`);
  for (const run of held) {
    const conclusion = await rerunAndWait(repo, run);
    console.log(`${run.html_url}: ${conclusion}`);
    if (conclusion !== 'success') {
      console.error(`::error::Held release ${run.html_url} ended with: ${conclusion}`);
      process.exitCode = 1;
      return;
    }
  }
}

if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) await main();
