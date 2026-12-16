# S3 Storage architecture

[README](../README.md) | [User guide (EN)](user-guide.en.md) | [Hướng dẫn (VI)](user-guide.vi.md)

## Tóm tắt (Tiếng Việt)

- Plugin gồm ba module: `s3-storage-sdk` chứa toàn bộ logic dùng chung,
  `s3-storage-admin-plugin` và `s3-storage-web-plugin` chỉ khai báo các lớp con
  `@EzySingleton` mỏng nối với bean của core admin hoặc web. Riêng admin có
  trang cài đặt, API cài đặt và quá trình chuyển tệp local.
- Plugin cắm vào core qua `MediaUpDownloader` (tên `s3-storage`, được chọn bằng
  setting `ezyplatform_media_up_down_loader_name`), `MediaUpdatedEventHandler` và
  `MediaRemovedEventHandler` (chuyển object khi khả năng đọc ẩn danh của media
  thay đổi). Không sửa core.
- Object chỉ nằm trong `public/` khi media "đọc được ẩn danh": công khai, trạng
  thái thuộc nhóm trạng thái công khai của web (`ADDED` cộng
  `web_additional_public_media_statuses`), không giới hạn cho chủ sở hữu và không
  yêu cầu thanh toán. Mọi media khác nằm trong `private/`.
- Tải xuống không bao giờ cấp link cho object còn trong `public/` của media không
  đọc được ẩn danh: plugin thử chuyển ngay trên một luồng riêng, chờ tối đa 2
  giây; không xong thì ghi việc cần thử lại và trả 404.
- Việc chuyển hoặc xoá object thất bại, và object cũ không xoá được sau khi
  chuyển hoặc thay thế, được ghi vào `ezy_unique_data`
  (`s3_storage_pending_media`, `s3_storage_stale_object`). Một luồng nền ở admin
  thử lại mỗi phút, với thời gian chờ tăng gấp đôi tới tối đa 5 phút cho dòng
  lỗi liên tục; trang cài đặt hiện số việc đang chờ.
- Kiểm tra đọc ẩn danh cũng thử `private/`; nếu đọc được thì báo
  `PRIVATE_EXPOSED` thay vì `READABLE`, và khi đó không bật được plugin.
- Mỗi media trên S3 có một dòng `ezy_unique_data` với khoá
  `s3_storage_object_key`. Không có dòng này thì media được coi là local và đọc
  từ `upload/` như core.
- Object công khai cache một năm (`immutable`) vì key đổi ở mỗi lần thay thế hay
  chuyển; lệnh 302 công khai dùng `public, no-cache` để luôn trỏ tới key mới;
  link ký dùng `private, no-store`.
- Client S3 tự viết trên `com.tvd12:ezyhttp-client` (scope `provided`, nền tảng
  có sẵn): `S3HttpClient` ký SigV4, `S3StorageClient` là API cho phần còn lại,
  `S3Xml` đọc XML. Không dùng AWS SDK hay MinIO SDK nên plugin không đóng gói
  thư viện S3. Giới hạn: không multipart, object tối đa 5 GiB.
- Kiểm thử: unit test, test tích hợp với MinIO thật (docker compose cổng 9100),
  và `scripts/e2e-verify.sh` chạy trên một bản EzyPlatform thử nghiệm.

## Modules

| Module | Owns |
|---|---|
| `s3-storage-sdk` | Everything that is shared: S3 client wrapper (`client/`), settings model and service, object key, URL, policy and cache-control helpers (`util/`), the abstract up-downloader and file storage (`media/`), the media-object meta service and the visibility service (`service/`), and the abstract `MediaUpdatedEvent` handler (`event/`). Constants live in `S3StorageConstants`. |
| `s3-storage-admin-plugin` | Thin `Admin*` subclasses wired to core admin beans, plus admin-only features: the settings page (`templates/s3-storage/settings.html`, `static/s3-storage/js/settings.js`), the settings and migration APIs (`controller/api/`), validation, and the background migration (`service/AdminS3StorageMigrationService`, `AdminS3StorageMediaMigrator`). |
| `s3-storage-web-plugin` | Thin `Web*` subclasses wired to core web beans. No pages or APIs of its own; web media URLs and uploads are core endpoints that call the plugin. |

Only one up-downloader singleton exists per process (admin or web), so the core
can select it by name. Admin and web read the same settings from the database
independently.

## Core extension points

