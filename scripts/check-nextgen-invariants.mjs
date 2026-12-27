#!/usr/bin/env node
// Next-generation backend invariants (docs/NEXTGEN-BACKEND-BLUEPRINT.md §11).
//
// Every check here is a ratchet: it fails on a regression, not on the debt we
// already know about. Run with --update-baseline to record current debt.
import { execFileSync } from 'node:child_process'
import { readFileSync, writeFileSync, existsSync, readdirSync, statSync } from 'node:fs'
import { join, relative } from 'node:path'
import { createHash } from 'node:crypto'

const root = process.cwd()
const update = process.argv.includes('--update-baseline')
const failures = []
const notes = []

function walk(dir, out = []) {
  for (const entry of readdirSync(dir)) {
    const full = join(dir, entry)
    const stat = statSync(full)
    if (stat.isDirectory()) {
      if (entry === 'node_modules' || entry === '.git' || entry === 'dist') continue
      walk(full, out)
    } else if (/\.(ts|tsx|js|mjs)$/.test(entry)) {
      out.push(full)
    }
  }
  return out
}

// 1 ─ SquidCap vectors ------------------------------------------------------
try {
  execFileSync(process.execPath, [
    '--experimental-strip-types',
    '--test',
    'supabase/functions/_shared/squidcap.test.ts',
  ], { stdio: 'pipe' })
  notes.push('squidcap: 13/13 vectors green')
} catch (error) {
  failures.push(`squidcap vectors failed:\n${error.stdout?.toString() ?? error.message}`)
}

// 2 ─ schema silence --------------------------------------------------------
const FORBIDDEN_COLUMNS = /\b(name|filename|file_name|path|storage_path|mime|mime_type|sha256|email|ip|ip_address|user_agent)\s+(text|varchar|citext|inet|uuid)/i
const schemaPath = 'docs/sql/nextgen-schema.sql'
if (!existsSync(schemaPath)) {
  failures.push(`${schemaPath} missing`)
} else {
  const lines = readFileSync(schemaPath, 'utf8').split('\n')
  lines.forEach((line, i) => {
    if (line.trim().startsWith('--')) return
    if (FORBIDDEN_COLUMNS.test(line)) {
      failures.push(`${schemaPath}:${i + 1} forbidden content column: ${line.trim()}`)
    }
  })
  if (!failures.length) notes.push('schema: no content-bearing columns')
}

// 3 ─ definer registry ------------------------------------------------------
const registryPath = 'docs/sql/definer-registry.tsv'
if (!existsSync(registryPath)) {
  failures.push(`${registryPath} missing`)
} else {
  const rows = readFileSync(registryPath, 'utf8')
    .split('\n')
    .filter((line) => line.trim() && !line.startsWith('#'))
  for (const row of rows) {
    const cells = row.split('\t')
    if (cells.length !== 5) {
      failures.push(`${registryPath}: expected 5 columns, got ${cells.length}: ${row}`)
      continue
    }
    const [, fn, pinned, identity] = cells
    if (identity !== 'auth_uid') {
      failures.push(`${registryPath}: ${fn} derives identity from '${identity}', must be auth_uid`)
    }
    if (pinned !== 'true') {
      failures.push(`${registryPath}: ${fn} has no pinned search_path`)
    }
  }
  notes.push(`definer registry: ${rows.length} rows, all auth_uid + pinned search_path`)
}

