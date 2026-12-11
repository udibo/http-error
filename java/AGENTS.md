# Java agent instructions

This directory is the Java port of `@udibo/http-error`: the Gradle build for
`com.udibo:udibo-http-error` (JPMS module `com.udibo.httperror`). It keeps the
TypeScript package's behavior with an idiomatic Java API and passes
`../conformance/vectors/problem-details.json`; a behavior change goes into the
vectors first, then into every package. Run every command from `java/`.

## Gates

CI (`.github/workflows/java.yml`) runs these on JDK 21 and 25:

- `./gradlew build spotlessCheck`, then `./gradlew publishAllPublicationsToStagingRepository` and `./gradlew -p consumer run` (the clean-consumer check against the locally staged artifact). `build` compiles with Error Prone, NullAway and
  `-Xlint:all -Werror`, runs the vector and unit tests, enforces the JaCoCo
  floor (90% lines, 85% branches) and builds Javadoc with doclint as errors.
- `java scripts/ReleaseAge.java`: refuses a locked version younger than three
  days.
- `scripts/ReleaseTest.java`: checks the release planner.
- OSV-Scanner over the lockfiles.

`./gradlew spotlessApply` formats the code (google-java-format).

## Rules

- Java 21 is the minimum (`options.release = 21`). Do not use APIs newer than
  21 without a runtime check.
- Every version is pinned in `gradle/libs.versions.toml`. Dependency locking
  (`*.lockfile`) and verification (`gradle/verification-metadata.xml`) are on.
  After changing a version, run
  `./gradlew resolveAndLockAll --write-locks --write-verification-metadata sha256 build spotlessCheck`
  and commit the three files. Never take a release younger than three days; an
  exemption goes in `release-age-exemptions.txt` with the founder's approval
  and a reason.
- `jackson-core` (streaming only) is the one runtime dependency. JSpecify is an
  annotation-only API dependency; the Servlet API is optional
  (`requires static`) and only `com.udibo.httperror.servlet` uses it.
- Every package is `@NullMarked`; every public item has Javadoc.
- Commits use Conventional Commits. A Java-only change touches no file the
  TypeScript package publishes, so `feat` and `fix` release only Java; use
  `chore`, `test`, `ci` or `docs` for anything that would otherwise release
  TypeScript.
- Releases are automatic: `scripts/Release.java` picks the version from the
  Conventional Commits on `main` that change a published file (`feat` minor;
  `fix`, `perf`, `revert` and `chore(deps)` patch; breaking minor before 1.0),
  and `.github/workflows/java-release.yml` commits, tags and publishes it to
  Maven Central. A version bumped by hand in `gradle.properties`, with its
  `CHANGELOG.md` section, is released as written. Never publish by hand or
  push a `java/v*` tag without an explicit request from the founder; the
  workflow stays off behind `JAVA_RELEASE_ENABLED`.
- Javadoc examples are regions of `src/snippets/java/.../Examples.java`,
  shown with `{@snippet class=... region=...}`; the build compiles them.
- Record breaking changes between 0.x releases in `CHANGELOG.md`.
