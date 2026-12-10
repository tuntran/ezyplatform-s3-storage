# Code Review Round 2: S3 Storage plugin (`tuntran/feat-s3-storage-plugin` vs `main`)

Date: 2026-12-10 (Asia/Saigon). Reviewer: code-reviewer. This was a review only: no code was
changed, no Maven build ran, and `/private/tmp/ezy-s3-test` was not touched. `marketplace/` and
`docs/screenshots/` were out of scope.

Verification method: I read the diff (28 commits) and traced it against the core sources:
- `MediaControllerService` (addMedia, replaceMedia, update*, removeMediaById/ByName,
  deleteMediaFile, getMediaByName, isAccessibleNotNullMedia);
- `DefaultMediaService` (removeMediaEntity, getMediaById) and `DefaultUniqueDataService.saveDataMeta`
  (an upsert by data type, data id and unique key);
- `MediaStatusManager`, the decompiled `WebMediaStatusManager`, `WebApiMediaController` and
  `AdminApiMediaController`;
- `ImageProxy.getImageSize`, and `EzyJpaRepository.findListByField` (it exists, found by
  grepping the class strings in the jar);
- the existing tests and `scripts/e2e-verify.sh` coverage, read but not run.

There is no usable JDK on the host (`/usr/bin/javap` is the stub), so I used no bytecode.

Legend: **[verified]** means traced end to end in source. **[suspect]** means the trace is
plausible but I did not reproduce it.

---

## Round-1 findings: status

| ID | Finding | Status | Evidence |
|---|---|---|---|
| C1 | Restricted "public" media readable from S3 | **Resolved**, with documented residuals | `S3StorageMediaAccess.isAnonymouslyReadable` (`S3StorageMediaAccess.java:21-27`) checks the flag, the web public status, owner-only and payment-required. It is used for: replace store (`S3StorageMediaUpDownloader.java:274`); add (stores by flag, then runs `syncVisibilityQuietly` under the lock, `:235-248`); migration (`AdminS3StorageMediaMigrator.java:80`); sync (`S3StorageMediaVisibilityService.java:153`); the download URL decision (`S3StorageMediaUpDownloader.java:394-409`). `MediaRemovedEvent` is handled (`S3StorageMediaRemovedEventHandler`). Core `updateMediaStatus` and `updateMedia` both fire `MediaUpdatedEvent` (`MediaControllerService.java:1135-1238`). Restore is `updateMediaStatus(ADDED)` (`AdminApiMediaController:157`). Residuals are in N4 and N9. |
| C2 | Failed public→private move stays public, signed link reveals it | **Resolved for the move itself**; a related gap is new finding **N1** | Download fails closed: when the media is restricted and its key is not private, it syncs, re-checks and returns 404 (`S3StorageMediaUpDownloader.java:396-405`). A failed sync is marked pending (`S3StorageMediaVisibilityService.java:96-109`) and retried by `AdminS3StoragePendingRetryService`. Old-prefix keys move (`S3StorageObjectKeys.moveKey`, `:48-65`). |
| I1(a) | Cross-JVM race leaves flag private and object public | **Resolved** | `syncVisibility` loops up to 4 rounds and re-reads the media each round (`:82-88`), so a flag change committed before the other JVM's save is seen in the next round. Checks before and after the save use `isChangedConcurrently` (`:198-214`). One narrow orphan case remains, see N8. |
| I1(b) | Add/replace not under the lock and not synced after | **Resolved** | Add saves the meta and syncs inside `withMediaLock` (`:235-248`). Replace does `saveReplacedMedia` under the lock and syncs after the save (`:276-279`, `:329`). Covered by `S3StorageMediaUploadFlowTest` (`:205-206`, `:351-352`). |
| I2 | Permanent delete swallows S3 failures, drops keys | **Resolved** | `deleteMediaObjects` keeps the meta when any removal fails (`S3StorageMediaVisibilityService.java:111-123`), marks the media pending (`:133-139`), and the retry deletes when the media row is gone (`AdminS3StoragePendingRetryService.java:101-103`). Test: `deleteMediaObjectsKeepsMetaWhenRemovalFailsTest`. |
| I3 | Upload pipeline not unit-tested; web had 0 tests | **Resolved** | `S3StorageMediaUploadFlowTest` drives the real callbacks and covers: add and replace fields; reduction-result and original-name saves; events (by* ids, media, path); response JSON and status; rollback; 400 `uploadSize: over`; 500; temp cleanup; keep-replaced naming. The web module has `WebS3StorageMediaAccessTest`. I did not run it, per the brief. |
| M1 | Stale clients never closed | **Resolved** (small residual, N10) | Retired clients are closed 10 min after retirement (`S3StorageSettingService.java:143-158`). |
| M2 | Event `mediaFilePath` is a temp file | **Resolved (documented)** | `docs/architecture.md:105-108`. |
| M3 | Upload-from-URL / reduce fall back to local | **Resolved (documented)** | `docs/user-guide.en.md:351-357`. |
| M4 | Caller max upload size ignored | **Resolved (documented)** | `docs/user-guide.en.md:358-359`. |
| M5 | Presign expiry can be 1 s | **Resolved** | `MIN_PRESIGN_EXPIRY_SECONDS = 60` (`S3StorageConstants.java:17`), validator `:170`, `normalizeExpirySeconds` clamps. |
| M6 | Migration TOCTOU | **Not resolved** | `AdminS3StorageMediaMigrator.java:85-92` still checks and then saves without `withMediaLock`. See N7. |
| M7 | Legacy local media replaced while S3 active | **Partly resolved** | Permanent delete now removes the local main file (`S3StorageMediaUpDownloader.java:481-486`), which is documented. If the reduction renamed the media, the old local file is still orphaned. With keep-replaced on, no `replaced_*` history is recorded when `oldObject == null` (`:298-300`). This is low impact. |
| M8 | Dead weight in bundle (snappy, commons-compress, kotlin mix) | **Not resolved** (optional) | `s3-storage-sdk/pom.xml:37-74` excludes only jackson, bouncycastle, lang3, codec and annotations. |
| M9 | 302 `Cache-Control` deviates from the issue wording | **Open: needs owner sign-off** | The rationale is documented in `docs/architecture.md:265-267`. The code cannot settle it. |