| Extension point | Used for | Owner in this repo |
|---|---|---|
| `org.youngmonkeys.ezyplatform.media.MediaUpDownloader` | Upload, replace, download, delete and media details. The core collects every singleton implementation and uses the one named by setting `ezyplatform_media_up_down_loader_name`. `getName()` returns `s3-storage`. Upload-from-URL and file size reduction are not implemented, so the core keeps its local behaviour for them. | `S3StorageMediaUpDownloader` (sdk), `AdminS3StorageMediaUpDownloader`, `WebS3StorageMediaUpDownloader` |
| `org.youngmonkeys.ezyplatform.event.MediaUpdatedEventHandler` | React to readability changes; the core fires `MediaUpdatedEvent` from media updates (including the owner-only and payment flags), status changes and restore, and the public/unpublic endpoints. | `S3StorageMediaUpdatedEventHandler` (sdk) and its admin and web subclasses |
| `org.youngmonkeys.ezyplatform.event.MediaRemovedEventHandler` | The first delete sets the status to `REMOVED` and fires `MediaRemovedEvent`; the objects then move to `private/`. After a permanent delete the media row is gone and the handler does nothing. | `S3StorageMediaRemovedEventHandler` (sdk) and its admin and web subclasses |
| `org.youngmonkeys.ezyplatform.manager.MediaStatusManager` | Which statuses the web shows anonymously. Web uses the core `WebMediaStatusManager`; admin builds a `MediaStatusManager` on the same web setting key, so both processes agree. | `WebS3StorageMediaAccess`, `AdminS3StorageMediaAccess` |
| `MutableSettingService` encryption (`setPasswordValue`, `getDecryptionValue`) | Store the secret key encrypted; it is decrypted only inside the server. | `S3StorageSettingService` |
| `UniqueDataService` / `ezy_unique_data` | Per-media object key and metadata, with data type = the core media table. | `S3StorageMediaObjectService` |
| `MediaControllerService` (http-sdk) | Reused for the steps the core skips when a plugin accepts the upload: disk usage check, image reduction, original-name handling, reduction metadata. | called from `S3StorageMediaUpDownloader` |

Core facts the design relies on (verified against SDK 0.0.2 sources):

- When the active up-downloader supports upload, the core only validates the
  part, fires `MediaUploadEvent` and calls `upload`. The plugin must redo
  everything else the core does on a local upload and write the same JSON
  response.
- The core runs access checks before calling `download`; a denied request
  never reaches the plugin and becomes a 404.
- The core calls `delete` only for a permanent delete (status already removed
  and permanent deletion allowed), after it has deleted the media row.
- The web serves a media anonymously only when it is public, its status is a
  web public status, it is not owner-only and no `CheckMediaAccessEvent` handler
  (for example a payment plugin) is involved. A viewer the core lets through for
  any other reason must never receive a URL that anyone else could reuse.
- The core caches the selected up-downloader name for about 15 seconds.

## Flows

### Upload and replace

```mermaid
sequenceDiagram
    participant B as Browser
    participant C as Core media API
    participant P as S3StorageMediaUpDownloader
    participant S as S3
    participant D as Database
    B->>C: POST /api/v1/media/add (or /{id}/replace)
    C->>C: validate part, fire MediaUploadEvent
    C->>P: upload(args)
    P->>P: fileUpload enabled? disk usage check
    P->>P: write temp file, core image reduction
    P->>S: put object(s) under new version key
    P->>D: add/replace media row
    P->>D: per-media lock: reduction + original name metas, s3_storage_object_key
    P->>S: per-media lock: sync visibility (move if readability changed meanwhile)
    P->>C: fire MediaUploadedEvent / MediaReplacedEvent
    P->>B: 200 + media JSON (same as core)
    P->>S: replace only: delete obsolete keys (unless keep-replaced)
```

- Add stores under `public/` unless "not public" was ticked (a new media is
  `ADDED` with no owner-only or payment flag). Replace re-reads the media and
  stores under `public/` only when it is anonymously readable.
- The key is saved and visibility synced under the same per-media lock that the
  visibility sync uses, and the sync runs after the save. A public/private
  switch that lands during the upload is therefore applied to the new object.
- Temp files live under `${java.io.tmpdir}/s3-storage/` and are always removed.
  The temp folder is deleted right after `MediaUploadedEvent` and
  `MediaReplacedEvent` handlers return, so `mediaFilePath` in those events is
  only valid inside a synchronous handler; an asynchronous consumer must copy
  the file first.
