import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Decides and prepares the next Java release, as the Python port's {@code scripts/release.py} and
 * Go's {@code internal/release} do. Run from the repository root:
 *
 * <pre>java java/scripts/Release.java HEAD</pre>
 *
 * <p>Only commits since the last {@code java/v*} tag that change a file the published artifacts are
 * built from count, and their Conventional Commit types choose the bump: {@code feat} is minor;
 * {@code fix}, {@code perf}, {@code revert} and {@code chore(deps)} or {@code build(deps)} are
 * patch; a breaking change is major, or minor before 1.0, as the other languages' releases do.
 *
 * <p>When {@code gradle.properties} already names a version above the last tag, that version was
 * prepared by hand (its changelog section written in a pull request) and is released as it is; the
 * first release, with no tag yet, is always prepared this way. Otherwise the script bumps {@code
 * gradle.properties} and the install snippets in {@code README.md}, and adds a changelog section
 * listing the commits.
 *
 * <p>It prints JSON with {@code tag}, {@code version} and {@code notes}, or nothing when there is
 * nothing to release. It uses only the JDK.
 */
public final class Release {
  static final String TAG_PREFIX = "java/v";

  /**
   * Repository paths whose changes alter what a Maven Central user gets: the published sources and
   * the build files that shape their POMs.
   */
  static final List<String> SHIPPED =
      List.of(
          "java/src/main/",
          "java/build.gradle.kts",
          "java/settings.gradle.kts",
          "java/gradle/libs.versions.toml");

  static final List<String> SECTIONS =
      List.of(
          "Breaking changes", "Features", "Bug fixes", "Performance", "Reverts", "Dependencies");
  static final int NONE = 0;
  static final int PATCH = 1;
  static final int MINOR = 2;
  static final int MAJOR = 3;

  private static final Pattern TAG = Pattern.compile("^java/v(\\d+)\\.(\\d+)\\.(\\d+)$");
  private static final Pattern VERSION = Pattern.compile("^(\\d+)\\.(\\d+)\\.(\\d+)$");
  private static final Pattern HEADER = Pattern.compile("^(\\w+)(?:\\(([^)]*)\\))?(!)?: (.+)$");
  private static final Pattern PROPERTY =
      Pattern.compile("(?m)^version[ \\t]*=[ \\t]*(\\S*)[ \\t]*$");

  private Release() {}

  /** A version, {@code X.Y.Z}. */
  record Version(int major, int minor, int patch) implements Comparable<Version> {
    static Optional<Version> parse(String value) {
      Matcher match = VERSION.matcher(value.trim());
      return match.matches() ? Optional.of(of(match)) : Optional.empty();
    }

    static Optional<Version> fromTag(String tag) {
      Matcher match = TAG.matcher(tag.trim());
      return match.matches() ? Optional.of(of(match)) : Optional.empty();
    }

    private static Version of(Matcher match) {
      return new Version(
          Integer.parseInt(match.group(1)),
          Integer.parseInt(match.group(2)),
          Integer.parseInt(match.group(3)));
    }

    Version bumped(int level) {
      return switch (level) {
        case MAJOR -> new Version(major + 1, 0, 0);
        case MINOR -> new Version(major, minor + 1, 0);
        default -> new Version(major, minor, patch + 1);
      };
    }

    String tag() {
      return TAG_PREFIX + this;
    }

    @Override
    public int compareTo(Version other) {
      int byMajor = Integer.compare(major, other.major);
      if (byMajor != 0) return byMajor;
      int byMinor = Integer.compare(minor, other.minor);
      return byMinor != 0 ? byMinor : Integer.compare(patch, other.patch);
    }

    @Override
    public String toString() {
      return major + "." + minor + "." + patch;
    }
  }

  /** One commit: its hash, full message and the repository paths it changes. */
  record Commit(String hash, String message, List<String> files) {}

  /** The release to make; {@code prepared} when gradle.properties already named the version. */
  record Plan(Version version, String notes, boolean prepared) {}

  /** A commit's bump, changelog section and subject. */
  record Change(int level, String section, String subject) {}

  static boolean shipped(String path) {
    if (path.contains("/src/test/") || path.contains("/src/snippets/")) return false;
    return SHIPPED.stream().anyMatch(prefix -> path.equals(prefix) || path.startsWith(prefix));
  }

