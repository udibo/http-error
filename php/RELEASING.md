# PHP release setup

The owner creates the read-only udibo/http-error-php mirror with an empty
main branch history, gives it a deploy key with write access whose private
half is PHP_MIRROR_KEY in the php-release environment, and restricts the environment
to main and php/v* tags. The `version` job pushes the release commit and tag
in the source repository from the `release` environment with its DEPLOY_KEY,
the deploy key the main ruleset lets bypass. Supply CODECOV_TOKEN and verify the first
php upload. Configure a phpDocumentor build on the mirror's version tags
and serve its output on the owner's documentation host.

The owner creates the Packagist account, claims the udibo vendor, and connects
the mirror to Packagist with GitHub synchronization when ready. Packagist
reads tags from GitHub, so there is no direct registry upload or OIDC publisher.
Only the owner sets PHP_RELEASE_ENABLED to true. Run PHP CI on main and
dispatch PHP release on that same tested main revision for the first release.

After a successful main push build the workflow splits php/ with history.
It reads conventional commits since the last php/vX.Y.Z tag. Features and
pre-1.0 breaking changes bump minor. Fixes, reverts, performance changes and
dependency bumps bump patch. A prepared higher extra.release-version with
its changelog and skill pin takes precedence. The release commit and source
tag push together. The mirror receives main and a plain vX.Y.Z tag.
If mirror publication fails after tagging, retry the failed workflow before
another release. Never push release tags by hand.

Run python3 php/scripts/release.py --dry-run and bash php/scripts/split.sh
from the repository root to preview the plan and check a scratch mirror.
