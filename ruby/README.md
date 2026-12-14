# HTTP errors for Ruby

Use `udibo-http_error` on Ruby 3.4 or later to return RFC 9457 Problem Details
from a Rack 3 application. The core gem has no runtime dependencies.

```ruby
require "udibo/http_error"

app = lambda do |_env|
  Udibo::HttpError.new(status: 404, detail: "No such project.").to_rack
end
app.call({})
```

For Rails, require `udibo/http_error/action_controller` and include
`Udibo::HttpError::ActionController` to register a `rescue_from` handler.

```ruby
require "udibo/http_error/action_controller"

class ProjectsController < ActionController::API
  include Udibo::HttpError::ActionController

  def show
    raise Udibo::HttpError.new(status: 404)
  end
end
```

A message is public by default for 4xx only. An explicit detail, title,
extension or response header is public at any status. Keep secrets out of
these fields. Parse Net::HTTP responses with `Udibo::HttpError.from_response`
after applying your application's size and timeout limits.
