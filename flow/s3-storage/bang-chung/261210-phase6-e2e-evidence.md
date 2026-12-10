# Phase 6: kiểm chứng end-to-end và build (issue #1)

Thời gian: 2026-12-10, 14:20-14:31 (Asia/Saigon). Nhánh `tuntran/feat-s3-storage-plugin`.
Lần chạy e2e làm bằng chứng: 2026-12-10 14:30:18 (+07).

## 1. Kết quả tổng quan

- Build `mvn -B verify` cho cả 4 module: BUILD SUCCESS. Có 171 test, 0 lỗi, 0 bỏ qua. Cả 14 test tích hợp MinIO đều chạy thật.
- Kiểm chứng end-to-end (`scripts/e2e-verify.sh`) trên EzyPlatform 1.6.3 và MinIO: 47/47 PASS, 0 FAIL, 0 SKIP.
- Không tìm thấy lỗi trong mã plugin. Có một điểm cần chủ sở hữu quyết định về header Cache-Control của lệnh 302 (mục 5).

## 2. Môi trường và phiên bản

| Thành phần | Phiên bản |
|---|---|
| EzyPlatform (bản sao thử nghiệm) | 1.6.3, Java 8 |
| EzyPlatform SDK | 0.0.2 (`ezyplatform-parent`, `ezyplatform-test-sdk`) |
| Thư viện S3 | `io.minio:minio` 8.5.17 |
| MinIO server | image `bitnamilegacy/minio:2025.7.23`, server `DEVELOPMENT.2025-07-23T15-54-02Z` |
| Build | Maven, `mvn -B verify`, 2 phút 07 giây |

Đối chiếu bản triển khai: các class trong jar đã cài trên bản thử nghiệm trùng khớp từng class với bản vừa build (SDK 24 class, admin 31 class, web 6 class).

Lệnh build đã chạy: `ezydev.sh run --dir <test> --dev-dir <test>/dev mvn -B verify` từ thư mục gốc repo. Tùy chọn `--dir` phải đặt ngay sau `run`. Nếu đặt sau `mvn`, Maven sẽ báo lỗi tùy chọn không hợp lệ.

## 3. Kết quả Maven theo module

| Module | Test | Đạt | Lỗi | Bỏ qua | Test tích hợp MinIO | Checkstyle |
|---|---|---|---|---|---|---|
| `s3-storage` (gốc) | 0 | 0 | 0 | 0 | 0 | 0 vi phạm |
| `s3-storage-sdk` | 93 | 93 | 0 | 0 | 13 (`S3StorageClientIntegrationTest` 4, `S3StorageMediaFilesIntegrationTest` 7, `S3StorageMediaVisibilityIntegrationTest` 2) | 0 vi phạm |
| `s3-storage-admin-plugin` | 78 | 78 | 0 | 0 | 1 (`AdminS3StorageMediaMigratorIntegrationTest`) | 0 vi phạm |
| `s3-storage-web-plugin` | 0 | 0 | 0 | 0 | 0 | 0 vi phạm |
| **Tổng** | **171** | **171** | **0** | **0** | **14** | |

Test tích hợp kết nối MinIO thật tại `127.0.0.1:9100`, không có điều kiện bỏ qua nào.

Độ phủ JaCoCo, tính từ test Maven (không tính e2e):

| Module | Dòng | Nhánh | Hàm |
|---|---|---|---|
| SDK | 70,3% | 72,9% | 81,7% |
| Admin plugin | 90,2% | 91,0% | 76,7% |
| Web plugin | 0% (11 dòng, chỉ là lớp mỏng) | không có nhánh | 0% |

Dưới ngưỡng 80% của dự án ở SDK. Các lớp thấp nhất trong SDK: `S3StorageMediaUpDownloader` 34,6% dòng (engine upload, download, xóa), `S3StorageMediaFiles` 61,1%, `S3StorageMediaUpdatedEventHandler` 0% (xử lý đổi public/private), `S3StorageClient` 78,6%. Trong admin, `AdminS3StorageViewDecorator` và `AdminApiS3StorageSettingController` có 0%; chúng chỉ được phủ bởi e2e.

## 4. Kết quả e2e theo Done means

