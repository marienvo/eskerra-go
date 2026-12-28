import assert from 'node:assert/strict';
import fs from 'node:fs';
import {describe, it} from 'node:test';
import {HIGH_GRACE_DAYS, classifyAlerts, parseAlertPages, summarizeAlerts} from './dependency-alert-gate.mjs';

const NOW = Date.parse('2026-12-28T12:00:00Z');

const apiAlert = (number, severity, createdAt) => ({
  number,
  security_advisory: {severity},
  dependency: {package: {name: `package-${number}`}},
  html_url: `https://github.com/o/r/security/dependabot/${number}`,
  created_at: createdAt,
});
const numbers = alerts => alerts.map(alert => alert.number);

describe('classifyAlerts', () => {
  it('blocks criticals at once and highs from exactly three days', () => {
    const alerts = parseAlertPages([[
      apiAlert(1, 'critical', '2026-12-28T12:00:00Z'),
      apiAlert(2, 'high', '2026-12-25T12:00:00Z'),
      apiAlert(3, 'high', '2026-12-25T12:00:01Z'),
      apiAlert(4, 'medium', '2026-01-01T00:00:00Z'),
      apiAlert(5, 'low', '2026-01-01T00:00:00Z'),
    ]]);
    const {blocking, pending} = classifyAlerts(alerts, NOW);
    assert.deepEqual(numbers(blocking), [1, 2]);
    assert.deepEqual(numbers(pending), [3]);
  });

  it('gives highs the same number of days as every Dependabot cooldown', () => {
    const config = fs.readFileSync(new URL('../.github/dependabot.yml', import.meta.url), 'utf8');
    const cooldowns = [...config.matchAll(/^ +default-days: (\d+)$/gm)].map(match => Number(match[1]));
    const ecosystems = config.match(/package-ecosystem:/g);
    assert.deepEqual(cooldowns, ecosystems.map(() => HIGH_GRACE_DAYS));
  });
});

describe('parseAlertPages', () => {
  it('reads every page and accepts an empty result', () => {
    const created = '2026-12-01T00:00:00Z';
    assert.deepEqual(numbers(parseAlertPages([[apiAlert(1, 'high', created)], [apiAlert(2, 'high', created)]])), [1, 2]);
    assert.deepEqual(parseAlertPages([[]]), []);
  });

  it('throws instead of reporting no alerts when the response is unexpected', () => {
    assert.throws(() => parseAlertPages({message: 'Resource not accessible by integration'}));
    assert.throws(() => parseAlertPages([{message: 'Not Found'}]));
    assert.throws(() => parseAlertPages([[apiAlert(1, 'unknown', '2026-12-01T00:00:00Z')]]));
    assert.throws(() => parseAlertPages([[apiAlert(1, 'high', 'yesterday')]]));
    assert.throws(() => parseAlertPages([[null]]));
  });
});

describe('summarizeAlerts', () => {
  it('lists criticals first and links every alert', () => {
    const alerts = parseAlertPages([[
      apiAlert(1, 'high', '2026-12-01T00:00:00Z'),
      apiAlert(2, 'critical', '2026-12-01T00:00:00Z'),
      apiAlert(3, 'high', '2026-12-28T00:00:00Z'),
    ]]);
    const summary = summarizeAlerts(classifyAlerts(alerts, NOW));
    assert.match(summary, /Blocking: 2\n- critical: \[#2\]\(https:.*\/2\) `package-2`\n- high: \[#1\]/);
    assert.match(summary, /younger than 3 days: 1\n- high: \[#3\]/);
  });
});