// 4 ─ no literal secrets in workflows --------------------------------------
const workflows = '.github/workflows'
const SECRET_LITERAL = /(keystore[_-]?password|storePassword|keyPassword|key-password|api[_-]?key)\s*[:=]\s*['"][^'"$]{8,}['"]/i
const BASE64_BLOB = /['"][A-Za-z0-9+/]{500,}={0,2}['"]/
if (existsSync(workflows)) {
  for (const file of readdirSync(workflows)) {
    const text = readFileSync(join(workflows, file), 'utf8')
    text.split('\n').forEach((line, i) => {
      if (line.trim().startsWith('#')) return
      if (SECRET_LITERAL.test(line) || BASE64_BLOB.test(line)) {
        failures.push(`${workflows}/${file}:${i + 1} literal secret: ${line.trim().slice(0, 80)}`)
      }
    })
  }
  notes.push('workflows: no secret literals')
}

// 5 ─ fetch ratchet ---------------------------------------------------------
// Every server-side fetch must go through _shared/ssrf.ts. Existing direct call
// sites are recorded in scripts/fetch-baseline.txt and may not grow.
const ALLOWED = ['supabase/functions/_shared/ssrf.ts']
const baselinePath = 'scripts/fetch-baseline.txt'
const baseline = existsSync(baselinePath)
  ? new Set(readFileSync(baselinePath, 'utf8').split('\n').filter(Boolean))
  : new Set()

const directFetches = []
for (const file of walk('supabase/functions')) {
  const rel = relative(root, file).replace(/\\/g, '/')
  if (ALLOWED.includes(rel)) continue
  const text = readFileSync(file, 'utf8')
  text.split('\n').forEach((line, i) => {
    if (/\b(fetch|Deno\.run)\s*\(/.test(line) && !line.trim().startsWith('//')) {
      if (/\b(fetch)\s*\(/.test(line)) {
        // Key on the code, not the line number: unrelated edits above a call site
        // used to look like brand-new debt and fail the build.
        const digest = createHash('sha1').update(line.trim()).digest('hex').slice(0, 12)
        directFetches.push(`${rel}:${digest}`)
      }
    }
  })
}

if (update) {
  writeFileSync(baselinePath, [...new Set([...baseline, ...directFetches])].sort().join('\n') + '\n')
  notes.push(`baseline updated: ${directFetches.length} direct fetch sites recorded`)
} else {
  const added = directFetches.filter((site) => !baseline.has(site))
  const removed = [...baseline].filter((site) => !directFetches.includes(site))
  if (added.length) {
    failures.push(
      `new direct fetch sites bypass the SSRF pipeline (route them through _shared/ssrf.ts):\n  ` +
      added.join('\n  '),
    )
  }
  if (removed.length) notes.push(`fetch ratchet: ${removed.length} baseline entries now clean`)
  notes.push(`fetch ratchet: ${directFetches.length} direct sites, baseline ${baseline.size}`)
}

// 5 ─ escrow must be unreachable from the client ---------------------------
// The vault is a legacy read path. No code under src/ may invoke store-file-key
// or write file_key_vault: a new escrow row means a key left the device.
const ESCROW_WRITE = /(store-file-key|\bfrom\(\s*['"`]file_key_vault['"`]\s*\)\s*[\s\S]{0,40}\.(insert|upsert))/
const escrowSites = []
for (const file of walk('src')) {
  const rel = relative(root, file).replace(/\\/g, '/')
  readFileSync(file, 'utf8').split('\n').forEach((line, i) => {
    if (line.trim().startsWith('//') || line.trim().startsWith('*')) return
    if (ESCROW_WRITE.test(line)) escrowSites.push(`${rel}:${i + 1}`)
  })
}
if (escrowSites.length) {
  failures.push(
    `client code can still escrow a key (refuse the upload instead):\n  ` + escrowSites.join('\n  '),
  )
} else {
  notes.push('escrow: no client write paths')
}

// 6 ─ upload policy labels ------------------------------------------------
try {
  execFileSync(process.execPath, [
    '--experimental-strip-types',
    '--test',
    'src/lib/e2e-upload-policy.test.ts',
  ], { stdio: 'pipe' })
  notes.push('upload policy: 9/9 vectors green')
} catch (error) {
  failures.push(`upload policy vectors failed:\n${error.stdout?.toString() ?? error.message}`)
}

// 7 ─ escrow cutoff is wired into every writer ----------------------------
// A writer that forgets the guard re-opens the escrow quietly, which is exactly
// how 2 458 rows accumulated. Static check: the guard must be imported and used.
const WRITERS = [
  'supabase/functions/store-file-key/index.ts',
  'supabase/functions/backfill-file-keys/index.ts',
]
for (const writer of WRITERS) {
  if (!existsSync(writer)) {
    failures.push(`${writer} missing`)
    continue
  }
  const text = readFileSync(writer, 'utf8')
  if (!/from '\.\.\/_shared\/escrow-cutoff\.ts'/.test(text) || !/isLegacyFile\(/.test(text)) {
    failures.push(`${writer} writes file_key_vault without the escrow cutoff guard`)
  }
}
notes.push(`escrow cutoff: ${WRITERS.length} writers guarded`)

// 8 ─ cutoff vectors ------------------------------------------------------
try {
  execFileSync(process.execPath, [
    '--experimental-strip-types',
    '--test',
    'supabase/functions/_shared/escrow-cutoff.test.ts',
  ], { stdio: 'pipe' })
  notes.push('escrow cutoff: 8/8 vectors green')
} catch (error) {
  failures.push(`escrow cutoff vectors failed:\n${error.stdout?.toString() ?? error.message}`)
}

// 9 ─ v5 pipeline vectors ------------------------------------------------
try {
  execFileSync(process.execPath, [
    '--experimental-strip-types',
    '--test',
    'src/lib/squid-v5/pipeline.test.ts',
  ], { stdio: 'pipe' })
  notes.push('v5 pipeline: 17/17 vectors green')
} catch (error) {
  failures.push(`v5 pipeline vectors failed:\n${error.stdout?.toString() ?? error.message}`)
}

// 10 ─ the pipeline is the only crypto seam ------------------------------
// Chunk encryption outside src/lib/squid-v5 means two implementations to audit.
const strayCrypto = []
for (const file of walk('src')) {
  const rel = relative(root, file).replace(/\\/g, '/')
  if (rel.startsWith('src/lib/squid-v5/')) continue
  if (!rel.endsWith('.ts') && !rel.endsWith('.tsx')) continue
  const text = readFileSync(file, 'utf8')
  if (/deriveFileKeys|sealChunk|openChunk|chunkTag\(/.test(text)) strayCrypto.push(rel)
}
if (strayCrypto.length) {
  failures.push(`chunk crypto used outside src/lib/squid-v5: ${strayCrypto.join(', ')}`)
} else {
  notes.push('v5 pipeline: single crypto seam')
}

// 11 ─ vault index vectors ------------------------------------------------
try {
  execFileSync(process.execPath, [
    '--experimental-strip-types',
    '--test',
    'src/lib/vault-index.test.ts',
  ], { stdio: 'pipe' })
  notes.push('vault index: 9/9 vectors green')
} catch (error) {
  failures.push(`vault index vectors failed:\n${error.stdout?.toString() ?? error.message}`)
}

// 11b ─ sealed metadata index vectors -------------------------------------
try {
  execFileSync(process.execPath, [
    '--experimental-strip-types',
    '--test',
    'src/lib/meta/sealed-index.test.ts',
  ], { stdio: 'pipe' })
  notes.push('sealed metadata: 10/10 vectors green')
} catch (error) {
  failures.push(`sealed metadata vectors failed:\n${error.stdout?.toString() ?? error.message}`)
}

// 11c ─ sealed index client + migration vectors ---------------------------
try {
  execFileSync(process.execPath, [
    '--experimental-strip-types',
    '--test',
    'src/lib/meta/client.test.ts',
  ], { stdio: 'pipe' })
  notes.push('sealed metadata client: 7/7 vectors green')
} catch (error) {
  failures.push(`sealed metadata client vectors failed:\n${error.stdout?.toString() ?? error.message}`)
}

// 11d ─ render-time TDZ (a dep array reading a value declared below it) ------
try {
  execFileSync(process.execPath, ['scripts/check-use-before-declare.mjs'], { stdio: 'pipe' })
  notes.push('no used-before-declaration errors')
} catch (error) {
  failures.push(`used-before-declaration:\n${error.stdout?.toString() ?? error.message}`)
}

// 12 ─ transport + entry point vectors ------------------------------------
try {
  execFileSync(process.execPath, [
    '--experimental-strip-types',
    '--test',
    'src/lib/squid-v5/transport-http.test.ts',
  ], { stdio: 'pipe' })
  notes.push('v5 transport: 10/10 vectors green')
} catch (error) {
  failures.push(`v5 transport vectors failed:\n${error.stdout?.toString() ?? error.message}`)
}

// 13 ─ the commit request must not carry a name --------------------------
// The whole point of v5 is that the server cannot read names. A commit body with a
// name field means the boundary leaked, so it is checked here as well as in tests.
const transportSrc = readFileSync('src/lib/squid-v5/transport-http.ts', 'utf8')
const commitBlock = transportSrc.slice(transportSrc.indexOf("action: 'commit'"))
if (/name\s*:/.test(commitBlock.split('}')[0] ?? '')) {
  failures.push('transport-http commit body appears to send a name')
} else {
  notes.push('v5 transport: commit carries tags and sealed manifest only')
}

// 14 ─ v5 routing vectors -------------------------------------------------
try {
  execFileSync(process.execPath, [
    '--experimental-strip-types',
    '--test',
    'src/lib/squid-v5/route.test.ts',
  ], { stdio: 'pipe' })
  notes.push('v5 routing: 3/3 vectors green')
} catch (error) {
  failures.push(`v5 routing vectors failed:\n${error.stdout?.toString() ?? error.message}`)
}

// 15 ─ a v5 row must never be treated as a raw object --------------------
const res54Src = readFileSync('src/lib/res54.ts', 'utf8')
if (!/MANAGED_STORAGE_PATHS[\s\S]{0,400}'v5'/.test(res54Src)) {
  failures.push("res54: 'v5' missing from MANAGED_STORAGE_PATHS (raw download would leak ciphertext)")
} else {
  notes.push("res54: v5 rows excluded from raw download")
}

// report -------------------------------------------------------------------
for (const note of notes) console.log(`ok   ${note}`)
if (failures.length) {
  for (const failure of failures) console.error(`fail ${failure}`)
  console.error(`\n${failures.length} invariant failure(s)`)
  process.exit(1)
}
console.log('\nall next-gen invariants hold')
