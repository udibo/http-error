import { readdirSync, readFileSync } from "node:fs";
import { join } from "node:path";
import { fileURLToPath } from "node:url";

import { describe, expect, it } from "vitest";
import { parse } from "yaml";

interface Step {
  name?: string;
  uses?: string;
  run?: string;
  env?: Record<string, string>;
  with?: Record<string, unknown>;
}
type Permissions = Record<string, string> | "read-all" | "write-all";
interface Job {
  name?: string;
  needs?: string | string[];
  if?: string;
  environment?: string | { name: string; url?: string };
  permissions?: Permissions;
  uses?: string;
  steps?: Step[];
}
interface Workflow {
  on: Record<string, unknown> & { pull_request?: object | null };
  permissions?: Permissions;
  concurrency?: { group: string; "cancel-in-progress": boolean | string };
  jobs: Record<string, Job>;
}

const TRUSTED_PUBLISHING_MIN_NPM = "11.5.1";

const workflowsDir = fileURLToPath(
  new URL("../../.github/workflows/", import.meta.url),
);
const workflowFiles = readdirSync(workflowsDir).filter((name) =>
  /\.ya?ml$/.test(name),
);
const workflows = workflowFiles.map((file) => {
  const text = readFileSync(join(workflowsDir, file), "utf8");
  const code = text
    .split("\n")
    .filter((line) => !line.trimStart().startsWith("#"))
    .join("\n");
  return { file, code, workflow: parse(text) as Workflow };
});
const ci = workflows.find(({ file }) => file === "ci.yml")!;
const release = ci.workflow.jobs.release!;

function environmentName(job: Job): string | undefined {
  return typeof job.environment === "string"
    ? job.environment
    : job.environment?.name;
}

function grantsIdToken(permissions: Permissions | undefined): boolean {
  return permissions === "write-all"
    ? true
    : typeof permissions === "object" && permissions["id-token"] !== undefined;
}

const NPM_SELF_INSTALL = /\bnpm\s+(?:i|install|add)\b.*\snpm@/;

function jobsMatching(predicate: (job: Job) => boolean): string[] {
  return workflows.flatMap(({ file, workflow }) =>
    Object.entries(workflow.jobs)
      .filter(([, job]) => predicate(job))
      .map(([name]) => `${file}: ${name}`),
  );
}

function compareVersions(a: string, b: string): number {
  const [left, right] = [a, b].map((version) => version.split(".").map(Number));
  for (let index = 0; index < 3; index++) {
    const difference = left![index]! - right![index]!;
    if (difference !== 0) return difference;
  }
  return 0;
}

const LANGUAGE_GATES = [
  ["ci.yml", "TypeScript CI"],
  ["csharp.yml", "C# CI"],
  ["go.yml", "Go CI"],
  ["java.yml", "Java CI"],
  ["php.yml", "PHP CI"],
  ["python.yml", "Python CI"],
  ["ruby.yml", "Ruby CI"],
  ["rust.yml", "Rust CI"],
] as const;

