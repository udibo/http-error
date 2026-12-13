# frozen_string_literal: true

require "minitest/autorun"
require_relative "../scripts/release"

class ReleaseTest < Minitest::Test
  def test_release_rules
    assert_nil Release.next_version("0.2.1", "0.2.1", ["docs: samples"])
    %w[fix perf revert chore(deps)].each do |kind|
      assert_equal "0.2.2", Release.next_version("0.2.1", "0.2.1", ["#{kind}: update"])
    end
    assert_equal "0.1.0", Release.next_version("0.0.0", "0.0.0", ["feat(ruby): implement"])
    assert_equal "0.3.0", Release.next_version("0.2.1", "0.2.1", ["fix!: update"])
    assert_equal "0.4.0", Release.next_version("0.2.1", "0.4.0", ["feat: update"])
  end
end