  static Change classify(String message, boolean stable) {
    String[] lines = message.strip().split("\n", -1);
    Matcher match = HEADER.matcher(lines[0]);
    if (!match.matches()) return new Change(NONE, "", lines[0]);
    String kind = match.group(1);
    String scope = match.group(2) == null ? "" : match.group(2);
    String subject = match.group(4);
    boolean breaking =
        match.group(3) != null
            || Arrays.stream(lines)
                .skip(1)
                .anyMatch(
                    l -> l.startsWith("BREAKING CHANGE:") || l.startsWith("BREAKING-CHANGE:"));
    if (breaking) return new Change(stable ? MAJOR : MINOR, "Breaking changes", subject);
    return switch (kind) {
      case "feat" -> new Change(MINOR, "Features", subject);
      case "fix" -> new Change(PATCH, "Bug fixes", subject);
      case "perf" -> new Change(PATCH, "Performance", subject);
      case "revert" -> new Change(PATCH, "Reverts", subject);
      case "build", "chore" ->
          scope.equals("deps")
              ? new Change(PATCH, "Dependencies", subject)
              : new Change(NONE, "", subject);
      default -> new Change(NONE, "", subject);
    };
  }

  /** The bump the commits call for and their release notes. */
  static Map.Entry<Integer, String> notesFor(Version last, List<Commit> commits) {
    int level = NONE;
    Map<String, List<String>> sections = new LinkedHashMap<>();
    for (Commit commit : commits) {
      if (commit.files().stream().noneMatch(Release::shipped)) continue;
      Change change = classify(commit.message(), last.major() >= 1);
      if (change.level() == NONE) continue;
      level = Math.max(level, change.level());
      sections
          .computeIfAbsent(change.section(), s -> new ArrayList<>())
          .add("- " + change.subject() + " (" + commit.hash().substring(0, 8) + ")");
    }
    List<String> parts = new ArrayList<>();
    for (String section : SECTIONS) {
      List<String> lines = sections.get(section);
      if (lines == null) continue;
      parts.add("### " + section + "\n\n" + String.join("\n", lines.stream().sorted().toList()));
    }
    return Map.entry(level, parts.isEmpty() ? "" : String.join("\n\n", parts) + "\n");
  }

  /** The body of the changelog's section for {@code version}, if it has one. */
  static Optional<String> changelogSection(String changelog, Version version) {
    Pattern heading =
        Pattern.compile("(?m)^## \\[?" + Pattern.quote(version.toString()) + "\\]?(?:[ (].*)?$");
    Matcher match = heading.matcher(changelog);
    if (!match.find()) return Optional.empty();
    String rest = changelog.substring(match.end());
    Matcher following = Pattern.compile("(?m)^## ").matcher(rest);
    String body = following.find() ? rest.substring(0, following.start()) : rest;
    return Optional.of(body.strip() + "\n");
  }

  /**
   * The release to make after {@code last} ({@code null} before the first release), or empty when
   * nothing calls for one.
   */
  static Optional<Plan> plan(
      Version last, Version current, List<Commit> commits, String changelog) {
    if (last == null || current.compareTo(last) > 0) {
      String notes =
          changelogSection(changelog, current)
              .orElseGet(() -> {
                String generated = last == null ? "" : notesFor(last, commits).getValue();
                return generated.isEmpty() ? "No user-facing changes.\n" : generated;
              });
      return Optional.of(new Plan(current, notes, true));
    }
    Map.Entry<Integer, String> found = notesFor(last, commits);
    if (found.getKey() == NONE) return Optional.empty();
    return Optional.of(new Plan(last.bumped(found.getKey()), found.getValue(), false));
  }

  /** {@code changelog} with the release's section above every earlier one. */
  static String withEntry(String changelog, Plan release, LocalDate date, String repository) {
    String version = release.version().toString();
    String entry =
        "## ["
            + version
            + "](https://github.com/"
            + repository
            + "/releases/tag/java%2Fv"
            + version
            + ") ("
            + date
            + ")\n\n"
            + release.notes()
            + "\n";
    Matcher first = Pattern.compile("(?m)^## ").matcher(changelog);
    if (!first.find()) return changelog.stripTrailing() + "\n\n" + entry;
    return changelog.substring(0, first.start()) + entry + changelog.substring(first.start());
  }

  /** The version {@code gradle.properties} names. */
  static Optional<Version> propertiesVersion(String properties) {
    Matcher match = PROPERTY.matcher(properties);
    return match.find() ? Version.parse(match.group(1)) : Optional.empty();
  }

  /** {@code gradle.properties} with its version set. */
  static String withVersion(String properties, Version version) {
    return PROPERTY.matcher(properties).replaceFirst("version=" + version);
  }

