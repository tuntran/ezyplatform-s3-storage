# Code Review Round 1: S3 Storage plugin (`tuntran/feat-s3-storage-plugin` vs `main`)

Date: 2026-12-10 (Asia/Saigon). Reviewer: code-reviewer. Scope: everything new on the branch
except `marketplace/` and `docs/screenshots/`. This was a review only. The only file written is
this report.

## Scope and verification

- Modules: `s3-storage-sdk`, `s3-storage-admin-plugin`, `s3-storage-web-plugin`, poms/assembly,
  `scripts/e2e-verify.sh` (outline only), docs (spot-check against behavior).
- Core compared: `MediaControllerService` (addMedia, replaceMedia, removeMedia*, deleteMediaFile,
  getMediaByName, isAccessibleNotNullMedia, getMediaDetailsAnyway), `DefaultMediaService`,
  `DefaultUniqueDataService`, `MutableSettingService`, `MediaStatusManager`, decompiled
  `WebApiMediaController`, `AdminApiMediaController`, `WebMediaStatusManager`; `FileUploader`
  (ezyhttp-server-core 1.6.7) disassembled with javap.
- Build: `ezydev.sh run ... mvn -B -q verify` → exit 0, checkstyle clean. TestNG: sdk 93/93,
  admin 78/78, web 0 tests. MinIO integration classes ran (they are not skipped):
  `S3StorageClientIntegrationTest`, `S3StorageMediaFilesIntegrationTest`,
  `S3StorageMediaVisibilityIntegrationTest`, `AdminS3StorageMediaMigratorIntegrationTest`.
- I did not run `scripts/e2e-verify.sh` because it changes the test EzyPlatform. The brief allows
  read-only access there.

Legend: **[verified]** = I traced it end to end against core source or bytecode, or ran it.
**[suspect]** = the trace is plausible, but I did not reproduce it.

---

## Critical

### C1. Access-restricted "public" media are anonymously readable from S3 [verified]

- Where: `S3StorageMediaUpDownloader.java:188,259` (store under `public/` when
  `!isNotPublic()`), `:381-385` (public URL when `media.isPublicMedia()`),
  `S3StorageMediaVisibilityService.java:71` (only `isPublicMedia()` decides the folder),
  `AdminS3StorageMediaMigrator.java:77`.
- Core contract: `isPublicMedia()` alone does not mean "anyone can read". Core also requires:
  - the web status filter: `WebApiMediaController.mediaNameGet` uses
    `mediaStatusManager.isPublicStatus(status)`, which defaults to `ADDED` only.
  - `accessToOwnerOnly` (`MediaControllerService.java:1590`).
  - `CheckMediaAccessEvent` and `ValidateMediaOwnerEvent`, which payment or other plugins hook
    (`:1478-1503`).
- Scenarios:
  1. An admin deletes a public media once. `DefaultMediaService.removeMediaEntity` sets it to
     `REMOVED` (`:320-330`), and the web returns 404. The S3 object stays under `public/`, with
     `public, max-age=31536000, immutable`, and anyone with the URL can still read it. Permanent
     delete is off by default, so this lasts indefinitely. The same happens for `ARCHIVED` and
     `PROTECTED`.
  2. A media is public but `accessToOwnerOnly`, or it is `paymentRequired` behind a payment
     plugin. The core lets one authorized viewer through. The plugin then 302s that viewer to a
     permanent anonymous URL that the CDN can cache and anyone can share, which bypasses the
     paywall or the owner-only rule.
  3. `updateMediaStatus` and `updateMedia(accessToOwnerOnly)` fire `MediaUpdatedEvent`, but
     `syncVisibility` ignores both fields, so nothing moves.
- Fix: add one predicate, for example
  `S3StorageAccess.isAnonymouslyReadable(media) = isPublicMedia() && status in web public
  statuses (ADDED + web_additional_public_media_statuses) && !accessToOwnerOnly &&
  !paymentRequired`. Use it in all three places: the store folder (upload, replace, migration),
  `syncVisibility`, and the `publicUrl` decision in `download`. Also subscribe to
  `MediaRemovedEvent` so a removed media moves to `private/`. If the product wants a plain
  flag-only mapping instead, the owner has to accept that explicitly, and the user guide must
  say that removed, owner-only and paid media stay public on S3.

