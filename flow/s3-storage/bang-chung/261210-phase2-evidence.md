# Phase 2 evidence: upload, download, delete through S3

Date: 2026-12-10 (Asia/Saigon). Test copy `/private/tmp/ezy-s3-test` (admin :9290, web :8280), MinIO :9100,
bucket `ezy-media`, prefix `site`, presign expiry 600 s. Tokens, passwords and signatures are not recorded
(`X-Amz-Credential`/`X-Amz-Signature` masked).

Settings were saved through `AdminS3StorageSettingService.saveSettings` + `enable()` via a temporary admin
endpoint that was deleted before the final build (the secret is stored encrypted, data type `PASSWORD`,
not equal to the plaintext). The same temporary endpoint was used to switch the loader off, upload one legacy
local media (id 2), and switch it on again.

The final run used the final build (no temporary code in the deployed jars). Admin and web were started with
`JAVA_TOOL_OPTIONS=-Djava.awt.headless=true` (environment only): without it, the core image reduction on macOS
hangs in `CGraphicsEnvironment` init (core/environment behaviour, not plugin code).

## HTTP checks (final build)

| # | Check | Result |
|---|---|---|
| 1 | Admin `POST :9290/api/v1/media/add` (a.png) | 200, JSON keys identical to `fixtures/core-upload-response.json` (same order, none missing/extra) |
| 1 | `ezy_medias` row | id 15, `upload_from=ADMIN`, `image/png`, 27782 B, `public_media=1`, owner admin 1 |
| 1 | Key meta (`ezy_unique_data`, `ezy_medias`, `s3_storage_object_key`) | `site/public/images/20261210050228896-91ec3ec8/<name>.png` |
| 1 | MinIO object | exists, 27782 B, `Content-Type: image/png`, `Cache-Control: public, max-age=31536000, immutable` |
| 2 | Admin `GET :9290/api/v1/media/<name>` | 302, `Location: http://127.0.0.1:9100/ezy-media/site/public/...`, `Cache-Control: public, max-age=60` |
| 2 | Follow Location without auth | 200, `Cache-Control: public, max-age=31536000, immutable`, `Content-Type: image/png`, body equals fixture |
| 2 | Anonymous web `GET :8280/api/v1/media/<name>` | 302 to the same public URL, `Cache-Control: public, max-age=60` |
| 3 | Web upload by alice `POST :8280/api/v1/media/add` | 200, row `upload_from=USER`, owner user 1, object under `site/public/images/`, immutable cache header |
| 4 | Private upload, form field `-F notPublic=true` | 200, `publicMedia=false`, key `site/private/images/...` (the field is read as a request param) |
| 4 | Private upload, query `?notPublic=true` | 200, `publicMedia=false`, key `site/private/images/...`, object `Cache-Control: private, max-age=0, no-store` |
| 4 | Owner admin GET private media | 302 to presigned URL (`X-Amz-Expires=600`), `Cache-Control: private, no-store` |
| 4 | Follow presigned URL | 200, `image/png`, body equals fixture |
| 4 | Anonymous web GET private media | 404 |
| 4 | Raw object URL without signature | 403 |
| 4 | alice GET own private media (web) | 302 presigned, follow 200 |
| 4 | bob / anonymous GET alice private media | 404 / 404 |
| 5 | Replace `POST :9290/api/v1/media/15/replace` (keep off) | 200, same media name, new key `.../20261210050230907-95b57c17/...`, old object gone, GET redirects to new key |
| 6 | Replace with `admin_allow_keeping_replaced_media=true` | 200, new key; previous object kept; core metas `replaced_file_name` + `slug` = `replaced_20261210050231173Z_<name>`; plugin meta `extraKeys` maps it to the kept key; `GET /api/v1/media/replaced_...` 302 to the kept object |
| 7 | Reduction (`admin_allow_media_file_size_reduction=true`, max 20KB, 270 KB noisy png) | 200, media `.jpg`, `image/jpeg`, 18783 B; original kept as `original_<name>.png` in the same version folder; `GET /api/v1/media/original_...` 302 to it |
| 8 | Admin `GET :9290/api/v1/media/18/details` (S3 private media) | 200, full JSON (the "not public" checkbox works); `size/width/height` are 0 because core reads them from the local file |
| 9 | `DELETE :9290/api/v1/media/15` twice (admin permanent delete defaults to true) | 204 → `REMOVED`; 204 → row deleted, key meta deleted, current and kept objects both gone |
| 10 | Legacy local media (no key) admin GET / anonymous web GET | 200 / 200, `image/png`, 74 B, body equals `upload/images/<name>` |
| 11 | `find upload -newer marker -type f` | 0 new files; no temp upload folders left |
| 13 | MinIO stopped during admin upload | 500 (empty body, same as core upload failure), `ezy_medias` count unchanged (18 → 18), temp folder removed |

Logs of the final run: no `NoClassDefFoundError`/`ClassNotFoundException`/`VerifyError`/`ERROR`; the only
plugin warning is the deliberate outage (`S3StorageException ... Connection reset`).

## Events (temporary listeners, removed before the final build)

Temporary `MediaUploadedEventHandler`/`MediaReplacedEventHandler` singletons logged at INFO during the previous
run of the same script:

```
temp-evidence MediaUploadedEvent mediaId=9  byAdminId=1 byUserId=0 fileExists=true fileSize=27782
temp-evidence MediaUploadedEvent mediaId=10 byAdminId=0 byUserId=1 fileExists=true fileSize=27782
temp-evidence MediaReplacedEvent mediaId=9  byAdminId=1 byUserId=0 fileExists=true fileSize=79
temp-evidence MediaReplacedEvent mediaId=9  byAdminId=1 byUserId=0 fileExists=true fileSize=76
temp-evidence MediaUploadedEvent mediaId=14 byAdminId=1 byUserId=0 fileExists=true fileSize=18867
```

`mediaFilePath` is the temp file (still present when the event fires); it is deleted right after.

## Bundle size

| | Before | After |
|---|---|---|
| `admin/plugins/s3-storage/lib` | 19 MB | 10.0 MB (10252 KB) |
| `web/plugins/s3-storage/lib` | 19 MB | 10.0 MB (10248 KB) |
| `target/project/s3-storage-1.0.0.zip` (both plugins) | ~38 MB (estimated: 2 × 19 MB of already-compressed jars, not measured) | 19.4 MB (19394459 B) |

Excluded: `bcprov-jdk18on` (8.3 MB, minio never references it; okhttp only reflects on `bctls`), `commons-codec`,
`commons-lang3`, and the annotation-only jars (`jsr305`, `checker-qual`, `error_prone_annotations`,
`j2objc-annotations`, `org.jetbrains:annotations`). `snappy-java` and `commons-compress` must stay: the JVM
verifier loads them when `MinioAsyncClient` is linked (removing either fails `MinioClient` creation with
`NoClassDefFoundError`, proven by the integration tests).
