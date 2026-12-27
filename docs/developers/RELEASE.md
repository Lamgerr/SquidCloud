# Release

Production is `https://squidcloud.vercel.app`, project `cloudbliss-storage`, served from the `fresh-main` branch. Releases are small and frequent; there is no release branch and no staging environment.

## Versions

`scripts/update-version.js` runs as part of `npm run build`. It increments the patch number in `package.json`, writes `public/version.json` with a timestamp, and replaces the cache name in `public/service-worker.js`.

That means two things:

- A local `npm run build` already bumps the version. If you commit that bump and push, the CI build bumps again, so production ends up one patch above what you committed. Either is fine; just know which number you are shipping.
- The service worker changes its cache name with each build, so installed clients pick up the new asset set instead of serving the old one. `version.json` is what the app polls to offer "update available".

Minor and major numbers are set by hand, in `package.json`, when a release deserves one. Coordinate that with the patch note you write.

## Frontend release

Pushing to `fresh-main` with changes under `src/`, `public/`, `api/`, `index.html`, `vite.config.ts`, `vercel.json`, `middleware.ts`, `package.json`, `package-lock.json` or `scripts/update-version.js` triggers `.github/workflows/vercel-deploy.yml`, which deploys **production** with the Vercel CLI (`VCL_TOKEN`). Manual dispatch can target a preview.

Two things that look like deploy paths but are not:

- Vercel's own GitHub integration is not linked (`.vercel/project.json` has `link: null`), so Vercel does not build on push. The workflow is the path.
- `vercel git connect` is not a fix. It re-creates a second, competing path.

Manual deploy, when the workflow is unavailable:

```bash
npx vercel login                 # device URL + code, approve in a browser
npx vercel --prod --yes          # uploads the working tree, uncommitted edits included
```

`vercel --prod` ships whatever is on disk, so commit or stash first unless you mean it. Alternatively create a deployment from a pushed commit through the Vercel REST API (`POST /v13/deployments` with `gitSource`), then poll until `readyState` is `READY` and `readySubstate` is `PROMOTED`.

## Backend release

Edge functions and migrations deploy through `.github/workflows/supabase-deploy.yml` (`workflow_dispatch`), authenticated with a Supabase access token scoped to the one project. Migrations run before functions when both are selected.

Order a release so older clients keep working:

1. **Database first, additively.** New columns nullable, new tables with their policies, new grants. Nothing dropped, nothing renamed.
2. **Functions second.** They accept both the old and the new request shape.
3. **Client last.** It may use the new shape; the previous client build stays deployed on people's machines for days, and it must still work.

A migration that is not backward compatible is not a release step, it is an incident.

## Verifying

```bash
curl -s https://squidcloud.vercel.app/version.json      # version + buildDate should match your build
VITE_SUPABASE_URL=... VITE_SUPABASE_ANON_KEY=... npm run smoke:prod
```

Chunk hashes differ from local builds, so identify the live bundle through the entry file:

```bash
curl -s https://squidcloud.vercel.app/assets/index-<hash>.js | grep -oE 'Dashboard-[A-Za-z0-9_-]+\.js'
curl -s https://squidcloud.vercel.app/assets/Dashboard-<hash>.js | grep -c 'a string you added'
```

Then open the page you changed. A green workflow and a matching version number do not prove the screen renders.

## Rolling back

Frontend: promote the previous deployment in the Vercel dashboard (Deployments → ⋯ → Promote to Production), which moves the alias atomically. `vercel rollback` does the same from the CLI.

Backend: there is no down-migration. Ship a new migration that restores the previous behaviour, and a function that accepts both shapes. Restoring a database backup loses everything written since, which is almost never the right trade.

If a bad client build is already in people's browsers, the rollback helps only once the service worker fetches the older shell. Bumping the patch version on the good build is faster and more reliable than trying to un-ship a cached bundle.

## Write the note

Every user-visible release gets an entry in `src/pages/PatchNotes.tsx`: `id`, `version`, `date`, `title`, `description`, `type` (`major`, `minor`, `patch`, `security`), `content` markdown, `highlights`, `tags`. If the change renamed or moved a screen, update its article in `src/pages/docs/` in the same pull request. A patch note describing a section that no longer exists is the same bug as a help page that does.