### C2. A failed or skipped public→private move leaves the object public, with no retry, and `download` hands out its public path [verified]

- Where: `S3StorageMediaUpdatedEventHandler.java:24-33` (it only logs ERROR),
  `S3StorageMediaVisibilityService.java:72-79`, `S3StorageMediaUpDownloader.java:381-385`, and
  `S3StorageObjectKeys.getVisibilityOrNull` (`:40-51`), which returns null for keys under an
  old prefix, so `S3StorageMediaObject.getVisibilityMoves` (`:95`) silently skips them.
- Scenario: the S3 copy fails during "make private". Causes include an outage, settings that
  were incomplete or disabled (`getClient` throws), or a media whose key is under a previous
  prefix. The DB flag is private, but the object stays at `<prefix>/public/...`. Nothing
  retries the move, and the admin UI does not surface the failure. `download` then issues
  `presignedGetUrl(publicKey)`. A path-style presigned URL is
  `endpoint/bucket/<prefix>/public/...?X-Amz-...`. Drop the query string and you have exactly
  the anonymous public URL (`S3StorageUrls.buildPublicUrl`, path-style branch), which the
  bucket policy allows. So every authorized viewer receives a permanent public link to a
  private file.
- The user guide (lines 171-175) says such media are "served only through signed links". That
  is misleading: the signed link reveals the public path.
- Fix:
  1. Fail closed in `download`. If the media is not anonymously readable (see C1) but its key
     is public, call `syncVisibility(mediaId)` synchronously. If the key is still public
     afterwards, throw `MediaNotFoundException` or a 503 instead of issuing a URL.
  2. Make moves recoverable. Record a pending-move unique-data row when a move fails, and
     retry it on a schedule or with an admin "repair visibility" action. Show the count on the
     settings page.
  3. For prefix changes, find the visibility segment relative to the stored key (or store the
     prefix with the object meta), so that old-prefix media still move.

---

## Important

### I1. Visibility races can finish with a private media whose object is public [suspect, traced]

- (a) Admin and web run in separate JVMs, and `locks[]` is per process.
  `S3StorageMediaVisibilityService.syncVisibility` reads the object (`:62`) and then the media
  flag (`:66`). The post-save check (`:123`) only compares the object, never the flag. A
  sequence that leaks:
  1. Admin "make public" reads `public=true` and starts copying to `public/`.
  2. Web "make private" commits, reads the old private keys with flag false, and finds nothing
     to move.
  3. Admin saves the public keys.

  End state: flag private, object public, then C2 applies.
- (b) Replace does not take the per-media lock. It uses the `notPublic` value captured at
  request start (`S3StorageMediaUpDownloader.java:259`, from core `:645`), and saves
  `oldObject.replace(...)` read at `:279`. A toggle that lands during the upload is
  overwritten, and the new object ends up in the old folder. Add has the same window between
  `mediaService.addMedia` (`:214`) and `saveMediaObject` (`:234`).
- Fix: after saving, re-read the media and loop `syncVisibility` until the folder matches the
  flag (bounded to 3 rounds). Run the save part of add and replace under the same per-media
  lock and call `syncVisibility(mediaId)` after `saveMediaObject`. With C2's fail-closed
  download in place, a missed race is no longer a leak.

### I2. Permanent delete swallows S3 failures and then deletes the only record of the keys [verified]

- Where: `S3StorageMediaUpDownloader.java:446-450`, `S3StorageMediaFiles.java:221-243`.
- Scenario: a transient S3 error during the second delete. `removeObjectsQuietly` logs a WARN,
  then `deleteMediaObject` removes the meta, and the core has already deleted the media row
  (`MediaControllerService.java:1383`). The objects are orphaned for good. If they were under
  `public/`, they stay anonymously readable, and nothing references them, so no tool can find
  them again.
- Fix: collect the removal failures and delete the meta only if every key was removed.
  Otherwise keep the row, which is keyed by the now-deleted media id, as a "pending delete"
  record, log at ERROR with the keys, and retry it from the same reconciler proposed in C2.

### I3. The upload pipeline is not unit-tested; the web module has no tests [verified]

