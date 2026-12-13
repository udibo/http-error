# frozen_string_literal: true

require "udibo/http_error"

begin
  require "action_controller"
rescue LoadError
  raise LoadError, "Install actionpack to use Udibo::HttpError::ActionController"
end

module Udibo
  class HttpError
    # Include in a Rails controller to render HTTP errors through rescue_from.
    module ActionController
      # Register the controller's HTTP error handler.
      # @example
      #   Class.new(::ActionController::API) { include Udibo::HttpError::ActionController }
      def self.included(controller)
        controller.rescue_from(Udibo::HttpError) do |error|
          # @type self: Udibo::HttpError::_Controller
          status, fields, body = error.to_rack
          self.status = status
          fields.each { |name, value| response.set_header(name, value) }
          self.response_body = body
        end
      end
    end
  end
end
