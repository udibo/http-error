# frozen_string_literal: true

Gem::Specification.new do |spec|
  spec.name = "udibo-http_error"
  spec.version = File.read(File.join(__dir__, "VERSION")).strip
  spec.authors = ["Udibo"]
  spec.homepage = "https://github.com/udibo/http-error"
  spec.summary = "HTTP exceptions and RFC 9457 Problem Details for Ruby, Rack and Rails"
  spec.license = "MIT"
  spec.required_ruby_version = ">= 3.4"
  spec.metadata["rubygems_mfa_required"] = "true"
  spec.files = Dir["lib/**/*.rb", "sig/**/*.rbs", "LICENSE", "README.md", "VERSION"]
end
