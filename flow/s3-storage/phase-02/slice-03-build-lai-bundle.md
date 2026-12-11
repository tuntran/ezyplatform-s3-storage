---
kind: slice
id: s3-storage.p02.s03
title: Build lại bundle chợ và quét bí mật
status: done
depends_on: [s3-storage.p02.s01, s3-storage.p02.s02]
related: []      # liên quan, không chặn
tags: []
model: sonnet           # sonnet | opus | haiku
owner: worker
updated: 2026-12-10
---

## Tóm tắt
Bundle trong `marketplace/s3-storage-1.0.0.zip` được build trước các vòng sửa lỗi nên đã cũ. Build lại sau lát 2.1 và quét bí mật.

## Done means
- `marketplace/s3-storage-1.0.0.zip` build từ commit cuối, dưới 30 MB, đúng cấu trúc, không có jar nền tảng, không có test class, không có bí mật; cập nhật sha256 trong `marketplace/PUBLISHING.txt`.

## Đã làm
- Sửa 5 lỗi Minor của review vòng 4 trước khi build (commit `1d74dc0`), bundle build từ đúng cây mã đó:
  - R4-1: lưu cài đặt khi plugin đang bật mà đổi endpoint/region/bucket/access key/secret/kiểu path/tiền tố/URL CDN thì chạy kiểm tra kết nối và probe `private/` bằng cài đặt mới; bị lộ thì 400 `privateExposed` (cùng khoá lỗi vi/en với lúc bật), không lưu. Lỗi kết nối cũng chặn (`connection`). Không đổi trường nào liên quan kết nối (ví dụ chỉ đổi thời hạn link ký) thì không probe. `settings.js` hiện thông báo trên trang. Test: 5 test mới trong `AdminS3StorageSettingControllerServiceTest`; e2e `DM7.save-blocked-when-enabled-and-private-exposed` PASS.
  - R4-2: hàng stale của bucket khác bị bỏ qua lặng lẽ (không tăng số lần thử, không ghi ERROR, không chiếm lô). User guide vi/en ghi câu SQL dọn hàng. Test `staleObjectOfAnotherBucketIsKeptTest` (không còn `recordFailure`).
  - R4-3: vị trí được chuẩn hoá (chữ thường scheme/host, bỏ cổng mặc định, bỏ `/` cuối) trong `S3StorageLocations`; hàng không có vị trí lấy từ cài đặt đã lưu khi không tạo được client. Test `S3StorageLocationsTest`, `staleObjectOfSameBucketWithDifferentEndpointFormIsRemovedTest`.
  - R4-4: bỏ tiền tố "Not enabled:" / "Không thể bật:" ở khoá `js.s3_storage.reason.private_exposed` (nay dùng chung cho lúc bật và lúc lưu).
  - R4-5: bằng chứng verify và e2e lưu ở `flow/s3-storage/bang-chung/261210-r4-verify-e2e.md`, không để ở `/tmp`.
- Build lại `marketplace/s3-storage-1.0.0.zip` theo `export.sh` (sdk, admin-plugin, web-plugin với `-Pexport,!test`, rồi `ezy.sh package`), cập nhật size và sha256 trong `marketplace/PUBLISHING.txt`.
- Đối chiếu chuẩn đóng gói với skill `dua-plugin-va-theme-len-cho-ezyplatform` (bản mới đọc qua API skill-library, field content): zip đặt tên `<url-name>-<version>.zip`; shortDescription 36 ký tự (9..40); mô tả 2355/2360 ký tự (100..6000), không có `<script>`; packageName 33 ký tự (12..120); icon 512x512 PNG; banner 1640x720 PNG.

## Còn thiếu / rủi ro
- `marketplace/project.json` còn `categoryId`, `iconImageId`, `bannerImageId` là `null`: chỉ có khi đăng nhập chợ (bước đăng, ngoài phạm vi lát này).
- KHÔNG đăng lên chợ; bot điều phối đăng sau khi chủ nhân duyệt.
- Mô tả vi/en nằm cạnh bundle (`description.vi.html`, `description.en.html`); `project.json` dùng bản en.
- Ảnh UI cho lỗi chặn bật/lưu thuộc lát 2.4.