| Done means | Nội dung kiểm chứng | Số kiểm tra | Kết quả |
|---|---|---|---|
| 1 | Upload từ admin và web: HTTP 200, bộ khóa JSON khớp core, object có trong MinIO, không có file mới trong `upload/`, dòng `ezy_medias` và khóa meta đúng | 6 | PASS |
| 2 | Public: key nằm trong `public/`, 302 có Cache-Control, link công khai không đăng nhập trả 200 với `max-age=31536000, immutable` và đúng nội dung | 5 | PASS (xem mục 5) |
| 3 | Private: key nằm trong `private/`, chủ sở hữu được 302 sang link ký (`X-Amz-Expires` khớp setting), người khác và khách ẩn danh nhận 404, object không ký nhận 403 | 7 | PASS |
| 4 | Đổi public/private hai chiều (admin và web): key đổi tiền tố, object cũ không còn. Replace đổi key, URL công khai khác | 7 | PASS |
| 5 | Xóa: lần 1 đánh dấu REMOVED, lần 2 xóa vĩnh viễn. Object và dòng dữ liệu đều mất | 3 | PASS |
| 6 | Media local đọc được qua dự phòng (admin và khách ẩn danh). Migration COMPLETED, object đã có trên S3, file local không đổi, chạy lại thì `migrated=0` | 9 | PASS |
| 7 | Settings đủ trường. Secret không trả về trong API và được lưu mã hóa (kiểu PASSWORD, khác bản rõ). Kiểm tra kết nối OK. Public-read READABLE. Tắt và bật đổi đúng loader | 6 | PASS |
| 8 | Trang cài đặt `?lang=vi` và `?lang=en` trả 200, có đúng chuỗi, không có khóa thiếu. Đủ trường form. Test MinIO xanh | 4 cộng Maven | PASS |

Tổng cộng: 47/47 PASS.

## 5. Điểm cần chủ sở hữu quyết định

1. **Cache-Control của lệnh 302 là `public, max-age=60`.** Done means 2 viết "có `Cache-Control` dài". Plan (mục Download) cố ý chọn max-age ngắn cho lệnh 302 để ảnh sau khi replace hiện nhanh. Phần cache dài, `max-age=31536000, immutable`, nằm trên object mà 302 trỏ tới, và đã được kiểm chứng ở mọi lần chạy. Vì key đổi khi replace, cache dài của object không làm ảnh cũ hiện lại. Cần xác nhận: giữ thiết kế này, hay đổi header của 302 thành cache dài. Phase này không sửa mã.
2. **Xóa vĩnh viễn cần hai lần DELETE.** Lần đầu đánh dấu REMOVED, lần hai xóa hẳn. Đây là hành vi core khi cho phép xóa vĩnh viễn. Cần xác nhận đây là hành vi mong muốn.

## 6. Chưa được kiểm chứng trong phase này

- Sự kiện `MediaUploadedEvent` và `MediaReplacedEvent` có giống luồng gốc hay không. Chỉ kiểm chứng ở phase 2, bằng listener tạm. Không có trong e2e.
- Bước xác nhận khi bật public và công tắc bật/tắt trên giao diện. Cần trình duyệt, nên không nằm trong script HTTP.
- Tài liệu vi/en (Done means 8). Thuộc phase 7.
- Thời điểm link ký hết hạn thực tế (600 giây) không được chờ. Chỉ kiểm chứng `X-Amz-Expires` khớp setting.
- Module web không có test đơn vị. Lớp web chỉ được phủ bởi e2e.
- Script phụ thuộc trạng thái bản thử nghiệm: DM6 đổi loader bằng SQL, và các thao tác object dùng `mc` trong container MinIO.

## 7. Cách chạy lại

```
bash scripts/e2e-verify.sh
```

Mặc định trỏ tới `/private/tmp/ezy-s3-test`. Các biến môi trường được liệt kê ở đầu file. Mã thoát: 0 khi tất cả PASS, 1 khi có FAIL, 2 khi không khởi động được (thiếu token, MinIO không chạy).

Kiểm tra âm đã chạy:
- Không có token admin, đặt lệnh đăng nhập lỗi: thoát 2 với `BLOCKED`.
- SQL hỏng (`E2E_SQL_CMD` trỏ tới lệnh luôn lỗi): 5 FAIL ở các kiểm tra phụ thuộc DB, thoát 1. Loader không bị đổi.

## 8. Kết quả e2e đầy đủ (đã che thông tin nhạy cảm)