---

## New findings

### Critical

#### N1. When the old public object cannot be deleted after a move, it stays anonymously readable forever and is untracked [verified]

- Where: `S3StorageMediaVisibilityService.java:167-173`, which only logs at ERROR. It does not
  call `markPending` and does not record the keys. The same pattern appears at
  `S3StorageMediaUpDownloader.java:326-328`, where replace removes obsolete keys quietly.
- Scenario:
  1. A public media is made private, removed, set to owner-only or marked paid.
  2. `copyAndSave` copies the object to `private/` and saves the new keys.
  3. `removeObjects(moves.keySet())` fails on the old `public/` object. Causes include a
     transient 5xx or `SlowDown`, a network blip, or a key policy that later loses
     `s3:DeleteObject`.
  4. `syncOnce` returns `MOVED` and the next round finds the state `CONSISTENT`.
  5. The meta no longer references the old key, the pending row is never written, and no
     retry or tool can find it again.

  The old URL had already been handed out in public 302s and possibly cached or shared, and it
  keeps serving the restricted content anonymously.
- Replace variant: a public media is replaced, and the obsolete old-version delete fails. The
  old version stays public. When the media later becomes restricted, that old version is still
  public, because sync only moves keys the meta knows about.
- Docs: `docs/architecture.md:186-187` admits that these objects are not tracked further.
  `docs/user-guide.en.md:201-202` tells the operator the opposite: "no longer readable at its
  old public URL". No test covers the failure. `S3StorageMediaVisibilityServiceTest` has no
  case where `removeObject` fails after a successful save.
- Fix:
  - Persist the keys that are left behind. For example, add a unique-data row
    `s3_storage_stale_keys` (data id = media id, metadata = JSON list of keys), or append them
    to the pending row's metadata.
  - Have `AdminS3StoragePendingRetryService` delete the stale keys before or after the sync,
    and clear the row only when every key is gone.
  - Do the same in `saveReplacedMedia` for obsolete keys under `public/`.
  - At minimum, mark the media pending and keep the old keys in the meta until removal
    succeeds. This needs a "stale keys" slot in `S3StorageMediaObject`.
  - Add a unit test in which `removeObject(PUBLIC_KEY)` throws after a successful copy, and
    assert that a retry record exists.
  - Fix the user-guide sentence.

