# frozen_string_literal: true

if ENV["COVERAGE"]
  require "simplecov"
  require "simplecov_json_formatter"
  SimpleCov.start do
    formatter SimpleCov::Formatter::JSONFormatter
    cover "lib/**/*.rb"
    minimum_coverage Integer(ENV.fetch("COVERAGE_FLOOR"))
    coverage(:line) { minimum 90, per: :file }
  end
end

require "minitest/autorun"
require "net/http"
require "puma"
require "rack/lint"
require "udibo/http_error/action_controller"

class ExampleController < ActionController::API
  include Udibo::HttpError::ActionController

  def show
    raise request.env.fetch("example.error")
  end
end

class ProblemTest < Minitest::Test
  Error = Udibo::HttpError
  ATTRIBUTES = %w[status expose title detail type instance extensions].freeze
  DEFAULT_HEADERS = [["content-type", "application/problem+json"].freeze].freeze
  VECTORS = JSON.parse(File.read("../conformance/vectors/problem-details.json"))

  def with_server(app, &)
    server = Puma::Server.new(Rack::Lint.new(app))
    server.add_tcp_listener("127.0.0.1", 0)
    server.run
    Net::HTTP.new("127.0.0.1", server.connected_ports.first, nil).start(&)
  ensure
    server&.stop(true)
  end

  def test_vectors
    assert_equal %w[defaults description parse serialize], VECTORS.keys.sort
    assert_equal (400..599).to_a, VECTORS.fetch("defaults").map { |row| row.fetch("status") }.sort
    refute_empty VECTORS.fetch("serialize")
    refute_empty VECTORS.fetch("parse")
    with_server(method(:respond)) do |http|
      VECTORS.fetch("defaults").each_with_index do |row, i|
        error = Error.new(status: row.fetch("status"), expose: false)

        assert_equal row, error.to_h
        check_wire(http.get("/defaults/#{i}"), row)
      end
      VECTORS.fetch("serialize").each_with_index do |row, i|
        options = row.fetch("input").transform_keys(&:to_sym)
        response = http.get("/serialize/#{i}")
        if row.key?("error")
          assert_equal "invalid status", row.fetch("error")
          assert_raises(ArgumentError) { Error.new(**options) }
          assert_equal "invalid status", response.body
        else
          error = Error.new(**options)
          expected = row.fetch("expected")

          assert_equal expected.fetch("expose"), error.expose
          assert_equal expected.fetch("status"), error.status
          assert_equal expected.fetch("body"), error.to_h
          assert_equal expected.fetch("headers"), error.to_rack[1]
          check_wire(response, error.to_h, expected.fetch("headers"))
        end
      end
      VECTORS.fetch("parse").each_with_index do |row, i|
        input = row.fetch("input")
        direct = Error.parse(status: input.fetch("status"), body: bytes(input))
        remote = Error.from_response(http.get("/parse/#{i}"))
        [direct, remote].each do |error|
          actual = ATTRIBUTES.to_h { |key| [key, error.public_send(key)] }

          assert_equal row.fetch("expected"), actual.compact, row.fetch("name")
          assert_equal DEFAULT_HEADERS, error.headers
        end
      end
    end
  end

  def test_action_pack
    row = VECTORS.fetch("serialize").find { |item| item.dig("input", "headers", "Set-Cookie") }
    app = ExampleController.action(:show)
    error = Error.new(**row.fetch("input").transform_keys(&:to_sym))
    with_server(->(env) { app.call(env.merge("example.error" => error)) }) do |http|
      check_wire(http.get("/"), row.dig("expected", "body"), row.dig("expected", "headers"))
    end
  end

  def test_wrapping
    local = Error.new(status: 403, headers: { "X" => "private" })

    assert_equal DEFAULT_HEADERS, Error.from(local).headers
    source = IOError.new("internal")
    wrapped = Error.from(source)

    assert_same source, wrapped.cause
    assert_equal source.message, wrapped.message
    source.define_singleton_method(:status) { raise ArgumentError }

    assert_same source, Error.from(source).cause
    source.define_singleton_method(:status) { raise Interrupt }
    assert_raises(Interrupt) { Error.from(source) }
    assert_nil Error.new.cause
  end

  def test_ruby_options
    body = '{"title":"Test","json_class":"Object"}'

    assert_equal "Object", Error.parse(status: 400, body: body).extensions.fetch("json_class")
    [Object.new, Float::NAN, 2**53, { key: 1 }, "\xff".b].each do |value|
      assert_raises(ArgumentError) { Error.new(extensions: { "key" => value }) }
    end
    cyclic = []
    cyclic << cyclic
    assert_raises(ArgumentError) { Error.new(extensions: { "key" => cyclic }) }
    assert_raises(ArgumentError) { Error.new(headers: { "X" => "a\nb" }) }
    assert_raises(ArgumentError) { Error.new(headers: { "Content-Length" => "7" }) }
    assert_raises(ArgumentError) { Error.new(expose: "false") }
    assert_raises(ArgumentError) { Error.new(extensions: []) }
    error = Error.new(extensions: { "value" => [1.25] })
    assert_raises(FrozenError) { error.extensions.fetch("value").clear }
  end

  private

  def check_wire(response, body, headers = { "content-type" => "application/problem+json" })
    assert_equal body.fetch("status"), response.code.to_i
    assert_equal body, JSON.parse(response.body)
    headers.each { |key, value| assert_equal Array(value), response.get_fields(key) }
  end

  def respond(env)
    _, group, index = env.fetch("PATH_INFO").split("/")
    row = VECTORS.fetch(group).fetch(Integer(index))
    case group
    when "parse"
      input = row.fetch("input")
      [input.fetch("status"), {}, [bytes(input)]]
    when "defaults"
      Error.new(status: row.fetch("status"), expose: false).to_rack
    when "serialize"
      begin
        Error.new(**row.fetch("input").transform_keys(&:to_sym)).to_rack
      rescue ArgumentError
        [400, {}, ["invalid status"]]
      end
    end
  end

  def bytes(input)
    input.fetch("body") { [input.fetch("body_hex")].pack("H*") }
  end
end
