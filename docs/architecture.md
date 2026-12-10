# S3 Storage architecture

[README](../README.md) | [User guide (EN)](user-guide.en.md) | [Hướng dẫn (VI)](user-guide.vi.md)

## Tóm tắt (Tiếng Việt)

- Plugin gồm ba module: `s3-storage-sdk` chứa toàn bộ logic dùng chung,
  `s3-storage-admin-plugin` và `s3-storage-web-plugin` chỉ khai báo các lớp con
  `@EzySingleton` mỏng nối với bean của core admin hoặc web. Riêng admin có
  trang cài đặt, API cài đặt và quá trình chuyển tệp local.
- Plugin cắm vào core qua `MediaUpDownloader` (tên `s3-storage`, được chọn bằng
  setting `ezyplatform_media_up_down_loader_name`) và `MediaUpdatedEventHandler`
  (chuyển object khi đổi công khai hay riêng tư). Không sửa core.
- Mỗi media trên S3 có một dòng `ezy_unique_data` với khoá
  `s3_storage_object_key`. Không có dòng này thì media được coi là local và đọc
  từ `upload/` như core.
- Object công khai cache một năm (`immutable`) vì key đổi ở mỗi lần thay thế hay
  chuyển; lệnh 302 công khai dùng `public, no-cache` để luôn trỏ tới key mới;
  link ký dùng `private, no-store`.
- Thư viện S3 là `io.minio:minio` 8.5.17 (chạy được trên Java 8); jar có sẵn
  trong nền tảng không được đóng gói kèm.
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
| `org.youngmonkeys.ezyplatform.event.MediaUpdatedEventHandler` | React to public/private changes; the core fires `MediaUpdatedEvent` from media updates and the public/unpublic endpoints. | `S3StorageMediaUpdatedEventHandler` (sdk) and its admin and web subclasses |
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
  and permanent deletion allowed).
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
    P->>D: add/replace media row, reduction + original name metas
    P->>D: save s3_storage_object_key
    P->>C: fire MediaUploadedEvent / MediaReplacedEvent
    P->>B: 200 + media JSON (same as core)
    P->>S: replace only: delete obsolete keys (unless keep-replaced)
```

- Temp files live under `${java.io.tmpdir}/s3-storage/` and are always removed.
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
    else media public and key under <prefix>/public/
        P->>B: 302 public or CDN URL, Cache-Control public, no-cache
    else otherwise
        P->>B: 302 presigned GET, Cache-Control private, no-store
    end
```

The requested name selects the main key or an extra key (`original_*`, kept
`replaced_*`). The public URL is used only when both the media flag and the key
location say public, so a half-finished move never exposes a private media.

### Public/private switch

`S3StorageMediaVisibilityService.syncVisibility` runs from the
`MediaUpdatedEvent` handler:

```mermaid
sequenceDiagram
    participant H as MediaUpdatedEvent handler
    participant V as Visibility service
    participant S as S3
    participant D as Database
    H->>V: syncVisibility(mediaId)
    V->>D: re-read media + stored key (per-media lock)
    V->>V: keys whose public/private segment differs from media flag
    V->>S: copy each to the other folder, one new shared version
    V->>D: re-check key unchanged, save new key, re-check again
    V->>S: delete old objects
```

- It compares state, not the event payload, so it is idempotent and repairs a
  previous failure on the next update.
- It runs even when another up-downloader is active, because object visibility
  must follow the media flag.
- On failure, the copies are removed, the old key is kept, an ERROR is logged
  and the core request still succeeds.
- Keys outside the current prefix are left alone.

### Delete

`delete` removes every key of the media (main and extra) and then the
`s3_storage_object_key` row. Media without a key are deleted from `upload/` like
the core.

### Migration

`AdminS3StorageMigrationService` runs one daemon thread (`s3-storage-migration`)
per admin process. Start checks complete settings and a passing connection test
synchronously. It pages all media by ascending id and calls
`AdminS3StorageMediaMigrator.migrate` for each:

- link media (with a URL) and media that already have a key are skipped;
- a missing local file is counted as missing;
- otherwise the main file plus local `original_*` and kept `replaced_*` files are
  uploaded into one new version folder, the key is saved, then visibility is
  synced. If a key appeared or the media was deleted meanwhile, its own objects
  are removed.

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
| `ezy_unique_data` | data type = core media table, unique key `s3_storage_object_key` | Text value: current object key. Metadata JSON: `extraKeys` (name to key), `width`, `height` |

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
seconds). The core caches the selected up-downloader name for about 15
seconds, which is why enabling or disabling takes effect with a short delay.

## Bundling

- S3 client: `io.minio:minio`, version pinned by `minio.version` in the root
  `pom.xml` (8.5.17, Java 8 compatible). AWS SDK v2 was the fallback option and
  was not needed.
- Excluded from minio's dependencies in `s3-storage-sdk/pom.xml`: Jackson (the
  platform provides it), Bouncy Castle (not referenced by minio), commons-lang3,
  commons-codec, and annotation-only jars. `snappy-java` and `commons-compress`
  must stay: the JVM verifier loads them when the minio client class links, and
  removing them breaks client creation.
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

Known gaps: the web module has no unit tests of its own (its classes are thin
and are covered by the end-to-end script); the admin settings API controller
and the visibility event handler are covered by the end-to-end script rather
than unit tests; real AWS, R2 and Wasabi are not tested.
