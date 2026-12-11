# Code Review Round 3: S3 Storage plugin (`tuntran/feat-s3-storage-plugin` vs `main`)

Date: 2026-12-10 (Asia/Saigon). Reviewer: code-reviewer. This was a review only: no source
changes, no Maven, no e2e run, and nothing under `/private/tmp/ezy-s3-test` was touched.
`marketplace/` and `docs/screenshots/` were ignored.

Scope:

- Part 1: I re-verified every Critical and Important finding from round 1
  (`261210-1500-code-review-round1.md`) and round 2 (`261210-1600-code-review-round2.md`)
  against the current code.
- Part 2: I reviewed the commits after `0bfd2b9` (843479d..5fc34b9: 35 files, +1779/-217)
  from scratch.
- Core was compared against `DefaultUniqueDataService.saveEntities` (an upsert by
  `(dataType, dataId, uniqueKey)`), `UniqueDataRepository` and the `ezy_unique_data` DDL
  (`text_value varchar(300)` matches `MAX_OBJECT_KEY_LENGTH = 300`; the unique index on
  `(data_type, data_id, unique_key)` gives `findListByField("dataType", …)` a stable order).
- For `SimpleApplicationContext` (ezyhttp-server-core), I checked the strings in the jar:
  it has `destroyableComponents` and `getSingletonsOf`. That supports the claim that
  `EzyDestroyable.destroy()` is called on singletons, but I did not trace it.
- Checkstyle: no line in the changed main sources is over 100 characters, except imports,
  which the rule ignores. There are no Java comments. Test sources are not checked, because
  `includeTestSourceDirectory` is not set.

Legend: **[verified]** means I traced it end to end in the code. **[suspect]** means the
trace is plausible, but I did not reproduce it.

---

## Earlier findings: status

### Round 1

| ID | Finding | Status | Evidence (current code) |
|---|---|---|---|
| C1 | Restricted "public" media readable from S3 | **Resolved** | `S3StorageMediaAccess.java:21-27` checks the flag, the web public status, owner-only and payment-required. It is used by add (`S3StorageMediaUpDownloader.java:235-248`, stored by flag, then synced under the lock), replace (`:274`), migration (`AdminS3StorageMediaMigrator.java:81`), sync (`S3StorageMediaVisibilityService.java:300`) and download (`S3StorageMediaUpDownloader.java:403`). |
| C2 | Failed public→private move stays public; download hands out its URL | **Resolved** | Download fails closed. The rule `!readable && !isPrivateKey` leads to a sync, then a re-check, then a 404 (`S3StorageMediaUpDownloader.java:405-414`). A public URL is issued only when `readable && isPublicKey` (`:415`). A failed move is marked pending (`S3StorageMediaVisibilityService.java:243-256`, `:152-195`). |
| I1 | Visibility races | **Resolved within one JVM**; the cross-JVM part is documented (round-2 N8) | Up to 4 rounds, re-reading each round (`S3StorageMediaVisibilityService.java:226-241`). Pre-save and post-save CAS checks (`:339-355`). Add and replace run under the per-media lock (`S3StorageMediaUpDownloader.java:235-248`, `:276-279`). Documented in `docs/architecture.md:350+`. |
| I2 | Permanent delete swallows S3 failures | **Resolved** | The meta is kept when a removal fails (`S3StorageMediaVisibilityService.java:258-270`) and the media is marked pending (`:272-288`). The retry deletes when the media row is gone (`AdminS3StoragePendingRetryService.java:191-197`). |
| I3 | Upload pipeline untested | **Resolved** | `S3StorageMediaUploadFlowTest` (it now also covers obsolete-key tracking on replace) and `WebS3StorageMediaAccessTest`. |
| M6 | Migration TOCTOU | **Resolved** | The re-check and save run under `tryWithMediaLock(…, 10 s)` (`AdminS3StorageMediaMigrator.java:86-111`). If the lock is busy or the save fails, the uploaded objects are removed or tracked (`:92-95`). |
| M7 | Legacy local media replaced while S3 is active | Unchanged (partly resolved, low impact) | No change after `0bfd2b9`. |
| M8 | Bundle dead weight | Unchanged (optional) | No pom changes after `0bfd2b9`. |
| M9 | 302 `Cache-Control` wording | Still open: needs owner sign-off | `PUBLIC_REDIRECT_CACHE_CONTROL = "public, no-cache"` (`S3StorageConstants.java:35`). |

