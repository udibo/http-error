/**
 * A semantic-release plugin that releases this package only for the commits
 * that touch its own paths. The repository holds one package per language, so
 * a commit to another language's directory must not release this one.
 *
 * Use it in place of `@semantic-release/commit-analyzer` and
 * `@semantic-release/release-notes-generator`. `paths` lists the directories,
 * relative to the repository root, whose commits count; every other option is
 * passed to both of those plugins unchanged.
 *
 * It refuses any release that has no previous release tag: a missing tag would
 * otherwise publish 1.0.0, and a published version cannot be taken back.
 *
 * ```json
 * ["./scripts/release-paths.ts", { "paths": ["typescript/", "conformance/"], "preset": "conventionalcommits" }]
 * ```
 *
 * @module
 */
import { execFileSync } from "node:child_process";

import * as commitAnalyzer from "@semantic-release/commit-analyzer";
import * as notesGenerator from "@semantic-release/release-notes-generator";

/** The options this plugin reads; the rest go to the wrapped plugins. */
export interface ReleasePathsConfig {
  paths: string[];
  [option: string]: unknown;
}

/** The part of a semantic-release commit this plugin reads. */
export interface ReleaseCommit {
  hash: string;
}

/** The part of the semantic-release step context this plugin reads. */
export interface ReleaseContext {
  cwd: string;
  commits: ReleaseCommit[];
  lastRelease: { gitHead?: string; gitTag?: string };
  logger: { log(message: string, ...args: unknown[]): void };
}

/**
 * Returns the commits, in their original order, that change a file under one
 * of `paths` (relative to the repository root).
 */
export function commitsTouching<Commit extends ReleaseCommit>(
  cwd: string,
  paths: string[],
  commits: Commit[],
  since?: string,
): Commit[] {
  if (commits.length === 0) return [];
  if (paths.length === 0) throw new Error("release-paths: no paths configured");
  const output = execFileSync(
    "git",
    [
      "rev-list",
      "--full-history",
      "HEAD",
      ...(since === undefined ? [] : [`^${since}`]),
      "--",
      ...paths.map((path) => `:(top)${path}`),
    ],
    { cwd, encoding: "utf8" },
  );
  const touching = new Set(output.split("\n").filter(Boolean));
  return commits.filter((commit) => touching.has(commit.hash));
}

function scoped<Context extends ReleaseContext>(
  config: ReleasePathsConfig,
  context: Context,
): [Record<string, unknown>, Context] {
  const { paths, ...options } = config;
  const commits = commitsTouching(
    context.cwd,
    paths,
    context.commits,
    context.lastRelease.gitHead,
  );
  context.logger.log(
    "%d of %d commits touch %s",
    commits.length,
    context.commits.length,
    paths.join(", "),
  );
  return [options, { ...context, commits }];
}

/** semantic-release's `analyzeCommits` step, over this package's commits. */
export async function analyzeCommits(
  config: ReleasePathsConfig,
  context: ReleaseContext,
): Promise<string | null> {
  return await commitAnalyzer.analyzeCommits(...scoped(config, context));
}

/** semantic-release's `generateNotes` step, over this package's commits. */
export async function generateNotes(
  config: ReleasePathsConfig,
  context: ReleaseContext,
): Promise<string> {
  return await notesGenerator.generateNotes(...scoped(config, context));
}

/**
 * semantic-release's `verifyRelease` step: throws when no previous release tag
 * was found, before anything is published.
 */
export function verifyRelease(
  _config: ReleasePathsConfig,
  context: ReleaseContext,
): void {
  if (!context.lastRelease.gitTag)
    throw new Error(
      "release-paths: no previous release tag matches the tag format; push the last release's tag before releasing",
    );
}
