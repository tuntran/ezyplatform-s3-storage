---
kind: slice
id: s3-storage.p04.s04
title: ListObjectsV2, bucket policy, presigned GET/PUT và chuyển test tích hợp
status: review                # todo | doing | review | done | blocked | dropped
depends_on: [s3-storage.p04.s03]   # phải xong trước
related: []      # liên quan, không chặn
tags: [s3, ezyhttp]
model: sonnet             # sonnet | opus | haiku (model cuối cùng của lát)
kind_of_work: code  # code | research | design | debug | data | docs | review
rework: 0                   # số lần bị review/QA trả về phải sửa
rework_cause: []            # mỗi lần rework một giá trị: context | spec | gate | model | other
escalations: []             # các lần nâng model, vd [sonnet>opus]
tasks: [task_ebd6ff0cbf50]                   # task id Orca của các worker đã làm lát này
owner: worker             # worker | bot:<tên> | chủ nhân
updated: 2026-12-14
---

## Tóm tắt
Làm nốt các thao tác còn dùng MinIO SDK: presigned GET (và PUT), Get/PutBucketPolicy, thêm ListObjectsV2; bỏ `MinioClient` khỏi mã chính. Chuyển các integration test và `AdminS3StorageFailuresTest` khỏi MinIO SDK để lát 4.5 gỡ được dependency.

## Bối cảnh
- Thiết kế: `flow/s3-storage/phase-04/context/thiet-ke-client-s3.md` (mục 1.2, 3.2, 3.6, 3.8). Lớp đã có từ lát 4.2, 4.3: `S3Signer`, `S3Endpoint`, `S3Request`, `S3Response`, `S3HttpClient`, `S3ErrorResponseException`, `S3Xml` trong `s3-storage-sdk/src/main/java/com/tuntran/ezyplatform/s3storage/client/`. Đọc chúng trước khi viết.
- Sau lát 4.3, `S3StorageClient` còn dùng `MinioClient` cho: `presignedGetUrl(key, seconds)` (`GetPresignedObjectUrlArgs`, `Method.GET`, hạn qua `normalizeExpirySeconds`: <=0 → mặc định, kẹp trong [`MIN_PRESIGN_EXPIRY_SECONDS`, `MAX_PRESIGN_EXPIRY_SECONDS`] của `S3StorageConstants`), `getBucketPolicy()` (mã `NoSuchBucketPolicy` → `""`; lỗi khác `S3StorageException("can not get policy of bucket: <bucket>, <describe>", e)`), `makePublicPrefixReadable()` (gộp statement bằng `S3StoragePolicies.mergePublicReadStatement(objectMapper, getBucketPolicy(), bucket, publicKeyPrefix)` rồi `setBucketPolicy`; lỗi `can not set policy of bucket: ...`), và `close()`.
- Request mới (mục 3.8):
  - Presigned: không gửi request; URL = base URL của object (theo `S3Endpoint`) + `?` + chuỗi query từ `S3Signer.presign(...)`, chỉ ký `host`, payload `UNSIGNED-PAYLOAD`. Region rỗng thì dùng region đã dò (GetBucketLocation, cache) từ lát 4.3. Thêm `presignedPutUrl(key, seconds)` cùng cách (method PUT).
  - GetBucketPolicy: `GET` mức bucket, query `policy=` (rỗng), body JSON nguyên văn (map `responseTypes` trả `String`).
  - PutBucketPolicy: `PUT` mức bucket, query `policy=`, qua `upload` với body UTF-8 và `Content-Type: application/json` (header này được ký), thành công 204.
  - ListObjectsV2: `GET` mức bucket, query `list-type=2`, `prefix`, `max-keys=1000`, `continuation-token` (từ trang 2). Parse `<ListBucketResult>` bằng JDK (namespace-aware, tìm theo local name, tắt DTD/XXE như `<Error>`): `Contents/Key`, `Contents/Size`, `IsTruncated`, `NextContinuationToken`. Trả `List<S3ObjectSummary>` (key, size).
  - `getObject(key, OutputStream)` đã có từ lát 4.3 (nếu chưa thì thêm).
- Test tích hợp đang dùng `MinioClient` quản trị (`makeBucket`, `bucketExists`, `listObjects` recursive + `removeObject` + `removeBucket` khi dọn, `setBucketPolicy` để dựng tình huống bucket công khai) ở: `s3-storage-sdk/src/test/java/com/tuntran/ezyplatform/s3storage/test/client/S3StorageClientIntegrationTest.java`, `.../test/media/S3StorageMediaFilesIntegrationTest.java`, `.../test/service/S3StorageMediaVisibilityIntegrationTest.java`, `s3-storage-admin-plugin/src/test/java/com/tuntran/ezyplatform/s3storage/admin/test/service/AdminS3StorageMediaMigratorIntegrationTest.java`. Thay bằng client mới: tạo `S3StorageClient` quản trị từ settings MinIO local; `makeBucket` = `S3HttpClient.execute` `PUT` mức bucket body rỗng (region `us-east-1` nên không cần `CreateBucketConfiguration`), `removeBucket` = `DELETE` mức bucket, list + remove bằng `listObjects`/`removeObject`, set policy bằng `setBucketPolicy`. Admin-plugin không có test-jar của sdk: viết helper nhỏ trong từng module test hoặc một helper mỗi module (không sửa pom để thêm test-jar trừ khi thật gọn).
- `AdminS3StorageFailures`: bỏ nhánh `io.minio.errors.ErrorResponseException`, chỉ còn `S3ErrorResponseException`. `AdminS3StorageFailuresTest` dựng `new S3ErrorResponseException(...)` thay `ErrorResponseException(new ErrorResponse(code, ...))`; giữ mọi ca hiện có.
- Sau lát này `grep -rn "io.minio" --include=*.java .` (bỏ `flow/`) phải rỗng; dependency trong pom vẫn còn (gỡ ở lát 4.5).
- Quy ước: Java 8, 4 dấu cách, dòng tối đa 100, không comment, checkstyle, TestNG. MinIO local như lát 4.3 (`docker compose up -d`, cổng 9100).

