# Phase 5 evidence: settings page and i18n vi/en

Date: 2026-12-10 (Asia/Saigon). Test copy `/private/tmp/ezy-s3-test` (admin :9290, web :8280), MinIO :9100,
bucket `ezy-media`, prefix `site`. No tokens, passwords or secret values are recorded. The only made-up secret
used is the deliberately wrong value in check 5.

Build: `ezydev.sh export` (checkstyle 0 violations, sdk tests 93/93, admin tests 78/78), then admin and web were
restarted with `JAVA_TOOL_OPTIONS=-Djava.awt.headless=true` (pids in `processes.txt`).

## Design

- Page `GET /s3-storage/settings` (menu "S3 Storage" > "Settings"/"Cài đặt", `@EzyFeature("settings_management")`).
  It has four cards: an enable switch with state and guidance, the connection form, public access, and migration.
  Initial values are rendered on the server. The JS (`/s3-storage/js/settings.js`) calls the APIs below.
  Confirmations use the core `fragments/prompt` modal, notifications use `ezyadmin.shortToast`, and field errors
  use `ezyadmin.processUpdateApiErrors`. The plugin's own error codes are added to `ezyadmin.errorMessageByCode`.
  No new frontend library is added.
- APIs (`@Api @Authenticated @Controller("/api/v1") @EzyFeature("settings_management")`, same as migration):

| Method | Path | Result |
|---|---|---|
| GET | `/s3-storage/api/v1/settings` | settings without the secret, plus `secretKeySet`, `complete`, `active` |
| PUT | `/s3-storage/api/v1/settings` | validate and save (a blank secret keeps the stored one, `enabled` is kept), returns settings |
| POST | `/s3-storage/api/v1/settings/test-connection` | uses the request body (unsaved form values) through `newClient(settings)`; `{success, reason, detail}` |
| GET | `/s3-storage/api/v1/settings/public-read` | `{status: READABLE, NOT_READABLE or UNKNOWN, publicPrefix, reason, detail}` from saved settings |
| POST | `/s3-storage/api/v1/settings/public-read` | `makePublicPrefixReadable()` then re-detect; on failure 400 `{publicRead: failed, reason, detail}` |
| POST | `/s3-storage/api/v1/settings/enable` | needs complete saved settings (400 `{settings: incomplete}`) and a passing `testConnection()` (400 `{connection: failed, reason, detail}`) |
| POST | `/s3-storage/api/v1/settings/disable` | restores the previous loader name |

- Validation (400 with field codes): endpoint required, http(s) with a host and no path, query, fragment or user
  info (`invalidEndpoint`); region `[A-Za-z0-9_-]` up to 64 characters; bucket follows the S3 naming rules
  (`invalidBucketName`); access key required with no spaces; secret key required only when none is stored;
  prefix `[A-Za-z0-9._/-]` with no `..` and at most 200 characters (leading and trailing slashes are normalized
  away); expiry 1..604800 (`outOfRange`); public URL optional http(s) (`invalidUrl`).
- Failure reasons come only from S3 error codes or exception class names: `invalidCredentials`, `accessDenied`,
  `bucketNotFound`, `unreachable`, `invalidSettings`, `notSupported`, `s3Error`, `settingsIncomplete`, `failed`.
  Exception messages and stack traces never reach the browser. The log gets one INFO line with the reason and
  detail.

## Page rendering and i18n

| Check | Result |
|---|---|
| `GET /s3-storage/settings?lang=vi` (cookie `adminAccessToken`) | 200, 0 `??` markers, 0 raw `#{`/`js.s3_storage` keys; card titles "Cài đặt S3 Storage", "Kết nối", "Truy cập công khai", "Chuyển tệp local"; state "Đang bật: tệp media mới được lưu trên S3" |
| `GET /s3-storage/settings?lang=en` | 200, 0 markers; "S3 Storage settings", "Connection", "Public access", "Migrate local files"; "Active: new media files are stored on S3" |
| Cookie `lang=vi` with no parameter | Vietnamese titles (the admin reads `lang` from the parameter or the cookie in `AdminCookieInterceptor`) |
| Key coverage | every `#{...}` key in the template exists in both files (103 keys, same key set en/vi, no `'` or braces) |
| Secret input | `type=password`, `value=""`, placeholder "Leave blank to keep the saved secret key" / "Để trống để giữ secret key đã lưu"; badge "Saved"/"Đã lưu" |
| Inline settings JSON in the page | keys `endpoint, region, bucket, accessKey, secretKeySet, pathStyle, prefix, presignExpirySeconds, publicBaseUrl, complete, active` (no secret) |
| JS syntax | `node --check` passes for `settings.js` and for the rendered inline script (vi and en) |
| `GET /s3-storage/js/settings.js` | 200, byte-identical to the source |

