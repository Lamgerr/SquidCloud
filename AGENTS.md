# Agent notes

## Build

- `npm install` then `npm run build` (vite; bumps `package.json`, `public/version.json`,
  `public/service-worker.js` via `scripts/update-version.js`).
- `tsc` is not part of the build and the repo has ~435 pre-existing type errors; do not
  treat a red `tsc` run as a regression. Compare against the errors in the files you touched.
- `npm run lint` reports many pre-existing `@typescript-eslint/no-explicit-any` errors.

## Deploying to production

Vercel project `cloudbliss-storage` (`prj_blLkYgijQ2IK1UwesNnzDAcvXocK`,
team `team_aHowIY2wXendVJjpYVwXqphN`, prod alias `squidcloud.vercel.app`).

- `.vercel/project.json` has `link: null`, so **pushing to `fresh-main` does not trigger a
  build**. Older deployments carry GitHub metadata from before the link was lost.
- The Vercel CLI does not work here: an app/OAuth token (`vcp_…`) authenticates against the
  REST API but has no user, so `vercel whoami` / `vercel deploy` fail with `User not found`.
- Working deploy path — create a deployment from git via REST after pushing:

  ```bash
  curl -s -X POST "https://api.vercel.com/v13/deployments?teamId=team_aHowIY2wXendVJjpYVwXqphN" \
    -H "Authorization: Bearer $VERCEL_TOKEN" -H "Content-Type: application/json" \
    -d '{"name":"cloudbliss-storage","project":"prj_blLkYgijQ2IK1UwesNnzDAcvXocK",
         "target":"production",
         "gitSource":{"type":"github","org":"Lamgerr","repo":"SquidCloud",
                      "ref":"fresh-main","sha":"<pushed sha>"}}'
  ```

  Then poll `GET /v13/deployments/<id>?teamId=…` until `readyState` is `READY` and
  `readySubstate` is `PROMOTED`, and confirm `/version.json` on the alias.

## Verifying a deploy

Chunk hashes differ from local builds. Find the live chunk name in the entry bundle, e.g.
`curl -s https://squidcloud.vercel.app/assets/index-<hash>.js | grep -oE 'Dashboard-[A-Za-z0-9_-]+\.js'`,
then fetch it from `/assets/` and grep for expected strings.