  /** The README with every {@code com.udibo} install snippet at {@code version}. */
  static String readmeWithVersion(String readme, Version version) {
    String gradle =
        Pattern.compile("(\"com\\.udibo:udibo-[a-z0-9-]+:)\\d+\\.\\d+\\.\\d+(\")")
            .matcher(readme)
            .replaceAll("$1" + version + "$2");
    return Pattern.compile(
            "(<groupId>com\\.udibo</groupId>\\s*<artifactId>udibo-[a-z0-9-]+</artifactId>\\s*"
                + "<version>)\\d+\\.\\d+\\.\\d+(</version>)")
        .matcher(gradle)
        .replaceAll("$1" + version + "$2");
  }

  /** {@code value} as a JSON string. */
  static String json(String value) {
    StringBuilder out = new StringBuilder("\"");
    for (char c : value.toCharArray()) {
      switch (c) {
        case '"' -> out.append("\\\"");
        case '\\' -> out.append("\\\\");
        case '\n' -> out.append("\\n");
        case '\r' -> out.append("\\r");
        case '\t' -> out.append("\\t");
        default -> {
          if (c < 0x20) out.append(String.format("\\u%04x", (int) c));
          else out.append(c);
        }
      }
    }
    return out.append('"').toString();
  }

  private static String git(String... args) throws IOException, InterruptedException {
    List<String> command = new ArrayList<>();
    command.add("git");
    command.addAll(List.of(args));
    Process process = new ProcessBuilder(command).redirectErrorStream(false).start();
    String out = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
    String err = new String(process.getErrorStream().readAllBytes(), StandardCharsets.UTF_8);
    if (process.waitFor() != 0) {
      throw new IOException("git " + String.join(" ", args) + " failed: " + err.strip());
    }
    return out.strip();
  }

  private static List<String> lines(String value) {
    return value.isEmpty() ? List.of() : List.of(value.split("\n"));
  }

  public static void main(String[] args) throws Exception {
    String head = "HEAD";
    Path root = Path.of("java");
    String repository = Optional.ofNullable(System.getenv("GITHUB_REPOSITORY")).orElse("");
    boolean dryRun = false;
    for (int i = 0; i < args.length; i++) {
      switch (args[i]) {
        case "--root" -> root = Path.of(args[++i]);
        case "--repository" -> repository = args[++i];
        case "--dry-run" -> dryRun = true;
        default -> head = args[i];
      }
    }
    if (repository.isEmpty()) throw new IllegalArgumentException("pass --repository owner/name");
    // A java/v* tag that is not merged into head means a newer run released past it.
    if (!git("tag", "--no-merged", head, "--list", TAG_PREFIX + "*").isEmpty()) return;
    Version last = null;
    String lastTag = null;
    for (String tag : lines(git("tag", "--merged", head, "--list", TAG_PREFIX + "*"))) {
      Optional<Version> version = Version.fromTag(tag);
      if (version.isPresent() && (last == null || version.get().compareTo(last) > 0)) {
        last = version.get();
        lastTag = tag;
      }
    }
    List<Commit> commits = new ArrayList<>();
    if (lastTag != null) {
      for (String hash : lines(git("rev-list", "--reverse", lastTag + ".." + head))) {
        commits.add(
            new Commit(
                hash,
                git("log", "-1", "--format=%B", hash),
                lines(git("diff-tree", "--root", "--no-commit-id", "--name-only", "-r", hash))));
      }
    }
    Path propertiesPath = root.resolve("gradle.properties");
    String properties = Files.readString(propertiesPath);
    Version current =
        propertiesVersion(properties)
            .orElseThrow(
                () -> new IllegalStateException("gradle.properties' version is not X.Y.Z"));
    Path changelogPath = root.resolve("CHANGELOG.md");
    String changelog = Files.readString(changelogPath);
    Optional<Plan> found = plan(last, current, commits, changelog);
    if (found.isEmpty()) return;
    Plan release = found.get();
    if (!dryRun && !release.prepared()) {
      Files.writeString(propertiesPath, withVersion(properties, release.version()));
      Files.writeString(
          changelogPath, withEntry(changelog, release, LocalDate.now(ZoneOffset.UTC), repository));
      Path readme = root.resolve("README.md");
      Files.writeString(readme, readmeWithVersion(Files.readString(readme), release.version()));
    }
    System.out.println(
        "{\"tag\":"
            + json(release.version().tag())
            + ",\"version\":"
            + json(release.version().toString())
            + ",\"notes\":"
            + json(release.notes())
            + "}");
  }
}
