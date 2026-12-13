# NuGet releases

Only Kyle enables publishing. Create a nuget.org account with 2FA, configure
Trusted Publishing for udibo/http-error, workflow csharp-release.yml and
environment nuget. Create that GitHub environment restricted to main, set
NUGET_USER to the account name and allow the release bot to push its release
commit and tags under the repository rules. Both package IDs must be covered
by the publisher policy. XML API docs travel inside each package for IDE use.
Only then set CSHARP_RELEASE_ENABLED to true and dispatch on main for the
first release.

A successful C# CI push on main plans subsequent releases. A feature or
pre-1.0 breaking change bumps the minor version. Fixes, performance changes,
reverts and dependency updates bump the patch. A newer Directory.Build.props
version with a matching CHANGELOG.md section wins. The two packages share
one version. The test lock tracks the adapter dependency on the core. The
planner updates that reference and preserves external dependency pins.
The workflow packs, commits any bump, tags csharp/vX.Y.Z, publishes packages
and symbols via OIDC and creates the GitHub release. If a push fails after
tagging, inspect which packages reached NuGet before retrying the failed step.
Never push release tags or publish by hand.