describe("language workflows", () => {
  it.each(LANGUAGE_GATES)(
    "%s ends in one %s check that reports on every pull request and waits for every job",
    (file, name) => {
      const { on, jobs } = workflows.find(
        (candidate) => candidate.file === file,
      )!.workflow;
      expect(on).toHaveProperty("pull_request");
      expect(on.pull_request ?? {}).not.toHaveProperty("paths");
      expect(on.pull_request ?? {}).not.toHaveProperty("paths-ignore");
      const { gate, ...rest } = jobs;
      const checks = Object.entries(rest)
        .filter(([, job]) => job.environment === undefined)
        .map(([id]) => id);
      expect(gate?.name).toBe(name);
      expect(gate?.if).toBe("always()");
      expect(new Set(gate?.needs)).toEqual(new Set(checks));
    },
  );

  it.each(LANGUAGE_GATES)(
    "%s cancels the run a newer push to a pull request replaces, and never one on main",
    (file) => {
      const { concurrency } = workflows.find(
        (candidate) => candidate.file === file,
      )!.workflow;
      const cancelsOffMain = [
        ["${{ github.ref }}", "${{ github.ref != 'refs/heads/main' }}"],
        [
          "${{ github.ref == 'refs/heads/main' && github.run_id || github.ref }}",
          true,
        ],
      ] as const;
      expect(
        cancelsOffMain.some(
          ([group, cancel]) =>
            concurrency?.group.endsWith(`-${group}`) &&
            concurrency["cancel-in-progress"] === cancel,
        ),
      ).toBe(true);
    },
  );

  it("gives each workflow a concurrency group of its own, so none cancels another's run", () => {
    const groups = LANGUAGE_GATES.map(([file]) =>
      workflows
        .find((candidate) => candidate.file === file)!
        .workflow.concurrency?.group.replace("${{ github.workflow }}", file),
    );
    expect(new Set(groups).size).toBe(LANGUAGE_GATES.length);
  });
});

describe("release job", () => {
  it("runs in the release environment, which only main can deploy to", () => {
    expect(environmentName(release)).toBe("release");
  });

  it("pushes the release commit over SSH with the deploy key that bypasses the main ruleset", () => {
    const checkout = release.steps!.find((step) =>
      step.uses?.startsWith("actions/checkout@"),
    );
    expect(checkout?.with?.["ssh-key"]).toBe("${{ secrets.DEPLOY_KEY }}");
    const { repositoryUrl } = JSON.parse(
      readFileSync(new URL("../.releaserc.json", import.meta.url), "utf8"),
    ) as { repositoryUrl?: string };
    expect(repositoryUrl).toBe("git@github.com:udibo/http-error.git");
  });

  it("waits for the test and package jobs", () => {
    expect(release.needs).toEqual(["test", "package"]);
  });

  it("runs only for a push to main while releases are enabled", () => {
    expect(release.if?.replace(/\s+/g, " ").trim()).toBe(
      "github.event_name == 'push' && github.ref == 'refs/heads/main' && vars.RELEASE_ENABLED == 'true'",
    );
  });

  it("mints an OIDC token for npm and JSR", () => {
    expect(release.permissions).toEqual({
      contents: "write",
      "id-token": "write",
      issues: "write",
      "pull-requests": "write",
    });
  });

  it("passes semantic-release no npm credential", () => {
    const step = release.steps!.find((candidate) =>
      candidate.run?.includes("semantic-release"),
    );
    expect(step?.env).toEqual({ GITHUB_TOKEN: "${{ secrets.GITHUB_TOKEN }}" });
  });

  it("does not let setup-node write an .npmrc or restore a dependency cache", () => {
    const setupNode = release.steps!.find((step) =>
      step.uses?.startsWith("actions/setup-node@"),
    );
    expect(setupNode?.with).toEqual({ "node-version": 24 });
  });

  it("restores no cache in any step", () => {
    expect(
      release
        .steps!.filter(
          (step) =>
            step.uses?.startsWith("actions/cache") ||
            (step.with !== undefined && "cache" in step.with),
        )
        .map((step) => step.name ?? step.uses),
    ).toEqual([]);
  });

  it("installs an exact npm that supports trusted publishing", () => {
    const installs = release.steps!.flatMap((step) =>
      (step.run ?? "")
        .split("\n")
        .map((line) => line.trim())
        .filter((line) => NPM_SELF_INSTALL.test(line)),
    );
    expect(installs).toHaveLength(1);
    expect(installs[0]).toMatch(/^npm install -g npm@\d+\.\d+\.\d+$/);
    const version = installs[0]!.slice("npm install -g npm@".length);
    expect(
      compareVersions(version, TRUSTED_PUBLISHING_MIN_NPM),
    ).toBeGreaterThanOrEqual(0);
  });
});

