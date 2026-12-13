# frozen_string_literal: true

module RuboCop
  module Cop
    module Udibo
      # Keep time injectable and cancellation outside error handling.
      class Safety < Base
        MSG = "Use an injected clock, transport deadlines and StandardError."

        def on_send(node)
          call = [node.receiver&.const_name, node.method_name]
          add_offense(node) if [["Time", :now], ["Timeout", :timeout]].include?(call)
        end
        alias on_csend on_send

        def on_resbody(node)
          add_offense(node) if node.exceptions.any? { |item| item.const_name == "Exception" }
        end
      end
    end
  end
end
