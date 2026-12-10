# Phase 4 evidence: local fallback read and background migration

Date: 2026-12-10 (Asia/Saigon). Test copy `/private/tmp/ezy-s3-test` (admin :9290, web :8280), MinIO :9100,
bucket `ezy-media`, prefix `site`. Tokens, passwords and signatures are not recorded (`<h>` = 64-char media
hash, presigned query parameters cut). Objects read with `mc stat` inside the MinIO container.

Build: `ezydev.sh export` (checkstyle 0 violations in every module, sdk tests 93/93, admin tests 45/45
including the MinIO integration test), then admin and web restarted with
`JAVA_TOOL_OPTIONS=-Djava.awt.headless=true` (pids in `processes.txt`).

## Design

- Admin API (prefix `/s3-storage` added by the platform, `@Api @Authenticated @Controller("/api/v1")`,
  `@EzyFeature("settings_management")` like the core settings API):
  `POST /s3-storage/api/v1/migration/start`, `POST /s3-storage/api/v1/migration/stop`,
  `GET /s3-storage/api/v1/migration/progress`. All return the progress JSON.
- `AdminS3StorageMigrationService` (admin): one daemon thread `s3-storage-migration`, one run at a time per
  admin process; start validates `hasConnectionInfo()` and `testConnection()` synchronously; counts media
  with an empty `DefaultMediaFilter` (all statuses), pages with `AdminPaginationMediaRepository` +
  `IdAscMediaPaginationParameter` (100 per page), persists progress in setting
  `s3_storage_migration_progress` at most once per second and at the end. A saved `RUNNING` state with no
  live run (admin restarted) is reported as `STOPPED` + `interrupted: true` and can be started again.
- `AdminS3StorageMediaMigrator` (admin) per media: URL media → skipped; already keyed → skipped; invalid
  name → failed; no local file → missing; otherwise uploads the file plus the local `original_*`
  (`original_size_file_name` meta) and kept `replaced_*` (`replaced_file_name` metas) files into one new
  version folder with the same key layout, Content-Type and Cache-Control as uploads, records the key,
  extra keys and image width/height, then re-checks (key added or media deleted meanwhile → remove own
  objects, skip) and syncs visibility (shared `AdminS3StorageMediaVisibilityService`, so a visibility
  change during the upload is applied). Local files are only read.
- `S3StorageMediaFiles.storeLocalFiles` (sdk) reuses the upload key builder; on a failed put it removes the
  objects it already stored.

## Local fallback before migration (loader disabled to create legacy media, then enabled again)

Legacy media: 1, 2 (from earlier phases), 23 public png, 24 private png (`?notPublic=true`), 25 pdf
(`application/pdf` added to `admin_accepted_media_mime_types` in the test DB only), 26 reduced locally
(`.jpg` + kept `original_<h>.png`), 27 replaced locally with keep-replaced on (`replaced_<ts>_<h>.png`),
28 URL media (`add-from-url`), 29 a row whose file does not exist (inserted in the test DB).

| Request (loader `s3-storage` active) | Result |
|---|---|
| Admin GET media 1, 2, 23, 24, 25, 26, 27 | 200, correct Content-Type, body equals the local file |
| Anonymous web GET media 1, 2, 23, 25, 26, 27 | 200, body equals the local file |
| Anonymous web GET private media 24 | 404 (core access check) |
| Admin / web GET `original_<h>.png` (slug lookup, requested name first) | 200 / 200, body equals the `original_*` file |
| Admin / web GET `replaced_<ts>_<h>.png` | 200 / 200, body equals the `replaced_*` file |
| Admin GET by original name `pub.png` | 200, body equals media 23 file |

## Migration

