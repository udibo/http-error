import assert from "node:assert/strict";
import { mkdtempSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { describe, it } from "node:test";

import { findTooNew, indexPath, main, parseLockfile, publishTime } from "./release-age.ts";

const lockfile = `version = 4

[[package]]
name = "serde"
version = "1.0.229"
source = "registry+https://github.com/rust-lang/crates.io-index"
checksum = "abc"

[[package]]
name = "udibo-http-error"
version = "0.1.0"

[[package]]
name = "from-git"
version = "0.2.0"
source = "git+https://github.com/example/from-git#0123"

[[package]]
name = "sparse"
version = "2.0.0"
source = "sparse+https://index.crates.io/"
`;

const now = new Date("2026-12-04T12:00:00Z");

function index(entries: Record<string, { vers: string; pubtime?: string }[]>) {
  return async (path: string): Promise<string> => {
    const lines = entries[path];
    if (!lines) throw new Error(`unexpected path ${path}`);
    return lines.map((line) => JSON.stringify(line)).join("\n") + "\n";
  };
}

describe("parseLockfile", () => {
  it("keeps crates.io packages and drops path and git packages", () => {
    assert.deepEqual(parseLockfile(lockfile), [
      { name: "serde", version: "1.0.229" },
      { name: "sparse", version: "2.0.0" },
    ]);
  });
});

describe("indexPath", () => {
  it("follows the sparse index layout for each name length", () => {
    assert.equal(indexPath("a"), "1/a");
    assert.equal(indexPath("ab"), "2/ab");
    assert.equal(indexPath("abc"), "3/a/abc");
    assert.equal(indexPath("Serde_JSON"), "se/rd/serde_json");
  });
});

describe("publishTime", () => {
  it("reads the pubtime of the locked version", async () => {
    const fetchIndex = index({
      "se/rd/serde": [
        { vers: "1.0.228", pubtime: "2026-01-01T00:00:00Z" },
        { vers: "1.0.229", pubtime: "2026-07-18T23:00:00Z" },
      ],
    });
    assert.deepEqual(
      await publishTime({ name: "serde", version: "1.0.229" }, fetchIndex),
      new Date("2026-07-18T23:00:00Z"),
    );
  });

  it("returns undefined for an entry older than the pubtime field", async () => {
    const fetchIndex = index({ "se/rd/serde": [{ vers: "1.0.0" }] });
    assert.equal(await publishTime({ name: "serde", version: "1.0.0" }, fetchIndex), undefined);
  });

  it("throws when the version is missing from the index", async () => {
    const fetchIndex = index({ "se/rd/serde": [{ vers: "1.0.0" }] });
    await assert.rejects(
      publishTime({ name: "serde", version: "9.9.9" }, fetchIndex),
      /serde@9\.9\.9 is not in the crates.io index/,
    );
  });
});

describe("findTooNew", () => {
  const fetchIndex = index({
    "se/rd/serde": [{ vers: "1.0.229", pubtime: "2026-12-01T12:00:01Z" }],
    "sp/ar/sparse": [{ vers: "2.0.0", pubtime: "2026-12-01T12:00:00Z" }],
  });
  const crates = parseLockfile(lockfile);

  it("refuses a version one second short of three days and passes one exactly three days old", async () => {
    const tooNew = await findTooNew(crates, [], now, fetchIndex);
    assert.deepEqual(
      tooNew.map((c) => `${c.name}@${c.version}`),
      ["serde@1.0.229"],
    );
  });

  it("passes an exempted exact version", async () => {
    const exemptions = [{ name: "serde", version: "1.0.229", reason: "advisory fix" }];
    assert.deepEqual(await findTooNew(crates, exemptions, now, fetchIndex), []);
  });

  it("does not exempt another version of the same crate", async () => {
    const exemptions = [{ name: "serde", version: "1.0.228", reason: "advisory fix" }];
    assert.equal((await findTooNew(crates, exemptions, now, fetchIndex)).length, 1);
  });
});

describe("main", () => {
  function workspace(): string {
    const dir = mkdtempSync(join(tmpdir(), "release-age-"));
    writeFileSync(join(dir, "Cargo.lock"), lockfile);
    writeFileSync(join(dir, "release-age-exemptions.json"), '{ "exemptions": [] }');
    return dir;
  }

  it("exits 1 when a locked version is too new", async (t) => {
    t.mock.method(console, "error", () => {});
    const fetchIndex = index({
      "se/rd/serde": [{ vers: "1.0.229", pubtime: "2026-12-03T00:00:00Z" }],
      "sp/ar/sparse": [{ vers: "2.0.0", pubtime: "2026-01-01T00:00:00Z" }],
    });
    assert.equal(await main(workspace(), now, fetchIndex), 1);
  });

  it("exits 0 when every locked version is old enough", async (t) => {
    t.mock.method(console, "log", () => {});
    const fetchIndex = index({
      "se/rd/serde": [{ vers: "1.0.229", pubtime: "2026-01-01T00:00:00Z" }],
      "sp/ar/sparse": [{ vers: "2.0.0" }],
    });
    assert.equal(await main(workspace(), now, fetchIndex), 0);
  });
});
