# frozen_string_literal: true

require "yard"
require "udibo/http_error/action_controller"

YARD.parse("lib/**/*.rb")
YARD::Registry.all(:module, :class, :method).each do |item|
  next unless item.visibility == :public

  abort "Undocumented #{item.path}" if item.docstring.empty?
  next unless item.type == :method

  examples = item.tags(:example)
  abort "Missing example #{item.path}" if examples.empty?
  examples.each { |example| TOPLEVEL_BINDING.eval(example.text, item.file, item.line) }
end
File.read("README.md").scan(/^```ruby\n(.*?)^```/m) { |snippet| TOPLEVEL_BINDING.eval(snippet.first) }
