# Bằng chứng sửa lỗi sau review vòng 1: plugin S3 Storage

Ngày: 2026-12-10 (Asia/Saigon). Nhánh `tuntran/feat-s3-storage-plugin`, không push.
Review gốc: `plans/reports/261210-1500-code-review-round1.md`. Không ghi bí mật vào báo cáo này;
tham số `X-Amz-Credential` trong log e2e đã được che.

## Kết quả chính

- `mvn -B verify` (qua `ezydev.sh run`, MinIO 127.0.0.1:9100 đang chạy): BUILD SUCCESS, checkstyle sạch.
  TestNG: sdk 144/144 (trước 93), admin 85/85 (trước 78), web 1/1 (trước 0).
  Test tích hợp MinIO đều chạy, không bỏ qua: `S3StorageClientIntegrationTest` 4,
  `S3StorageMediaFilesIntegrationTest` 7, `S3StorageMediaVisibilityIntegrationTest` 4 (thêm 2 ca:
  media đã loại bỏ và media chỉ chủ sở hữu), `AdminS3StorageMediaMigratorIntegrationTest` 1.
- Triển khai: `ezydev.sh export` rồi khởi động lại headless lúc 15:44 (admin pid 34665, web pid 34697,
  mysql pid 34637, ghi trong `/private/tmp/ezy-s3-test/processes.txt`). Log admin có dòng
  `s3 storage retries pending media work every 60s`, tức luồng thử lại đã khởi động.
- `scripts/e2e-verify.sh`: **59 passed, 0 failed, 0 skipped** (trước 47/47). 12 kiểm tra mới thuộc hai
  nhóm `ACC` (quyền đọc) và `RETRY` (thử lại nền).
- Lần chạy e2e đầu tiên bị dừng bằng SIGTERM (trap dọn dẹp đã chạy, loader được trả lại `s3-storage`)
  vì tôi phải sửa body của lệnh cập nhật media trong script khi script đang chạy. Lần chạy 2 dùng một
  bản sao cố định của script, giống hệt bản đã commit.

## Bảng: phát hiện, cách sửa, cách kiểm chứng

