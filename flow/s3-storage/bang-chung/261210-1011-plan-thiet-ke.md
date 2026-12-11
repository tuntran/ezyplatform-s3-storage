# Plan: plugin S3 Storage (issue #1)

Status: in progress. Contract: GitHub issue #1 (9 "Done means"; #9 marketplace publish is done later by the coordinator bot, NOT by us).
Branch: `tuntran/feat-s3-storage-plugin`. PoC evidence: `plans/reports/261210-1012-poc-core-accepts-plugin-updownloader.md`.

## Environment (all agents)

- Repo (work here only): `/Users/tuntran/orca/workspaces/ezyplatform-s3-storage/sealion`
- Read-only references: `~/ezyplatform` (DO NOT write, install, change settings or touch its DB — it serves project Synkao).
  SDK sources: `~/ezyplatform/dev/ezyplatform-development/ezyplatform-sdk` (identical to the 0.0.2 jars).
  Decompiled core: `~/ezyplatform/dev/decompiled/ezyplatform-{admin,web}-0.0.2`.
- Test EzyPlatform 1.6.3 copy: `/private/tmp/ezy-s3-test` (admin http://127.0.0.1:9290, web http://127.0.0.1:8280,
  private MySQL port 3316). Helpers there: `./sql.sh -e "..."` (test DB), `./admin-login.sh` (writes `.admin-token`),
  `./user-login.sh alice|bob` (writes `.user-token-<u>`), `./ezyplatform-ctl.sh start|stop|status --dir /private/tmp/ezy-s3-test`.
  Plugins ezylogin + ezyaccount installed there (they provide web login and web `POST /api/v1/media/add`).
  Web `resources.upload.enable=true` was set in the test copy.
- Build + deploy to the test copy (JDK 8, Maven, restart included, ~2 min):
  `bash /tmp/s3skill/pkg/scripts/ezydev.sh export --dir /private/tmp/ezy-s3-test --dev-dir /private/tmp/ezy-s3-test/dev`
  Unit tests only: `bash /tmp/s3skill/pkg/scripts/ezydev.sh run mvn -q test --dir /private/tmp/ezy-s3-test --dev-dir /private/tmp/ezy-s3-test/dev` (from repo root).
- Process log: append every long-running process you start (cmd, pid, port) to `/private/tmp/ezy-s3-test/processes.txt`.
- MinIO: `docker compose` in repo root, API port 9100, console 9101, default creds for tests (`minioadmin`/`minioadmin`
  overridable from a git-ignored local `.env`). Check ports with `lsof -nP -iTCP:<port> -sTCP:LISTEN` first.
- Never print secrets (tokens, passwords, `.admin-pass`, `.user-pass`, `settings/setup.properties`, encryption keys).
- Code rules: read `AGENTS.md` + `SKILL.md` (repo root). Java 8, Lombok, checkstyle (line ≤ 100, no comments), i18n keys
  in `messages.properties` + `messages_vi.properties` (`\uXXXX` escapes).

## Verified core facts (SDK 0.0.2)

- `MediaUpDownloaderManager` lazily collects every singleton `MediaUpDownloader`; core picks the one named by setting
  `ezyplatform_media_up_down_loader_name` (cached 15 s, refreshed by `updated_at`). Proven for admin and web.
- `MediaControllerService.addMedia/replaceMedia` (http-sdk) — when the plugin `isUploadSupported()`, core only validates the
  part, resolves media type, fires `MediaUploadEvent`, then calls `upload(args)` and returns. The plugin must redo:
  `fileUploader == null` → `HttpNotAcceptableException({"fileUpload":"disabled"})`; `validateMaxDiskUsage`; write temp file with
  `fileUploader.accept(asyncContext, part, tempFile, maxFileSize, callback)`; `reduceMediaFileSize`; `mediaService.addMedia`
  (ADD) / `mediaService.replaceMedia` (REPLACE); `saveMediaFileSizeReductionResult`; `generateNewMediaOriginalNameIfNeed` +
  `saveMediaOriginalNameIfNeed` (ADD); fire `MediaUploadedEvent` (ADD) / `MediaReplacedEvent` (REPLACE); write
  `objectMapper.writeValueAsString(model)` to the response. Mirror the core code line by line (see lines 278–420 and 577–738).