### Round 2

| ID | Finding | Status | Evidence (current code) |
|---|---|---|---|
| N1 (Critical) | Old public object left untracked when delete fails after a move | **Resolved** | `removeObjectsOrTrack` (`S3StorageMediaVisibilityService.java:213-224`) records each failed key as a `s3_storage_stale_object` row (`S3StorageMediaPendingService.java:76-99`). It is used after a move (`:314`), on CAS or rollback of copies (`:340`, `:345`, `:353`), for replace obsolete and new keys (`S3StorageMediaUpDownloader.java:323-333`), for upload rollback (`:351-354`) and for migration (`AdminS3StorageMediaMigrator.java:93`, `:105`). The scheduler deletes the object, then the row (`AdminS3StoragePendingRetryService.java:199-208`). The user-guide sentence is fixed (`docs/user-guide.en.md:210-214`). Residual: if `markStaleObjects` itself fails (DB down), the key is only logged. Nothing more can be done without the DB. |
| N2 (Important) | Download sync on request thread under unbounded striped lock | **Resolved** | There is now one reference-counted `ReentrantLock` per media (`S3StorageMediaVisibilityService.java:368-378`, removed only when references reach 0). The request sync runs on 2 daemon threads with a queue of 64 (`:380-395`). The request waits 2 s (`:165`), the worker uses `tryLock` for 2 s (`:180-195`), and each media is tried once per 30 s (`:197-211`). On rejection, timeout or error the media is marked pending and the request gets 404 (`:159-177`). No media lock is held by the request thread while it waits (`S3StorageMediaUpDownloader.java:430-436`). |
| N3 (Important) | Check never detects anonymous read of `private/` | **Resolved for detection; the hard block was not adopted** | The private probe (`S3StorageClient.java:263-276`) is checked first. When it succeeds the status is `PRIVATE_EXPOSED`, never `READABLE` (`AdminS3StorageSettingControllerService.java:102-111`). A red alert appears in the UI. Enabling is deliberately not blocked (`docs/architecture.md:332-340`). This was my round-2 recommendation, so it needs an owner decision (see the questions at the end). See also new finding R3-4. |
| N4 (Important) | No dead-letter or fairness for retries | **Resolved** | Attempts are stored in `decimal_value` and the next attempt in `number_value` (`S3StorageMediaPendingService.java:126-140`). The backoff is 60 s × 2^(n-1), capped at 1 h (`:157-163`). A cursor scans up to 1000 rows and processes up to 100 that are due (`AdminS3StoragePendingRetryService.java:103-137`). Counts are shown in the UI. Residual: the cursor skips rows after deletions (R3-2). |
| N5–N12 (Minor) | — | N5 (docs), N6 (redo after remove under the lock, `AdminS3StoragePendingRetryService.java:176-189`), N7, N10 (`S3StorageSettingService.java:72`, `:77-89`) and N12 (`destroy()` in all three services) are resolved. N8, N9 and N11 are documented only (`docs/architecture.md:350+`, `docs/user-guide.en.md:391+`). | — |

---

## New findings (commits after `0bfd2b9`)

### Critical

None. I checked every path that could leave restricted media readable through an unsigned
URL:

- Download redirects to a public URL only when the media is readable and its key is under
  the current `public/`.
- A restricted media whose key is not under the current `private/` gets a 404 unless a sync
  finishes within 2 s.
- Every S3 removal after a key change either succeeds or is tracked as a stale object.

### Important

None.