| Phát hiện | Cách sửa | Kiểm chứng |
|---|---|---|
| C1: media công khai nhưng bị giới hạn (đã loại bỏ, lưu trữ, chỉ chủ sở hữu, phải trả phí) vẫn nằm trong `public/` | Một predicate duy nhất `S3StorageMediaAccess.isAnonymouslyReadable`: `publicMedia` và trạng thái công khai của web (`ADDED` cộng `web_additional_public_media_statuses`, web dùng `WebMediaStatusManager`, admin dựng `MediaStatusManager` trên cùng khoá setting của web) và không `accessToOwnerOnly` và không `paymentRequired`. Dùng khi chọn thư mục lúc upload/replace, trong đồng bộ, trong migration và khi chọn link tải xuống. Thêm `MediaRemovedEventHandler` (admin + web): xoá lần đầu chuyển sang `private/`, khôi phục chuyển về `public/` | Unit: `S3StorageMediaAccessTest` (7), `S3StorageMediaEventHandlersTest` (4), `S3StorageMediaVisibilityServiceTest.restrictedPublicMediaMovesToPrivateTest`, migrator `restrictedPublicMediaIsMigratedToPrivateTest`, upload `replaceRestrictedMediaStoresUnderPrivateTest`. Tích hợp MinIO: `removedPublicMediaMovesToPrivateTest`, `ownerOnlyPublicMediaMovesToPrivateTest`. E2E: `ACC.removed-moves-to-private`, `ACC.removed-served-signed-only`, `ACC.restored-moves-to-public`, `ACC.owner-only-moves-to-private`, `ACC.owner-only-owner-signed`, `ACC.owner-only-cleared-moves-to-public` |
| C2: chuyển thất bại không được thử lại, và tải xuống cấp link ký cho key còn trong `public/` | Tải xuống: media không đọc được ẩn danh mà key không nằm trong `private/` của tiền tố hiện tại thì đồng bộ ngay; vẫn chưa private thì trả 404 (`MediaNotFoundException`), không ký link, không phát `MediaDownloadEvent`. Key ở tiền tố cũ được chuyển sang bố cục của tiền tố hiện tại. Chuyển thất bại được ghi vào `ezy_unique_data` (`s3_storage_pending_media`) và `AdminS3StoragePendingRetryService` thử lại mỗi 60 giây, tối đa 100 media mỗi lượt, dưới cùng khoá theo media | Unit: 5 test tải xuống mới trong `S3StorageMediaUpDownloaderTest` (chuyển trước rồi ký, vẫn public thì 404, tiền tố cũ không chuyển được thì 404, bị xoá giữa chừng thì 404, media đọc được ở tiền tố cũ thì ký), `S3StorageMediaPendingServiceTest` (6), `AdminS3StoragePendingRetryServiceTest` (6), `syncQuietlyMarksPendingOnFailureTest`. E2E: `ACC.flag-without-event-fixed-on-download`, `RETRY.failed-move-not-served`, `RETRY.retried-to-private` |
| I1: tranh chấp khi đổi công khai/riêng tư | Vòng đồng bộ đọc lại cả key đã lưu lẫn khả năng đọc của media sau mỗi lần chuyển và lặp tới khi khớp (tối đa 4 vòng, quá thì ném lỗi và ghi chờ). Add/replace lưu key và đồng bộ dưới cùng khoá theo media, và luôn đồng bộ sau khi lưu. Rủi ro giữa hai tiến trình admin/web còn lại được bao bởi kiểm tra lúc tải xuống và luồng thử lại | Unit: `readabilityChangedDuringMoveIsFollowedTest`, `changedBeforeSaveRemovesCopiesAndRereadsTest`, `changedAfterSaveRemovesOwnCopiesTest`, `neverConsistentThrowsTest`; upload `addMediaTest`/`replaceMediaTest` kiểm tra `withMediaLock` và `syncVisibilityQuietly` |
| I2: xoá vĩnh viễn nuốt lỗi S3 rồi xoá luôn bản ghi key | Chỉ xoá dòng `s3_storage_object_key` khi mọi object đã xoá; không thì giữ dòng và ghi chờ. Luồng thử lại xoá object của media không còn tồn tại rồi mới xoá dòng key | Unit: `deleteMediaObjectsKeepsMetaWhenRemovalFailsTest`, `deleteMediaObjectsRemovesKeysAndMetaTest`, `deletedMediaObjectsAreRemovedAndClearedTest`, `failedDeleteStaysPendingTest`. E2E: `DM5.delete-removes-object`, `DM5.delete-removes-row` vẫn đạt |
| I3: luồng upload chưa có unit test, web không có test | `S3StorageMediaUploadFlowTest` (15 test) chạy trực tiếp callback của `FileUploader` cho ADD và REPLACE; thêm `WebS3StorageMediaAccessTest` và bật gói con trong `AllTests.tng.xml` của web | 15 test: tắt upload, vượt dung lượng đĩa, phản hồi quá cỡ 400 `{"uploadSize":"over"}`, lỗi khác 500, sự kiện `MediaUploadedEvent`/`MediaReplacedEvent` đúng trường, bản ghi media, tên gốc, JSON phản hồi, rollback khi S3 lỗi và khi DB lỗi, giữ object replaced, media thiếu, dọn thư mục tạm ở mọi nhánh |
| M1: client cũ không được đóng | Client bị thay (đổi setting hoặc invalidate) được đóng sau 10 phút, ở lần kiểm tra setting kế tiếp; minio 8.5.17 có `MinioClient.close()` | Unit: `replacedClientsAreClosedAfterDelayTest` |
| M2 | Không đổi code. Tài liệu kiến trúc ghi `mediaFilePath` chỉ dùng được trong handler đồng bộ | `docs/architecture.md`, mục Upload and replace |
| M3 | Không đổi code. Mục Giới hạn của hai hướng dẫn đã nêu "lưu media từ URL" và "giảm dung lượng thủ công" | `docs/user-guide.*.md`, mục Giới hạn |
| M4 | Không đổi code. Hai hướng dẫn ghi giới hạn tải lên luôn lấy từ setting của nền tảng | Mục Tải lên và Giới hạn |
| M5: thời hạn link ký tối thiểu 1 giây | Tối thiểu 60 giây ở validator, ở `normalizeExpirySeconds` (giá trị cũ nhỏ hơn được dùng như 60), `th:min` trên form, thông điệp vi/en và tài liệu | Unit: validator (1 và 59 bị từ chối, 60 hợp lệ), `normalizeExpirySecondsTest` |
| M6 | Không đổi code. Tài liệu kiến trúc ghi cửa sổ tranh chấp của migration | `docs/architecture.md`, mục Migration |
| M7: tệp local còn sót của media cũ được thay thế | Xoá vĩnh viễn cũng xoá tệp chính trong `upload/` nếu còn, như core; migration vẫn không bao giờ xoá tệp local | Unit: `deleteS3MediaAlsoRemovesLeftoverLocalFileTest`, `deleteLegacyMediaRemovesLocalFileTest` |
| M8, M9 | Không đổi code. Quyết định cache 302 `public, no-cache` giữ nguyên như đã ghi | `docs/architecture.md`, mục Caching decisions |
| Biểu tượng menu | `top.s3_storage=/; fas fa-cloud-upload-alt`, xoá các luật `.icon-s3-storage` trong `style.css` | Định dạng khớp `menus.properties` của ezyaccount và ezyarticle trong bản thử nghiệm |

