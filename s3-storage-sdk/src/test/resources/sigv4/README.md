Test vectors for `S3SignerTest`.

- Each case folder is copied unchanged from the official AWS signing test suite in
  https://github.com/awslabs/aws-c-auth/tree/e7aab8cc40218f0cdba895c44f21b821516b8327/tests/aws-signing-test-suite/v4
  (commit `e7aab8cc40218f0cdba895c44f21b821516b8327`).
- Cases that depend on path normalisation (`normalize-path`, `get-space`, `get-slash*`,
  `get-relative*`, `get-utf8`) are left out because S3 does not normalise paths.
- The S3 examples asserted in the test (GET Range, PUT with storage class, `?lifecycle`,
  `?max-keys=2&prefix=J`, presigned GET) come from the AWS S3 pages "Authenticating Requests: Using
  the Authorization Header" and "Authenticating Requests: Using Query Parameters".