- If saving to the database fails, the stored objects are removed and an added
  media row is rolled back.
- With keep-replaced on, the old key is kept as an extra key and the core
  `replaced_*` name and slug are recorded, so the old URL still resolves.

### Download

```mermaid
sequenceDiagram
    participant B as Browser
    participant C as Core media API
    participant P as S3StorageMediaUpDownloader
    B->>C: GET /api/v1/media/{name}
    C->>C: access checks (404 if denied)
    C->>P: download(args)
    alt no s3_storage_object_key
        P->>B: stream file from upload/ (local fallback)
    else anonymously readable, key under <prefix>/public/ and public/ verified readable
        P->>B: 302 public or CDN URL, Cache-Control public, no-cache
    else anonymously readable, key under <prefix>/public/ but public/ not readable or not checked
        P->>B: 302 presigned GET, Cache-Control private, no-store
    else not readable and key not under <prefix>/private/
        P->>P: sync on a bounded worker, wait at most 2 s (pending on failure)
        P->>B: 302 presigned GET if the key is now private, else 404
    else otherwise
        P->>B: 302 presigned GET, Cache-Control private, no-store
    end
```

The requested name selects the main key or an extra key (`original_*`, kept
`replaced_*`). The public URL is used only when the media is anonymously
readable, the key is under the current `<prefix>/public/` and `public/` has been
verified as readable without credentials (`S3StorageClient.canServePublicUrl()`,
which runs the anonymous probe on a background daemon thread, one probe at a time
per client, so no download request waits for it). The probe has three outcomes:
readable (200 with the expected content), refused (a 3xx or 4xx answer, or 200 with
other content; R2 answers 400 to an unsigned link) and unknown (network error,
timeout, 5xx, 429, or a failure to write the probe object). A readable or refused
result is remembered for 5 minutes and is kept while the probe runs again and when
the new probe is unknown; an unknown probe is retried after 1 minute. While there
is no readable or refused result yet, the public URL is used when a Public base URL
is set (as in 1.0.1) and a presigned URL otherwise. The probe requests use a 3
second timeout and the probe object is removed even if its write timed out. When `public/` is not readable, such as on Cloudflare R2, a public media gets a
presigned URL with `private, no-store`, so a CDN does not cache it; this is the
behaviour from 1.0.2. A presigned URL is
never issued for a key outside the current `<prefix>/private/` of a media that
is not anonymously readable: with path-style addressing, dropping the query
string of such a URL gives the anonymous public URL. A readable media whose key
is still under an old prefix (the prefix setting changed) gets a presigned link
until a sync moves it; that object is meant to be public, so nothing is exposed.
`MediaDownloadEvent` is fired only when a redirect is actually sent.

The sync on the download path never blocks the request thread for long:

- it runs on a dedicated pool of 2 daemon threads (`s3-storage-request-sync`)
  with a queue of 64; when the queue is full the media is recorded as pending
  and the request gets 404;
- the request waits at most 2 seconds for the result; the worker waits at most 2
  seconds for the per-media lock (`tryLock`). On timeout, busy lock or error the
  media is recorded as pending and the request gets 404, never a link;
- a media is synced from requests at most once per 30 seconds per process; other
  requests in that window get 404 straight away;
- a worker that outlives the request keeps going; its S3 calls are bounded by
  the client timeouts (connect 10 s, read and write 5 min), and the retry
  scheduler re-checks the media afterwards.

### Public/private switch

"Anonymously readable" is one predicate, `S3StorageMediaAccess.isAnonymouslyReadable`:
`publicMedia` and a web public status (`ADDED` plus
`web_additional_public_media_statuses`) and not `accessToOwnerOnly` and not
`paymentRequired`. Upload, replace, migration, the visibility sync and the
download choice all use it.

`S3StorageMediaVisibilityService.syncVisibility` runs from the
`MediaUpdatedEvent` and `MediaRemovedEvent` handlers, after add and replace,
after migration, from the download check and from the retry scheduler:

```mermaid
sequenceDiagram
    participant H as MediaUpdatedEvent handler
    participant V as Visibility service
    participant S as S3
    participant D as Database
    H->>V: syncVisibility(mediaId)
    loop up to 4 rounds, per-media lock
        V->>D: re-read stored key + media + owner-only + payment flags
        V->>V: keys not under the folder the predicate asks for
        V->>S: copy each to that folder, one new version per old folder
        V->>D: re-check key unchanged, save new key, re-check again
        V->>S: delete old objects
    end
```

