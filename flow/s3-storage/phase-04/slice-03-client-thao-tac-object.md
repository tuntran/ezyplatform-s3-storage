---
kind: slice
id: s3-storage.p04.s03
title: Lớp HTTP S3 trên ezyhttp và PUT, GET, HEAD, DELETE, COPY
status: done                # todo | doing | review | done | blocked | dropped
depends_on: [s3-storage.p04.s02]   # phải xong trước
related: []      # liên quan, không chặn
tags: [s3, ezyhttp]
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
Dựng lớp gửi request S3 có ký trên `com.tvd12.ezyhttp.client.HttpClient` (endpoint path-style và virtual-host, region, lỗi XML), rồi chuyển các thao tác object của `S3StorageClient` (PutObject file và byte[], GetObject, HeadObject, DeleteObject, CopyObject) và HeadBucket sang lớp mới. Presigned, bucket policy và ListObjects để lát 4.4; trong lúc chuyển tiếp `S3StorageClient` giữ `MinioClient` cho các việc đó.

## Bối cảnh
- Thiết kế đầy đủ: `flow/s3-storage/phase-04/context/thiet-ke-client-s3.md` (đọc mục 2.2, 3.1 đến 3.8). Signer đã có từ lát 4.2: `com.tuntran.ezyplatform.s3storage.client.S3Signer` (đọc file để biết chữ ký method thật).
- ezyhttp 1.6.7 (đã trong classpath qua `ezyplatform-common-sdk`, compile được ngay). Điều cần biết từ source:
  - `HttpClient.builder().connectTimeout(ms).readTimeout(ms).build()`.
  - `request(HttpMethod, String url, RequestEntity, Map<Integer, Class<?>> responseTypes, int connectTimeout, int readTimeout)` trả `ResponseEntity` (không ném theo status). Body request đi qua serializer theo Content-Type, loại lạ thành `toString()`: **không dùng `request` cho request có body**. Chỉ dùng cho GET/HEAD/DELETE không body. Truyền `responseTypes` là map trả `String.class` cho mọi status (ví dụ lớp con `HashMap` ghi đè `get`) để body luôn là chuỗi, tránh bị parse JSON thành `Map`. Header gửi bằng `RequestEntity.builder().header(name, value).build()`. HEAD trả body `null`.
  - `upload(UploadRequest)`: `new UploadRequest().setURL(url).setMethod(HttpMethod.PUT).setMultipart(false).setHeaders(MultiValueMap.builder().setValue(k, v).build()).setFilePath(path)` hoặc `.setInputStream(in).setContentLength(n)`, `.setConnectTimeout/.setReadTimeout`. Không multipart thì gửi raw body với độ dài cố định; tự đặt `Content-Type: application/octet-stream` nếu thiếu. Trả `ResponseEntity`.
  - `download(DownloadRequest, OutputStream)`: `new DownloadRequest(url).setHeaders(...)`; status >= 400 ném `com.tvd12.ezyhttp.core.exception.HttpRequestException` (hoặc lớp con như `HttpNotFoundException`) có `getBody()` (chuỗi XML lỗi) và `getCode()` (status).
  - `ResponseEntity.getStatus()`, `getHeaders()` (`MultiValueMap`, `getValue` phân biệt hoa thường, map gốc có khoá `null`), `getBody()`.
  - JDK tự đặt `Host` = `host` + `:port` khi cổng khác mặc định; không được đặt `Host`, `Content-Length` bằng tay.
- `S3StorageClient` hiện tại (`s3-storage-sdk/src/main/java/com/tuntran/ezyplatform/s3storage/client/S3StorageClient.java`, 442 dòng) nhận `MinioClient`, `S3StorageSettings`, `ObjectMapper`. Hành vi cần giữ:
  - `putObject(File|byte[], key, contentType, cacheControl)`: đặt `Content-Type` khi không rỗng, `Cache-Control` khi không rỗng. Lỗi: `S3StorageException("can not put object: <key> in bucket: <bucket>, <describe>")`.
  - `copyObject(src, dst, contentType, cacheControl)`: `contentType` rỗng thì `statObject(src)` lấy content type (src không có → `S3StorageException("source object not found: " + src)`); copy cùng bucket, metadata REPLACE với `Content-Type` + `Cache-Control`. Thông điệp lỗi `can not copy object to: <dst> from: <src> in bucket: ...`.
  - `removeObject(key)`, `statObject(key)` trả `S3StorageObjectInfo{key, size, contentType, cacheControl, etag}` hoặc `null` khi mã lỗi thuộc `NOT_FOUND_CODES` (`NoSuchKey`, `NoSuchObject`, `NotFound`, `ResourceNotFound`).
  - `testConnection()`: HeadBucket; lỗi → `S3StorageException("can not connect to bucket: <bucket>, <describe>", e)`; không có bucket → `S3StorageException("bucket not found: <bucket>")` **không cause** (admin dựa vào đó); rồi put + remove probe.
  - `describe(e)`: lỗi S3 → `<Code>: <Message>`; khác → `<SimpleName>: <message>`.
