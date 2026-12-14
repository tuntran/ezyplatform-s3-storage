---
kind: slice
id: s3-storage.p04.s05
title: Gỡ MinIO SDK khỏi build, đo bundle, e2e MinIO 64/64, bản 1.0.1
status: done                # todo | doing | review | done | blocked | dropped
depends_on: [s3-storage.p04.s04]   # phải xong trước
related: []      # liên quan, không chặn
tags: [s3, build, release]
model: sonnet             # sonnet | opus | haiku (model cuối cùng của lát)
kind_of_work: code  # code | research | design | debug | data | docs | review
rework: 0                   # số lần bị review/QA trả về phải sửa
rework_cause: []            # mỗi lần rework một giá trị: context | spec | gate | model | other
escalations: []             # các lần nâng model, vd [sonnet>opus]
tasks: []                   # task id Orca của các worker đã làm lát này
owner: worker             # worker | bot:<tên> | chủ nhân
updated: 2026-12-14
---

## Tóm tắt
Gỡ `io.minio:minio` khỏi pom, khai `ezyhttp-client` scope `provided`, nâng phiên bản lên 1.0.1, cập nhật tài liệu, build bundle `s3-storage-1.0.1.zip`, đo kích thước so với 1.0.0, quét bí mật, chạy `mvn verify` và e2e MinIO 64/64 trên bản EzyPlatform test.

## Bối cảnh
- Sau lát 4.4 mã chính và test không còn import `io.minio`. Thiết kế: `flow/s3-storage/phase-04/context/thiet-ke-client-s3.md` (mục 1.3, 2.1, 5).
- Build hiện tại:
  - `pom.xml` gốc: `<version>1.0.0</version>`, property `<minio.version>8.5.17</minio.version>`. Parent `org.youngmonkeys:ezyplatform-parent:0.0.2` có `ezy.http.version=1.6.7`.
  - `s3-storage-sdk/pom.xml`: dependency `io.minio:minio:${minio.version}` với 9 exclusion; `ezyplatform-common-sdk` (compile, đã kéo `ezyhttp-client` bắc cầu), `ezyplatform-http-sdk` (provided), `ezyplatform-common` (system).
  - Phiên bản 1.0.0 còn ở `s3-storage-sdk/pom.xml`, `s3-storage-admin-plugin/pom.xml`, `s3-storage-web-plugin/pom.xml` (parent version), `s3-storage-admin-plugin/module.properties`, `s3-storage-web-plugin/module.properties`, `marketplace/PUBLISHING.txt`, `marketplace/notes-1.0.0.txt`. Hai file `src/test/resources/static/html/swagger.html` có chuỗi 1.0.0 không liên quan, không sửa.
- Bundle 1.0.0 (đo ở lát 4.1, cùng cách): 19 518 102 byte, 59 mục; jar plugin 247 357 byte, còn lại là MinIO và phụ thuộc (guava, snappy-java, kotlin-stdlib, commons-compress, okhttp, simple-xml-safe, minio, okio...). Bản đang ở `marketplace/s3-storage-1.0.0.zip` là 19 518 118 byte.
- Cách build bundle (theo `export.sh` nhưng **không** chạy `ezy.sh export` để không đụng bản test khi chỉ đo; khi chạy e2e thì dùng `ezydev.sh export` như `task.md`): qua `bash /tmp/s3skill/pkg/scripts/ezydev.sh run --dir /private/tmp/ezy-s3-test --dev-dir /private/tmp/ezy-s3-test/dev <lệnh>`: `mvn -B -pl . clean install`, `mvn -B -pl s3-storage-sdk clean install`, `mvn -B -pl s3-storage-admin-plugin clean install -Pexport,!test`, `mvn -B -pl s3-storage-web-plugin clean install -Pexport,!test`, `ezy.sh package`. `ezy.sh package` cần `local.properties` ở gốc repo (gitignored): `ezyplatform.home=/private/tmp/ezy-s3-test/ezyplatform` và `build.tool=maven`; tạo tạm và xoá sau. Kết quả `target/project/s3-storage-<version>.zip`; chép sang `marketplace/s3-storage-1.0.1.zip`.
- Quy trình phát hành, quét bí mật, cấu trúc zip và các bước e2e: xem `flow/s3-storage/phase-02/slice-03-build-lai-bundle.md` (Bằng chứng) và `task.md` (Khởi động lại, bước 1 đến 6). Bản EzyPlatform test ở `/private/tmp/ezy-s3-test` (headless bắt buộc trên macOS); `~/ezyplatform` chỉ đọc. E2E: `bash scripts/e2e-verify.sh`, kỳ vọng 64 PASS, 0 FAIL, 0 SKIP.
- `marketplace/` có workflow CI `market-publish.yml` / `market-sync.yml` (phase 3); lát này chỉ chuẩn bị bundle và ghi chú, **không** đăng chợ, không push.
- Tài liệu nhắc MinIO SDK: `docs/architecture.md` dòng khoảng 35 (vi) và 379-386 (en, đoạn exclusion), cần thay bằng mô tả client tự ký trên ezyhttp (provided), lớp mới và giới hạn (không multipart, object tối đa 5 GiB). README chỉ cập nhật nếu có nhắc thư viện.

