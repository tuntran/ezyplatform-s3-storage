# Phase 3 evidence: public/private switching and media details

Date: 2026-12-10 (Asia/Saigon). Test copy `/private/tmp/ezy-s3-test` (admin :9290, web :8280), MinIO :9100,
bucket `ezy-media`, prefix `site`, presign expiry 600 s. Tokens, passwords and signatures are not recorded
(`X-Amz-Credential`/`X-Amz-Signature` masked). Object state read with `mc stat` inside the MinIO container.

Build: `ezydev.sh export` (checkstyle 0 violations in every module, sdk tests 93/93), then admin and web
restarted with `JAVA_TOOL_OPTIONS=-Djava.awt.headless=true` (admin pid 37411, web pid 37443).

## Design

- `S3StorageMediaUpdatedEventHandler` (sdk) extends core `MediaUpdatedEventHandler`; thin `@EzySingleton`
  subclasses `AdminS3StorageMediaUpdatedEventHandler` / `WebS3StorageMediaUpdatedEventHandler`. Core fires
  `MediaUpdatedEvent` from `updateMediaPublic`, every `updateMedia` overload and `updateMediaStatus`.
- The handler compares state, not the transition: it re-reads the media row and the stored key, and moves
  every key (current, `original_*`, kept `replaced_*`) whose `public/|private/` segment differs from
  `media.isPublicMedia()`. Keys of one version folder share one new version, so `original_*` stays next to
  its media. Copy uses `Directive.REPLACE` with the source Content-Type and the target Cache-Control.
- It acts whenever a media has an S3 key, even if another loader is active: the object visibility must
  follow the media flag, otherwise a private media could stay anonymously readable under `public/`.
- Idempotent and race-safe: per-media lock in the process; the stored key is re-read before saving (abort
  and remove own copies if it changed) and after saving (remove own copies if another process won). A copy
  failure caused by a concurrent move is ignored.
- Failure: copies made so far are removed, the old key is kept, the error is logged at ERROR, the core
  request still succeeds (the handler never throws). Download stays safe because the public URL is used
  only when the media is public AND the key is under `public/`. The next media update repairs the state.
- Details: `getMediaDetails` returns `null` for media without a key (core behaviour unchanged). For S3
  media it mirrors core `getMediaDetails(media)`: size from the media row (stat fallback when 0), width and
  height captured at upload/replace with `ImageProxy.getImageSize` and stored in the key metadata.

## HTTP checks (final build)

| # | Check | Result |
|---|---|---|
| A1 | Admin upload public `a.png` (media 21) | key `site/public/images/20261210051954989-db26b350/<name>.png`, object `image/png`, `public, max-age=31536000, immutable` |
| A2 | Admin `PUT :9290/api/v1/media/<name>/unpublic` | 204; `public_media=0`; key `site/private/images/20261210051955626-3c0f7973/<name>.png` (new version); object `private, max-age=0, no-store`, `image/png`, 27782 B |
| A2 | Old public object | absent; anonymous GET old public URL 404 |
| A2 | Anonymous web `GET :8280/api/v1/media/<name>` | 404 |
| A2 | Admin GET | 302 presigned (`X-Amz-Expires=600`), `Cache-Control: private, no-store`; follow 200; raw object URL without signature 403 |
| A3 | Repeat `unpublic` | 204, key unchanged (idempotent) |
| A4 | Admin `PUT .../public` | 204; key `site/public/images/20261210051956091-951591d5/...` (new version); private object absent |
| A4 | Anonymous web GET | 302 to the new public URL, `Cache-Control: public, max-age=60`; follow 200, `Cache-Control: public, max-age=31536000, immutable`, `image/png`, body equals fixture |
| A5 | Admin `PUT :9290/api/v1/media/21` with the details-modal payload, `notPublic=true` | 204; key `site/private/images/20261210052019252-8f6924b4/...`; previous object absent; anonymous web GET 404 |
| A6 | Same with `notPublic=false` | 204; key `site/public/images/20261210052019589-e25673cd/...`; previous object absent; anonymous web GET 302 to it |
| A7 | Replace `POST :9290/api/v1/media/21/replace` | 200; public URL before `.../20261210051956091-951591d5/<name>.png`, after `.../20261210051956863-c0afc0a1/<name>.png`; old object absent; new URL 200 |
| A8 | Admin `GET :9290/api/v1/media/21/details` | `size=27782`, `width=405`, `height=480`, `publicMedia=true`; key metadata `{"width":405,"height":480}` |
| A9 | Media 20 (reduced, extra `original_*` key) unpublic / public | both keys moved to the same new private version folder, then to a new public one; admin GET `original_...` 302 → 200; anonymous web GET `original_...` 404 while private |
| W1 | alice web upload (media 22) | key under `site/public/images/` |
| W2 | alice `PUT :8280/api/v1/media/<name>/unpublic` | 204; key `site/private/images/20261210051957578-c80827d4/...`; old object absent; anonymous GET old public URL 404; anonymous / bob web GET 404 / 404; alice GET 302 presigned, `private, no-store`, follow 200 |
| W3 | bob `PUT .../public` on alice media | 404 (core owner check), key unchanged |
| W4 | alice `PUT .../public` | 204; key `site/public/images/20261210051958021-f08cf8fc/...`; private object absent; anonymous GET 302 `public, max-age=60` → 200 `public, max-age=31536000, immutable`, `image/png` |
| F1 | MinIO stopped, admin `unpublic` media 21 | 204; `public_media=0`; key unchanged (still `public/`); ERROR log `can not move s3 objects of media: 21 to private prefix, kept the current keys`; admin GET 302 **presigned** (not the public URL); anonymous web GET 404 |
| F2 | MinIO started, repeat `unpublic` | 204; key `site/private/images/20261210052036836-5fef8067/...`; exactly one object left for the media |
| D1 | Details of legacy local media 2 (no key) | core path: `size=74`, `width=8`, `height=8` |
| D2 | Details of phase-2 S3 media 18 (uploaded before size capture) | `size=27782`, `width=0`, `height=0` |

Logs of the run: only the deliberate outage ERROR (F1) from the plugin. Core logged
`Column 'alternative_text' cannot be null` (500) for a first attempt of A5 with a partial JSON body; the admin
UI always sends every field, and the run above uses the same payload as the details modal.

## Tests

- Unit: `S3StorageObjectKeysTest` (visibility, version, change visibility, invalid keys),
  `S3StorageMediaObjectTest` (move plan both directions, shared version folder, skip matching and foreign
  keys, rename keeps image size), `S3StorageMediaVisibilityServiceTest` (no key, no media, no-op, move
  both directions, concurrent change before and after save, copy failure, concurrent move),
  `S3StorageMediaObjectServiceTest` (image size metadata round trip), `S3StorageMediaUpDownloaderTest`
  (details null for legacy, values for S3, stat fallback, stat failure).
- MinIO integration: `S3StorageMediaVisibilityIntegrationTest` (public → private → public with an extra
  `original_*` key: new versions, old objects removed, Content-Type preserved, Cache-Control switched,
  anonymous 403/200, presigned 200, idempotent second call; missing source keeps the stored key) and
  `S3StorageMediaFilesIntegrationTest.storeImageCapturesImageSizeTest`.
