---
kind: slice
id: s3-storage.p04.s01
title: Đọc mã và thiết kế client S3 tự ký trên ezyhttp
status: review              # todo | doing | review | done | blocked | dropped
depends_on: []   # phải xong trước
related: []      # liên quan, không chặn
tags: [s3, sigv4, ezyhttp]
model: opus             # sonnet | opus | haiku (model cuối cùng của lát)
kind_of_work: design  # code | research | design | debug | data | docs | review
rework: 0                   # số lần bị review/QA trả về phải sửa
rework_cause: []            # mỗi lần rework một giá trị: context | spec | gate | model | other
escalations: []             # các lần nâng model, vd [sonnet>opus]
tasks: [task_2ae556fc63c9]  # task id Orca của các worker đã làm lát này
owner: worker             # worker | bot:<tên> | chủ nhân
updated: 2026-12-11
---

## Tóm tắt
Đọc toàn bộ chỗ dùng thư viện S3, đọc mã nguồn ezyhttp HttpClient 1.6.7, thiết kế client S3 tự ký SigV4 thay MinIO SDK và chia việc code thành 4 lát Sonnet cùng 1 lát review Opus. Đo kích thước bundle hiện tại để so sau. Thiết kế chi tiết: `phase-04/context/thiet-ke-client-s3.md`. Không sửa code sản phẩm.

## Done means
- [x] Liệt kê mọi chỗ dùng thư viện S3 (main, test, pom, build, script, tài liệu) kèm thao tác.
- [x] Ghi khả năng và giới hạn của ezyhttp HttpClient, chỗ không dùng được và cách thay.
- [x] Xác định ezyhttp-client có trong classpath runtime chưa và scope.
- [x] Thiết kế lớp thay thế giữ nguyên interface công khai.
- [x] Các lát code tiếp theo có Bối cảnh, phạm vi file, Done means, lệnh kiểm tra, depends_on, model.
- [x] Đo kích thước bundle hiện tại.
- [x] `flowboard check flow` sạch; commit lên nhánh `tuntran/s3-drop-aws-sdk` (chưa push).

## Đã làm
- Phát hiện quan trọng: plugin **không dùng AWS SDK**; thư viện S3 là MinIO Java SDK `io.minio:minio:8.5.17`. Phase này bỏ MinIO SDK và chuỗi phụ thuộc (okhttp, okio, kotlin, guava, snappy, commons-compress, simple-xml-safe).
- Chỗ dùng MinIO trong mã chính chỉ có 3 file: `S3StorageClient`, `S3StorageClientFactory` (sdk) và `AdminS3StorageFailures` (admin-plugin, dùng `ErrorResponseException`). Test: 4 integration test dùng `MinioClient` quản trị (make/remove bucket, list, remove object, set policy) và `AdminS3StorageFailuresTest`. Script e2e dùng `mc` trong container, không đổi. Chi tiết ở mục 1 của file thiết kế.
- ezyhttp: `ezyhttp-client-1.6.7.jar` có sẵn trong `lib/` của EzyPlatform; `ezyplatform-common-sdk:0.0.2` đã kéo nó scope compile. Quyết định khai rõ `com.tvd12:ezyhttp-client:${ezy.http.version}` scope `provided`, không đóng gói.
- Giới hạn HttpClient (đọc source): `request(...)` không gửi được body nhị phân (serializer theo Content-Type, loại lạ thì `toString()`), nên mọi request có body đi qua `upload(...)` (stream file hoặc `InputStream`, đặt độ dài cố định); header response phân biệt hoa thường; `request` đọc hết body vào chuỗi; GET nội dung lớn dùng `download(..., OutputStream)`. Chỉ probe đọc ẩn danh giữ `HttpURLConnection` của JDK (cần đọc tối đa 1024 byte).
- Thiết kế: `S3Signer`, mã hoá URI chuẩn S3, `S3Endpoint` (path-style, virtual-host, bucket có dấu chấm qua https, `s3.amazonaws.com` theo region), `S3HttpClient` trên ezyhttp, `S3ErrorResponseException`, parse XML an toàn bằng JDK, payload sha256 thật cho request ký header và `UNSIGNED-PAYLOAD` cho presigned, region rỗng thì GetBucketLocation như MinIO SDK.
- Tạo phase-04 và lát 4.2 đến 4.6 bằng `flowboard new`.

## Còn thiếu / rủi ro
- Không làm multipart: object > 5 GiB sẽ bị từ chối rõ ràng (MinIO SDK trước đây hỗ trợ). Media EzyPlatform thường nhỏ hơn nhiều.
- Hành vi khác MinIO SDK có thể lộ ra ở dịch vụ thật (AWS, Wasabi) vì chưa thử thật; tài liệu vẫn ghi "chưa kiểm".
- `HttpClient.request` log DEBUG header `Authorization` (chỉ có access key id và chữ ký một lần, không có secret). Nếu chủ nhân không chấp nhận, đổi GET/HEAD/DELETE sang `upload`/`download` (không log header) trong lát 4.3.
- JDK `HttpURLConnection` không có write timeout như okhttp (5 phút); upload chậm chỉ bị cắt bởi read timeout sau khi gửi xong.
- Virtual-host với MinIO local cần `MINIO_DOMAIN`; container hiện tại có thể chưa bật, khi đó virtual-host chỉ kiểm bằng server giả.
- Đọc file hai lần khi upload (băm sha256 rồi gửi).

## Bằng chứng
- Thiết kế: `flow/s3-storage/phase-04/context/thiet-ke-client-s3.md`.
- Source ezyhttp đọc từ `https://repo1.maven.org/maven2/com/tvd12/ezyhttp-client/1.6.7/ezyhttp-client-1.6.7-sources.jar` và `ezyhttp-core-1.6.7-sources.jar`; bean core `org.youngmonkeys.ezyplatform.config.HttpClientConfig` xem bằng `javap` trong `ezyplatform-common-0.0.2.jar`.
- Đo bundle: trong worktree, chạy qua `ezydev.sh run --dir /private/tmp/ezy-s3-test --dev-dir /private/tmp/ezy-s3-test/dev` các bước của `export.sh` trừ `ezy.sh export` (`mvn clean install -DskipTests` cho gốc, sdk; `-Pexport,!test` cho admin-plugin, web-plugin), rồi `ezy.sh package` với `local.properties` tạm (`ezyplatform.home=/private/tmp/ezy-s3-test/ezyplatform`, `build.tool=maven`, đã xoá sau khi đo). Kết quả `target/project/s3-storage-1.0.0.zip`: 19 518 102 byte, sha256 `dd8f5d4830ae9065a6d6cc906956e4f5f68019adb5f07c2260f6f9bc647fadd7`, 59 mục; `stat -f %z` và `shasum -a 256`. Bảng từng jar ở mục 5 file thiết kế.
- `flowboard check flow`: "Sạch: 1 task, không lỗi."