## Phạm vi file được sửa
- `pom.xml`, `s3-storage-sdk/pom.xml`, `s3-storage-admin-plugin/pom.xml`, `s3-storage-web-plugin/pom.xml`, `s3-storage-admin-plugin/module.properties`, `s3-storage-web-plugin/module.properties`.
- `docs/architecture.md`, `README.md` (nếu cần), `docs/user-guide.*.md` (chỉ nếu hành vi người dùng đổi, ví dụ giới hạn 5 GiB).
- `marketplace/s3-storage-1.0.1.zip` (mới), `marketplace/notes-1.0.1.txt` (mới), `marketplace/PUBLISHING.txt`; giữ hay xoá zip 1.0.0 theo cách phase 3 đang làm (đọc `market-publish.yml` trước, ghi lý do).
- `flow/s3-storage/bang-chung/` (file bằng chứng e2e mới), file lát này.

## Done means
- [x] Không còn `minio` trong pom (`grep -n minio pom.xml s3-storage-*/pom.xml` rỗng); `ezyhttp-client` khai `provided`; `mvn dependency:tree -pl s3-storage-sdk` không có okhttp, okio, kotlin, guava, minio.
- [x] Phiên bản 1.0.1 ở pom và `module.properties`.
- [x] `mvn -B verify` (cả ba module) xanh với MinIO chạy, 0 vi phạm checkstyle; ghi số test.
- [x] Bundle `marketplace/s3-storage-1.0.1.zip`: ghi số byte, sha256, số mục, danh sách file; so với 19 518 102 byte của 1.0.0; không có jar nền tảng, không có `ezyhttp-*.jar`, không class test, không bí mật (quét như lát 2.3); class major 52.
- [x] E2E MinIO 64/64 PASS trên bản test với bundle 1.0.1; bằng chứng lưu trong `flow/s3-storage/bang-chung/`.
- [x] Tài liệu không còn mô tả MinIO SDK là client.
- [x] Đã tắt EzyPlatform test và MinIO nếu mình bật; xoá `local.properties` tạm.
- [x] File lát ghi Đã làm, Còn thiếu, Bằng chứng; `flowboard check flow` sạch; commit lên nhánh `tuntran/s3-drop-aws-sdk` (chưa push, chưa mở PR).

## Lệnh kiểm tra
- `grep -n minio pom.xml s3-storage-*/pom.xml`.
- `ak host gate -- bash /tmp/s3skill/pkg/scripts/ezydev.sh run --dir /private/tmp/ezy-s3-test --dev-dir /private/tmp/ezy-s3-test/dev mvn -B verify`.
- Đo: `stat -f %z marketplace/s3-storage-1.0.1.zip`, `shasum -a 256 ...`, `unzip -l ...`.
- E2E: theo `task.md` bước 2 đến 6, rồi `bash scripts/e2e-verify.sh`.
- `flowboard check flow`.

## Đã làm
- Gỡ `io.minio:minio` (cùng 9 exclusion) và property `minio.version`; khai `com.tvd12:ezyhttp-client:${ezy.http.version}` scope `provided` trong `s3-storage-sdk/pom.xml`. Nâng 1.0.0 lên 1.0.1 ở 4 pom và 2 `module.properties`.
- `docs/architecture.md` (vi và en) mô tả client tự ký trên ezyhttp, giới hạn không multipart, tối đa 5 GiB; `docs/user-guide.en.md` và `.vi.md` thêm mục giới hạn dung lượng. README chỉ nhắc MinIO như dịch vụ thử, không sửa.
- Build bundle theo quy trình slice-01 (`local.properties` tạm đã xoá), chép sang `marketplace/s3-storage-1.0.1.zip`; thêm `notes-1.0.1.txt`, sửa `PUBLISHING.txt`. Giữ `s3-storage-1.0.0.zip` và `notes-1.0.0.txt` làm lịch sử bản đã đăng (workflow CI build từ nguồn, không dùng file zip này).
- Export lên bản test, chạy e2e, kiểm virtual-host và curl presigned bằng MinIO thứ hai `MINIO_DOMAIN=localhost` (cổng 9110, đã dừng), rồi tắt nền tảng test, MinIO compose và container tạm.

## Còn thiếu / rủi ro
- Chưa kiểm với AWS S3, R2, Wasabi thật (ngoài phạm vi task).
- Chưa kiểm URL presigned hết hạn thật (chỉ kiểm kẹp hạn và sai chữ ký 403).
- `HttpClient.request` log DEBUG header `Authorization` (xem lát 4.3), chưa xử lý.
- Hai lần mở verify đầu bị chậm do máy tải cao (load 25), không do mã.
- Chưa đăng chợ, chưa push, chưa mở PR (đúng phạm vi).

## Bằng chứng
- Chi tiết: `flow/s3-storage/bang-chung/261214-phase4-slice45-evidence.md` và `261214-phase4-slice45-e2e-minio-64.txt`.
- `mvn -B verify`: sdk 249, admin-plugin 110, web-plugin 1 test, 0 lỗi, 0 vi phạm checkstyle, BUILD SUCCESS (log `/tmp/s3-slice45-verify.log`).
- Bundle 1.0.1: 283 609 byte (1.0.0: 19 518 102 byte), sha256 `5cc0437dc76e11206cfad938c0f6b85c9945be65e9035c55a99e8f3875e06d86`, 31 mục, class major 52, không jar bên thứ ba.
- E2E MinIO: 64 passed, 0 failed, 0 skipped. Virtual-host với MinIO và curl presigned GET/PUT: đạt.
