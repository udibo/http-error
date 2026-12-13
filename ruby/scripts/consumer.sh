#!/usr/bin/env bash
set -euo pipefail
dir=$(mktemp -d)
if [[ -n ${1:-} ]]; then
  cp "$1/udibo-http_error-$(cat VERSION).gem" "$dir/error.gem"
else
  bundle exec gem build udibo-http_error.gemspec --output "$dir/error.gem"
fi
cd "$dir"
export GEM_HOME="$dir/gems" GEM_PATH="$dir/gems"
gem install --local --no-document error.gem
ruby -rudibo/http_error -e '
  abort if defined?(Rack)
  abort unless Udibo::HttpError.new(status: 404).to_rack.first == 404
  abort unless Gem.loaded_specs.fetch("udibo-http_error").runtime_dependencies.empty?
  begin
    require "udibo/http_error/action_controller"
    abort
  rescue LoadError => e
    abort unless e.message.include?("actionpack")
  end
'
