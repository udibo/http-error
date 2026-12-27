import { execFileSync } from "node:child_process";
import {
  mkdirSync,
  mkdtempSync,
  readFileSync,
  rmSync,
  writeFileSync,
} from "node:fs";
import { tmpdir } from "node:os";
import { dirname, join } from "node:path";

import { afterAll, beforeAll, describe, expect, it } from "vitest";

import {
  analyzeCommits,
  commitsTouching,
  generateNotes,
  type ReleaseContext,
  type ReleasePathsConfig,
  verifyRelease,
} from "./release-paths.ts";

let repo: string;
const hashes: Record<string, string> = {};

function git(...args: string[]): string {
  return execFileSync("git", args, { cwd: repo, encoding: "utf8" }).trim();
}

function commit(name: string, message: string, file: string): void {
  const path = join(repo, file);
  mkdirSync(dirname(path), { recursive: true });
  writeFileSync(path, `${name}\n`);
  git("add", "--all");
  git("commit", "--quiet", "--message", message);
  hashes[name] = git("rev-parse", "HEAD");
}

beforeAll(() => {
  repo = mkdtempSync(join(tmpdir(), "release-paths-"));
  git("init", "--quiet", "--initial-branch=main");
  git("config", "user.email", "test@example.com");
  git("config", "user.name", "Test");
  git("config", "commit.gpgsign", "false");
  commit("released", "feat: released before", "typescript/src/a.ts");
  commit("rust", "feat: add a rust feature", "rust/src/lib.rs");
  commit("typescript", "fix: fix the typescript package", "typescript/a.ts");
  commit("vectors", "feat: add a test vector", "conformance/vectors.json");
  commit("prefix", "feat!: a sibling with a shared prefix", "typescript-old/a");
  commit("test", "feat: test the package", "typescript/src/mod.test.ts");
  commit("nested", "feat: test a nested module", "typescript/src/x/y.test.ts");
  commit("source", "fix: fix the package source", "typescript/src/mod.ts");
});

afterAll(() => {
  rmSync(repo, { recursive: true, force: true });
});

const paths = ["typescript/", "conformance/"];

function context(...names: string[]): ReleaseContext & {
  commits: { hash: string; message: string }[];
} {
  return {
    cwd: join(repo, "typescript"),
    commits: names.map((name) => ({
      hash: hashes[name]!,
      message: git("log", "-1", "--format=%B", hashes[name]!),
    })),
    lastRelease: { gitHead: hashes.released },
    logger: { log: () => {} },
  };
}

describe("commitsTouching", () => {
  it("keeps only the commits that change a configured path, in order", () => {
    const { cwd, commits } = context("prefix", "vectors", "typescript", "rust");
    expect(
      commitsTouching(cwd, paths, commits, hashes.released).map(
        ({ hash }) => hash,
      ),
    ).toEqual([hashes.vectors, hashes.typescript]);
  });

  it("returns nothing for no commits without running git", () => {
    expect(commitsTouching("/nonexistent", paths, [])).toEqual([]);
  });

  it("refuses an empty path list", () => {
    const { cwd, commits } = context("typescript");
    expect(() => commitsTouching(cwd, [], commits)).toThrow(
      "release-paths: no paths configured",
    );
  });
});

describe("commitsTouching with an excluding glob", () => {
  const published = ["typescript/src/", "!typescript/src/**/*.test.ts"];

  it("drops commits that change only excluded files or unlisted paths", () => {
    const { cwd, commits } = context(
      "vectors",
      "typescript",
      "test",
      "nested",
      "source",
    );
    expect(
      commitsTouching(cwd, published, commits, hashes.released).map(
        ({ hash }) => hash,
      ),
    ).toEqual([hashes.source]);
  });

  it("releases nothing for a feature that changes only tests and vectors", async () => {
    expect(
      await analyzeCommits(
        { paths: published, preset: "conventionalcommits" },
        context("vectors", "test", "nested"),
      ),
    ).toBeNull();
  });
});

describe("analyzeCommits", () => {
  const config = { paths, preset: "conventionalcommits" };

  it("ignores a breaking commit outside the configured paths", async () => {
    expect(
      await analyzeCommits(config, context("rust", "typescript", "prefix")),
    ).toBe("patch");
  });

  it("releases nothing when no commit touches the configured paths", async () => {
    expect(await analyzeCommits(config, context("rust", "prefix"))).toBeNull();
  });

  it("counts a commit to the conformance vectors", async () => {
    expect(await analyzeCommits(config, context("rust", "vectors"))).toBe(
      "minor",
    );
  });
});

describe("the package's release rules", () => {
  const { plugins } = JSON.parse(
    readFileSync(new URL("../.releaserc.json", import.meta.url), "utf8"),
  ) as { plugins: [[string, ReleasePathsConfig], ...unknown[]] };

  it.each([
    ["fix!: change the constructor", "major"],
    ["feat: revise error fields\n\nBREAKING CHANGE: use detail", "major"],
    ["feat: add a status", "minor"],
    ["fix: correct the title", "patch"],
  ])("classifies %s as %s", async (message, expected) => {
    const release = context("source");
    release.commits[0]!.message = message;
    expect(await analyzeCommits(plugins[0][1], release)).toBe(expected);
  });
});

describe("generateNotes", () => {
  it("lists only the commits that touch the configured paths", async () => {
    const notes = await generateNotes(
      { paths, preset: "conventionalcommits" },
      {
        ...context("rust", "typescript"),
        options: { repositoryUrl: "https://github.com/udibo/http-error" },
        lastRelease: { gitHead: hashes.released, gitTag: "0.12.1" },
        nextRelease: { gitTag: "0.12.2", version: "0.12.2" },
      } as ReleaseContext,
    );
    expect(notes).toContain("fix the typescript package");
    expect(notes).not.toContain("rust feature");
  });
});

describe("verifyRelease", () => {
  it("refuses a release with no previous release tag", () => {
    expect(() =>
      verifyRelease({ paths }, { ...context("typescript"), lastRelease: {} }),
    ).toThrow("no previous release tag");
  });

  it("allows a release after a tagged one", () => {
    expect(() =>
      verifyRelease(
        { paths },
        {
          ...context("typescript"),
          lastRelease: {
            gitHead: hashes.released,
            gitTag: "0.12.1",
          },
        },
      ),
    ).not.toThrow();
  });
});
