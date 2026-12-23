import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * Refuses a Gradle lockfile entry published less than three days ago, the same minimum release age
 * the TypeScript (pnpm) and Rust (Cargo) packages enforce. Run from {@code java/}:
 *
 * <pre>java scripts/ReleaseAge.java</pre>
 *
 * <p>The publish time is the {@code Last-Modified} time of the version's POM on Maven Central, or
 * on the Gradle Plugin Portal for plugins. An exact {@code group:artifact:version} line in {@code
 * release-age-exemptions.txt} passes regardless of age; an exemption needs the founder's approval
 * and a reason after the coordinates.
 */
public final class ReleaseAge {
  static final Duration MINIMUM_AGE = Duration.ofDays(3);
  static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(20);
  static final int ATTEMPTS = 5;
  static final List<String> REPOSITORIES =
      List.of("https://repo.maven.apache.org/maven2/", "https://plugins.gradle.org/m2/");

  public static void main(String[] args) throws Exception {
    Path dir = Path.of(args.length > 0 ? args[0] : ".");
    Set<String> coordinates = new TreeSet<>();
    try (var files = Files.list(dir)) {
      for (Path lockfile : files.filter(p -> p.toString().endsWith(".lockfile")).toList()) {
        for (String line : Files.readAllLines(lockfile)) {
          if (line.isBlank() || line.startsWith("#") || line.startsWith("empty=")) {
            continue;
          }
          coordinates.add(line.substring(0, line.indexOf('=')));
        }
      }
    }
    Set<String> exempt = exemptions(dir.resolve("release-age-exemptions.txt"));
    HttpClient client =
        HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NORMAL)
            .connectTimeout(REQUEST_TIMEOUT)
            .build();
    Instant cutoff = Instant.now().minus(MINIMUM_AGE);
    List<String> problems = new ArrayList<>();
    for (String coordinate : coordinates) {
      if (exempt.contains(coordinate)) {
        continue;
      }
      Optional<Instant> published = published(client, coordinate);
      if (published.isEmpty()) {
        problems.add(coordinate + ": publish time not found");
      } else if (published.get().isAfter(cutoff)) {
        problems.add(coordinate + ": published " + published.get() + ", under three days ago");
      }
    }
    if (!problems.isEmpty()) {
      problems.forEach(System.err::println);
      System.exit(1);
    }
    System.out.println(coordinates.size() + " locked versions are at least three days old");
  }

  static Set<String> exemptions(Path file) throws IOException {
    if (!Files.exists(file)) {
      return Set.of();
    }
    return Files.readAllLines(file).stream()
        .map(String::strip)
        .filter(line -> !line.isEmpty() && !line.startsWith("#"))
        .map(line -> line.split("\\s+", 2)[0])
        .collect(Collectors.toSet());
  }

  static Optional<Instant> published(HttpClient client, String coordinate) throws Exception {
    String[] parts = coordinate.split(":");
    String path =
        parts[0].replace('.', '/')
            + "/"
            + parts[1]
            + "/"
            + parts[2]
            + "/"
            + parts[1]
            + "-"
            + parts[2]
            + ".pom";
    for (String repository : REPOSITORIES) {
      HttpResponse<Void> response = head(client, URI.create(repository + path));
      Optional<String> modified = response.headers().firstValue("last-modified");
      if (response.statusCode() == 200 && modified.isPresent()) {
        return Optional.of(
            ZonedDateTime.parse(modified.get(), DateTimeFormatter.RFC_1123_DATE_TIME).toInstant());
      }
    }
    return Optional.empty();
  }

  static HttpResponse<Void> head(HttpClient client, URI uri) throws Exception {
    HttpRequest request =
        HttpRequest.newBuilder(uri)
            .timeout(REQUEST_TIMEOUT)
            .method("HEAD", HttpRequest.BodyPublishers.noBody())
            .build();
    String failure = "";
    for (int attempt = 0; attempt < ATTEMPTS; attempt++) {
      if (attempt > 0) {
        Thread.sleep(2000L << attempt);
      }
      try {
        HttpResponse<Void> response = client.send(request, HttpResponse.BodyHandlers.discarding());
        if (response.statusCode() != 429 && response.statusCode() < 500) {
          return response;
        }
        failure = "status " + response.statusCode();
      } catch (IOException e) {
        failure = e.toString();
      }
    }
    throw new IOException(uri + " failed " + ATTEMPTS + " times, last with " + failure);
  }
}