- `getMediaByName` runs access checks (`isAccessibleNotNullMedia`, `CheckMediaAccessEvent`, `ValidateMediaOwnerEvent`) BEFORE
  `download(args)`; denied → `MediaNotFoundException` (404). Requests are `@Async`: complete the `AsyncContext` after writing.
- `deleteMediaFile` calls `delete(args)` only when `isAllowPermanentlyDeleteMedia` and status DELETED.
- `updateMediaPublic` / media update → `MediaUpdatedEvent` (handler base: `org.youngmonkeys.ezyplatform.event.MediaUpdatedEventHandler`,
  register as `@EzySingleton` subclass).
- Media lookup by name falls back to `slug` and original name.
- Media meta storage used by core: `UniqueDataService` (`ezy_unique_data`, dataType = media table name).

## Design decisions

- Modules: `s3-storage-sdk` holds the engine (S3 client wrapper, key strategy, settings model, abstract up-downloader,
  migration logic, event handler base). `s3-storage-admin-plugin` and `s3-storage-web-plugin` each declare thin
  `@EzySingleton` subclasses wired to their own `Admin*` / `Web*` core beans (same pattern as core
  `AdminMediaUpDownloaderManager`). Only one up-downloader singleton per process, name `s3-storage`.
- S3 client: `io.minio:minio` pinned to a Java 8-compatible 8.5.x; do not bundle jars already in the platform `lib/`
  (jackson etc.). Fix `assembly.xml` excludes (generated with wrong groupId) so platform SDK jars are not bundled.
- Object key: `<prefix>/<public|private>/<mediaFolder>/<version>/<mediaName>`; `version` is new on every upload/replace.
  The current key is stored per media in `ezy_unique_data` (dataType media, key `s3_storage_object_key`). No key → media
  is local → fallback read from `upload/` exactly like core.
- PutObject with `Content-Type` (media mime type) and `Cache-Control: public, max-age=31536000, immutable` for public,
  `private, max-age=0, no-store` for private.
- Download: public → `302` to `<publicBaseUrl or endpoint/bucket>/<key>` with `Cache-Control: public, no-cache`
  on the redirect itself (revalidated on every view because public/private moves and replaces delete the old object; long caching lives on the immutable object URL — UI E2E showed a 60 s cached redirect pointing at a deleted key).
  Private → `302` to a presigned GET (expiry from settings) with `Cache-Control: private, no-store`.
- Public/private switch: `MediaUpdatedEvent` handler compares current key segment with `media.isPublicMedia()`, copies
  the object to the other prefix (new version), deletes the old one, updates the meta.
- Replace: new version → new key; old object deleted unless `isAllowKeepingReplacedMedia()` (then keep and record
  replaced name like core).
- Enable switch: saves `ezyplatform_media_up_down_loader_name = s3-storage`; disabling restores the previous value
  (stored by the plugin) or empty.
- Settings: one JSON setting `s3_storage_settings` (non-secret fields) + secret key saved encrypted through the core
  SettingService encryption support (verify API in common-sdk `SettingService`), never returned to the browser.
- Migration: admin-side background job, cursor over media ids, uploads local files without a key, saves key meta,
  never deletes local files, progress persisted in a setting, safe to rerun (skips media that already have a key).

## Phases

| # | Phase | Status |
|---|---|---|
| 0 | PoC: core accepts plugin singleton (admin + web) | done |
| 1 | Skeleton cleanup + MinIO docker-compose + S3 client + settings model/service | done |
| 2 | Upload (add/replace), download, delete | done |
| 3 | Public/private switch + cache headers | done |
| 4 | Local fallback read + background migration | done |
| 5 | Settings page + i18n vi/en | pending |
| 6 | Integration tests (MinIO via docker-compose) + curl evidence + UI E2E (Chrome profile `ezy`) | pending |
| 7 | Docs vi/en | pending |
| 8 | Bundle zip + icon 512x512 + banner 1640x720 + descriptions vi/en | pending |

## Out of scope (from the issue)

Presigned PUT from browser; lifecycle/CORS management; S3 quota; CDN purge; tests against real AWS/Wasabi;
publishing to the marketplace (coordinator does it after owner approval).
