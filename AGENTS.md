# Agent instructions

This repository holds `@udibo/http-error` and its ports, one package per
language. No language owns the root:

| Directory | Holds |
| --- | --- |
| `typescript/` | The published `@udibo/http-error` package (npm and JSR). Its gates are `pnpm check`, `pnpm test`, `pnpm build` and `pnpm smoke`, run from `typescript/`. |
| `rust/` | The Rust port (Cargo workspace). Read `rust/AGENTS.md` before working there. |
| `go/` | The Go port (module `github.com/udibo/http-error/go`). `go/PORTING.md` holds its decisions and commands. |
| `java/` | The Java port (Gradle). Read `java/AGENTS.md` before working there. |
| `python/` | The Python port (`udibo-http-error`). Read `python/AGENTS.md` before working there. |
| `csharp/` | The C# port (`Udibo.HttpError`, `Udibo.HttpError.AspNetCore`). Read `csharp/AGENTS.md` before working there. |
| `php/` | The PHP port (`udibo/http-error`). Read `php/AGENTS.md` before working there. |
| `ruby/` | The Ruby port (`udibo-http_error`). Read `ruby/AGENTS.md` before working there. |
| `conformance/` | The Problem Details vectors every package passes. |

- Run each language's commands from its own directory. Never run `pnpm` at the
  repository root.
- A behavior change goes into `conformance/` first, then into every package,
  so the languages keep producing the same Problem Details.
- Add a test only when a plausible mistake in this package's code would fail it
  and no other test: every port replays the `conformance/` vectors, so a unit
  test that repeats a vector costs time and catches nothing. Vectors compare
  parsed JSON, so member order and converting a caller's own types still need a
  unit test. Do not test the language, a dependency or what the type checker
  proves, retype a table from the source as the expected value, or check that
  something removed is still gone.
- Each language's workflow ends in one `<Language> CI` job that the `main`
  ruleset requires. Add a new job to that job's `needs`, and never put `paths`
  on `pull_request`, since a required check that does not report blocks the
  merge (`typescript/scripts/release-config.test.ts`).
- Every package with dependencies refuses a release younger than three days.
  Do not lower that rule to take a fresh release.
- Ask the owner through your tool's question prompt, with options and the
  recommended one first, never only in prose, where a question is easy to miss.
- When a PR needs the owner's sign-off, do not ask for a review of the whole
  PR. Ask about each judgment call in it (a rule or behavior that could have
  changed, something dropped or moved, a choice between reasonable options) in
  its own question prompt, with enough before-and-after context to decide
  without opening the PR, then ask separately whether to merge.
- A PR's title becomes its squash commit, and its type releases every language
  whose published files the PR changes. When a language's users would see no
  difference (tests, a rename, a named constant), put that language's part in
  its own PR titled `refactor:` or `test:`. Title an update to a library only
  tests, docs or examples use `test:`, never with the `deps` scope, which
  releases.
- Follow Conventional Commits. Do not publish by hand, push a release tag,
  enable a release workflow or change repository visibility without an explicit
  request from the owner.