### Important

#### N2. Download runs the visibility move on the request thread under an unbounded striped lock, so it amplifies an outage into thread starvation [suspect, traced]

- Where: `S3StorageMediaUpDownloader.java:396-405` and `:421-425`, which call
  `syncVisibilityQuietly` from `download`. `S3StorageMediaVisibilityService.java:79-94` holds a
  plain `synchronized` lock striped 64 ways, with no timeout.
- Scenario: S3 is degraded (10 s connect timeout, 5 min read and write timeout,
  `S3StorageClientFactory.java:14-16`), and a popular restricted media still has a public key.
  This is the exact state N1 and C2 leave behind.
  - Every authorized view attempts a full copy while holding the stripe lock, and then writes
    a pending row (`markPending` does a DB upsert).
  - Concurrent requests for that media, and for every other media on the same stripe, queue on
    the monitor. That includes uploads, because `withMediaLock` covers add and replace.
  - Web worker threads pile up behind one slow S3 call. A large object (videos) makes even the
    healthy path slow, because a server-side copy runs inside a GET.
- Fix:
  - On the download path, do not sync. Return 404 immediately, `markPending`, and let the
    retry service (or the event path) move the object.
  - If an inline attempt is wanted, use a `ReentrantLock.tryLock(…, short timeout)` and skip
    the attempt when the media was marked pending less than N seconds ago.
  - Prefer per-media locks (for example a `ConcurrentHashMap<Long, Lock>` with weak values)
    over 64 shared stripes, so unrelated media are not serialized behind S3 I/O.

#### N3. The public-read check never detects that `private/` is also anonymously readable [verified]

- Where: `S3StorageClient.isPublicPrefixReadable` (`S3StorageClient.java:259-268`) probes
  `public/` only. `S3StoragePolicies` grants `<bucket>/<prefix>/public/*`, keyed by the Sid
  `S3StoragePublicRead`, and the statement is only rewritten when the admin clicks the button.
  The prefix validator allows any `[A-Za-z0-9._/-]*`
  (`AdminS3StorageSettingsValidator.java:41`).
- Scenarios:
  1. The prefix is blank, and the admin uses "Make public/ readable", which grants `public/*`.
     Later the prefix is changed to `public`, or to `public/site`. New private keys are
     `public/private/...`, which the old statement still covers. The check probes
     `public/public/...`, which is also covered, reports READABLE, and the admin has no reason
     to click again. Every new private, paid or owner-only object is then anonymously readable.
  2. Any broader bucket policy grants whole-bucket anonymous read: a MinIO "download" policy, an
     R2 public bucket, an AWS bucket policy written by hand. The UI says everything is fine,
     while `private/` is world-readable. The guide warns about R2 only in prose.
- Fix:
  - Extend the check to also put a probe under `<prefix>/private/` and anonymously GET it.
  - If that read succeeds, show a blocking "private/ is publicly readable" status and refuse
    `enable`. Treat it as a hard error, not a warning.
  - Optionally, reject a prefix whose first segment is `public` or `private`, and re-check
    public read after any prefix change.

#### N4. No dead-letter and no fairness for pending retries: poison rows retry forever and can starve the rest [verified]

- Where: `S3StorageMediaPendingService.getPendingMediaIds` (`S3StorageMediaPendingService.java:81-88`)
  always reads offset 0, limit 100, with no ORDER BY. `AdminS3StoragePendingRetryService.retry`
  (`:97-117`) has no attempt count or backoff.
- Scenario: a meta references an object that no longer exists. Causes include a manual bucket
  cleanup, a bucket change, or the cross-JVM replace race in N8. `copyObject` then throws
  "source object not found" on every attempt (`S3StorageClient.java:135-138`).
  - That row fails every 60 s forever and logs an ERROR each time.
  - Once 100 such rows exist, the same first 100 are fetched every minute. Every other pending
    media is never retried, including genuinely restricted media whose objects are still public.
  - Nothing surfaces the count in the admin UI. `grep -i pending` in the admin resources
    returns nothing.
- Fix:
  - Store the attempt count and last error in the pending row's metadata or text value.
  - Page through pending rows by id with a cursor, or order them by `numberValue` and bump it on
    failure, so they rotate.
  - Back off exponentially after N failures.
  - Show "N media pending / M failing" on the settings page, with a manual retry button.

