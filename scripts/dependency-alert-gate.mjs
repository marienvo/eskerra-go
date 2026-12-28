/**
 * Decides which open Dependabot alerts freeze `main`. Run directly, it exits with an error
 * while an alert blocks; the release workflow uses that to hold the version bump.
 *
 * Critical alerts block immediately. High alerts block once they are as old as the dependency
 * cooldown (.github/dependabot.yml), because a fix published together with the alert is not
 * adopted before that.
 *
 * Policy: specs/rules/change-safety.md § Dependency alert freeze.
 */
import {execFileSync} from 'node:child_process';
import fs from 'node:fs';
import path from 'node:path';
import {fileURLToPath} from 'node:url';

export const HIGH_GRACE_DAYS = 3;
const SEVERITIES = new Set(['low', 'medium', 'high', 'critical']);
const DAY_MS = 24 * 60 * 60 * 1000;

/**
 * Flatten and check the pages of the Dependabot alerts API. Anything unexpected throws: an
 * unreadable answer must never count as "no alerts".
 */
export function parseAlertPages(pages) {
  if (!Array.isArray(pages) || !pages.every(Array.isArray)) {
    throw new Error('Dependabot alerts response must be an array of pages');
  }
  return pages.flat().map(alert => {
    const parsed = {
      number: alert?.number,
      severity: alert?.security_advisory?.severity,
      packageName: alert?.dependency?.package?.name,
      url: alert?.html_url,
      createdAt: Date.parse(alert?.created_at),
    };
    if (
      !Number.isInteger(parsed.number) ||
      !SEVERITIES.has(parsed.severity) ||
      typeof parsed.packageName !== 'string' ||
      typeof parsed.url !== 'string' ||
      Number.isNaN(parsed.createdAt)
    ) {
      throw new Error(`Unexpected Dependabot alert: ${JSON.stringify(parsed)}`);
    }
    return parsed;
  });
}

/** Split open alerts into those that freeze main and highs in their grace period; drops medium and low. */
export function classifyAlerts(alerts, now) {
  const highs = alerts.filter(({severity}) => severity === 'high');
  const isOverdue = ({createdAt}) => now - createdAt >= HIGH_GRACE_DAYS * DAY_MS;
  return {
    blocking: [...alerts.filter(({severity}) => severity === 'critical'), ...highs.filter(isOverdue)],
    pending: highs.filter(alert => !isOverdue(alert)),
  };
}

/**
 * Needs `vulnerability-alerts: read` when it runs with GITHUB_TOKEN. Reads every severity:
 * the API's own `severity` filter was seen returning low alerts for `high,critical`.
 */
export function readOpenAlerts(repo) {
  const output = execFileSync('gh', [
    'api', '--paginate', '--slurp',
    `repos/${repo}/dependabot/alerts?state=open&per_page=100`,
  ], {encoding: 'utf8', stdio: ['ignore', 'pipe', 'inherit'], maxBuffer: 64 * 1024 * 1024});
  return parseAlertPages(JSON.parse(output));
}

/** Markdown for the workflow run summary. */
export function summarizeAlerts({blocking, pending}) {
  const list = alerts => alerts.map(({number, severity, packageName, url}) => `- ${severity}: [#${number}](${url}) \`${packageName}\``);
  return [
    '### Dependabot alerts',
    '',
    `Blocking: ${blocking.length}`,
    ...list(blocking),
    '',
    `High, younger than ${HIGH_GRACE_DAYS} days: ${pending.length}`,
    ...list(pending),
    '',
  ].join('\n');
}

function main() {
  const repo = process.env.GH_REPO;
  if (!repo) throw new Error('GH_REPO is required');
  const alerts = classifyAlerts(readOpenAlerts(repo), Date.now());
  const summary = summarizeAlerts(alerts);
  console.log(summary);
  if (process.env.GITHUB_STEP_SUMMARY) fs.appendFileSync(process.env.GITHUB_STEP_SUMMARY, summary);
  if (alerts.blocking.length > 0) {
    console.error(`::error::${alerts.blocking.length} Dependabot alert(s) block main; see the run summary.`);
    process.exitCode = 1;
  }
}

if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) main();
