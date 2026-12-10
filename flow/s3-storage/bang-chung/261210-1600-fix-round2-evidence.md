# Bằng chứng sửa lỗi vòng 2 (review 261210-1600)

Ngày: 2026-12-10 (Asia/Saigon). Nhánh `tuntran/feat-s3-storage-plugin`, chưa push.
Không có secret, token hay chữ ký trong báo cáo này (`X-Amz-Credential` đã được che).

## Commit

| Commit | Nội dung |
|---|---|
| 843479d | fix: retry stale s3 objects with backoff and bound download moves |
| 6855f41 | fix: lock the media while saving a migrated object |
| 4970307 | fix: close s3 clients created during a settings change |
| 0b0ef47 | fix: stop the migration when the context is destroyed |
| 59fc114 | feat: warn about exposed private media and show pending retries |
| c73fa61 | test: check private exposure and pending count end to end |
| 196cb7f | docs: describe stale objects, retry backoff and exposure check |
| de2b5b1 | test: read the pending count status in the main shell |

## Từng phát hiện

| Mã | Trạng thái | Cách sửa | Kiểm chứng |
|---|---|---|---|
| N1 | Đã sửa | `S3StorageMediaFiles.removeObjectsAndGetFailedKeys`; `S3StorageMediaVisibilityService.removeObjectsOrTrack` ghi key xoá lỗi thành dòng `s3_storage_stale_object` (data id = media id, unique key `o`+SHA-1, text value = key). Dùng sau khi chuyển thành công, cho key cũ khi thay thế, khi rollback upload/bản sao và trong migration. Scheduler xoá object rồi xoá dòng. | Unit: `oldKeyRemovalFailureAfterMoveIsTrackedTest`, `removeObjectsOrTrackTracksOnlyFailedKeysTest`, `replaceMediaTest` (key cũ đi qua `removeObjectsOrTrack`), `staleObjectIsRemovedTest`, `staleObjectRemoveFailureBacksOffTest`. Docs: architecture.md, user-guide vi/en đã bỏ câu "không còn đọc được ở URL cũ" tuyệt đối. |
| N2 | Đã sửa | Per-media `ReentrantLock` trong map có đếm tham chiếu (xoá khi không dùng) thay cho 64 stripe. Tải xuống: chạy sync trên pool 2 luồng daemon, hàng đợi 64; yêu cầu chờ tối đa 2 s, worker `tryLock` tối đa 2 s; giới hạn 1 lần/30 s mỗi media. Hết giờ, bận, lỗi hoặc hàng đầy: ghi pending và trả 404, không bao giờ cấp link. | Unit: `tryWithMediaLockFailsFastWhenBusyTest`, `syncForRequestGivesUpWhenMediaIsBusyTest`, `syncForRequestDoesNotWaitForSlowS3Test` (đo 1.9–4 s), `syncForRequestIsRateLimitedPerMediaTest`, `syncForRequestRejectedIsPendingTest`, `downloadRestrictedMediaIsNotFoundWhenSyncCanNotFinishTest`. e2e `RETRY.failed-move-not-served`: owner=404, không có Location. |
| N3 | Đã sửa | `S3StorageClient.isPrivatePrefixReadable` ghi probe vào `<prefix>/private/` và đọc ẩn danh. Đọc được thì trạng thái `PRIVATE_EXPOSED` (không bao giờ `READABLE`), log WARN, trang cài đặt hiện badge đỏ và cảnh báo (vi/en). | Unit `exposedPrivatePrefixIsNotReportedReadableTest`, `privatePrefixCheckFailureIsUnknownTest`; tích hợp MinIO `wholeBucketPolicyExposesPrivatePrefixTest`; e2e `DM7.private-exposed-detected` (policy cả bucket → `PRIVATE_EXPOSED`, khôi phục policy → `READABLE`; đã kiểm tra policy sau chạy chỉ còn `S3StoragePublicRead`). |
| N4 | Đã sửa | Dòng pending lưu số lần lỗi (decimal value) và thời điểm thử kế tiếp (number value). Lùi 60 s × 2^(n-1), tối đa 1 giờ; không bỏ dòng nào; một ERROR mỗi lần thử lỗi. Mỗi loại có con trỏ: quét tối đa 1000 dòng, xử lý tối đa 100 dòng đến hạn, dừng đâu tiếp từ đó, quay về đầu sau trang cuối. `GET /s3-storage/api/v1/settings/pending` và thẻ "Thử lại nền" (vi/en). | Unit `cursorRotatesPastFailingRowsTest`, `rowsNotDueAreSkippedTest`, `recordFailureBacksOffTest`, `retryDelayIsCappedTest`, `countPagesAndCapsTest`, `getPendingTest`; e2e `RETRY.pending-count-shown` (1 0 0) và `RETRY.pending-count-cleared` (0 0 0). |
| N5 | Đã sửa (docs) | Chọn cách đơn giản: sửa câu trong docs thành "dưới `public/` của tiền tố hiện tại", và ghi rõ media đọc được có key dưới tiền tố cũ được cấp link ký cho tới khi chuyển (object đó vốn công khai). | architecture.md, user-guide vi/en. |
| N6 | Đã sửa | Retry media chạy trong `withMediaLock`: làm việc → xoá dòng → làm lại lần nữa (idempotent); lần sau lỗi thì ghi pending lại. `markPending` không ghi đè dòng đang có (giữ backoff). | Unit `syncedMediaRowIsRemovedTest`, `workChangedAfterRemovalIsMarkedAgainTest`, `markPendingKeepsExistingBackoffTest`. |
| N7/M6 | Đã sửa | Migration: kiểm tra lại và lưu key trong `tryWithMediaLock` (10 s); bận hoặc lỗi thì xoá/ghi stale các object vừa tải và báo lỗi. | Unit `busyMediaRemovesUploadedObjectsTest`, `saveFailureRemovesUploadedObjectsTest`, `mediaDeletedConcurrentlyRemovesUploadedObjectsTest`; tích hợp migrator. |
| N8 | Chỉ ghi docs | "Known limitations" trong architecture.md, "Điểm còn hở" trong user-guide. | — |
| N9 | Chỉ ghi docs | Như trên. | — |
| N10 | Đã sửa | `getClient` kiểm tra lại `state == current` sau khi tạo client; nếu state đã bị thay, đưa client vào danh sách retired (kiểm tra trùng). | Unit `clientCreatedWhileSettingsChangeIsClosedLaterTest`. |
| N11 | Chỉ ghi docs | Như trên. | — |
| N12 | Đã sửa | Core gọi `EzyDestroyable.destroy()` cho singleton khi context destroy. Retry scheduler `shutdownNow`, pool sync tải xuống `shutdownNow`, migration đặt cờ dừng rồi `shutdown`. | Unit `destroyStopsSchedulerTest`, `syncForRequestRejectedIsPendingTest` (destroy). |