### Minor

- **N5. A signed link can be issued for a key under an old prefix's `public/`** [verified].
  `S3StorageMediaUpDownloader.java:406-409`: when the media is readable and its key is under
  `<oldPrefix>/public/`, `isPublicKey(newPrefix, key)` is false, so the plugin presigns it.
  The content is anonymously readable anyway, so nothing leaks. But this contradicts the
  absolute claim at `docs/user-guide.en.md:167` that "a signed link is never issued for an object
  under `public/`". Fix: reword the doc to "under the current `public/`", or call
  `syncVisibilityQuietly` for foreign-prefix keys of readable media as well.
- **N6. `removePendingMarkedBefore` is a read-then-delete-by-id** [suspect].
  `S3StorageMediaPendingService.java:66-75`, called outside the media lock
  (`AdminS3StoragePendingRetryService.java:107-108`). A `markPending` from the web JVM, or
  from another admin thread, that updates the row between the find and the delete is lost.
  The work behind that mark is then never retried, and with N1 that can mean a public object
  stays public. Fix: run a conditional delete
  (`DELETE … WHERE id=? AND number_value < ?`), or at least run it inside `withMediaLock`.
- **N7. Round-1 M6 is still open** [suspect].
  `AdminS3StorageMediaMigrator.java:85-92`: an admin replace of a legacy media under the lock
  can save its new object between the migrator's re-check and its save. The migrator then
  overwrites the meta with the stale local content. The user sees the old file, and the
  replacement object is orphaned. Fix: run lines 85-97 inside
  `mediaVisibilityService.withMediaLock(mediaId, …)`, which closes the gap in the same JVM.
- **N8. Two JVMs moving the same media at once can orphan one set of copies** [suspect].
  `S3StorageMediaVisibilityService.java:198-215`: the check-then-save is atomic only within
  one JVM.
  1. JVM A saves and passes its post-save check. It removes the original objects.
  2. JVM B, which passed its pre-save check before A saved, now saves its own copies.
  3. A's copies are orphaned.

  If the direction was to-public, A's orphan is a public copy whose URL may have been served
  in between. It stays public after a later make-private. A cross-JVM replace racing a sync can
  similarly leave a meta that points at deleted keys, which then fuels N4. Fix: use a DB-level
  compare-and-set on the meta (an optimistic version column in metadata, updated with
  `WHERE text_value = :expectedKey`). Or accept the race and document it. Either way, N1's
  stale-key tracking would also cover these orphans.
- **N9. Readability changes that the plugin cannot observe.**
  - Changing `web_additional_public_media_statuses` triggers no resync, so media in a status
    that was removed from the list stay under `public/`.
  - The admin builds its own `MediaStatusManager` (`AdminS3StorageMediaAccess.java:20-27`).
    It cannot see statuses that web plugins add at runtime through
    `WebMediaStatusManager.addPublicStatuses`. That is the fail-closed direction, but admin
    and web syncs can ping-pong such a media between folders.
  - Gating done by other plugins purely through `CheckMediaAccessEvent` or
    `ValidateMediaOwnerEvent`, without the payment or owner-only metas, is invisible to the
    predicate.

  Document all three next to the existing "flags changed without an update" note
  (`docs/user-guide.en.md:212-215`).
- **N10. A client can be created on a state that is already retired, so it is never closed**
  [suspect]. `S3StorageSettingService.getClient` (`:61-74`) can create a client on a `State`
  that `invalidate`/`retire` already passed over while its `client` was still null
  (`:97-102`, `:143-147`). That client is never added to `retiredClients`. The impact is low,
  because OkHttp's idle threads and pool self-clean. Fix: in `getClient`, re-check
  `state == current` after creating the client, and retire the client if not.
- **N11. Extra DB reads per media view** [verified]. Every download of a public media runs
  `getMediaObject`, `isAccessToOwnerOnlyByMediaId` and `isPaymentRequiredByMediaId`
  (`S3StorageMediaAccess.java:25-26`). That is on top of the core's own owner-only query. A
  50-image page adds about 150 queries. Consider one combined data-meta query, or a short TTL
  cache keyed by media id that the updated and removed handlers invalidate.
