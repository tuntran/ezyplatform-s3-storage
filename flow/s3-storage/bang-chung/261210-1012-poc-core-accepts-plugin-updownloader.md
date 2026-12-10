# PoC: core nhận MediaUpDownloader của plugin (admin + web)

Thời điểm: 2026-12-10 10:08–10:12 (Asia/Saigon). Bản EzyPlatform 1.6.3 thử nghiệm riêng ở `/private/tmp/ezy-s3-test`
(MySQL riêng cổng 3316, admin 9290, web 8280). Không sửa core.

## Cách làm
- Một lớp `@EzySingleton S3StorageMediaUpDownloader implements MediaUpDownloader` (tên `s3-storage`) đặt trong module
  `s3-storage-sdk`; cả admin-plugin và web-plugin đều quét package `com.tuntran.ezyplatform.s3storage`.
- Đặt setting `ezyplatform_media_up_down_loader_name = s3-storage` (core cache 15 giây, làm mới theo `updated_at`).

## Kết quả
| Kiểm tra | Kết quả |
|---|---|
| `POST :9290/api/v1/media/add` (admin) | `{"s3StoragePoc":true,"from":"ADMIN","size":27782}` HTTP 200; log `action=ADD, from=ADMIN`; `upload/` 0 file |
| `POST :8280/api/v1/media/add` (web, user alice) | `{"s3StoragePoc":true,"from":"USER","size":27782}` HTTP 200; log `from=USER, userId=1`; `upload/` 0 file |
| `GET :9290/api/v1/media/<name>` | `302`, `Location` do plugin đặt |
| `GET :8280/api/v1/media/<name>` | `302`, `Location` do plugin đặt |

## Phát hiện cần xử lý trong thiết kế
- Web của bản cài mới có `resources.upload.enable=false` nên `FileUploader` là null; core bỏ qua kiểm tra này khi
  plugin nhận upload. Plugin phải tự ném `HttpNotAcceptableException({"fileUpload":"disabled"})` giống core.
- Endpoint upload phía web không do core bật: theme/plugin phải kích hoạt `WebApiMediaDetailsController`
  (bản thử nghiệm dùng plugin `ezyaccount` từ chợ).
- `assembly.xml` do SDK sinh ra loại trừ sai groupId (`com.tuntran.ezyplatform:ezyplatform-*` thay vì
  `org.youngmonkeys`), nên `ezyplatform-admin-sdk`/`ezyplatform-web-sdk` bị đóng vào `lib/` của plugin.