### Minor

**R3-1. A pending row already in long backoff is not shortened when the media becomes
restricted, so after S3 recovers the old public object can stay readable for up to about
1 hour.** [verified, design]

- Where:
  - `S3StorageMediaPendingService.markPending` (`:54-74`) keeps the existing row and its
    `nextAttemptAt`.
  - `retryDelayMillis` (`:157-163`) caps the backoff at `MAX_RETRY_DELAY_MILLIS` = 1 h.
- Scenario:
  1. S3 refuses moves for about 2 hours, so the media's row reaches attempt 7 with a 1 h
     delay.
  2. S3 recovers. The next scheduler attempt for that row can be up to 1 h away.
  3. In that window, nothing in the plugin re-runs the move unless an event or an
     authorized download triggers it (once per 30 s). Anonymous viewers go straight to
     S3, which keeps serving the old `public/` object.
- The guide documents "still readable until moved" (`docs/user-guide.en.md:215-221`). It
  does not say that the delay can reach an hour after recovery.
- Fix (pick one):
  - Use a lower cap, for example 5 min, for MEDIA rows whose meta still has a `public/`
    key while the media is not readable.
  - Have the scheduler re-arm (`nextAttemptAt = now`) all MEDIA rows after any successful
    S3 operation in a run.
  - At minimum, state the 1 h worst case in the guide.

**R3-2. The retry cursor skips rows that move up after earlier rows are deleted.**
[verified]

- Where: `AdminS3StoragePendingRetryService.java:121-131`. The offset advances by `index` or
  `items.size()`, even though successful rows were deleted during the same pass
  (`pendingService.remove`).
- Scenario: there are 250 due rows and all succeed.
  1. Run 1 deletes rows 0-99 and sets the cursor to 100.
  2. Run 2 reads offset 100 of the 150 remaining rows. It processes the original rows
     200-249 and wraps.
  3. The original rows 100-199 wait an extra run.
- Nothing starves, but under a backlog about every other run is short. The "fairness"
  claim in `docs/architecture.md` holds only in the weak sense.
- `cursorRotatesPastFailingRowsTest` uses a static list, so it cannot catch this.
- Fix: subtract the rows removed in the pass from the offset (for example, count the
  `retry(item) == true` results whose rows were deleted). Or paginate by id (`id > lastId`)
  instead of by offset. Add a test whose stub removes rows on success.

**R3-3. A copy whose response is lost, and a save that commits but then throws, break the
bookkeeping in `copyAndSave`.** [suspect]

- Where: `S3StorageMediaVisibilityService.java:335-351`.
- Case A: `copyObject` throws after the server already created the destination (for
  example a read timeout or a reset while waiting for the response). The key was never
  added to `copiedKeys`, so it is neither removed nor tracked.
  - On a to-public move this is an untracked public copy.
  - Its version is random and its key was never handed out, so this is not a practical
    exposure. It is orphaned storage that outlives a later make-private.
  - The same pattern applies to the rollbacks in `S3StorageMediaFiles.store`/
    `storeLocalFiles` (`:132-135`, `:179-184`), which still use the untracked
    `removeObjectQuietly`.
- Case B: `saveMediaObject` commits, then throws (the connection drops during the commit
  acknowledgement).
  - The catch removes `copiedKeys`, which the meta now references. The media then points
    to deleted objects, and the old source objects are no longer referenced.
  - The same pattern applies in the migrator: the catch at `AdminS3StorageMediaMigrator.java:92-95`
    wraps the save.
- Fix:
  - Add the destination key to `copiedKeys` before calling `copyObject`. Deleting a key
    that does not exist is harmless.
  - In the catch, re-read the meta first, and only remove copies that it does not
    reference. `isChangedConcurrently` is already computed; reorder it.
  - Route the `store`/`storeLocalFiles` partial-upload rollbacks through
    `removeObjectsOrTrack` (with media id 0).

