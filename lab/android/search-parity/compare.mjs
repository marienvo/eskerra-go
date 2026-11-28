import { readFile, readdir } from 'node:fs/promises'
import { resolve, join } from 'node:path'
import { pathToFileURL } from 'node:url'

const requireParity = process.argv.includes('--require-tantivy-parity')
const [directory, notebox = '../notebox'] = process.argv.slice(2)
  .filter(arg => arg !== '--require-tantivy-parity')
if (!directory) throw new Error('Pass the report directory and optionally the Notebox checkout')
const { compareVaultSearchNotes } = await import(pathToFileURL(resolve(
  notebox, 'packages/eskerra-core/src/vaultSearch/vaultSearchTypes.ts',
)))

const filenames = (await readdir(directory)).sort()
async function readRuns(engine) {
  const matches = filenames.filter(name => new RegExp(`^${engine}-[0-9]+\\.json$`).test(name))
  if (!matches.length) throw new Error(`No ${engine} reports in ${directory}`)
  return Promise.all(matches.map(async name => JSON.parse(await readFile(join(directory, name), 'utf8'))))
}

const [desktop, fts5, tantivy] = await Promise.all(['desktop', 'fts5', 'tantivy'].map(readRuns))
const queries = Object.keys(desktop[0].results)

function compare(expected, actual) {
  const paths = list => list.map(note => note.relativePath)
  const byPath = new Map(actual.map(note => [note.relativePath, note]))
  const wanted = new Set(paths(expected))
  const missing = paths(expected).filter(path => !byPath.has(path))
  const extra = paths(actual).filter(path => !wanted.has(path))
  const metadataFields = ['title', 'bestField', 'matchCount', 'snippets']
  const metadataDifferences = expected.filter(note => {
    const match = byPath.get(note.relativePath)
    return match && metadataFields.some(field => JSON.stringify(note[field]) !== JSON.stringify(match[field]))
  }).length
  return {
    count: actual.length,
    missing: missing.length,
    extra: extra.length,
    metadataDifferences,
    sameOrder: JSON.stringify(paths(expected)) === JSON.stringify(paths(actual)),
    firstThree: paths(actual).slice(0, 3),
    missingExamples: missing.slice(0, 3),
    extraExamples: extra.slice(0, 3),
  }
}

function sortAsDesktop(notes) {
  return [...notes].sort(compareVaultSearchNotes)
}

function summarizeComparisons(comparisons) {
  const range = field => [Math.min(...comparisons.map(c => c[field])), Math.max(...comparisons.map(c => c[field]))]
  return {
    count: range('count'),
    missing: range('missing'),
    extra: range('extra'),
    metadataDifferences: range('metadataDifferences'),
    sameOrderRuns: comparisons.filter(c => c.sameOrder).length,
    exactRuns: comparisons.filter(c => c.sameOrder && c.metadataDifferences === 0).length,
    example: comparisons[0],
  }
}

const parity = Object.fromEntries(queries.map(query => {
  const reference = sortAsDesktop(desktop[0].results[query])
  const measure = (runs, sort) => summarizeComparisons(runs.map(run => {
    const actual = run.results[query]
    return compare(reference, sort ? sortAsDesktop(actual) : actual)
  }))
  return [query, {
    desktop: measure(desktop, true),
    fts5: measure(fts5, false),
    tantivyNativeOrder: measure(tantivy, false),
    tantivyDesktopOrder: measure(tantivy, true),
  }]
}))

function percentile(samples, p) {
  const sorted = [...samples].sort((a, b) => a - b)
  return sorted[Math.ceil(p * sorted.length) - 1]
}

function performance(runs) {
  const asMs = nanos => Number((nanos / 1e6).toFixed(3))
  const querySamples = query => runs.flatMap(run => run.queryNs[query])
  const allSamples = queries.flatMap(querySamples)
  return {
    indexed: runs.map(run => run.indexed),
    indexBytes: runs.map(run => run.indexBytes),
    indexBuildMs: runs.map(run => asMs(run.buildNs)),
    medianIndexBuildMs: asMs(percentile(runs.map(run => run.buildNs), 0.5)),
    peakRssKiB: runs.map(run => run.peakKiB),
    beforeRssKiB: runs.map(run => run.rssBeforeKiB),
    queryMedianMs: asMs(percentile(allSamples, 0.5)),
    queryP95Ms: asMs(percentile(allSamples, 0.95)),
    perQueryMedianMs: Object.fromEntries(queries.map(query => [query, asMs(percentile(querySamples(query), 0.5))])),
  }
}

console.log(JSON.stringify({
  locale: new Intl.Collator().resolvedOptions().locale,
  runs: { desktop: desktop.length, fts5: fts5.length, tantivy: tantivy.length },
  parity,
  performance: { fts5: performance(fts5), tantivy: performance(tantivy) },
}, null, 2))

if (requireParity) {
  const failures = queries.filter(query => {
    const result = parity[query]
    return result.desktop.exactRuns !== desktop.length ||
      result.tantivyNativeOrder.exactRuns !== tantivy.length
  })
  if (failures.length) {
    console.error(`Search parity failed: ${failures.join(', ')}`)
    process.exitCode = 1
  }
}
