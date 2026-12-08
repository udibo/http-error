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
- Commits use `chore`, `test` or `docs` types: a Java change must never cut a
  TypeScript release.
- Nothing is published. Never publish to Maven Central, reserve a namespace or
  tag a `java/v*` release without an explicit request from the founder.
- Javadoc examples are regions of `src/snippets/java/.../Examples.java`,
  shown with `{@snippet class=... region=...}`; the build compiles them.
- Releases go through `.github/workflows/java-release.yml`, off until the
  repository variable `JAVA_RELEASE_ENABLED` is `true`; it uploads to the
  Central Publisher Portal as USER_MANAGED, so a person still presses Publish.
  Record breaking changes in `CHANGELOG.md`.