- `S3StorageMediaUpDownloaderTest` covers only the `fileUpload: disabled` case on the upload
  side (`:119`). There are no tests for:
  - add or replace success: the `Media` fields, the reduction result, the original-name meta,
    the event payloads, the response JSON;
  - DB-failure rollback (`rollbackAddedMedia`, `saveReplacedMedia`'s catch);
  - `onFailure` with `MaxUploadSizeException` (400 + `{"uploadSize":"over"}`);
  - temp-folder removal on each path;
  - kept-replaced naming.
- Today these are only exercised by `scripts/e2e-verify.sh`, which `mvn verify` does not run.
  The web plugin reports `total=0`.
- Fix: add mock-based tests that drive `FileUploadCallback.onSuccess` and `onFailure`
  directly, capture the `FileUploadCallback` passed to `fileUploader.accept`, and assert
  status, body, events and that the temp folder is gone. These are the flows that most need
  core parity.

---

## Minor

- **M1. Stale `S3StorageClient` instances are never closed** [verified].
  `S3StorageSettingService.java:113-118` replaces `state` and drops the old `client` without
  calling `close()`, so each settings save leaks an OkHttp pool and dispatcher. Fix: close the
  previous client after the swap. Wait briefly, or close on the next refresh, so in-flight
  calls can finish.
- **M2. `MediaUploadedEvent` / `MediaReplacedEvent.mediaFilePath` points to a temp file that is
  deleted right after the callback** [suspect]. See `S3StorageMediaUpDownloader.java:196,267`
  and the `finally` at `:158`. Synchronous handlers work. Async handlers, or handlers that
  write derived files next to the path (thumbnails), silently lose them. Fix: document it in
  the architecture docs, or delete the temp folder only after `handleEvent` returns, which is
  already the case. Then note that async consumers must copy the file.
- **M3. Paths the plugin does not support fall back to local `upload/`** [verified by
  capability flags, effects suspect]. `isUploadFromUrlSupported=false`, so core
  `saveMediaFileFromUrlOrThrow` (`MediaControllerService.java:797+`) writes new files to
  `upload/`. `isReduceMediaSupported=false`, so admin "reduce size" (`reduceMediaFileSizeAnyway`,
  `:993`) works on a local path that does not exist for S3 media, and it may rewrite the size
  or mime of the media row. Fix: implement them, or state both in the user guide as known
  gaps against Done-means 1.
- **M4. Caller-specific max upload sizes are ignored.**
  `S3StorageMediaUpDownloader.java:135` always uses `settingService.getMaxUploadFileSize()`.
  That matches the stock admin and web callers, but not third-party callers of
  `addMedia(..., maxFileSize)`. This is an SDK limitation (`MediaUploadArguments` has no
  maxFileSize), so document it.
- **M5. Presigned expiry can be as low as 1 s.** `AdminS3StorageSettingsValidator.java:36`.
  With clock skew between the app and S3, links are dead on arrival. Suggest a minimum of 60.
- **M6. Migration TOCTOU** [suspect]. `AdminS3StorageMediaMigrator.java:82-89` re-checks and
  then saves without a lock. A web replace that lands in that window gets overwritten with the
  stale local content. Fix: do the check and save under the visibility service's per-media
  lock. That only helps within the admin JVM; cross-JVM it stays a very narrow window.
- **M7. A legacy local media replaced while S3 is active leaves its local file orphaned.**
  `saveReplacedMedia` only records a replaced name when `oldObject != null` (`:280`), and a
  later `delete` removes only S3 keys. Low impact, but local disk is never reclaimed.
- **M8. The bundle has dead weight.** `snappy-java` (native libs), `commons-compress`, and mixed
  `kotlin-stdlib` 1.8.21/1.9.10 are packaged, and the sync client path never uses them. This is
  harmless; exclude them if you want a smaller marketplace zip.
- **M9. Contract wording for Done-means 2.** The issue asks for a 302 "with long
  Cache-Control". The implementation sends `public, no-cache` on the 302 and
  `immutable, 1y` on the object. The reasoning is sound and documented in
  `docs/architecture.md:185`, but the issue owner should sign off on the deviation.

---

## Areas with no findings

- **Upload async and temp cleanup:** no findings [verified]. `FileUploader$3` (javap)
  completes the `AsyncContext` after `onSuccess` and `onFailure`. Synchronous accept errors
  route to `onFailure` plus complete. The plugin deletes the temp folder in both callbacks and
  in the synchronous catch. No double-complete and no hang.
- **Core parity of added media and events:** no findings beyond I3 and M2.
  - `addMedia` fields (name, originalName via `generateNewMediaOriginalNameIfNeed`, mime and
    size from the reduction result, notPublic) and `saveMediaFileSizeReductionResult` match.
  - Slug and original-name metas match.
  - `MediaUploadedEvent` and `MediaReplacedEvent` carry the same by* ids as core, and the
    response JSON is the same `objectMapper.writeValueAsString(model)`.
  - The `fileUpload: disabled` and disk-usage checks are present.
- **Download access:** no findings except C1/C2. The core runs access checks before
  `download`. `MediaDownloadEvent` is fired. Async completes only when started.
- **Local fallback path traversal:** no findings. It mirrors core exactly, and core
  `validateMediaName` rejects names with folders before the plugin runs.
- **Delete semantics:** no findings beyond I2. The plugin is called only on the second
  (permanent) delete, and it removes all keys (main, `original_*`, kept `replaced_*`) plus the
  meta row.
- **Migration:** no findings beyond M6.
  - One run at a time per admin JVM, paged by id with 100 per page.
  - Bounded `recentErrors` (10 entries × 200 chars).
  - Progress is persisted, and the state shows as interrupted after a restart.
  - It never deletes or modifies local files; I grepped for it.
  - Link media are skipped. Per-media errors are isolated.
- **Secret handling:** no findings [verified].
  - Stored with `setPasswordValue` (AES) and `@JsonIgnore` in the settings JSON.
  - Responses only carry `secretKeySet`, and the template and JS never render it.
  - It does not appear in logs or exception messages.
  - Failure `detail` is sanitized to an S3 error code or an exception class name.
  - A blank secret on test or save reuses the stored one. A custom endpoint receives only a
    SigV4 signature, not the secret.
- **Authorization:** no findings [verified]. Every admin API and view controller is
  `@Authenticated` + `@EzyFeature("settings_management")`, and that feature exists in core.
  The index is `@EzyFeature("s3-storage")`. The web plugin exposes no new endpoints.
- **Input validation:** no findings. Endpoint and public URL must be http(s) with a host and no
  userinfo, query or fragment, max 512 chars. Bucket follows the S3 naming rules. Prefix uses
  a whitelisted charset and rejects `..`. Expiry is bounded. Admin-only SSRF to internal hosts
  is inherent to "custom endpoint" and responses are not reflected, so I accept it.
- **Bucket policy:** no findings [verified]. It only adds or replaces the statement with Sid
  `S3StoragePublicRead`, keeps the other statements and the existing Version, and the
  resource is limited to `<bucket>/<prefix>/public/*`.
- **Thread safety:** no findings beyond M1. Settings and client caches use volatile state with
  double-checked locks and copy-on-read settings.
- **Bundle:** no findings [verified on the deployed admin bundle].
  - No `org.youngmonkeys`, `com.tvd12`, jackson, slf4j or logback jars are bundled.
  - The excluded bcprov, commons-lang3 and commons-codec are referenced by no minio class.
  - commons-compress is referenced only by `MinioAsyncClient` (snowball), which is unused.
- **i18n:** no findings. `messages.properties` and `messages_vi.properties` have identical key
  sets, and the UI uses `.text()` everywhere, so there is no HTML injection.
- **Checkstyle and Java 8:** no findings. Checkstyle passes in `verify`. minio 8.5.17 runs on
  Java 8.

## Recommended order

1. C1 + C2 together: one "anonymously readable" predicate, a fail-closed download, and a
   pending-move/pending-delete reconciler. This also closes most of I1 and I2.
2. I1(b): put the add/replace save under the lock and sync afterwards.
3. I3: add the upload callback tests.
4. Minor items as time allows. Update the user guide for C1's chosen semantics and C2's real
   failure behavior.

## Unresolved questions

- Should status, owner-only and payment-required gate the `public/` folder (C1)? This is a
  product decision. The contract maps the folder to the flag only.
- Is the M9 Cache-Control deviation accepted by the issue owner?