## Build và test

Lệnh: `bash /tmp/s3skill/pkg/scripts/ezydev.sh run --dir /private/tmp/ezy-s3-test --dev-dir /private/tmp/ezy-s3-test/dev mvn -B verify`

- BUILD SUCCESS, 0 vi phạm checkstyle ở cả 4 module.
- s3-storage-sdk: 163 test, 0 lỗi (vòng 1: 144).
- s3-storage-admin-plugin: 97 test, 0 lỗi (vòng 1: 85).
- s3-storage-web-plugin: 1 test, 0 lỗi.

Ghi chú môi trường: máy rất thiếu bộ nhớ (swap 22/23.5 GB). `mvn -o` bị treo khi dựng project graph; chạy lại không dùng `-o` thì xong. Lệnh export chạy lại toàn bộ test, và hai lần liền test tích hợp MinIO lỗi "The difference between the request time and the server's time is too large" do đồng hồ/`docker exec` của VM Docker bị khựng. Vì cùng mã nguồn đã qua `mvn -B verify` ở trên, bản export cuối dùng `MAVEN_ARGS=-DskipTests`.

## Triển khai

- Export: `ezydev.sh export` (với `MAVEN_ARGS=-DskipTests`), zip `target/project/s3-storage-1.0.0.zip`.
- Khởi động lại headless lúc 2026-12-10 21:08 +0700: admin pid 92597 cổng 9290, web pid 92671 cổng 8280, mysql pid 92571 cổng 3316 (ghi trong `/private/tmp/ezy-s3-test/processes.txt`).

## e2e

Chạy từ bản sao cố định `/tmp/s3-fix2/e2e-verify.sh`.

- Lần 1 (`/tmp/s3-fix2/e2e-run1.log`): 60/62. Hai check số pending đọc mã HTTP cũ vì request chạy trong subshell `$(...)`; số liệu trả về đúng (1 0 0 rồi 0 0 0). Đã sửa script (commit de2b5b1).
- Lần 2 (`/tmp/s3-fix2/e2e-run2.log`): **62 passed, 0 failed, 0 skipped**.

Kết quả lần 2 (đã che `X-Amz-Credential`):