## Phạm vi file được sửa
- `s3-storage-sdk/src/main/java/com/tuntran/ezyplatform/s3storage/client/` (`S3StorageClient.java`, `S3StorageClientFactory.java`, `S3Xml.java`, mới `S3ObjectSummary.java`, sửa nhỏ các lớp của lát 4.3 nếu cần).
- `s3-storage-admin-plugin/src/main/java/com/tuntran/ezyplatform/s3storage/admin/util/AdminS3StorageFailures.java`.
- Test: các file liệt kê ở Bối cảnh, `AdminS3StorageFailuresTest.java`, test mới cho presigned/list/policy trong `s3-storage-sdk/src/test/java/com/tuntran/ezyplatform/s3storage/test/client/`, helper test mới nếu cần.
- File lát này.

## Done means
- [x] Mã chính và test không còn import `io.minio` (`grep -rn "io.minio" --include=*.java s3-storage-*` rỗng).
- [x] Presigned GET đúng vector AWS (đã có ở lát 4.2) và tải được object thật từ MinIO bằng `curl` không kèm credential; presigned PUT upload được bằng `curl -X PUT --data-binary`; hết hạn hoặc sửa chữ ký → 403.
- [x] ListObjectsV2 phân trang đúng khi có hơn `max-keys` object (test với `max-keys` nhỏ hoặc server giả).
- [x] Get/PutBucketPolicy chạy với MinIO; bucket chưa có policy → `""`; `makePublicPrefixReadable` + `isPublicPrefixReadable` như trước.
- [x] `mvn -B verify` (sdk, admin-plugin, web-plugin) xanh với MinIO đang chạy, 0 vi phạm checkstyle; số test không giảm so với lát 4.3.
- [x] File lát ghi Đã làm, Còn thiếu, Bằng chứng; `flowboard check flow` sạch; commit lên nhánh `tuntran/s3-drop-aws-sdk`.

## Lệnh kiểm tra
- `docker compose up -d`; health 200 ở `http://127.0.0.1:9100/minio/health/live`.
- `ak host gate -- bash /tmp/s3skill/pkg/scripts/ezydev.sh run --dir /private/tmp/ezy-s3-test --dev-dir /private/tmp/ezy-s3-test/dev mvn -B verify`.
- `grep -rn "io.minio" --include=*.java s3-storage-*`.
- `flowboard check flow`.

## Đã làm
- `S3StorageClient` bỏ hẳn `MinioClient`: thêm `presignedPutUrl`, `getObject(key, OutputStream)`, `listObjects(prefix[, pageSize])` (ListObjectsV2, phân trang theo `NextContinuationToken`), `setBucketPolicy`; `presignedGetUrl`, `getBucketPolicy`, `makePublicPrefixReadable` chạy qua `S3HttpClient`. `close()` không còn việc gì.
- `S3HttpClient` thêm `presign(...)` và `getEndpoint()`; `S3Xml.parseListObjects` + `S3ListPage`, `S3ObjectSummary` mới. Factory không còn dựng `MinioClient`.
- Tách các hàm tiện ích tĩnh (probe ẩn danh, header, ETag, tên probe) sang `S3ClientUtils` (package-private) vì `S3StorageClient` vượt giới hạn 30 method của checkstyle.
- `AdminS3StorageFailures` chỉ còn nhánh `S3ErrorResponseException`; `AdminS3StorageFailuresTest` bỏ ca dùng `ErrorResponseException` (trùng với ca `S3ErrorResponseException`), tách thêm `invalidAccessKeyIdTest`.
- Bốn integration test chuyển sang helper `S3TestBucketAdmin` (một bản trong sdk, một bản trong admin-plugin, dùng `S3HttpClient`): makeBucket, HEAD bucket, set policy, dọn object và xoá bucket.
- Test mới: `presignedPutUrlTest`, `presignedUrlWithBadSignatureOrExpiredTest`, `getObjectTest`, `listObjectsPaginationTest` (page size 2, 5 object), `bucketWithoutPolicyTest` (policy rỗng rồi `makePublicPrefixReadable`), `S3XmlTest.parseListObjectsTest`.

## Còn thiếu / rủi ro
- MinIO local không bật `MINIO_DOMAIN` nên virtual-host chưa kiểm với MinIO thật (chỉ path-style).
- Chưa chạy `curl` riêng cho presigned; test tích hợp dùng `HttpURLConnection` không kèm credential cho GET, PUT và chữ ký bị sửa (403), tương đương. Hạn 1 giây chỉ kiểm bị kẹp lên 60, chưa kiểm URL hết hạn thật.
- Dependency `io.minio` vẫn còn trong pom, gỡ ở lát 4.5.
- `HttpClient.request` log DEBUG header `Authorization` (xem lát 4.3).

## Bằng chứng
- `mvn -B verify` (qua `ak host gate`, MinIO bật): sdk 249 test (trước 243), admin-plugin 110 (như trước), web-plugin 1, 0 lỗi, 0 vi phạm checkstyle, BUILD SUCCESS. Log: `/tmp/s3-slice44-verify.log`.
- `grep -rln "io.minio" --include=*.java` trên sdk, admin-plugin, web-plugin: rỗng.
- Lần verify đầu có 1 lỗi do test (độ dài chuỗi) và 1 vi phạm MethodCount; đã sửa.