- The lock is one `ReentrantLock` per media id, kept in a map only while a
  thread holds or waits for it (reference counted, removed when unused). Event
  handlers, add and replace use a blocking lock; the download path and the
  migration use `tryLock` with a timeout (2 s and 10 s).
- It compares state, not the event payload, so it is idempotent and repairs a
  previous failure on the next run.
- After a move it reads the key and the media again and repeats until both
  agree (at most 4 rounds), so a flag change that commits during a move is
  followed. Admin and web are separate processes and the lock is per process;
  a cross-process race that still ends inconsistent is caught by the download
  check and the retry scheduler.
- It runs even when another up-downloader is active, because object visibility
  must follow the media.
- Keys under another prefix (the prefix setting changed) are moved into the
  current prefix layout, `<prefix>/<public|private>/<media folder>/<version>/<name>`.
- On failure, the copies are removed, the old key is kept, an ERROR is logged,
  the media is recorded as pending, and the core request still succeeds.
- If the old objects cannot be deleted after a successful move, an ERROR with
  the keys is logged and each key is recorded as a stale object. Until the retry
  deletes it, an old `public/` object stays readable at its old URL (which the
  plugin no longer hands out). The same applies to the old objects of a replace
  and to the copies removed when a move or migration is rolled back.
- Flags changed without a `MediaUpdatedEvent` (a plugin writing the payment or
  owner-only meta directly) are only picked up by the next update, download or
  retry of that media.

### Pending work and retries

`S3StorageMediaPendingService` records two kinds of work in `ezy_unique_data`
(admin and web both write them):

- a media whose move or permanent delete failed: data type
  `s3_storage_pending_media`, data id = media id, unique key
  `s3_storage_pending`;
- an object that could not be deleted (old key after a move or replace, rolled
  back copy): data type `s3_storage_stale_object`, data id = media id (0 for an
  upload whose media row was never created), unique key `o` + SHA-1 of the key,
  text value = the object key, metadata = `<endpoint>/<bucket>` the object was
  written to (empty on older rows). The unique key hashes the location and the
  key together.

Both store the number of failed attempts (decimal value) and the time of the
next attempt (number value, ms). Recording a media that is already pending keeps
its row and backoff.

`AdminS3StoragePendingRetryService` runs on one daemon thread
(`s3-storage-retry`) in the admin process, every 60 seconds, and skips the run
while the settings have no connection information. Per kind it reads rows in
pages from a cursor, scans at most 1000 rows, and works on at most 100 rows that
are due. The cursor stays where the run stopped and wraps to the start after the
last page, so rows that keep failing cannot starve the others.

- Media, under the per-media lock: media still exists, `syncVisibility`; media
  gone (permanent delete failed), remove every stored key, then the
  `s3_storage_object_key` row. On success the row is deleted and the work is
  run once more; if that second run fails, the media is recorded again. This
  closes the window in which a new failure from another thread or JVM could be
  lost with the deleted row.
- Stale object: skip the row without recording a failure or an error log, and
  without using the batch quota, when its location (compared after lower-casing
  scheme and host, dropping a default port and trailing slashes) is another bucket or
  endpoint than the current one; a row without a location falls back to the saved settings
  when the row is written; drop the row
  without deleting when the media's meta references the key; otherwise delete
  the object, then the row.

A failure increments the attempt count and sets the next attempt to
60 s × 2^(attempts-1), at most 5 minutes. Nothing is ever dropped. One ERROR is
logged per failed attempt, so at most one per backoff step.
`GET /s3-storage/api/v1/settings/pending` returns the number of pending media,
stale objects and rows that failed at least once (counted up to 10 000); the
settings page shows them.

### Delete

`delete` removes every key of the media (main and extra) under the per-media
lock and then the `s3_storage_object_key` row. If any object cannot be removed,
the row is kept and the media is recorded as pending, so the retry scheduler can
still find the keys after the core has deleted the media row. Like the core,
`delete` also deletes the media's main file from `upload/` when it exists (a
migrated media, or a local media replaced after enabling); media without a key
are deleted from `upload/` only.

The first delete is not a plugin call: the core sets the status to `REMOVED`
and fires `MediaRemovedEvent`, and the handler moves the objects to `private/`.

### Migration