describe("every workflow", () => {
  it("runs no job but the release jobs in an environment", () => {
    expect(jobsMatching((job) => environmentName(job) !== undefined)).toEqual([
      "ci.yml: release",
      "csharp-release.yml: version",
      "csharp-release.yml: release",
      "java-release.yml: version",
      "java-release.yml: publish",
      "php-release.yml: version",
      "php-release.yml: release",
      "python-release.yml: publish",
      "ruby-release.yml: version",
      "ruby-release.yml: release",
      "rust-release.yml: version",
      "rust-release.yml: release",
      "tag-release.yml: tag",
    ]);
  });

  it("lets no job but the release jobs mint an OIDC token", () => {
    expect(
      workflows
        .filter(({ workflow }) => grantsIdToken(workflow.permissions))
        .map(({ file }) => file),
    ).toEqual([]);
    expect(jobsMatching((job) => grantsIdToken(job.permissions))).toEqual([
      "ci.yml: release",
      "csharp-release.yml: release",
      "python-release.yml: publish",
      "ruby-release.yml: release",
      "rust-release.yml: release",
    ]);
  });

  it.each([
    ["java-release.yml", "version"],
    ["php-release.yml", "version"],
    ["tag-release.yml", "tag"],
  ])(
    "%s creates its release tag with the deploy key, like the release commit",
    (file, name) => {
      const job = workflows.find((candidate) => candidate.file === file)!
        .workflow.jobs[name]!;
      const checkout = job.steps!.find((step) =>
        step.uses?.startsWith("actions/checkout@"),
      );
      expect(checkout?.with?.["ssh-key"]).toBe("${{ secrets.DEPLOY_KEY }}");
      const scripts = job.steps!.map((step) => step.run ?? "").join("\n");
      expect(scripts).toMatch(/git push .*origin .*refs\/tags\//);
      expect(scripts).not.toContain("/git/refs");
    },
  );

  it.each([
    ["java-release.yml", ["workflow_dispatch", "workflow_run"]],
    ["python-release.yml", ["workflow_dispatch"]],
  ])(
    "%s publishes only from a dispatched run, so a pushed tag starts no second one",
    (file, triggers) => {
      const { on } = workflows.find(
        (candidate) => candidate.file === file,
      )!.workflow;
      expect(new Set(Object.keys(on))).toEqual(new Set(triggers));
    },
  );

  it("tags Go and Python releases only from main, once the version and its CI are checked", () => {
    const { on, jobs } = workflows.find(
      ({ file }) => file === "tag-release.yml",
    )!.workflow;
    expect(Object.keys(on)).toEqual(["workflow_dispatch"]);
    const {
      if: condition,
      permissions,
      env,
      steps,
    } = jobs.tag! as Job & {
      env?: Record<string, string>;
    };
    expect(condition).toBe("github.ref == 'refs/heads/main'");
    expect(permissions).toEqual({ contents: "read", actions: "write" });
    expect(env?.TAG).toBe("${{ inputs.tag }}");
    expect(steps!.map((step) => step.name ?? step.uses?.split("@")[0])).toEqual(
      [
        "actions/checkout",
        "Check the tag names a new version of a package tagged here",
        "Require the package's CI to have passed on what is tagged",
        "Tag the release",
        "Start the PyPI publishing run",
      ],
    );
    const [, check, passed, tag, dispatch] = steps!;
    expect(check!.run).toContain("^(go|python)/v");
    expect(passed!.run).toContain("!= success ]");
    expect(tag!.run).toBe('git push origin "$GITHUB_SHA:refs/tags/$TAG"');
    expect(dispatch!.run).toContain(
      'python-release.yml/dispatches" -f ref="$TAG"',
    );
    for (const step of steps!) expect(step.run ?? "").not.toContain("${{");
  });

  it("restricts RubyGems OIDC to owner-enabled successful main builds", () => {
    const ruby = workflows.find(
      ({ file }) => file === "ruby-release.yml",
    )!.workflow;
    const job = ruby.jobs.release!;
    expect(environmentName(job)).toBe("rubygems");
    expect(job.if).toBe(
      "vars.RUBY_RELEASE_ENABLED == 'true' && github.event.workflow_run.conclusion == 'success' && contains(fromJSON('[\"push\",\"workflow_dispatch\"]'), github.event.workflow_run.event) && github.event.workflow_run.head_repository.full_name == github.repository && needs.version.outputs.tag != ''",
    );
    expect(ruby.on).toEqual({
      workflow_run: {
        workflows: ["Ruby CI"],
        types: ["completed"],
        branches: ["main"],
      },
    });
  });

  it("publishes crates only from the crates-io environment, once RUST_RELEASE_ENABLED is set", () => {
    const rustRelease = workflows.find(
      ({ file }) => file === "rust-release.yml",
    )!.workflow.jobs.release!;
    expect(environmentName(rustRelease)).toBe("crates-io");
    expect(rustRelease.if).toBe(
      "vars.RUST_RELEASE_ENABLED == 'true' && github.event_name == 'workflow_dispatch' && needs.version.outputs.sha != ''",
    );
  });

  it("uploads to Maven Central only from the maven-central environment, once JAVA_RELEASE_ENABLED is set", () => {
    const javaRelease = workflows.find(
      ({ file }) => file === "java-release.yml",
    )!.workflow.jobs.publish!;
    expect(environmentName(javaRelease)).toBe("maven-central");
    expect(javaRelease.if).toBe(
      "vars.JAVA_RELEASE_ENABLED == 'true' && github.ref_type == 'tag'",
    );
    expect(grantsIdToken(javaRelease.permissions)).toBe(false);
  });

  it("updates the Composer mirror only from the owner-gated PHP environment", () => {
    const phpRelease = workflows.find(({ file }) => file === "php-release.yml")!
      .workflow.jobs.release!;
    expect(environmentName(phpRelease)).toBe("php-release");
    expect(phpRelease.if?.trim()).toMatch(
      /^vars\.PHP_RELEASE_ENABLED == 'true' &&/,
    );
    expect(phpRelease.permissions).toEqual({ contents: "write" });
    const push = phpRelease.steps!.find((step) =>
      step.run?.includes("php/scripts/split.sh"),
    )!;
    expect(push.env).toEqual({
      MIRROR_KEY: "${{ secrets.PHP_MIRROR_KEY }}",
      TAG: "${{ needs.version.outputs.tag }}",
    });
    expect(push.run).toContain("-o StrictHostKeyChecking=yes");
    expect(push.run).not.toContain("https://github.com");
  });

  it("runs no workflow on pull_request_target", () => {
    expect(
      workflows
        .filter(({ workflow }) => "pull_request_target" in workflow.on)
        .map(({ file }) => file),
    ).toEqual([]);
  });

  it("references no stored npm credential", () => {
    expect(
      workflows
        .filter(({ code }) =>
          /NPM_TOKEN|NODE_AUTH_TOKEN|registry-url/.test(code),
        )
        .map(({ file }) => file),
    ).toEqual([]);
  });
});

describe("the TypeScript package's place in the repository", () => {
  const packageDir = fileURLToPath(new URL("../", import.meta.url));
  const read = (path: string): string =>
    readFileSync(join(packageDir, path), "utf8");
  const releaseConfig = JSON.parse(read(".releaserc.json")) as {
    tagFormat: string;
    plugins: (string | [string, Record<string, unknown>])[];
  };
  const pluginNames = releaseConfig.plugins.map((plugin) =>
    typeof plugin === "string" ? plugin : plugin[0],
  );

  it("counts every file the npm and JSR packages publish and nothing they exclude", () => {
    const paths = (releaseConfig.plugins[0]![1] as { paths: string[] }).paths;
    const counted = (file: string): boolean =>
      paths.some((path) =>
        path.endsWith("/") ? file.startsWith(path) : file === path,
      );
    const jsr = JSON.parse(read("jsr.json")) as {
      publish: { include: string[]; exclude: string[] };
    };
    const npm = JSON.parse(read("package.json")) as { files: string[] };
    const build = JSON.parse(read("tsconfig.build.json")) as {
      include: string[];
      exclude: string[];
    };
    const published = [
      ...jsr.publish.include,
      ...npm.files.filter((file) => file !== "dist" && !file.startsWith("!")),
      ...build.include.map((dir) => `${dir}/**/*.ts`),
    ];
    const uncounted = published.filter(
      (pattern) =>
        !counted(
          `typescript/${pattern.replace("**/", "nested/").replace("*", "sample")}`,
        ),
    );
    expect(uncounted).toEqual([]);
    expect(paths).toEqual(
      expect.arrayContaining(
        [...jsr.publish.exclude, ...build.exclude].map(
          (pattern) => `!typescript/${pattern}`,
        ),
      ),
    );
  });

  it("keeps the bare version tags of earlier releases", () => {
    expect(releaseConfig.tagFormat).toBe("${version}");
  });

  it("analyzes only the commits that change a published file", () => {
    expect(pluginNames[0]).toBe("./scripts/release-paths.ts");
    expect(releaseConfig.plugins[0]![1]).toMatchObject({
      paths: [
        "typescript/src/",
        "!typescript/src/**/*.test.ts",
        "typescript/README.md",
        "typescript/LICENSE",
        "typescript/package.json",
        "typescript/jsr.json",
        "typescript/tsconfig.json",
        "typescript/tsconfig.build.json",
      ],
      preset: "conventionalcommits",
    });
    expect(pluginNames).not.toContain("@semantic-release/commit-analyzer");
    expect(pluginNames).not.toContain(
      "@semantic-release/release-notes-generator",
    );
  });

  it("names its directory for npm provenance and links", () => {
    const manifest = JSON.parse(read("package.json")) as {
      repository: { directory?: string };
    };
    expect(manifest.repository.directory).toBe("typescript");
  });

  it("publishes the same license the repository carries", () => {
    expect(read("LICENSE")).toBe(read("../LICENSE"));
  });

  it("runs every CI command from typescript/", () => {
    const workflow = ci.workflow as Workflow & {
      defaults?: { run?: { "working-directory"?: string } };
    };
    expect(workflow.defaults?.run?.["working-directory"]).toBe("typescript");
    const pnpmSetups = Object.values(workflow.jobs).flatMap((job) =>
      (job.steps ?? []).filter((step) =>
        step.uses?.startsWith("pnpm/action-setup@"),
      ),
    );
    expect(pnpmSetups.length).toBeGreaterThan(0);
    for (const step of pnpmSetups)
      expect(step.with).toEqual({
        package_json_file: "typescript/package.json",
      });
  });

  it("runs CI on a push that changes the package, the conformance suite, or CI itself", () => {
    expect(ci.workflow.on.push).toEqual({
      paths: [
        "typescript/**",
        "conformance/**",
        ".github/workflows/ci.yml",
        ".github/codecov.yml",
      ],
    });
  });

  it("runs the TypeScript jobs on a pull request that changes the package, the conformance suite, or any workflow", () => {
    const detect = ci.workflow.jobs.changes!.steps!.find((step) =>
      step.run?.includes("grep -qE"),
    )!.run!;
    const pattern = new RegExp(/grep -qE '([^']+)'/.exec(detect)![1]!);
    const paths = [
      "typescript/src/index.ts",
      "conformance/vectors.json",
      ".github/workflows/ruby.yml",
      ".github/codecov.yml",
      "ruby/typescript/x.rb",
      "README.md",
    ];
    expect(paths.filter((path) => pattern.test(path))).toEqual(
      paths.slice(0, 4),
    );
    for (const job of [ci.workflow.jobs.test!, ci.workflow.jobs.package!]) {
      expect(job.needs).toBe("changes");
      expect(job.if).toBe("needs.changes.outputs.typescript == 'true'");
    }
  });
});