```
S3 Storage end-to-end verification, 2026-12-10 14:30:18 +07
admin=http://127.0.0.1:9290 web=http://127.0.0.1:8280 bucket=ezy-media prefix=site fixtureSize=27782

== DM1 upload from admin and web stores the object in S3, not in upload/
PASS  DM1.admin-upload                   status=200 keysMatchCore=true uploadFrom=ADMIN publicMedia=true fileSize=27782 id=3045
PASS  DM1.admin-object-in-s3             keyUnderPublic=true objectSize=27782
PASS  DM1.web-upload                     status=200 keysMatchCore=true uploadFrom=USER publicMedia=true fileSize=27782 id=3046
PASS  DM1.web-object-in-s3               keyUnderPublic=true objectSize=27782
PASS  DM1.no-new-local-files             newFilesUnderUpload=0
PASS  DM1.media-row-and-key-meta         ezy_medias row (upload_from|public|mime|size|status) and s3_storage_object_key equal the expected values for admin and web

== DM2 public file: 302 to the public URL, then 200 without credentials
PASS  DM2.admin-media.admin-redirect     status=302 location=http://127.0.0.1:9100/ezy-media/site/public/images/20261210073019283-b3410151/0beac583a677eb2b3fc5641912bf63b236af210da3dd34c012d8e938e2972269.png cacheControl="public, max-age=60"
PASS  DM2.admin-media.anonymous-redirect status=302 sameLocationAsAdmin=true cacheControl="public, max-age=60"
PASS  DM2.admin-media.public-object      status=200 contentType=image/png cacheControl="public, max-age=31536000, immutable" bodyMatchesFixture=true
PASS  DM2.web-media.anonymous-redirect   status=302 sameLocationAsAdmin=n/a cacheControl="public, max-age=60"
PASS  DM2.web-media.public-object        status=200 contentType=image/png cacheControl="public, max-age=31536000, immutable" bodyMatchesFixture=true

== DM3 private file: signed redirect for the owner, 404 for others, 403 for the raw object
PASS  DM3.private-upload                 status=200 keysMatchCore=true uploadFrom=ADMIN publicMedia=false fileSize=27782 id=3047
PASS  DM3.owner-redirect                 status=302 location=http://127.0.0.1:9100/ezy-media/site/private/images/20261210073022457-7aa92a5d/bb015f6bfda68316e1324f14f04229bd58e7402309037d853c98ec99b8012418.png?X-Amz-Credential=<access-key>%2F20261210%2Fus-east-1%2Fs3%2Faws4_request&... cacheControl="private, no-store" keyUnderPrivate=true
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
PASS  DM5.upload                         status=200 keysMatchCore=true uploadFrom=ADMIN publicMedia=true fileSize=27782 id=3048
PASS  DM5.delete-removes-object          delete1=204 statusAfterDelete1=REMOVED delete2=204 objectGone=true
PASS  DM5.delete-removes-row             ezy_medias rows=0, ezy_unique_data rows=0 for the media

== DM6 legacy local media is served by fallback; the migration copies it to S3
PASS  DM6.legacy-upload                  status=200 keysMatchCore=true uploadFrom=ADMIN publicMedia=true fileSize=27782 id=3049
PASS  DM6.legacy-stored-locally          localFileFound=true objectKeyMetaRows=0
PASS  DM6.fallback-read-admin            status=200 bodyMatchesLocalFile=true
PASS  DM6.fallback-read-anonymous        status=200 bodyMatchesLocalFile=true
PASS  DM6.migration-completed            start=200 state=COMPLETED total=30 processed=30 migrated=1 skipped=29 missing=0 failed=0
PASS  DM6.migrated-object-in-s3          admin status=302 keyUnderPublic=true objectSize=27782
PASS  DM6.migrated-object-bytes          status=200 contentType=image/png cacheControl="public, max-age=31536000, immutable" bodyMatchesFixture=true
PASS  DM6.local-file-unchanged           local file still present and sha256 unchanged
PASS  DM6.migration-rerun                start=200 state=COMPLETED total=30 processed=30 migrated=0 skipped=30 missing=0 failed=0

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

Result: 47 passed, 0 failed, 0 skipped

Cleanup
INFO  cleanup media id=3045 delete1=204 delete2=204
INFO  cleanup media id=3046 delete1=204 delete2=204
INFO  cleanup media id=3047 delete1=204 delete2=204
INFO  cleanup media id=3048 delete1=404 delete2=404
INFO  cleanup media id=3049 delete1=204 delete2=204
exit=0
```