- `S3StorageClientFactory.create(settings)` validate, dựng client với endpoint trim, access key trim, secret, region (trim, có thể rỗng), path-style, timeout connect 10 s, read 5 phút; trả `new S3StorageClient(..., settings.copy(), objectMapper)`. `validate` giữ nguyên.
- `AdminS3StorageFailures.of(Throwable)` (`s3-storage-admin-plugin/.../admin/util/AdminS3StorageFailures.java`) duyệt chuỗi cause, gặp `io.minio.errors.ErrorResponseException` thì phân loại theo mã. Thêm nhánh `S3ErrorResponseException` (dùng `getCode()`), giữ nhánh MinIO đến lát 4.4. `IOException` → `unreachable` nên `S3ErrorResponseException` **không** được kế thừa `IOException`.
- Lớp mới (mục 3.1 thiết kế): `S3Endpoint`, `S3Request`, `S3Response`, `S3HttpClient`, `S3ErrorResponseException`, `S3Xml` (phần `<Error>` và `<LocationConstraint>`). Lỗi theo mục 3.6, region theo mục 3.7, endpoint theo mục 3.3, payload sha256 theo mục 3.5 (file băm trước rồi stream, `byte[]` băm trực tiếp, body rỗng dùng `EMPTY_SHA256`). File > 5 GiB (5 368 709 120 byte) từ chối trước khi gửi.
- CopyObject: header `x-amz-copy-source: /<bucket>/<encodeKey(src)>`, `x-amz-metadata-directive: REPLACE`; body rỗng qua `upload` với `ByteArrayInputStream(new byte[0])`, `setContentLength(0)`; status 200 nhưng body gốc `<Error>` vẫn là lỗi.
- Trạng thái chuyển tiếp: constructor `S3StorageClient` nhận thêm `S3HttpClient` (giữ `MinioClient` cho `presignedGetUrl`, `getBucketPolicy`, `makePublicPrefixReadable` đến lát 4.4). Factory dựng cả hai. Các test unit chỉ `mock(S3StorageClient.class)` nên không đổi.
- Quy ước: Java 8, 4 dấu cách, dòng tối đa 100, không comment, checkstyle ở `verify`, TestNG. MinIO local: `docker compose up -d` từ gốc repo (container `s3-storage-minio`, API `http://127.0.0.1:9100`, user/pass mặc định trong `docker-compose.yml`, bucket test do test tự tạo); kiểm `curl -s -o /dev/null -w '%{http_code}' http://127.0.0.1:9100/minio/health/live` = 200. Tắt bằng `docker compose stop` khi xong nếu mình bật.

## Phạm vi file được sửa
- Mới trong `s3-storage-sdk/src/main/java/com/tuntran/ezyplatform/s3storage/client/`: `S3Endpoint.java`, `S3Request.java`, `S3Response.java`, `S3HttpClient.java`, `S3ErrorResponseException.java`, `S3Xml.java`.
- Sửa: `S3StorageClient.java`, `S3StorageClientFactory.java` (cùng package); `s3-storage-admin-plugin/src/main/java/com/tuntran/ezyplatform/s3storage/admin/util/AdminS3StorageFailures.java`.
- Test mới/sửa: `s3-storage-sdk/src/test/java/com/tuntran/ezyplatform/s3storage/test/client/` (`S3EndpointTest`, `S3HttpClientTest` dùng `com.sun.net.httpserver.HttpServer` trên cổng ngẫu nhiên, `S3XmlTest`, cập nhật `S3StorageClientFactoryTest`, `S3StorageClientIntegrationTest` nếu cần), `s3-storage-admin-plugin/src/test/.../util/AdminS3StorageFailuresTest.java` (thêm ca `S3ErrorResponseException`).
- File lát này.