## Ghi chú về kết quả e2e

- Sau xoá lần đầu, URL công khai cũ trả 404 (MinIO cho phép đọc ẩn danh trong `public/*` nên object
  không còn thì là 404), còn URL không ký của key mới trong `private/` trả 403. Kiểm tra coi mọi mã khác
  200 ở URL cũ là đạt.
- `ACC.flag-without-event-fixed-on-download` đặt cờ chỉ-chủ-sở-hữu thẳng trong `ezy_data_meta`, không
  phát sự kiện: khách ẩn danh nhận 404, chủ sở hữu tải xuống thì object được chuyển sang `private/` và
  nhận link ký. Trước lần tải xuống đó, object vẫn đọc được ở URL công khai; điều này đã ghi trong tài
  liệu.
- `RETRY`: dừng container MinIO, gọi unpublic (204, có 1 dòng chờ), chủ sở hữu và khách đều nhận 404,
  bật lại MinIO; luồng thử lại chuyển object sang `private/` sau 46 giây, dòng chờ được xoá, URL công
  khai cũ trả 404.

## Log e2e (lần chạy 2)

```text
S3 Storage end-to-end verification, 2026-12-10 15:48:46 +07
admin=http://127.0.0.1:9290 web=http://127.0.0.1:8280 bucket=ezy-media prefix=site fixtureSize=27782

== DM1 upload from admin and web stores the object in S3, not in upload/
PASS  DM1.admin-upload                   status=200 keysMatchCore=true uploadFrom=ADMIN publicMedia=true fileSize=27782 id=3066
PASS  DM1.admin-object-in-s3             keyUnderPublic=true objectSize=27782
PASS  DM1.web-upload                     status=200 keysMatchCore=true uploadFrom=USER publicMedia=true fileSize=27782 id=3067
PASS  DM1.web-object-in-s3               keyUnderPublic=true objectSize=27782
PASS  DM1.no-new-local-files             newFilesUnderUpload=0
PASS  DM1.media-row-and-key-meta         ezy_medias row (upload_from|public|mime|size|status) and s3_storage_object_key equal the expected values for admin and web

== DM2 public file: 302 to the public URL, then 200 without credentials
PASS  DM2.admin-media.admin-redirect     status=302 location=http://127.0.0.1:9100/ezy-media/site/public/images/20261210084847869-d918cbed/38afb4a10d261b316d1273b2e39483d8bcef64298470d217c1c53a02e3df45cf.png cacheControl="public, no-cache"
PASS  DM2.admin-media.anonymous-redirect status=302 sameLocationAsAdmin=true cacheControl="public, no-cache"
PASS  DM2.admin-media.public-object      status=200 contentType=image/png cacheControl="public, max-age=31536000, immutable" bodyMatchesFixture=true
PASS  DM2.web-media.anonymous-redirect   status=302 sameLocationAsAdmin=n/a cacheControl="public, no-cache"
PASS  DM2.web-media.public-object        status=200 contentType=image/png cacheControl="public, max-age=31536000, immutable" bodyMatchesFixture=true

== DM3 private file: signed redirect for the owner, 404 for others, 403 for the raw object
PASS  DM3.private-upload                 status=200 keysMatchCore=true uploadFrom=ADMIN publicMedia=false fileSize=27782 id=3068
PASS  DM3.owner-redirect                 status=302 location=http://127.0.0.1:9100/ezy-media/site/private/images/20261210084850726-d9182e7d/fadc1c6b440b43e651687f1ff023b48fc1548604704a214ef01ab20e9d040529.png?X-Amz-Credential=<redacted>&... cacheControl="private, no-store" keyUnderPrivate=true
PASS  DM3.presign-expiry-matches-setting X-Amz-Expires=600 settingPresignExpirySeconds=600
PASS  DM3.owner-signed-object            status=200 contentType=image/png cacheControl="private, max-age=0, no-store" bodyMatchesFixture=true
PASS  DM3.anonymous-denied               status=404
PASS  DM3.other-user-denied              bob status=404
PASS  DM3.raw-object-denied              unsigned object URL status=403

== DM4 public and private switches move the key; replace changes the key
PASS  DM4.admin-public-to-private        put=204 redirect=302 newKeyUnder=private/ newObjectSize=27782 oldObjectGone=true
PASS  DM4.private-not-served-anonymously anonymous web GET after unpublic status=404
PASS  DM4.admin-private-to-public        put=204 redirect=302 newKeyUnder=public/ newObjectSize=27782 oldObjectGone=true
PASS  DM4.web-public-to-private          put=204 redirect=302 newKeyUnder=private/ newObjectSize=27782 oldObjectGone=true
PASS  DM4.web-private-to-public          put=204 redirect=302 newKeyUnder=public/ newObjectSize=27782 oldObjectGone=true
PASS  DM4.replace-changes-key            replace=200 sameName=true keyChanged=true oldObjectGone=true publicRedirect=302
PASS  DM4.replace-new-object-bytes       status=200 contentType=image/png cacheControl="public, max-age=31536000, immutable" bodyMatchesFixture=true

== DM5 delete removes the object and the media row
PASS  DM5.upload                         status=200 keysMatchCore=true uploadFrom=ADMIN publicMedia=true fileSize=27782 id=3069
PASS  DM5.delete-removes-object          delete1=204 statusAfterDelete1=REMOVED delete2=204 objectGone=true
PASS  DM5.delete-removes-row             ezy_medias rows=0, ezy_unique_data rows=0 for the media

== ACC restricted media stay out of public/: removed, restored, owner-only
PASS  ACC.upload                         status=200 keysMatchCore=true uploadFrom=ADMIN publicMedia=true fileSize=27782 id=3070
PASS  ACC.removed-moves-to-private       delete1=204 keyUnderPrivate=true oldPublicUrl=404 newKeyUnsigned=403
PASS  ACC.removed-served-signed-only     anonymous=404 admin=302 location=http://127.0.0.1:9100/ezy-media/site/private/images/20261210084855555-66a686e3/5d5fed88d0fca943ab35fbb0b66b45826d6e5c345fadc00591c0dd0a7ce1cffb.png?X-Amz-Credential=<redacted>&... cacheControl="private, no-store"
PASS  ACC.restored-moves-to-public       restore=204 anonymous=302 keyUnderPublic=true privateObjectGone=true
PASS  ACC.restored-public-object         status=200 contentType=image/png cacheControl="public, max-age=31536000, immutable" bodyMatchesFixture=true
PASS  ACC.owner-only-moves-to-private    update=204 anonymous=404 keyUnderPrivate=true oldPublicObjectGone=true unsigned=403
PASS  ACC.owner-only-owner-signed        owner=302 location=http://127.0.0.1:9100/ezy-media/site/private/images/20261210084856531-2d69bda8/5d5fed88d0fca943ab35fbb0b66b45826d6e5c345fadc00591c0dd0a7ce1cffb.png?X-Amz-Credential=<redacted>&...
PASS  ACC.owner-only-cleared-moves-to-public update=204 keyUnderPublic=true
PASS  ACC.flag-without-event-fixed-on-download flag set in the database (no event): anonymous=404 owner=302 redirectKeyUnderPrivate=true storedKeyUnderPrivate=true oldPublicObjectGone=true

== RETRY a move that failed while S3 was down is retried in the background
PASS  RETRY.upload                       status=200 keysMatchCore=true uploadFrom=ADMIN publicMedia=true fileSize=27782 id=3071
PASS  RETRY.failed-move-not-served       storage stopped: unpublic=204 pendingRows=1 keyStillPublic=true owner=404 anonymous=404 (no link while the object is under public/)
PASS  RETRY.retried-to-private           after restart: 46s keyUnderPrivate=true pendingRows=0 objectSize=27782 oldPublicUrl=404

== DM6 legacy local media is served by fallback; the migration copies it to S3
PASS  DM6.legacy-upload                  status=200 keysMatchCore=true uploadFrom=ADMIN publicMedia=true fileSize=27782 id=3072
PASS  DM6.legacy-stored-locally          localFileFound=true objectKeyMetaRows=0
PASS  DM6.fallback-read-admin            status=200 bodyMatchesLocalFile=true
PASS  DM6.fallback-read-anonymous        status=200 bodyMatchesLocalFile=true
PASS  DM6.migration-completed            start=200 state=COMPLETED total=35 processed=35 migrated=1 skipped=34 missing=0 failed=0
PASS  DM6.migrated-object-in-s3          admin status=302 keyUnderPublic=true objectSize=27782
PASS  DM6.migrated-object-bytes          status=200 contentType=image/png cacheControl="public, max-age=31536000, immutable" bodyMatchesFixture=true
PASS  DM6.local-file-unchanged           local file still present and sha256 unchanged
PASS  DM6.migration-rerun                start=200 state=COMPLETED total=35 processed=35 migrated=0 skipped=35 missing=0 failed=0

== DM7 settings: fields, encrypted secret, connection, public read, enable and disable
PASS  DM7.settings-fields                status=200 missingFields=none secretKeySet=true secretAbsentFromResponse=true
PASS  DM7.secret-encrypted-at-rest       secretRow=PASSWORD|1 (dataType|differsFromPlainAndNotContained) settingsJsonHasSecretField=false
PASS  DM7.test-connection                status=200 success=true reason=null
PASS  DM7.public-read-detected           status=200 publicReadStatus=READABLE
PASS  DM7.disable-switches-loader        status=200 active=false loaderIsPlugin=false
PASS  DM7.enable-switches-loader         status=200 active=true loaderIsPlugin=true

== DM8 settings page renders in vi and en without missing message keys
PASS  DM8.page-vi                        status=200 expectedTextFound=true missingKeyMarkers=0
PASS  DM8.form-fields-vi                 missingFields=none (endpoint, region, bucket, accessKey, secretKey as password input, pathStyle, prefix, presign expiry, public URL)
PASS  DM8.page-en                        status=200 expectedTextFound=true missingKeyMarkers=0
PASS  DM8.form-fields-en                 missingFields=none (endpoint, region, bucket, accessKey, secretKey as password input, pathStyle, prefix, presign expiry, public URL)

Result: 59 passed, 0 failed, 0 skipped

Cleanup
INFO  cleanup media id=3066 delete1=204 delete2=204
INFO  cleanup media id=3067 delete1=204 delete2=204
INFO  cleanup media id=3068 delete1=204 delete2=204
INFO  cleanup media id=3069 delete1=404 delete2=404
INFO  cleanup media id=3070 delete1=204 delete2=204
INFO  cleanup media id=3071 delete1=204 delete2=204
INFO  cleanup media id=3072 delete1=204 delete2=204
```

## Commit

```text
0bfd2b9 docs: describe restricted media and retries
7e0c363 test: check restricted media and retries end to end
b788128 fix: use a font awesome icon for the admin menu
986093c test: cover the s3 upload flow
8436557 fix: require at least 60 seconds for signed links
d027b8f fix: close replaced s3 clients
2945eb7 fix: retry failed s3 moves and deletes in background
b023cbd fix: keep restricted media out of the public prefix
```

## Còn lại

- Nếu S3 chép object sang thư mục mới thành công nhưng không xoá được object cũ, plugin chỉ ghi log
  ERROR kèm key; object cũ trong `public/` không được theo dõi để xoá lại.
- Cờ trả phí hay chỉ-chủ-sở-hữu do plugin khác ghi thẳng mà không qua cập nhật media chỉ được xử lý ở
  lần tải xuống có quyền, lần cập nhật media hoặc lần thử lại kế tiếp.
- Media không chuyển được vĩnh viễn (ví dụ object nguồn đã mất) sẽ bị thử lại và ghi log ERROR mỗi phút.
- Bản bundle `marketplace/` chưa được dựng lại; việc này do điều phối viên làm.
