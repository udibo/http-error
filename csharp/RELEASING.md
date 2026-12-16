# NuGet releases

Only Kyle enables publishing. Create a nuget.org account with 2FA, configure
Trusted Publishing for udibo/http-error, workflow csharp-release.yml and
environment nuget. Create that GitHub environment restricted to main, set
NUGET_USER to the account name. The release commit and tag are pushed by the
`version` job in the `release` environment, whose DEPLOY_KEY is the deploy key
the main ruleset lets bypass; nuget holds no push credential. Both package IDs must be covered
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
and symbols via OIDC and attaches a CycloneDX inventory to the GitHub
release. CI checks both archives, dependency edges, Source Link, XML
documentation and portable symbols before a tag is pushed.

If publication fails after tagging, check NuGet for both packages and
confirm that the release tag still points at main. Rerun the failed
GitHub Actions run. Its annotated tag records the run ID and original
commit. Only a retry of that run at the same release revision can reuse
the tag. The workflow verifies the packages again and skips duplicates.
A fresh dispatch cannot resume a previous run. If main has moved,
leave the original tag intact and resolve the release with the owner.
Never push release tags or publish by hand.
