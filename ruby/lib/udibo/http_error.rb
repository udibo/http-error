# frozen_string_literal: true

require "json"

# Libraries for Udibo applications.
module Udibo
  # An HTTP exception with a separate RFC 9457 response for the caller.
  class HttpError < StandardError
    MEMBERS = %w[status type title detail instance].freeze
    private_constant :MEMBERS

    # HTTP error status, in 400..599.
    # @example
    #   Udibo::HttpError.new(status: 404).status
    attr_reader :status

    # Short summary of the problem.
    # @example
    #   Udibo::HttpError.new(status: 404).title
    attr_reader :title

    # Public explanation, safe to send to the caller.
    # @example
    #   Udibo::HttpError.new(status: 404).detail
    attr_reader :detail

    # Optional problem type URI reference.
    # @example
    #   Udibo::HttpError.new(status: 404).type
    attr_reader :type

    # Optional occurrence URI reference.
    # @example
    #   Udibo::HttpError.new(status: 404).instance
    attr_reader :instance

    # Immutable extra JSON members with exact string names.
    # @example
    #   Udibo::HttpError.new(status: 404).extensions
    attr_reader :extensions

    # Ordered lowercase name and value pairs.
    # @example
    #   Udibo::HttpError.new(status: 404).headers
    attr_reader :headers

    # Whether the message can supply the public detail.
    # @example
    #   Udibo::HttpError.new(status: 404).expose
    attr_reader :expose

    # Build a response. An explicit detail is public even for server errors.
    # Supply large identifiers as decimal strings.
    # @example
    #   Udibo::HttpError.new(status: 404, detail: "No such project.")
    def initialize(status: 500, message: nil, title: nil, detail: nil, type: nil, instance: nil,
                   headers: {}, extensions: {}, expose: nil, cause: nil)
      raise ArgumentError, "invalid error status" unless status.is_a?(Integer) && status.between?(400, 599)
      raise ArgumentError, "expected boolean" unless [true, false, nil].include?(expose)
      raise ArgumentError, "expected extension object" unless extensions.is_a?(Hash)

      defaults = DEFAULTS.fetch(status) do
        if status < 500
          ["Unknown Client Error", "A client error occurred."]
        else
          ["Unknown Server Error", "A server error occurred."]
        end
      end
      @status = status
      @expose = expose.nil? ? status < 500 : expose
      @title = text(title) || defaults.fetch(0)
      @type = text(type)
      @instance = text(instance)
      @headers = header_pairs(headers)
      @extensions = snapshot(extensions.except(*MEMBERS))
      @original = cause
      public_detail = detail.nil? ? nil : string(detail)
      internal = text(message)
      @detail = public_detail || (@expose && internal) || defaults.fetch(1)
      super(internal || public_detail || "")
    end

    # The explicitly wrapped exception or Ruby's implicit rescue cause.
    # @example
    #   Udibo::HttpError.from(IOError.new).cause
    def cause
      @original || super
    end

    # Wrap an exception without forwarding its headers or following its cause.
    # Foreign exceptions must opt into exposing their message.
    # @example
    #   Udibo::HttpError.from(IOError.new("read failed"))
    def self.from(error)
      if error.is_a?(HttpError)
        return new(status: error.status, message: error.message, detail: error.detail, title: error.title,
                   type: error.type, instance: error.instance, extensions: error.extensions,
                   expose: error.expose, cause: error)
      end

      # @type var source: untyped
      source = error
      status = source.status if error.respond_to?(:status)
      status = 500 unless status.is_a?(Integer) && status.between?(400, 599)
      new(status: status, message: error.message, cause: error,
          expose: error.respond_to?(:expose) && source.expose.equal?(true))
    rescue StandardError
      new(cause: error)
    end

    # Parse a Net::HTTP response. The caller controls read limits and timeouts.
    # @example
    #   Udibo::HttpError.from_response(Struct.new(:code, :body).new("404", "{}"))
    def self.from_response(response)
      parse(status: response.code.to_i, body: response.body.to_s)
    end

    # Read strict UTF-8 bytes, allowing one initial BOM.
    # @example
    #   Udibo::HttpError.parse(status: 400, body: '{"title":"Bad input"}')
    def self.parse(status:, body:)
      fallback = status.is_a?(Integer) && status.between?(400, 599) ? status : 500
      data = body.b.delete_prefix("\xEF\xBB\xBF".b).force_encoding("UTF-8")
      return new(status: fallback, expose: false) unless data.valid_encoding? && !data.start_with?("\uFEFF")

      # JSON 3 replaced create_additions with an explicit load callback.
      options = JSON::VERSION.start_with?("3.") ? { on_load: nil } : { create_additions: false }
      object = JSON.parse(data, max_nesting: 256, **options)
      unless object.is_a?(Hash) && %w[status title type].any? { |key| !object[key].nil? }
        return new(status: fallback, expose: false)
      end

      code = object["status"]
      code = code.to_i if code.is_a?(Float) && code.finite? && code == code.to_i
      code = fallback unless code.is_a?(Integer) && code.between?(400, 599)
      fields = object.slice("title", "detail", "instance", "type").select { |_, value| value.is_a?(String) }
      new(status: code, message: fields["detail"], title: fields["title"], instance: fields["instance"],
          type: fields["type"], extensions: object.except(*MEMBERS))
    rescue JSON::ParserError, ArgumentError, EncodingError
      new(status: fallback || 500, expose: false)
    end

    # Return the public Problem Details object.
    # @example
    #   Udibo::HttpError.new(status: 400).to_h
    def to_h
      members = { "status" => status, "title" => title, "detail" => detail,
                  "type" => type, "instance" => instance }
      extensions.merge(members.compact)
    end

    # Encode only public members.
    # @example
    #   Udibo::HttpError.new.to_json
    def to_json(*_args)
      JSON.generate(to_h, max_nesting: 256)
    end

    # Produce a Rack 3 response with separate values for repeated fields.
    # @example
    #   Udibo::HttpError.new(status: 403).to_rack
    def to_rack
      # @type var fields: fields
      fields = {}
      headers.group_by(&:first).each do |key, pairs|
        values = pairs.map(&:last)
        fields[key] = values.one? && key != "set-cookie" ? values.fetch(0) : values
      end
      [status, fields, [to_json]]
    end

    private

    def string(value)
      unless value.is_a?(String) && value.b.force_encoding("UTF-8").valid_encoding?
        raise ArgumentError,
              "expected UTF-8 string"
      end

      value.b.force_encoding("UTF-8").freeze
    end

    def text(value)
      return if value.nil?

      item = string(value)
      item unless item.empty?
    end

    def snapshot(value, depth = 0)
      raise ArgumentError, "too deeply nested" if depth > 256

      case value
      when Hash
        value.to_h { |k, v| [string(k), snapshot(v, depth + 1)] }.freeze
      when Array
        value.map { |item| snapshot(item, depth + 1) }.freeze
      when String then string(value)
      when true, false, nil then value
      when Integer
        raise ArgumentError, "use a decimal string" if value.abs >= 2**53

        value
      when Float
        raise ArgumentError, "non-finite number" unless value.finite?

        value
      else raise ArgumentError, "expected JSON value"
      end
    end

    def header_pairs(source)
      # @type var pairs: Array[[String, String]]
      pairs = []
      source.each do |name, values|
        key = string(name).downcase.freeze
        unless /\A[!#$%&'*+.^_`|~0-9a-z-]+\z/.match?(key) && !%w[content-length transfer-encoding connection].include?(key)
          raise ArgumentError, "invalid header name"
        end

        (values.is_a?(Array) ? values : [values]).each do |value|
          field = string(value)
          raise ArgumentError, "invalid header value" if /[\x00-\x08\x0a-\x1f\x7f]/.match?(field)

          # @type var pair: [String, String]
          pair = [key, field.strip.freeze]
          pairs << pair.freeze
        end
      end
      # @type var default: [String, String]
      default = ["content-type", "application/problem+json"]
      pairs.unshift(default.freeze) unless pairs.assoc("content-type")
      pairs.freeze
    end
  end
end

require_relative "http_error/defaults"