`AdminS3StorageMigrationService` runs one daemon thread (`s3-storage-migration`)
per admin process. Start checks complete settings and a passing connection test
synchronously. It pages all media by ascending id and calls
`AdminS3StorageMediaMigrator.migrate` for each:

- link media (with a URL) and media that already have a key are skipped;
- a missing local file is counted as missing;
- otherwise the main file plus local `original_*` and kept `replaced_*` files are
  uploaded into one new version folder (under `public/` only when the media is
  anonymously readable). Then, under the per-media lock (`tryLock`, 10 s), it
  checks that the media still exists and has no key, saves the key and syncs
  visibility. If a key appeared, the media was deleted, or the lock was busy,
  its own objects are removed (or recorded as stale) and the media is counted
  as skipped or failed. The lock is per process, so a web replace racing the
  save is still possible; see Known limitations.

Local files are only read. Progress is saved to a setting at most once per
second and at the end. A saved running state without a live run (admin
restarted) is reported as stopped and interrupted and can be started again.

## Data stored

| Where | Name | Content |
|---|---|---|
| Setting | `s3_storage_settings` | JSON of `S3StorageSettings` without the secret (endpoint, region, bucket, access key, path-style, prefix, presign expiry, public base URL, enabled) |
| Setting | `s3_storage_secret_key` | Secret key, encrypted (password data type) |
| Setting | `s3_storage_previous_media_up_down_loader_name` | Up-downloader name active before enabling, restored on disable |
| Setting | `s3_storage_migration_progress` | Migration progress JSON |
| Core setting | `ezyplatform_media_up_down_loader_name` | Set to `s3-storage` while enabled |
| `ezy_unique_data` | data type = core media table, unique key `s3_storage_object_key` | Text value: current object key. Metadata JSON: `extraKeys` (name to key), `width`, `height`. Kept after a permanent delete while its objects could not be removed. |
| `ezy_unique_data` | data type `s3_storage_pending_media`, data id = media id, unique key `s3_storage_pending` | Media whose move or delete must be retried; number value = next attempt (ms), decimal value = failed attempts |
| `ezy_unique_data` | data type `s3_storage_stale_object`, data id = media id, unique key `o` + SHA-1 of the object key | Object to delete; text value = object key, metadata = `<endpoint>/<bucket>`, number value = next attempt (ms), decimal value = failed attempts |

Object key layout: `<prefix>/<public|private>/<media folder>/<version>/<name>`,
version `yyyyMMddHHmmssSSS-<8 random hex>` in UTC. Builders and parsers are in
`util/S3StorageObjectKeys`. The public-read policy statement is built by
`util/S3StoragePolicies` (Sid `S3StoragePublicRead`).

## Caching decisions

| Response | Cache-Control | Why |
|---|---|---|
| Public object | `public, max-age=31536000, immutable` | Keys are never reused: replace and visibility changes always write a new version and delete the old object. |
| Private object | `private, max-age=0, no-store` | Must not be stored by shared caches. |
| 302 to a public URL | `public, no-cache` | The target changes on replace and visibility moves, and the old object is deleted. A browser test with a 60-second cached redirect followed it to a deleted key and got 404, so the redirect is revalidated on every view. |
| 302 to a presigned URL | `private, no-store` | Per-viewer, expiring URL. |

Values live in `S3StorageConstants` and `S3StorageCacheControls`.

Server-side caches: settings and the S3 client are reused per process and
reloaded when the settings' last-update time changes (checked at most every 5
seconds). A replaced client is closed 10 minutes later, at the next settings
check, so requests still using it can finish; a client created on settings that
were replaced while it was being built is retired the same way. The core caches
the selected up-downloader name for about 15 seconds, which is why enabling or
disabling takes effect with a short delay.

## Public-read check

`GET /s3-storage/api/v1/settings/public-read` writes a probe object under
`<prefix>/private/` and one under `<prefix>/public/` and reads each anonymously
through the public URL. If the private probe is readable (for example a policy
or ACL that makes the whole bucket public) the status is `PRIVATE_EXPOSED` (with a CDN base URL the private probe reads through both the
CDN URL and the bucket endpoint), never
`READABLE`, a WARN is logged and the settings page shows a red warning. Otherwise
the status is `READABLE` or `NOT_READABLE` from the public probe, or `UNKNOWN`
when a probe fails. `enable` runs the same private probe after the connection test and refuses with reason `privateExposed` while it is readable; saving settings while enabled runs the same connection test and private probe on the new settings (only when endpoint, region, bucket, access key, secret, path style, prefix or CDN URL changed) and refuses with `connection` or `privateExposed`, leaving the saved settings unchanged; a plugin that is already enabled keeps running and only shows the warning when a later check of the saved settings finds `private/` exposed. `markPending` also pulls a row whose next attempt is further than the 5-minute cap back to the cap, so rows left by an older version do not wait longer.