| # | Check | Result |
|---|---|---|
| M1 | `find upload -type f \| sort \| xargs shasum \| shasum` before | `d22ad3cb9fe6106f25ce6309006df57d24d8aa68`, 9 files (listing with size + mtime saved) |
| M2 | `POST .../migration/start` | 200 `{"state":"RUNNING","running":true,"total":27,"processed":0,...}` |
| M3 | Second `POST .../migration/start` while running | 400 `{"migration":"running"}` |
| M4 | Poll `GET .../migration/progress` | `COMPLETED`, total 27, processed 27, migrated 7, skipped 19 (18 keyed + 1 URL), missing 1, failed 0, lastMediaId 29; same JSON in the setting |
| M5 | Keys | 1, 2, 23 `site/public/images/<v>/<h>.png`; 24 `site/private/images/<v>/<h>.png`; 25 `site/public/files/<v>/<h>.pdf`; 26 `.jpg` + extra `original_<h>.png` in the same `<v>`; 27 `.png` + extra `replaced_<ts>_<h>.png` in the same `<v>` |
| M6 | Width/height in key metadata | 1 405×480, 2 8×8, 23 64×40, 24 50×30, 26 255×255, 27 44×11, 25 none |
| M7 | Objects (9) | sizes equal the local files; png `image/png`, jpg `image/jpeg`, pdf `application/pdf`, `original_*.png` `image/png`; public `public, max-age=31536000, immutable`, private `private, max-age=0, no-store` |
| M8 | Admin / web GET after migration | public media 302 to `http://127.0.0.1:9100/ezy-media/site/public/...`, `Cache-Control: public, max-age=60`, follow 200 body equals the local file; private 24 admin 302 presigned, `private, no-store`, follow 200; anonymous 404; raw private object URL 403 |
| M9 | Web GET `original_*` / `replaced_*` after migration | 302 to the extra keys, follow 200, body equals the local files |
| M10 | Local files after | listing (name, size, mtime) identical, hash `d22ad3cb9fe6106f25ce6309006df57d24d8aa68` |
| M11 | Rerun | `COMPLETED`, processed 27, migrated 0, skipped 26, missing 1 (the row without a file stays "missing"), failed 0; hash unchanged; no new objects |
| M12 | MinIO stopped, `POST .../migration/start` | 400 `{"connection":"failed"}`, progress unchanged; one WARN log line |
| M13 | `POST .../migration/stop` when idle | 400 `{"migration":"notRunning"}` |
| M14 | Unauthenticated `POST .../migration/start` | 401 |

## Restart during a run

3000 throwaway rows (`zzbulk0001.png`...) with small local files were added to the test DB to make the run
last ~20 s; they, their keys, objects and files were removed afterwards.

| Step | Result |
|---|---|
| Start, 3 s later progress | `RUNNING`, processed 501 |
| `ezyplatform-ctl.sh stop` (admin killed mid-run) | saved setting: `RUNNING`, processed 774, migrated 747; 757 bulk keys stored (the last ≤1 s of work is not in the snapshot) |
| After start, `GET .../progress` | `{"state":"STOPPED","running":false,"interrupted":true,"processed":774,"migrated":747,...}` |
| `POST .../migration/start` again | `COMPLETED`, total 3027, migrated 2243, skipped 783 (26 + 757 keyed), missing 1, failed 0; 757 + 2243 = 3000 keys |
| Objects for bulk media | 3001 for 3000 keys: one orphan object, the file being uploaded when the process was killed (key never saved). Harmless, removed in cleanup |
| Stop request during a new run | `POST .../migration/stop` → `STOPPED`, `interrupted:false`, processed 334 |

Cleanup: bulk rows, metas, keys, 3308 objects and 3000 local files deleted; row 29 deleted; test settings
restored (`admin_accepted_media_mime_types` without pdf, reduction/keep-replaced settings removed). Final
rerun: `COMPLETED`, total 26, migrated 0, skipped 26. Upload hash back to
`d22ad3cb9fe6106f25ce6309006df57d24d8aa68`. Admin log since the last start: only the deliberate M12 WARN.

## Tests

- `S3StorageMigrationProgressTest`: counters, total grows with processed, error list bounded (10 × 200
  chars), finish rules, interrupted mapping, copy isolation, JSON round trip without `running`.
- `AdminS3StorageMediaMigratorTest`: URL/keyed skip, missing, invalid name, public image with `original_*`
  and `replaced_*` (one version folder, mime per extension, invalid/missing extra names ignored, local files
  untouched), private pdf, mime from extension, concurrent key / deleted media / save failure / partial
  upload failure remove own objects, visibility failure still migrates.
- `AdminS3StorageMigrationServiceTest`: two pages with mixed results, empty library, item failure continues,
  fatal paging error → `FAILED`, incomplete settings / connection failure rejected without saving progress,
  second start rejected, stop, stop when idle, executor rejection, saved `RUNNING` → interrupted and
  restartable, saved `COMPLETED` kept, progress save failure does not stop the run, periodic saves.
- `AdminS3StorageMediaMigratorIntegrationTest` (MinIO, temp folder as `upload/`): public jpg + `original_*`
  png and private pdf; object size/Content-Type/Cache-Control, image size, anonymous 200/403, presigned 200,
  local files identical (sha256 + size + mtime).
