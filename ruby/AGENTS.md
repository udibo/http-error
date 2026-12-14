# Ruby checks

Run from `ruby/` with Ruby 3.4+ and the locked Bundler. Use `bundle install`,
`COVERAGE=1 COVERAGE_FLOOR=98 bundle exec rake`, `bundle exec steep check`,
`bundle exec rubocop`, `bundle exec ruby scripts/docs.rb`,
`bundle exec bundle-audit check --update` and `bash scripts/consumer.sh`.
Keep the three-day cooldown. Test protocol behavior in the shared vectors.
Record Ruby decisions in PORTING.md and map exports in EXPORTS.md.
Never publish, push release tags or enable the release workflow.