## Done means
- [x] Thao tác object và HeadBucket của `S3StorageClient` đi qua `S3HttpClient`/ezyhttp, không còn gọi `MinioClient` cho chúng.
- [x] Test server giả kiểm: header ký đúng (dựng lại chữ ký bằng `S3Signer` phía server), body nhị phân nguyên vẹn, CopyObject có `Content-Length: 0` và hai header copy, HEAD 404 → `statObject` trả `null`, HEAD 403 → lỗi `AccessDenied`, lỗi XML được parse, `200` có `<Error>` khi copy là lỗi, header response `etag`/`ETag` đều đọc được, path-style và virtual-host dựng đúng URL và `Host`, bucket có dấu chấm qua https dùng path-style, region rỗng gọi `?location` một lần rồi cache.
- [x] Integration test MinIO hiện có (`S3StorageClientIntegrationTest`, `S3StorageMediaFilesIntegrationTest`, `S3StorageMediaVisibilityIntegrationTest`, `AdminS3StorageMediaMigratorIntegrationTest`) xanh với client mới (MinioClient quản trị trong test vẫn dùng được ở lát này).
- [x] `mvn -B verify` (sdk, admin-plugin, web-plugin) xanh, 0 vi phạm checkstyle; số test không giảm.
- [x] File lát ghi Đã làm, Còn thiếu, Bằng chứng; `flowboard check flow` sạch; commit lên nhánh `tuntran/s3-drop-aws-sdk`.

## Lệnh kiểm tra
- `docker compose up -d` rồi kiểm health như Bối cảnh.
- `ak host gate -- bash /tmp/s3skill/pkg/scripts/ezydev.sh run --dir /private/tmp/ezy-s3-test --dev-dir /private/tmp/ezy-s3-test/dev mvn -B verify` (từ gốc repo, không `-o`, không chạy hai Maven cùng lúc).
- `flowboard check flow`.

## Đã làm
- Thêm `S3Endpoint`, `S3Request`, `S3Response`, `S3ErrorResponseException`, `S3Xml`, `S3HttpClient` trong `s3-storage-sdk/.../client/`.
- `S3StorageClient` chuyển PutObject (file, byte[]), CopyObject, DeleteObject, HeadObject và HeadBucket sang `S3HttpClient`; giữ `MinioClient` cho presign và bucket policy. Factory dựng cả hai.
- `AdminS3StorageFailures` thêm nhánh `S3ErrorResponseException`.
- Test mới: `S3EndpointTest`, `S3XmlTest`, `S3HttpClientTest` (server giả); thêm ca vào `AdminS3StorageFailuresTest`.
- Sửa `S3HttpClient.download` (GetObject) cho đúng giới hạn 100 ký tự của checkstyle; thêm hai test `downloadObjectIsSignedAndBinarySafeTest` và `downloadObjectNotFoundIsParsedTest` (server giả: ký đúng, body nhị phân nguyên vẹn, 404 → `S3ErrorResponseException` `NoSuchKey`).
- `S3StorageClient` chưa có method GetObject; việc đọc object được dùng ở lát sau qua `S3HttpClient.download`.

## Còn thiếu / rủi ro
- `HttpClient.request` log DEBUG header `Authorization` (không chứa secret). Nếu review không chấp nhận thì chuyển GET/HEAD/DELETE sang đường không log.
- Presigned, bucket policy, ListObjects còn dùng `MinioClient` đến lát 4.4.

## Bằng chứng
- Lần verify đầu: 241 test, 1 lỗi do test (đã sửa). Chưa có lần xanh toàn bộ.
- Lần verify cuối (MinIO local bật): sdk 243 test, admin-plugin 110, web-plugin 1, 0 lỗi, 0 vi phạm checkstyle, BUILD SUCCESS.
- Lệnh: `ak host gate -- bash /tmp/s3skill/pkg/scripts/ezydev.sh run --dir /private/tmp/ezy-s3-test --dev-dir /private/tmp/ezy-s3-test/dev mvn -B verify`.
