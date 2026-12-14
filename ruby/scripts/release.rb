# frozen_string_literal: true

require "open3"

# Plan releases only for changes to files in the gem.
module Release
  module_function

  def next_version(previous, current, commits)
    return current if Gem::Version.new(current) > Gem::Version.new(previous)

    raise "version decreased" unless current == previous

    major, minor, patch = previous.split(".").map(&:to_i)
    breaking = commits.any? { |msg| msg.match?(/\A\w+(?:\([^)]+\))?!:|^BREAKING[ -]CHANGE:/) }
    return "#{major + 1}.0.0" if breaking && major.positive?
    return "#{major}.#{minor + 1}.0" if breaking || commits.any? { |msg| msg.match?(/\Afeat(?:\([^)]+\))?:/) }
    return unless commits.any? { |msg| msg.match?(/\A(?:(?:fix|perf|revert)(?:\([^)]+\))?|\w+\(deps[^)]*\)):/) }

    "#{major}.#{minor}.#{patch + 1}"
  end

  def git(*)
    data, status = Open3.capture2("git", *)
    raise "git failed" unless status.success?

    data.strip
  end

  def plan
    tags = git("tag", "--merged", "HEAD", "--sort=-version:refname", "-l", "ruby/v*").lines.map(&:strip)
    last = tags.find { |tag| tag.match?(%r{\Aruby/v\d+\.\d+\.\d+\z}) }
    range = last ? "#{last}..HEAD" : "HEAD"
    messages = git("log", "--format=%B%x00", range, "--", "lib", "sig", "VERSION", "LICENSE",
                   "README.md", "udibo-http_error.gemspec").split("\0").map(&:strip).reject(&:empty?)
    current = File.read("VERSION").strip
    version = next_version(last&.delete_prefix("ruby/v") || "0.0.0", current, messages)
    return unless version

    raise "invalid version" unless version.match?(/\A\d+\.\d+\.\d+\z/)

    changelog = File.read("CHANGELOG.md")
    heading = "## #{version}"
    if version != current
      changes = messages.map { |msg| "- #{msg.lines.first.strip}" }.join("\n")
      changelog = changelog.sub("# Changelog") { "# Changelog\n\n#{heading}\n\n#{changes}" }
      File.write("VERSION", "#{version}\n")
      File.write("CHANGELOG.md", changelog)
      system("bundle", "lock", "--local", exception: true)
    end
    notes = changelog.split(/^#{Regexp.escape(heading)}$/).fetch(1).split(/^## /).first.strip
    raise "missing notes" if notes.empty?

    File.write(ENV.fetch("RELEASE_NOTES"), notes)
    File.open(ENV.fetch("GITHUB_OUTPUT"), "a") { |file| file.puts "tag=ruby/v#{version}" }
  end
end

Release.plan if __FILE__ == $PROGRAM_NAME