**R3-4. The `private/` exposure probe reads only through `publicUrl`, so with a CDN base URL
it tests the CDN, not the bucket.** [suspect]

- Where:
  - `S3StorageClient.isAnonymouslyReadable` (`:267-276`) reads `publicUrl(probeKey)`.
  - `publicUrl` (`:222-230`) uses `publicBaseUrl` when it is set.
- Scenario:
  1. A CDN fronts only `<prefix>/public/` (an origin path or a worker route).
  2. The bucket itself has a whole-bucket anonymous-read policy.
  3. The private probe through the CDN returns 403 or 404, so the status is `READABLE`.
     Meanwhile `https://<endpoint>/<bucket>/<prefix>/private/...` is world-readable.
- Fix: when `publicBaseUrl` is set, also probe the direct endpoint URL. Build it with
  `S3StorageUrls.buildPublicUrl` and a blank base URL. Report `PRIVATE_EXPOSED` if either
  read succeeds.

**R3-5. The UI shows "more than N" on both counters when only one is capped.** [verified]

- Where: `settings.js` `renderPending`, which passes `result.capped` to both counters.
  `capped` is an OR over both kinds (`S3StorageMediaPendingService.java:149`).
- Example: 3 pending media and at least 10 000 stale objects. The page shows "more than 3"
  media.
- Fix: return `mediaCapped` and `objectsCapped` separately, or compare each value with the
  cap on the client.

**R3-6. Stale-object rows are cleared in the wrong bucket after a bucket or endpoint change.**
[verified, low]

- Where: `retryStaleObject` (`AdminS3StoragePendingRetryService.java:199-208`) deletes the
  key through the current client.
- Scenario:
  1. The admin moves to a new bucket. The guide says existing media need a manual copy
     (`docs/user-guide.en.md:55-62`).
  2. `DeleteObject` on the missing key in the new bucket succeeds, so the row is removed.
  3. The old bucket's stale `public/` object stays public with no record of it.
- Fix:
  - Store the bucket or endpoint in the row (in `metadata`), and skip rows whose bucket is
    not the current one, leaving them visible in the UI.
  - Or add one sentence to the bucket-change paragraph: "objects listed under Background
    retries must be deleted from the old bucket manually".

**R3-7. The new message keys break the AGENTS.md sort rule.** [verified]

- `AGENTS.md:185` requires keys sorted a-z within each group.
- In both `messages.properties` and `messages_vi.properties`, lines 106-115 are appended
  at the end. `s3_storage.pending.*` and `s3_storage.public_read.private_exposed` should go
  inside the `s3_storage.*` block. `js.s3_storage.pending.*` and
  `js.s3_storage.public_read.status.private_exposed` should go inside the `js.*` block.

**R3-8. Some tests assert wall-clock bounds and may be flaky under load.** [verified]

- `syncForRequestDoesNotWaitForSlowS3Test` asserts `1900 ≤ elapsed < 4000` ms.
- `syncForRequestGivesUpWhenMediaIsBusyTest` asserts `< 4000` ms, and
  `tryWithMediaLockFailsFastWhenBusyTest` asserts `< 1000` ms.
- On a host under memory pressure (as in this session), the upper bounds can trip.
- Fix: make the 2 s budget injectable, as the clock already is, or widen the upper bounds
  and assert the behavior (`markPending` called, `getMediaObject` never called) rather than
  the timing.

**R3-9. `S3StorageMediaFiles.removeObjectsQuietly` is dead in production code.** [verified]

- `S3StorageMediaFiles.java:223-225` is now used only by `S3StorageMediaFilesIntegrationTest`.
- It is the untracked-removal API that round 2 flagged. Keeping it invites the same leak
  class back. Remove it and use `removeObjects` in the test.

---

## Areas with no findings

