import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Checks {@code Release.java}. Run from {@code java/}:
 *
 * <pre>javac -d build/scripts scripts/Release.java scripts/ReleaseTest.java
 * java -cp build/scripts ReleaseTest</pre>
 */
public final class ReleaseTest {
  private static final List<String> failures = new ArrayList<>();
  private static int checks;

  private ReleaseTest() {}

  private static void check(boolean ok, String what) {
    checks++;
    if (!ok) failures.add(what);
  }

  private static void equal(Object actual, Object expected, String what) {
    check(expected.equals(actual), what + ": expected <" + expected + "> but was <" + actual + ">");
  }

  private static Release.Version v(int major, int minor, int patch) {
    return new Release.Version(major, minor, patch);
  }

  private static Release.Commit commit(String message, String... files) {
    return new Release.Commit("0123456789abcdef", message, List.of(files));
  }

  public static void main(String[] args) {
    shippedPaths();
    classifying();
    planning();
    files();
    if (!failures.isEmpty()) {
      failures.forEach(f -> System.err.println("FAIL " + f));
      System.exit(1);
    }
    System.out.println(checks + " checks passed");
  }

  static void shippedPaths() {
    check(Release.shipped("java/src/main/java/com/udibo/X.java"), "main sources ship");
    check(Release.shipped("java/build.gradle.kts"), "the build file ships");
    check(Release.shipped("java/gradle/libs.versions.toml"), "the catalog ships");
    check(!Release.shipped("java/src/test/java/XTest.java"), "tests do not ship");
    check(!Release.shipped("java/src/snippets/java/Examples.java"), "snippets do not ship");
    check(!Release.shipped("java/README.md"), "the README does not ship");
    check(!Release.shipped("typescript/src/mod.ts"), "other languages do not ship");
    check(!Release.shipped("java/consumer/build.gradle.kts"), "the consumer does not ship");
  }

  static void classifying() {
    equal(Release.classify("feat(java): add x", false).level(), Release.MINOR, "feat");
    equal(Release.classify("fix: y", false).level(), Release.PATCH, "fix");
    equal(Release.classify("perf: y", false).level(), Release.PATCH, "perf");
    equal(Release.classify("revert: y", false).level(), Release.PATCH, "revert");
    equal(Release.classify("chore(deps): bump", false).level(), Release.PATCH, "chore(deps)");
    equal(Release.classify("build(deps): bump", false).level(), Release.PATCH, "build(deps)");
    equal(Release.classify("chore(java): tidy", false).level(), Release.NONE, "chore");
    equal(Release.classify("docs: words", false).level(), Release.NONE, "docs");
    equal(Release.classify("not conventional", false).level(), Release.NONE, "free text");
    equal(Release.classify("feat!: drop", false).level(), Release.MINOR, "breaking before 1.0");
    equal(Release.classify("feat!: drop", true).level(), Release.MAJOR, "breaking after 1.0");
    equal(
        Release.classify("fix: y\n\nBREAKING CHANGE: z", true).level(),
        Release.MAJOR,
        "breaking footer");
    equal(Release.classify("fix(java): refuse z", false).subject(), "refuse z", "subject");
  }

  static void planning() {
    String changelog = "# Changelog\n\n## 0.1.0\n\n- First version.\n";
    Optional<Release.Plan> first = Release.plan(null, v(0, 1, 0), List.of(), changelog);
    check(first.isPresent() && first.get().prepared(), "the first release is prepared");
    equal(first.get().notes(), "- First version.\n", "first release notes from the changelog");
    equal(first.get().version().tag(), "java/v0.1.0", "tag");

    List<Release.Commit> commits =
        List.of(
            commit("fix(java): refuse a bad status", "java/src/main/java/A.java"),
            commit("feat(java): add a builder", "java/src/test/java/ATest.java"),
            commit("docs(java): explain", "java/src/main/java/A.java"));
    Optional<Release.Plan> patch = Release.plan(v(0, 1, 0), v(0, 1, 0), commits, changelog);
    equal(patch.get().version(), v(0, 1, 1), "only the shipped fix counts");
    check(!patch.get().prepared(), "a computed release is not prepared");
    equal(
        patch.get().notes(),
        "### Bug fixes\n\n- refuse a bad status (01234567)\n",
        "notes list the shipped fix");

    check(
        Release.plan(v(0, 1, 0), v(0, 1, 0), List.of(commits.get(2)), changelog).isEmpty(),
        "nothing to release");
    Optional<Release.Plan> minor =
        Release.plan(
            v(0, 1, 3),
            v(0, 1, 3),
            List.of(commit("feat: more", "java/src/main/java/B.java")),
            changelog);
    equal(minor.get().version(), v(0, 2, 0), "feat is minor");

    String prepared = changelog.replace("## 0.1.0", "## 0.2.0 (2026-12-12)\n\n- Hand.\n\n## 0.1.0");
    Optional<Release.Plan> byHand = Release.plan(v(0, 1, 0), v(0, 2, 0), commits, prepared);
    check(byHand.get().prepared(), "a hand bump is prepared");
    equal(byHand.get().notes(), "- Hand.\n", "a hand bump keeps its notes");
  }

  static void files() {
    String properties = "org.gradle.caching=true\nversion=0.1.0\n";
    equal(Release.propertiesVersion(properties), Optional.of(v(0, 1, 0)), "reads the version");
    equal(
        Release.withVersion(properties, v(0, 2, 0)),
        "org.gradle.caching=true\nversion=0.2.0\n",
        "writes the version");
    equal(
        Release.readmeWithVersion(
            "implementation(\"com.udibo:udibo-http-error:0.1.0\")\n"
                + "<groupId>com.udibo</groupId>\n  <artifactId>udibo-http-error</artifactId>\n"
                + "  <version>0.1.0</version>\n<version>9.9.9</version>\n",
            v(0, 2, 0)),
        "implementation(\"com.udibo:udibo-http-error:0.2.0\")\n"
            + "<groupId>com.udibo</groupId>\n  <artifactId>udibo-http-error</artifactId>\n"
            + "  <version>0.2.0</version>\n<version>9.9.9</version>\n",
        "bumps only the udibo install snippets");
    Release.Plan plan = new Release.Plan(v(0, 2, 0), "- x\n", false);
    equal(
        Release.withEntry(
            "# Changelog\n\nIntro.\n\n## 0.1.0\n\n- First.\n",
            plan,
            LocalDate.of(2026, 12, 12),
            "udibo/http-error"),
        "# Changelog\n\nIntro.\n\n## [0.2.0](https://github.com/udibo/http-error/releases/tag/"
            + "java%2Fv0.2.0) (2026-12-12)\n\n- x\n\n## 0.1.0\n\n- First.\n",
        "adds the section above the last one");
    equal(Release.json("a\"b\\c\nd\u0001"), "\"a\\\"b\\\\c\\nd\\u0001\"", "json");
    check(Files.exists(Path.of("scripts", "Release.java")), "run from java/");
  }
}
