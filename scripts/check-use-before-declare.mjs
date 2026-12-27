#!/usr/bin/env node
// The blank-dashboard bug: a hook dependency array referenced `user`, which was
// declared further down the component. Dependency arrays are evaluated during
// render, so the page threw "Cannot access 'user' before initialization" at
// mount while the build stayed green. TypeScript reports that (TS2448/TS2454),
// but only under the real project config: `tsc --noEmit` on the root tsconfig
// checks zero files because it is a solution file with `files: []`.
import { execFileSync } from 'node:child_process'

const BLOCKING = /\berror TS(2448|2454)\b/

let output = ''
try {
  output = execFileSync('npx', ['tsc', '-p', 'tsconfig.app.json', '--noEmit'], {
    encoding: 'utf8',
    stdio: 'pipe',
    maxBuffer: 64 * 1024 * 1024,
  })
} catch (error) {
  output = `${error.stdout ?? ''}${error.stderr ?? ''}`
}

const hits = output
  .split('\n')
  .filter((line) => BLOCKING.test(line))

if (hits.length) {
  console.error('used before declaration (render-time TDZ):')
  for (const hit of hits) console.error('  ' + hit)
  process.exit(1)
}
console.log('no used-before-declaration errors')
