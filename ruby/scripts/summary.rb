# frozen_string_literal: true

require "json"

data = JSON.parse(File.read("coverage/coverage.json")).fetch("coverage")
lines = data.values.flat_map { |file| file.fetch("lines").compact }
percent = 100.0 * lines.count(&:positive?) / lines.size
puts "|Package|Line coverage|Floor|", "|---|---:|---:|"
puts "|udibo-http_error|#{percent.round(2)}%|#{ENV.fetch('COVERAGE_FLOOR')}%|"