## Bằng chứng
- Bundle: `marketplace/s3-storage-1.0.0.zip`, 19518118 byte (khoảng 18,6 MiB, dưới 30 MB), sha256 `6f9ea23199557e9df157668984fcb12b7af3d3b9e395dc3b351004cde6c190ee`.
- `info.properties`: `java.version=1.8`. `module.properties` của cả `admin/plugins/s3-storage` (type admin-plugin) và `web/plugins/s3-storage` (type web-plugin): version 1.0.0, package `com.tuntran.ezyplatform.s3storage`.
- Class trong ba jar của plugin (sdk, admin-plugin, web-plugin) đều major version 52 (Java 8); hai jar sdk trong admin và web giống hệt nhau; jar sdk có `S3StorageLocations`; `settings.js` trong zip có nhánh `data.reason`; khoá `private_exposed` mới.
- Quét bí mật bằng script đọc cả nội dung jar lồng: không có tên file `setup.properties`, `encryption-keys`, `platform-key`, `.env`, `.class` rời, jar nền tảng (`ezyplatform-*`), không có class test; không có chuỗi `/Users/`, `secret-value`, `minioadmin`. Hai lần khớp `X-Amz-Signature` chỉ là chuỗi hằng trong `io/minio/Signer.class` của thư viện MinIO (không phải bí mật).
- `ak host gate -- ... mvn -B verify`: sdk 178 test, admin-plugin 109 test, web-plugin 1 test, 0 lỗi, 0 bỏ qua, 0 vi phạm checkstyle, `BUILD SUCCESS`. e2e MinIO: 64 PASS, 0 FAIL, 0 SKIP (chi tiết trong file bằng chứng R4).
- Danh sách file trong zip (42 file, bỏ thư mục, gốc `s3-storage/`):
  - info.properties
  - web/plugins/s3-storage/module.properties
  - admin/plugins/s3-storage/menus.properties
  - admin/plugins/s3-storage/module.properties
  - admin/plugins/s3-storage/dependencies.xml
  - web/plugins/s3-storage/lib/okio-3.6.0.jar
  - web/plugins/s3-storage/lib/okhttp-4.12.0.jar
  - web/plugins/s3-storage/lib/minio-8.5.17.jar
  - web/plugins/s3-storage/lib/commons-compress-1.27.1.jar
  - web/plugins/s3-storage/lib/s3-storage-web-plugin-1.0.0.jar
  - web/plugins/s3-storage/lib/failureaccess-1.0.2.jar
  - web/plugins/s3-storage/lib/kotlin-stdlib-jdk8-1.8.21.jar
  - web/plugins/s3-storage/lib/listenablefuture-9999.0-empty-to-avoid-conflict-with-guava.jar
  - web/plugins/s3-storage/lib/snappy-java-1.1.10.7.jar
  - web/plugins/s3-storage/lib/kotlin-stdlib-1.8.21.jar
  - web/plugins/s3-storage/lib/okio-jvm-3.6.0.jar
  - web/plugins/s3-storage/lib/simple-xml-safe-2.7.1.jar
  - web/plugins/s3-storage/lib/kotlin-stdlib-jdk7-1.8.21.jar
  - web/plugins/s3-storage/lib/kotlin-stdlib-common-1.9.10.jar
  - web/plugins/s3-storage/lib/s3-storage-sdk-1.0.0.jar
  - web/plugins/s3-storage/lib/guava-33.3.1-jre.jar
  - admin/plugins/s3-storage/lib/okio-3.6.0.jar
  - admin/plugins/s3-storage/lib/okhttp-4.12.0.jar
  - admin/plugins/s3-storage/lib/minio-8.5.17.jar
  - admin/plugins/s3-storage/lib/commons-compress-1.27.1.jar
  - admin/plugins/s3-storage/lib/failureaccess-1.0.2.jar
  - admin/plugins/s3-storage/lib/kotlin-stdlib-jdk8-1.8.21.jar
  - admin/plugins/s3-storage/lib/listenablefuture-9999.0-empty-to-avoid-conflict-with-guava.jar
  - admin/plugins/s3-storage/lib/snappy-java-1.1.10.7.jar
  - admin/plugins/s3-storage/lib/kotlin-stdlib-1.8.21.jar
  - admin/plugins/s3-storage/lib/okio-jvm-3.6.0.jar
  - admin/plugins/s3-storage/lib/simple-xml-safe-2.7.1.jar
  - admin/plugins/s3-storage/lib/kotlin-stdlib-jdk7-1.8.21.jar
  - admin/plugins/s3-storage/lib/kotlin-stdlib-common-1.9.10.jar
  - admin/plugins/s3-storage/lib/s3-storage-sdk-1.0.0.jar
  - admin/plugins/s3-storage/lib/s3-storage-admin-plugin-1.0.0.jar
  - admin/plugins/s3-storage/lib/guava-33.3.1-jre.jar
  - admin/plugins/s3-storage/resources/messages/messages_vi.properties
  - admin/plugins/s3-storage/resources/messages/messages.properties
  - admin/plugins/s3-storage/resources/templates/s3-storage/settings.html
  - admin/plugins/s3-storage/resources/static/s3-storage/css/style.css
  - admin/plugins/s3-storage/resources/static/s3-storage/js/settings.js
