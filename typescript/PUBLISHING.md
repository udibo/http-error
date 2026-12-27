# Publishing @udibo/http-error

The package is published to [npm](https://www.npmjs.com/package/@udibo/http-error)
and [JSR](https://jsr.io/@udibo/http-error) from one semantic-release run on
every push to `main` whose [Conventional Commits](https://www.conventionalcommits.org)
call for a release. A `!` after the type or scope, or a `BREAKING CHANGE`
footer, selects a major release. Otherwise `feat` selects a minor release
and `fix`, `perf` and `chore(deps)` select patch releases.

Keep the major rule off `main` until the approved 1.0 release window. The
first qualifying breaking commit after a 0.x tag will select 1.0.0. Changing
only the release rules does not count as a published package change.

The package lives in the repository's `typescript/` directory, and every
command below runs from there. Releases use bare version tags (for example,
`0.12.1`). Only commits that change a file the npm or JSR package
publishes count toward a release: the non-test files in `src/`, `README.md`,
`LICENSE`, `package.json`, `jsr.json` and the two `tsconfig` files that shape
the build (`paths` in `.releaserc.json`). `scripts/release-paths.ts` filters the
commits before `@semantic-release/commit-analyzer` and
`@semantic-release/release-notes-generator` see them, so a commit that changes
only tests, scripts, examples, CI, the conformance vectors or another
language's package releases nothing here. The package embeds nothing from
`conformance/`; only `src/conformance.test.ts` reads it.

The release job in [`.github/workflows/ci.yml`](../.github/workflows/ci.yml) only
runs when the repository variable `RELEASE_ENABLED` is `true`. Setting it to
anything else is the off switch: merging to `main` then runs the checks and
publishes nothing.

## Release configuration

The repository stores no registry credential. The release job mints a GitHub
OIDC token and exchanges it with each registry for the right to publish. It
depends on these:

1. **The `release` environment.** The release job runs in the GitHub
   environment `release`, whose deployment branches are limited to `main`, so
   GitHub starts the job only for a run on `main`. Its one secret is
   `DEPLOY_KEY` (below), and it needs no required reviewers. Create it, with its branch limit, before the workflow
   names it: GitHub creates a missing environment on first use, without
   protection rules.
2. **npm trusted publishing.** On npmjs.com, `@udibo/http-error`, Settings,
   Trusted Publisher, a GitHub Actions publisher: organization `udibo`,
   repository `http-error`, workflow filename `ci.yml`, environment `release`.
   npm accepts only an OIDC token minted by that workflow file in that
   environment, so renaming either means updating the trusted publisher first.
   npm attaches a provenance attestation to each version it publishes this way.
   A new trusted publisher configuration that does not complete a publish
   within 48 hours of being created
   [expires](https://github.blog/changelog/2026-10-02-unvalidated-npm-trusted-publishing-configurations-now-expire),
   so create or recreate one shortly before a release. Under Publishing access,
   "Require two-factor authentication and disallow tokens" keeps any access
   token from publishing; trusted publishing still works with it.
3. **JSR.** The `@udibo/http-error` package in JSR's `@udibo` scope is linked to
   the GitHub repository `udibo/http-error`. The release job publishes with
   GitHub OIDC; no JSR token is stored. JSR trusts the repository, not a
   workflow, branch, or environment, so no job other than a release job may
   request `id-token: write`. The tests below keep that true of the workflows on
   `main`; they cannot constrain a workflow pushed on another branch, so JSR
   publish rights extend to everyone with write access to the repository.
4. **The `RELEASE_ENABLED` repository variable**, set to `true`.

0.12.0, the first npm release, was published with a short-lived bootstrap
token, because npm cannot configure a trusted publisher for a package that does
not exist yet. 0.12.1 was the first release through the trusted publisher.
After it, the bootstrap token's `NPM_TOKEN` Actions secret was deleted, the
token was revoked on npmjs.com, and the package's Publishing access was set to
require two-factor authentication and disallow tokens. Releases authenticate
with the job's OIDC token only.

`scripts/release-config.test.ts` checks the workflow side of this: the release
job runs only for a push to `main`, in the `release` environment, and only the
listed release jobs of any language run in an environment or can mint an OIDC
token, including through `write-all`; no workflow runs on `pull_request_target`; no
workflow names `NPM_TOKEN`, `NODE_AUTH_TOKEN`, or a registry URL for
`actions/setup-node` (which would write an `.npmrc` that `@semantic-release/npm`
reads instead of exchanging the OIDC token); the release job restores no cache;
and it installs one exact npm of at least 11.5.1, the first with trusted
publishing. The secret check matches names literally, so it is a guard against
mistakes, not against a deliberately obfuscated reference.

semantic-release verifies npm authentication on every push to `main` that CI
runs for, before it decides whether a release is due. While releases are
enabled, a missing, misconfigured, or expired trusted publisher turns the
release job red on every such push, before anything is published.

The release job pushes the release commit and tag over SSH with `DEPLOY_KEY`, a
deploy key with write access whose private half is a secret of the `release`
environment. `main`'s ruleset requires a pull request and lets only deploy keys
bypass it, so keep this key the repository's only one with write access.
`.releaserc.json` sets the SSH `repositoryUrl`: the https URL in `package.json`
would push with the job's `GITHUB_TOKEN`, which the ruleset refuses. The other
languages' release jobs, and `tag-release.yml`, which tags Go and Python
releases, use the same key.

## Validate locally

```sh
pnpm install --frozen-lockfile
pnpm check
pnpm test:coverage
pnpm build
pnpm smoke
pnpm jsr:dry-run
```

`pnpm smoke` packs the package, installs the tarball into an empty project, type
checks a consumer under NodeNext resolution, and runs it on Node. CI runs the
same steps on Node 22, 24, and 26.

## What the release does

- Computes the next version from the commits since the last tag.
- Updates the version in `typescript/package.json` and `typescript/jsr.json`.
- Publishes `dist/` to npm (`pnpm build` runs before semantic-release because
  npm publishes the built `dist/`) and the TypeScript sources in `src/` to
  JSR.
- Commits the version files, tags the release with its version, and
  creates the GitHub release.

A release is not a transaction across Git, npm, and JSR. If publication fails
partway, inspect all three before re-running. npm and JSR versions are
immutable, so a version that already exists on either registry cannot be
overwritten.
