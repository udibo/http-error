/**
 * Refuses a Cargo.lock that holds a crates.io version published less than
 * three days ago, the same age the TypeScript package's pnpm
 * `minimumReleaseAge` enforces. Run from `rust/`:
 *
 *     node scripts/release-age.ts
 *
 * An exact `name@version` listed in `release-age-exemptions.json` passes
 * regardless of age; an exemption needs the founder's approval.
 */
import { readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";

export const MINIMUM_AGE_MS = 3 * 24 * 60 * 60 * 1000;

const CRATES_IO_SOURCES = new Set([
  "registry+https://github.com/rust-lang/crates.io-index",
  "sparse+https://index.crates.io/",
]);

export interface LockedCrate {
  name: string;
  version: string;
}

export interface Exemption extends LockedCrate {
  reason: string;
}

export interface TooNew extends LockedCrate {
  published: Date;
}

/** The crates.io packages a Cargo.lock pins; path and git packages are left out. */
export function parseLockfile(text: string): LockedCrate[] {
  const crates: LockedCrate[] = [];
  for (const block of text.split(/^\[\[package\]\]$/m).slice(1)) {
    const field = (key: string): string | undefined =>
      new RegExp(`^${key} = "([^"]*)"$`, "m").exec(block)?.[1];
    const name = field("name");
    const version = field("version");
    const source = field("source");
    if (name && version && source && CRATES_IO_SOURCES.has(source)) {
      crates.push({ name, version });
    }
  }
  return crates;
}

/** The sparse-index path of a crate, per https://doc.rust-lang.org/cargo/reference/registry-index.html#index-files. */
export function indexPath(name: string): string {
  const lower = name.toLowerCase();
  if (lower.length <= 2) return `${lower.length}/${lower}`;
  if (lower.length === 3) return `3/${lower[0]}/${lower}`;
  return `${lower.slice(0, 2)}/${lower.slice(2, 4)}/${lower}`;
}

/** When crates.io published `version` of `name`, or `undefined` when its index entry predates the `pubtime` field. */
export async function publishTime(
  crate: LockedCrate,
  fetchIndex: (path: string) => Promise<string>,
): Promise<Date | undefined> {
  const lines = (await fetchIndex(indexPath(crate.name))).split("\n");
  for (const line of lines) {
    if (!line) continue;
    const entry = JSON.parse(line) as { vers: string; pubtime?: string };
    if (entry.vers === crate.version) {
      return entry.pubtime ? new Date(entry.pubtime) : undefined;
    }
  }
  throw new Error(`${crate.name}@${crate.version} is not in the crates.io index`);
}

/** The locked crates published within `MINIMUM_AGE_MS` of `now` that no exemption names. */
export async function findTooNew(
  crates: readonly LockedCrate[],
  exemptions: readonly Exemption[],
  now: Date,
  fetchIndex: (path: string) => Promise<string>,
): Promise<TooNew[]> {
  const exempt = new Set(exemptions.map((e) => `${e.name}@${e.version}`));
  const checked = await Promise.all(
    crates
      .filter((crate) => !exempt.has(`${crate.name}@${crate.version}`))
      .map(async (crate) => ({ ...crate, published: await publishTime(crate, fetchIndex) })),
  );
  return checked.filter(
    (crate): crate is TooNew =>
      crate.published !== undefined &&
      now.getTime() - crate.published.getTime() < MINIMUM_AGE_MS,
  );
}

async function fetchCratesIoIndex(path: string): Promise<string> {
  const response = await fetch(`https://index.crates.io/${path}`, {
    headers: { "user-agent": "udibo-http-error-release-age-check" },
  });
  if (!response.ok) {
    throw new Error(`index.crates.io/${path} answered ${response.status}`);
  }
  return await response.text();
}

/** Checks `Cargo.lock` in `dir` and returns the process exit code. */
export async function main(
  dir: string,
  now: Date = new Date(),
  fetchIndex: (path: string) => Promise<string> = fetchCratesIoIndex,
): Promise<number> {
  const crates = parseLockfile(readFileSync(`${dir}/Cargo.lock`, "utf8"));
  const { exemptions } = JSON.parse(
    readFileSync(`${dir}/release-age-exemptions.json`, "utf8"),
  ) as { exemptions: Exemption[] };
  const tooNew = await findTooNew(crates, exemptions, now, fetchIndex);
  for (const crate of tooNew) {
    console.error(
      `${crate.name}@${crate.version} was published ${crate.published.toISOString()}, less than 3 days ago`,
    );
  }
  if (tooNew.length === 0) {
    console.log(`All ${crates.length} crates.io packages in Cargo.lock are at least 3 days old.`);
    return 0;
  }
  return 1;
}

if (process.argv[1] === fileURLToPath(import.meta.url)) {
  process.exitCode = await main(process.cwd());
}
