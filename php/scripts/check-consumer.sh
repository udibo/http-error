#!/usr/bin/env bash
set -euo pipefail
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
composer archive --format=zip --dir="$work" --file=package
unzip -q "$work/package.zip" -d "$work/package"
for path in "$PWD" "$work/package"; do
  mkdir -p "$work/app"
  (
    cd "$work/app"
    jq -n --arg path "$path" '{
      repositories: [{type:"path",url:$path,options:{symlink:false,versions:{"udibo/http-error":"dev-main"}}}],
      require: {"udibo/http-error":"dev-main"},
      config: {policy:{cooldown:{period:"3 days",ignore:["udibo/http-error"]}}}
    }' > composer.json
    composer update --no-dev --no-plugins --no-scripts --no-interaction
    php -r 'require "vendor/autoload.php"; exit((new Udibo\HttpError\HttpError(400, "0"))->detail === "0" ? 0 : 1);'
    composer licenses --format=json | jq -e 'all(.dependencies[]; .license | length > 0 and all(.[]; IN("Apache-2.0","BSD-2-Clause","BSD-3-Clause","ISC","MIT","Unicode-3.0","Zlib")))'
  )
  mv "$work/app" "$work/consumer-$(basename "$path")"
done