```text
PASS  DM1.admin-upload                   status=200 keysMatchCore=true uploadFrom=ADMIN publicMedia=true fileSize=27782 id=3080
PASS  DM1.admin-object-in-s3             keyUnderPublic=true objectSize=27782
PASS  DM1.web-upload                     status=200 keysMatchCore=true uploadFrom=USER publicMedia=true fileSize=27782 id=3081
PASS  DM1.web-object-in-s3               keyUnderPublic=true objectSize=27782
PASS  DM1.no-new-local-files             newFilesUnderUpload=0
PASS  DM1.media-row-and-key-meta         ezy_medias row (upload_from|public|mime|size|status) and s3_storage_object_key equal the expected values for admin and web
PASS  DM2.admin-media.admin-redirect     status=302 location=http://127.0.0.1:9100/ezy-media/site/public/images/20261210141057961-5773841d/e08e04a2647325f86ef9ad41844d54a4c7514c122a6dd2e3a5b9b7e5c8129c98.png cacheControl="public, no-cache"
PASS  DM2.admin-media.anonymous-redirect status=302 sameLocationAsAdmin=true cacheControl="public, no-cache"
PASS  DM2.admin-media.public-object      status=200 contentType=image/png cacheControl="public, max-age=31536000, immutable" bodyMatchesFixture=true
PASS  DM2.web-media.anonymous-redirect   status=302 sameLocationAsAdmin=n/a cacheControl="public, no-cache"
PASS  DM2.web-media.public-object        status=200 contentType=image/png cacheControl="public, max-age=31536000, immutable" bodyMatchesFixture=true
PASS  DM3.private-upload                 status=200 keysMatchCore=true uploadFrom=ADMIN publicMedia=false fileSize=27782 id=3082
PASS  DM3.owner-redirect                 status=302 location=http://127.0.0.1:9100/ezy-media/site/private/images/20261210141101523-30203c4d/61f3c39e37ab45decae76ad9dc2c93a37c61f3fb4a76fa99b9a5070a48458c80.png?X-Amz-Credential=<redacted>&... cacheControl="private, no-store" keyUnderPrivate=true
PASS  DM3.presign-expiry-matches-setting X-Amz-Expires=600 settingPresignExpirySeconds=600
PASS  DM3.owner-signed-object            status=200 contentType=image/png cacheControl="private, max-age=0, no-store" bodyMatchesFixture=true
PASS  DM3.anonymous-denied               status=404
PASS  DM3.other-user-denied              bob status=404
PASS  DM3.raw-object-denied              unsigned object URL status=403
PASS  DM4.admin-public-to-private        put=204 redirect=302 newKeyUnder=private/ newObjectSize=27782 oldObjectGone=true
PASS  DM4.private-not-served-anonymously anonymous web GET after unpublic status=404
PASS  DM4.admin-private-to-public        put=204 redirect=302 newKeyUnder=public/ newObjectSize=27782 oldObjectGone=true
PASS  DM4.web-public-to-private          put=204 redirect=302 newKeyUnder=private/ newObjectSize=27782 oldObjectGone=true
PASS  DM4.web-private-to-public          put=204 redirect=302 newKeyUnder=public/ newObjectSize=27782 oldObjectGone=true
PASS  DM4.replace-changes-key            replace=200 sameName=true keyChanged=true oldObjectGone=true publicRedirect=302
PASS  DM4.replace-new-object-bytes       status=200 contentType=image/png cacheControl="public, max-age=31536000, immutable" bodyMatchesFixture=true
PASS  DM5.upload                         status=200 keysMatchCore=true uploadFrom=ADMIN publicMedia=true fileSize=27782 id=3083
PASS  DM5.delete-removes-object          delete1=204 statusAfterDelete1=REMOVED delete2=204 objectGone=true
PASS  DM5.delete-removes-row             ezy_medias rows=0, ezy_unique_data rows=0 for the media
PASS  ACC.upload                         status=200 keysMatchCore=true uploadFrom=ADMIN publicMedia=true fileSize=27782 id=3084
PASS  ACC.removed-moves-to-private       delete1=204 keyUnderPrivate=true oldPublicUrl=404 newKeyUnsigned=403
PASS  ACC.removed-served-signed-only     anonymous=404 admin=302 location=http://127.0.0.1:9100/ezy-media/site/private/images/20261210141107759-ab67a3ae/e08317bda1205d311782f7078aee9bbec29743a3e31ea0c3ad4822cc245df00a.png?X-Amz-Credential=<redacted>&... cacheControl="private, no-store"
PASS  ACC.restored-moves-to-public       restore=204 anonymous=302 keyUnderPublic=true privateObjectGone=true
PASS  ACC.restored-public-object         status=200 contentType=image/png cacheControl="public, max-age=31536000, immutable" bodyMatchesFixture=true
PASS  ACC.owner-only-moves-to-private    update=204 anonymous=404 keyUnderPrivate=true oldPublicObjectGone=true unsigned=403
PASS  ACC.owner-only-owner-signed        owner=302 location=http://127.0.0.1:9100/ezy-media/site/private/images/20261210141108946-df098619/e08317bda1205d311782f7078aee9bbec29743a3e31ea0c3ad4822cc245df00a.png?X-Amz-Credential=<redacted>&...
PASS  ACC.owner-only-cleared-moves-to-public update=204 keyUnderPublic=true
PASS  ACC.flag-without-event-fixed-on-download flag set in the database (no event): anonymous=404 owner=302 redirectKeyUnderPrivate=true storedKeyUnderPrivate=true oldPublicObjectGone=true
PASS  RETRY.upload                       status=200 keysMatchCore=true uploadFrom=ADMIN publicMedia=true fileSize=27782 id=3085
PASS  RETRY.failed-move-not-served       storage stopped: unpublic=204 pendingRows=1 keyStillPublic=true owner=404 anonymous=404 (no link while the object is under public/)
PASS  RETRY.pending-count-shown          GET /settings/pending=200 media objects failing=1 0 0
PASS  RETRY.retried-to-private           after restart: 31s keyUnderPrivate=true pendingRows=0 objectSize=27782 oldPublicUrl=404
PASS  RETRY.pending-count-cleared        GET /settings/pending=200 media objects failing=0 0 0
PASS  DM6.legacy-upload                  status=200 keysMatchCore=true uploadFrom=ADMIN publicMedia=true fileSize=27782 id=3086
PASS  DM6.legacy-stored-locally          localFileFound=true objectKeyMetaRows=0
PASS  DM6.fallback-read-admin            status=200 bodyMatchesLocalFile=true
PASS  DM6.fallback-read-anonymous        status=200 bodyMatchesLocalFile=true
PASS  DM6.migration-completed            start=200 state=COMPLETED total=35 processed=35 migrated=1 skipped=34 missing=0 failed=0
PASS  DM6.migrated-object-in-s3          admin status=302 keyUnderPublic=true objectSize=27782
PASS  DM6.migrated-object-bytes          status=200 contentType=image/png cacheControl="public, max-age=31536000, immutable" bodyMatchesFixture=true
PASS  DM6.local-file-unchanged           local file still present and sha256 unchanged
PASS  DM6.migration-rerun                start=200 state=COMPLETED total=35 processed=35 migrated=0 skipped=35 missing=0 failed=0
PASS  DM7.settings-fields                status=200 missingFields=none secretKeySet=true secretAbsentFromResponse=true
PASS  DM7.secret-encrypted-at-rest       secretRow=PASSWORD|1 (dataType|differsFromPlainAndNotContained) settingsJsonHasSecretField=false
PASS  DM7.test-connection                status=200 success=true reason=null
PASS  DM7.public-read-detected           status=200 publicReadStatus=READABLE
PASS  DM7.private-exposed-detected       whole-bucket public policy: publicReadStatus=PRIVATE_EXPOSED; policy restored=true publicReadStatus=READABLE
PASS  DM7.disable-switches-loader        status=200 active=false loaderIsPlugin=false
PASS  DM7.enable-switches-loader         status=200 active=true loaderIsPlugin=true
PASS  DM8.page-vi                        status=200 expectedTextFound=true missingKeyMarkers=0
PASS  DM8.form-fields-vi                 missingFields=none (endpoint, region, bucket, accessKey, secretKey as password input, pathStyle, prefix, presign expiry, public URL)
PASS  DM8.page-en                        status=200 expectedTextFound=true missingKeyMarkers=0
PASS  DM8.form-fields-en                 missingFields=none (endpoint, region, bucket, accessKey, secretKey as password input, pathStyle, prefix, presign expiry, public URL)
Result: 62 passed, 0 failed, 0 skipped
```

## Lỗi không liên quan (chỉ liệt kê)

- `safe_url` trong `scripts/e2e-verify.sh` vẫn in `X-Amz-Credential`, tức access key ID. Trên bản thử, access key trùng giá trị secret mặc định của MinIO, nên log thô trong `/tmp/s3-fix2` không nên chia sẻ. Hành vi này có từ trước vòng 2.