- **Per-media locks:** no findings [verified].
  - `acquireLock`/`releaseLock` use `ConcurrentHashMap.compute`/`computeIfPresent`. An entry
    is removed only at zero references, and every holder or waiter increments the count
    before locking, so a lock is never removed while held or awaited.
  - `tryWithMediaLock` releases the reference on timeout, on interrupt (it re-sets the
    flag) and on any runtime error. `unlock()` is always called in `finally` after a
    successful `tryLock`.
  - Reentrant nesting (request sync → `syncVisibility` → `withMediaLock`) is balanced.
  - The map size is bounded by the number of threads that currently hold or wait.
  - No code path takes two media locks, and the request thread never holds a media lock
    while it waits on the pool, so there is no deadlock.
- **Download sync pool and the 404 rule:** no findings beyond R3-8 [verified].
  - Every path for rejection, timeout, interrupt, busy lock or error returns `false`, which
    gives a 404.
  - The 30 s claim map is pruned above 10 000 entries.
  - After `destroy()`, `submit` is rejected, so the media is marked pending and the request
    gets 404.
- **Retry scheduler lifecycle:** no findings [verified]. `destroy()` calls `shutdownNow` on
  the scheduler and on the request pool. The migration sets `stopRequested` and calls
  `shutdown`. All threads are daemons. `retryPending` is `synchronized`, so the cursor map
  is safe.
- **Retry semantics (N6 redo):** no findings [verified]. In "process → remove row → process
  again", a mark made by another JVM before the remove is covered by the second run. A
  failure after the remove is re-recorded by `markPending` or by `recordFailure`, which
  upserts the row back.
- **Client retire/close (N10):** no findings [verified].
  - `retireIfReplaced` and `invalidate`/`getState` both run under `stateLock`, and
    `State.client` is volatile. Whichever side runs second sees the client, and duplicates
    are filtered.
  - Retired clients are created only by settings changes and are closed after 10 min.
- **Migration lock and destroy:** no findings beyond R3-3 [verified].
- **Settings API `/settings/pending`:** no findings [verified]. It inherits `@Api
  @Authenticated @EzyFeature("settings_management")` from the controller class
  (`AdminApiS3StorageSettingController.java:19-23`) and returns counts only. Its cost is
  at most 2 × 20 pages of 500 rows per page load, which is acceptable for an admin page.
- **Secrets:** no findings [verified]. No new log line carries a key, signature or secret.
  The `PRIVATE_EXPOSED` WARN has no URL. The e2e `safe_url` now hides the whole query
  (5fc34b9). `minio_mc` expands the root credentials inside the container only.
- **UI and i18n:** no findings beyond R3-5 and R3-7.
  - Text is set with `.text()`, and the Thymeleaf `[[…]]` output is escaped.
  - Both the vi and en keys exist, and the vi values use `\u` escapes.
- **Docs accuracy:** no findings beyond R3-1 and R3-4.
  - I checked these claims against the code: the request budget (2 s and 2 s), the
    once-per-30-s limit, the pool size (2/64), the 1000/100 cursor, 60 s × 2^(n-1) capped
    at 1 h, "recording a media that is already pending keeps its backoff", "stale object:
    delete, then row", `PRIVATE_EXPOSED` precedence, "enable not blocked", the lifecycle,
    and the known limitations.
  - The vi guide has the same sections.
- **Checkstyle and code style:** no findings in the main sources (line length and no
  comments).

## Recommended order

1. R3-3: register copy targets before copying, and do not remove keys that the meta
   references. These are small edits on the visibility path.
2. R3-4: probe the direct endpoint as well when a CDN base URL is set.
3. R3-1: shorten the backoff for media whose restricted content is still under `public/`,
   or document the 1 h worst case.
4. R3-2: make the cursor account for deleted rows, and add a test.
5. R3-5 to R3-9: housekeeping.

## Unresolved questions

- N3: should `enable` refuse to start while the status is `PRIVATE_EXPOSED`? Round 2
  recommended a hard block, and the fix chose a warning only. This needs an owner decision.
- M9: is `public, no-cache` on the 302 accepted?
- R3-1: is up to 1 h of residual public readability after an S3 outage acceptable?