## API checks

| # | Request | Result |
|---|---|---|
| 1 | GET settings | 200, no `secretKey` field, `secretKeySet:true`, `complete:true`, `active:true` |
| 2 | GET settings without a token | 401 |
| 3 | GET public-read | 200 `READABLE`, `publicPrefix` `ezy-media/site/public/` |
| 4 | test-connection, form values, blank secret (stored one used) | 200 `{"success":true}` |
| 5 | test-connection with a wrong secret | 200 `{"success":false,"reason":"accessDenied","detail":"AccessDenied"}` (MinIO answers HEAD bucket with a bare 403, so a wrong secret is reported as access denied; the UI text says to check the keys and permissions) |
| 6 | test-connection, unknown bucket | `{"success":false,"reason":"bucketNotFound"}` |
| 7 | test-connection, closed port 9199 | `{"success":false,"reason":"unreachable","detail":"ConnectException"}` |
| 8 | test-connection, invalid form | 400 `bucket:invalidBucketName, endpoint:invalidEndpoint, publicBaseUrl:invalidUrl, accessKey:invalid, prefix:invalidPrefix, presignExpirySeconds:outOfRange` |
| 9 | PUT settings, invalid | 400 with field codes (`region:invalid`, `accessKey:required`, ...), stored settings unchanged (10) |
| 11 | PUT settings, blank secret, endpoint with spaces, prefix `/site/`, expiry `"900"` | 200, prefix `site`, endpoint trimmed, `enabled` kept; the secret setting is still the 44-character encrypted value (not plain text) |
| 12 | test-connection after save | success (stored secret kept) |
| 13 | PUT settings back to expiry 600 | 200 |
| 14 | Bucket policy removed with `mc anonymous set none loc/ezy-media/site/public/` (policy `{}`), anonymous GET of a public object 403, then GET public-read | `NOT_READABLE` |
| 15 | POST public-read (make readable) | 200 `READABLE`; policy equals the original single statement `S3StoragePublicRead` with `s3:GetObject` on `arn:aws:s3:::ezy-media/site/public/*` |
| 16 | GET public-read again | `READABLE`; anonymous GET of the public object 200, of a private object 403; no probe objects left in the bucket |
| 17 | POST disable | `active:false`; DB `ezyplatform_media_up_down_loader_name` = `` (previous value was empty) |
| 18 | MinIO stopped, POST enable | 400 `{"connection":"failed","reason":"unreachable","detail":"ConnectException"}`; DB value still `` |
| 19 | MinIO stopped, GET public-read | 200 `UNKNOWN`, reason `unreachable` |
| 20 | MinIO started, POST enable | `active:true`; DB value `s3-storage` |
| 21 | POST enable again | unchanged, previous-loader setting stays `` |
| 22-23 | POST migration/start, then GET progress | `RUNNING` total 26, then `COMPLETED` processed 26, skipped 26, failed 0 |
| 24 | POST migration/stop when idle | 400 `{"migration":"notRunning"}` |
| 25-26 | POST public-read / disable without a token | 401 |

Admin log since restart: only the INFO lines for checks 5-7, 18 and 19 (reason and detail only). The wrong
secret value does not appear in the log.

## Final state of the test copy

S3 settings unchanged from the start (endpoint, region, bucket, prefix `site`, expiry 600, path style,
stored secret). Loader enabled (`s3-storage`). The bucket policy is back to the readable state, identical to
the policy before the test (public reads of `site/public/*` work, `site/private/*` stays 403).

## Tests

- `AdminS3StorageSettingsValidatorTest` (11): valid and optional-blank requests, secret required only when none
  is stored, required fields, endpoint, public URL, bucket, region, access key, prefix and expiry rules.
- `AdminS3StorageModelToResponseConverterTest` (4): settings JSON never contains the secret (no `secretKey`
  field, value absent), the `secretKeySet`/`complete`/`active` flags, and the connection and public-read
  responses.
- `AdminS3StorageFailuresTest` (6): S3 error codes mapped to reasons, sanitized detail, bucket-not-found
  message, network errors, invalid settings, and unknown errors that expose only the class name.
- `AdminS3StorageSettingControllerServiceTest` (12): save keeps `enabled` and a blank secret, normalizes the
  prefix, and invalid requests do not save; test connection uses the form values, closes the client and
  reports failures; public read readable, not readable, unknown and incomplete; make-public success and
  failure; enable requires complete settings and a passing connection; disable.
