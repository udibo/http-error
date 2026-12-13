# Ruby decisions

| Choice | Reason |
| --- | --- |
| Ruby 3.4+, one keyword constructor on StandardError | Mirrors Ruby exception handling and rejects unknown options. |
| Public detail and private message | An explicit detail or exposure opt-in is public per the serialize vectors. Parsed details are messages and stay private for 5xx. |
| `.from` wraps even an HttpError | A fresh exception drops the original headers while retaining its cause. Foreign exceptions require explicit exposure, as in Python, because HTTP client errors can include private URLs. |
| String JSON keys and immutable nested snapshots | Case, null and empty collections survive. Mutable application input cannot change a later response. Large integer IDs must be supplied as decimal strings. An unsafe integer in a response gives the private fallback. |
| UTF-8 byte validation followed by JSON.parse | Prevents automatic encoding detection. JSON 2 disables additions explicitly and JSON 3 has no load callback. |
| Ordered pairs internally, arrays for repeated fields in Rack 3 | Preserves cookies without splitting Expires. Refuse control characters and application-supplied framing headers at construction. |
| Optional Action Pack include | Registers rescue_from without adding a runtime dependency for Rack users. |
| Synchronous Net::HTTP response reader | The caller owns network deadlines and response size limits. |
| SimpleCov, Steep and Minitest | Measure all shipped files, check RBS against the implementation and run the same vectors directly and over Puma. |