- **N12. The retry and migration executors are never shut down.**
  `AdminS3StoragePendingRetryService` and `AdminS3StorageMigrationService` have no
  `@EzyPreDestroy`. The threads are daemons, so a JVM exit is fine. A plugin or context reload
  in the same JVM would leave the old scheduler running against the old beans. Low impact.

---

## Areas with no findings

- **Secrets:** no findings [verified].
  - The secret is `@JsonIgnore`, stored with `setPasswordValue`, and reported to clients only
    as `secretKeySet`.
  - A blank secret on test or save reuses the stored one.
  - Log and exception messages carry only keys, the bucket and S3 error codes. The only logged
    URL is the public probe URL (`S3StorageClient.java:349`).
  - No presigned URL is logged.
- **Admin API authorization:** no findings [verified]. Both API controllers and the settings
  view are `@Authenticated @EzyFeature("settings_management")`, and the index is
  `@EzyFeature("s3-storage")`. The web plugin adds no endpoints, only the scaffold
  error/exception handlers.
- **Delete behavior and local files:** no findings beyond N1 [verified].
  - The plugin `delete` is reached only from `MediaControllerService.deleteMediaFile`, which is
    called only on a permanent delete, after `removeMediaPermanently`.
  - It removes all keys (main, `original_*`, `replaced_*`) or keeps the meta and marks the
    media pending.
  - Deleting the local main file mirrors the core's local branch. No other code path deletes
    or modifies local files.
  - The migration only reads local files.
  - `MediaRemovedEvent` after a permanent delete is a no-op, because the media is null.
- **Retry scheduler robustness:** no findings beyond N4, N6 and N12.
  - It runs on a single daemon thread with `scheduleWithFixedDelay`.
  - `retryPendingQuietly` catches `Throwable`, so an exception cannot kill the schedule.
  - Each run handles at most 100 rows, and `retry` isolates failures per media.
  - It skips when connection info is incomplete.
  - "Media gone" means "delete the objects". `getMediaById` does not filter by status
    (`DefaultMediaService.java:369`), so a REMOVED media is synced rather than deleted.
- **Upload parity and async completion:** no findings [verified].
  - Fields, the reduction result, original-name metas, `MediaUploadedEvent` and
    `MediaReplacedEvent` with by* ids, and the response JSON all match core
    `addMedia`/`replaceMedia`.
  - Keep-replaced naming matches the core `replaced_<utc>_<name>`.
  - The temp folder is removed on success, on failure and on a synchronous accept error.
  - `FileUploader` completes the AsyncContext, so the plugin never completes it itself on
    upload.
  - Rollback is stricter than the core: it removes objects and the added row.
  - `ImageProxy.getImageSize` cannot throw (it catches `Throwable`), so `store` cannot orphan
    objects there.
- **Download 404 rule:** no findings beyond N2 and N5. A restricted media is never redirected
  to the public URL, and never to a presigned link for a current-prefix `public/` key. The
  first path checks `!readable && !isPrivateKey`, then syncs and checks again.
  `MediaDownloadEvent` fires only when the plugin serves.
- **Visibility key math:** no findings. Per-parent-path versioning keeps distinct target keys for
  `replaced_*` objects with the same file name, and foreign-prefix keys are rebuilt under the
  current layout.
- **Migration service:** no findings beyond N7. There is one run per JVM, guarded by `stateLock`.
  Progress is persisted and the state shows as interrupted after a restart. Failures are
  isolated per media, and the final state is written in `finally`.

## Recommended order

1. N1: track stale keys and retry their deletion, and fix the user-guide sentence. This is the
   only remaining path where restricted content stays readable without a signature after a
   "successful" change.
2. N3: probe `private/` for anonymous read and block `enable` when it is readable.
3. N2: stop moving objects inside GET requests.
4. N4: make retries fair and add a dead-letter.
5. N6 and N7: put the conditional delete and the migrator save under the lock. Then the
   remaining Minor items.

## Unresolved questions

- M9: does the issue owner accept `public, no-cache` on the 302 instead of a long cache?
- N9: should the plugin re-scan media when `web_additional_public_media_statuses` changes, or is
  documentation enough?
- N8: accept and document the cross-JVM double-move race, or add a compare-and-set on the meta?
