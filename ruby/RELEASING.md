# Automatic releases

The owner creates a RubyGems account with MFA and configures a pending
trusted publisher for `udibo-http_error`, repository `udibo/http-error`,
workflow `ruby-release.yml`, environment `rubygems`. Create that GitHub
environment restricted to main, set `RUBYGEMS_OWNER_ID` to the numeric
RubyGems owner ID. Release commits and tags are pushed by the `version`
job in the `release` environment with its DEPLOY_KEY, the deploy key the
main ruleset lets bypass. RubyDoc.info builds YARD from the public gem automatically at
https://www.rubydoc.info/gems/udibo-http_error. Verify the page after release.

Only Kyle sets `RUBY_RELEASE_ENABLED=true`. Until then no release runs.
A successful Ruby CI push on main plans from shipped files since the last
`ruby/vX.Y.Z` tag. A feature or breaking change before 1.0 bumps the minor,
and fixes, perf changes, reverts and dependency updates bump the patch.
A hand-edited VERSION must have its own matching CHANGELOG.md section.
The workflow tests the planned gem, pushes the release commit and tag
atomically, publishes with OIDC and creates the GitHub release.

The read-only verification job downloads the exact release archives
from RubyGems, compares SHA-256 digests with the local builds and
installs them into a fresh gem home. If registry propagation takes longer
than the retry window, rerun only the failed verification job. Investigate
any digest mismatch before using the release.
