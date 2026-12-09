# Rust agent instructions

This directory is the Rust port of `@udibo/http-error`: a Cargo workspace
whose crate keeps the TypeScript package's behavior with an idiomatic Rust API.
Both pass `../conformance/vectors/problem-details.json`; a behavior change goes
into the vectors first, then into both packages. Run every command from `rust/`.

## Gates

CI (`.github/workflows/rust.yml`) runs each of these, and the `Rust CI` job
fails when any of them does. Run the ones your change reaches before pushing:

- `cargo fmt --all --check`
- `cargo clippy --workspace --all-targets --all-features -- -D warnings`
- `cargo test --workspace --all-features` (unit, integration and doc tests)
- `cargo hack check --workspace --all-targets --feature-powerset --depth 2`
- `cargo +1.88 check --workspace --all-features` (the MSRV, `rust-version` in `Cargo.toml`)
- `cargo build --workspace --target wasm32-unknown-unknown --all-features`
- `RUSTDOCFLAGS="-D warnings" cargo doc --workspace --all-features --no-deps`
- `cargo deny check`
- `node scripts/release-age.ts` and `node --test scripts/*.test.ts`
- `cargo llvm-cov --workspace --all-features --all-targets --fail-under-lines 99.5`: line coverage stays at the floor in `rust.yml`; raise it when tests raise coverage, never lower it to merge

CI sets `CARGO_BUILD_WARNINGS=deny`, so a compiler or Cargo warning fails the
build; set it locally to match.

## Rules

- Edition 2024 on Rust 1.100 or later for development; the published MSRV is
  1.88. Raise the MSRV only when a dependency or language feature needs it, in
  `Cargo.toml` and the `MSRV` variable in `rust.yml` together.
- Lints live in `[workspace.lints]`: `unsafe_code` is forbidden, every public
  item needs docs, and `unwrap`, `expect`, `panic!` and slice indexing are
  denied outside tests. Parsing untrusted input must never panic.
- The crate must keep building for `wasm32-unknown-unknown`, since the OAuth2
  crates that depend on it run on Cloudflare Workers; the `wasm` job checks it.
- New dependencies go in `[workspace.dependencies]` and must pass
  `cargo deny check`. Cargo 1.100+ skips versions under 3 days old when it
  resolves (`.cargo/config.toml`), and `scripts/release-age.ts` refuses any in
  `Cargo.lock`. On older Cargo, pin a younger version back with
  `cargo update -p <crate> --precise <version>`. Never lower the age; an
  exact-version exemption for an urgent advisory fix goes in
  `release-age-exemptions.json` with the founder's approval and a reason.
- `Cargo.lock` is committed, so CI and contributors build the same graph.
- Releases are automatic, like TypeScript's: after Rust CI passes on main,
  `.github/workflows/rust-release.yml` bumps the crate when a `feat`, `fix`,
  `perf`, `revert`, `chore(deps)` or breaking commit landed since its last
  release (`release-plz.toml`), commits the version and `CHANGELOG.md`, and
  publishes from a second run it starts by `workflow_dispatch`, because
  crates.io trusted publishing refuses the `workflow_run` trigger. If a
  publish fails, running the workflow on main (on request) publishes what is
  unpublished.
  `test:`, `ci:`, `docs:` and other `chore:` commits release
  nothing. Releases stay off unless the repository variable
  `RUST_RELEASE_ENABLED` is `true`. Never publish by hand or change that
  variable without an explicit request. Rust commits never cut a TypeScript
  release: semantic-release counts only `typescript/` and `conformance/`.