## Lifecycle

The retry scheduler, the migration executor and the download sync pool are
stopped when the bean context is destroyed (`EzyDestroyable.destroy`). The
migration is asked to stop and finishes the current media; the retry and sync
threads are interrupted. All threads are daemons, so a JVM exit never waits for
them.

## Known limitations

- Locks are per process. Two processes (admin and web) moving the same media at
  the same moment can each save their own copies; the copies of the loser stay
  in the bucket untracked. If the move was to `public/`, that copy stays public.
  A cross-process replace racing a migration or a sync can do the same. The
  window is the time between the pre-save check and the save (milliseconds).
- Readability changes the plugin cannot observe: changing
  `web_additional_public_media_statuses` does not resync existing media; the
  admin cannot see statuses that web plugins add at runtime through
  `WebMediaStatusManager.addPublicStatuses` (the admin then treats such media as
  restricted, the fail-closed direction, and admin and web can move it back and
  forth); gating done by another plugin only through `CheckMediaAccessEvent` or
  `ValidateMediaOwnerEvent`, without the payment or owner-only metas, is not
  seen.
- Each download of a media on S3 reads the object key, the owner-only flag and
  the payment flag: three extra queries per view on top of the core's own.

## Bundling

- S3 client: written in this project on `com.tvd12:ezyhttp-client`
  (`provided`, version `ezy.http.version` from the parent pom, shipped with the
  platform). `S3HttpClient` signs requests with SigV4, `S3StorageClient` exposes
  the operations the plugin needs, `S3Xml` parses responses. No AWS SDK, no
  MinIO SDK, so the plugin `lib/` holds only the plugin jar.
- Limits: no multipart upload; one object is at most 5 GiB (single PUT).
- Platform jars are excluded from the plugin `lib/` by each module's
  `assembly.xml` (`org.youngmonkeys`, `com.tvd12`, Jackson, commons-io, SLF4J,
  Logback). Platform core jars (`ezyplatform-common`, `ezyplatform-admin`,
  `ezyplatform-web`) are `system` dependencies resolved from
  `$EZYPLATFORM_HOME`.
- `./export.sh` builds the modules and runs the SDK `ezy.sh package` and
  `ezy.sh export`; the module zip is written to `target/project/`.

## Testing

| Layer | Where | Needs |
|---|---|---|
| Unit tests | `*/src/test/java` (TestNG), run by `mvn test` | JDK 8, Maven, `EZYPLATFORM_HOME` |
| MinIO integration tests | `*IntegrationTest` classes in the sdk and admin modules | MinIO from `docker-compose.yml` on `127.0.0.1:9100`. Endpoint and credentials can be overridden with `S3_STORAGE_TEST_ENDPOINT`, `MINIO_ROOT_USER`, `MINIO_ROOT_PASSWORD`. Each test creates its own bucket. |
| End to end | `scripts/e2e-verify.sh` | A running EzyPlatform test copy (admin and web) with the plugin installed and configured, MinIO in Docker, `bash`, `curl`, `python3`, `docker`. Configuration variables are documented at the top of the script. |

The end-to-end script also checks the access rules (removed, restored and
owner-only media, and a flag changed in the database without an event) and the
retry: it stops the MinIO container, makes a media private, checks that the
media is not served and that the settings API reports it as pending, starts
MinIO and waits for the scheduler to move the object and clear the count. It
also sets a whole-bucket public policy on the test bucket for a few seconds,
expects `PRIVATE_EXPOSED`, and restores the saved policy (also at exit).

Known gaps: the web module only has a unit test for its access predicate wiring
(its other classes are thin and are covered by the end-to-end script); the admin
settings API controller is covered by the end-to-end script rather than unit
tests; real AWS S3 and Wasabi are not tested. Cloudflare R2 was tested on 16 December 2026:
the S3 client layer, and version 1.0.2 inside EzyPlatform 1.6.3 through the real admin
and web (settings, upload, viewing images, private media, visibility changes, replace
and delete; 16 passed, 0 failed). The end-to-end script against MinIO passed 64 of 64.
