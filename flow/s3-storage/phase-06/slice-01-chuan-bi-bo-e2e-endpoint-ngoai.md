---
kind: slice
id: s3-storage.p06.s01
title: Chuẩn bị bộ e2e cho endpoint ngoài
status: review                # todo | doing | review | done | blocked | dropped
depends_on: []   # phải xong trước
related: []      # liên quan, không chặn
tags: []
model: sonnet             # sonnet | opus | haiku (model cuối cùng của lát)
kind_of_work: code  # code | research | design | debug | data | docs | review | qa
rework: 0                   # số lần bị review/QA trả về phải sửa
rework_cause: []            # mỗi lần rework một giá trị: context | spec | gate | model | other
escalations: []             # các lần nâng model, vd [sonnet>opus]
tasks: [task_5f3b4c48d8b9]
owner: worker             # worker | bot:<tên> | chủ nhân
updated: 2026-12-16
---

## Tóm tắt
Làm sẵn bộ e2e chạy được với endpoint S3 ngoài (Cloudflare R2) mà không cần key và không gọi R2 thật. Bộ này gồm một script, một bộ test Java dùng một bucket riêng và một tiền tố riêng cho mỗi lần chạy, các chốt an toàn, và test cho trường hợp server từ chối bucket policy. Đã chạy thử đường này với MinIO local và đạt; chưa phải bằng chứng cho R2. Plugin xử lý đúng khi server từ chối policy, không phát hiện lỗi ở `src/main`.

## Bối cảnh
Tóm tắt bước đọc (kết quả đọc thô nằm ở subagent Explore):
- `scripts/e2e-verify.sh` (1047 dòng) là e2e mức nền tảng: cần EzyPlatform test ở `/private/tmp/ezy-s3-test`, gọi API admin/web, và dùng `docker exec mc` cho các bước chỉ có ở MinIO (`minio_stat`, `minio_mc`, đổi policy bằng `mc anonymous set download`, dừng/khởi động container ở bước retry). Nó không tạo hay xoá bucket, không có `set -x`, đã che query của presigned URL qua `safe_url`. Bằng chứng chỉ in ra stdout.
- `docker-compose.yml`: một service MinIO (`s3-storage-minio`, API 9100, console 9101), không tạo bucket.
- `S3StorageClientIntegrationTest` (module `s3-storage-sdk`) đọc `S3_STORAGE_TEST_ENDPOINT`, `MINIO_ROOT_USER`, `MINIO_ROOT_PASSWORD`, tự skip khi MinIO không sống, tự tạo và xoá bucket ngẫu nhiên. Các test HTTP giả hiện có chỉ nằm ở `S3HttpClientTest` (`com.sun.net.httpserver`).
- Client S3 là `S3StorageClient` trên `S3HttpClient` (ezyhttp, tự ký SigV4). Plugin quyết định "public đọc được" bằng thăm dò thật (ghi một object thăm dò, GET ẩn danh, xoá), không đọc nội dung policy; `AdminS3StorageSettingControllerService.checkPublicRead` trả `PRIVATE_EXPOSED` nếu prefix `private/` đọc được ẩn danh, `READABLE` nếu `public/` đọc được, còn lại `NOT_READABLE`. Lỗi `NotImplemented` được map sang `notSupported`, `AccessDenied` sang `accessDenied` (`AdminS3StorageFailures`).
- Khoá object do plugin dựng: `{prefix}/{public|private}/{thư mục}/{phiên bản}/{tên file}`, `prefix` lấy từ cài đặt nên đặt tiền tố riêng cho mỗi lần chạy là đủ để mọi khoá nằm trong tiền tố đó.
- Tra tài liệu R2 hiện hành (xem Đã làm).

Quyết định thiết kế: e2e endpoint ngoài chạy ở mức client plugin (`S3StorageClient`) và dịch vụ cài đặt admin, không chạy `e2e-verify.sh` (nó phụ thuộc MinIO và một EzyPlatform cục bộ). Các bước MinIO-only được ghi là SKIP có lý do, không tính là đạt.

## Done means
- [x] Mặc định vẫn là MinIO: `scripts/e2e-verify.sh` và `docker-compose.yml` không đổi.
- [x] Chế độ endpoint ngoài bật tường minh bằng `scripts/e2e-external.sh --profile r2|custom`; thiếu biến thì dừng và chỉ nêu tên biến.
- [x] Không in key, secret, account ID, chữ ký, presigned URL; không truyền secret qua tham số; không `set -x`.
- [x] Chốt: bucket phải đúng `s3-storage-plugin-e2e`, kiểm trước request đầu tiên.
- [x] Chỉ ghi và xoá trong tiền tố riêng của lần chạy; dọn bằng danh sách khoá đã ghi nhận, kể cả khi test lỗi giữa chừng; không quét bucket để xoá.
- [x] Kiểm tra: kết nối; upload, tải về so nội dung, xoá; liệt kê phân trang; khoá ký tự đặc biệt; presigned dùng được và hết hạn thật; sai secret báo lỗi; bước policy.
- [x] Test cho server từ chối policy (501, 403, nhận nhưng bỏ qua, mở bằng cách khác) với HTTP server giả.
- [x] `mvn verify` xanh; chạy thử endpoint ngoài với MinIO local; đã đặt object lạ và nó còn nguyên.
- [x] grep log và bằng chứng không có giá trị secret của lần chạy thử.
- [ ] Merge PR (chủ nhân).

## Đã làm
Mã mới (chỉ `scripts/`, `src/test`, `flow/`, một dòng `.gitignore`; không đụng `src/main`, README, docs, marketplace, workflow, pom, tag):
- `scripts/e2e-external.sh`: nhận `--profile r2|custom`, `--env-file`, `--evidence`, `--check-only`. Đọc file dạng KEY=VALUE bằng awk (không `source`, không thực thi), kiểm đủ biến và bucket trước khi chạy Maven, chạy `S3ExternalEndpointE2ETest` qua `E2E_MVN_CMD` (mặc định `mvn`), giữ log Maven thô trong thư mục tạm chế độ 700 rồi xoá, chỉ in và ghi file bằng chứng bản đã che (giá trị trong file hoặc biến môi trường, `X-Amz-Signature`, `X-Amz-Credential`, host `*.r2.cloudflarestorage.com`). Thoát 0 khi `fail=0`.
- `scripts/e2e-external.env.example`: file mẫu, không có giá trị thật. `.gitignore` thêm `scripts/*.env`.
- `s3-storage-sdk/src/test/.../test/client/remote/`: `S3ExternalE2EConfig` (profile r2: endpoint `https://<R2_ACCOUNT_ID>.r2.cloudflarestorage.com`, region `auto`, path-style; profile custom cho MinIO hay S3 khác), `GuardedS3HttpClient` (chặn mọi request ngoài bucket và ngoài tiền tố lần chạy, ghi nhận khoá đã ghi), `S3ExternalE2ECleanup`, `S3ExternalE2EReport` (che giá trị trước khi ghi), `S3ExternalEndpointE2ETest` (9 test, tự skip khi không đặt `S3_E2E_PROFILE`), `S3ExternalE2ESafetyTest` (8 test offline), `FakeS3Server`.
- `s3-storage-admin-plugin/src/test/...`: `AdminS3StorageBucketPolicyRefusedTest` (7 test) và `support/FakeS3Server`.

Rà request ra ngoài bucket (chốt 3). Mọi `S3Request` trong `src/main` chỉ có ở `S3StorageClient` và `S3HttpClient`, và đều nằm trong bucket đã cấu hình: PUT, GET, HEAD, DELETE trên khoá; HEAD bucket (kiểm tra kết nối, sau đó ghi và xoá một object thăm dò trong tiền tố cài đặt); `GET ?list-type=2&prefix=...`; `GET/PUT ?policy`; `GET ?location` (chỉ khi region để trống, R2 dùng `auto` nên không gửi). Không có ListBuckets, CreateBucket, DeleteBucket, `bucketExists` nào trong `src/main`. Các chỗ gọi client (kiểm tra kết nối ở trang cài đặt, chuyển dữ liệu `AdminS3StorageMigrationService`, thử lại nền, `S3StorageMediaVisibilityService.syncVisibility` copy giữa `public/` và `private/` cùng tiền tố, upload/download web) đều qua `S3StorageClient`. Hai điểm cần biết: (1) bucket policy là cấu hình cấp bucket, không thể nằm trong tiền tố riêng; statement gửi lên chỉ cho `bucket/<tiền-tố-lần-chạy>/public/*`; (2) thăm dò đọc ẩn danh đi tới `publicBaseUrl` nếu có (khác máy chủ), e2e để trống nên chỉ đi tới endpoint của bucket. Bộ test chặn bằng `GuardedS3HttpClient` nên các điều này được thi hành bằng code, không chỉ bằng đọc.

Bước bucket policy ở chế độ ngoài, gửi gì: `GET ?policy`, rồi (do plugin tự làm trong `makePublicPrefixReadable`) `PUT ?policy` gộp chính policy hiện có với một statement `S3StoragePublicRead` cho `bucket/<tiền-tố-lần-chạy>/public/*` (hành động đọc object). Policy gốc lưu ở `s3-storage-sdk/target/e2e-external/original-policy-<tiền-tố>.json` (chế độ 600). Nếu server nhận, bộ test thăm dò đọc ẩn danh của `public/` và `private/` (khoá thăm dò nằm trong tiền tố lần chạy), khẳng định `private/` không đọc được, rồi khôi phục: PUT lại policy gốc, hoặc `DELETE ?policy` nếu bucket vốn không có policy, và so sánh lại. Nếu khôi phục lỗi, test FAIL và nêu đường dẫn file policy gốc. Cách khôi phục tay nếu cần: PUT nội dung file đó lên bucket, hoặc xoá policy nếu file rỗng.

Bucket policy trên R2 (đọc ngày 16/12/2026):
- https://developers.cloudflare.com/r2/api/s3/api/ (trang sửa lần cuối 10/11/2026): `GetBucketPolicy`, `PutBucketPolicy`, `GetBucketAcl`, `PutBucketAcl` nằm trong bảng "Unimplemented bucket-level operations", đánh ❌; ACL trên `PutObject`/`CopyObject` (`x-amz-acl`) cũng ❌. `HeadBucket`, `ListObjectsV2`, `DeleteObjects`, `CopyObject` có hỗ trợ.
- https://developers.cloudflare.com/r2/api/s3/presigned-urls/: presigned hỗ trợ GET, HEAD, PUT, DELETE, thời hạn 1 giây đến 7 ngày, chỉ dùng được với tên miền API S3 `<ACCOUNT_ID>.r2.cloudflarestorage.com`, không dùng với tên miền tuỳ chỉnh. Region `auto` (rỗng hoặc `us-east-1` được coi là `auto`).
- https://developers.cloudflare.com/r2/buckets/public-buckets/: bucket mặc định không công khai; mở đọc công khai bằng tên miền tuỳ chỉnh hoặc tên miền `r2.dev` (giới hạn tốc độ, dùng cho phát triển), không dùng bucket policy.
- Kết luận: trên R2, bước "Mở quyền đọc public/" của plugin sẽ bị từ chối; không phải lỗi của plugin. Muốn file public chạy được với R2, người dùng bật tên miền tuỳ chỉnh (hoặc `r2.dev`) cho bucket và điền "Public base URL" trong cài đặt. Lưu ý `r2.dev` và tên miền tuỳ chỉnh mở cả bucket, không theo tiền tố; plugin sẽ báo `PRIVATE_EXPOSED` nếu `private/` đọc được qua đó (đã test với server giả). Phản hồi thật của R2 (501 hay 403, mã lỗi gì) chưa biết, đo ở lát 6.2.

Plugin có đạt không (test với server giả, `AdminS3StorageBucketPolicyRefusedTest`, 7 test xanh):
- Policy trả 501 NotImplemented: `makePublicReadable` ném lỗi `reason=notSupported detail=NotImplemented`, không lưu policy, trạng thái sau đó là `NOT_READABLE` (không báo ổn).
- Policy trả 403 AccessDenied: `reason=accessDenied`, trạng thái `NOT_READABLE`.
- Server nhận policy nhưng bỏ qua: `makePublicReadable` trả `NOT_READABLE`, không phải `READABLE`.
- Server nhận và tuân thủ: `READABLE`, statement chỉ cho `site/public/*`.
- Policy bị từ chối nhưng bucket mở bằng cách khác: cả bucket đọc được thì `PRIVATE_EXPOSED`; chỉ `public/` đọc được thì `READABLE` (đúng thực tế); `enable()` bị chặn bằng `privateExposed` khi `private/` đọc được.
- Mọi ca không để lại object thăm dò. Kết luận: plugin đạt ở các ca này, không có lỗi `src/main` để báo. Chưa kiểm câu chữ trên giao diện trình duyệt (không nằm trong lát này).

Chạy thử với MinIO local (không phải bằng chứng R2): bucket `s3-storage-plugin-e2e` tạo sẵn trong MinIO của `docker-compose.yml`, region `auto`, path-style, profile `custom`; đặt trước hai object lạ (`foreign/keep.txt`, `e2e-neighbour/n.txt`). Lần 1 dùng tài khoản gốc mặc định, lần 2 dùng một user MinIO tạm với secret ngẫu nhiên (đã xoá sau đó) để grep rò rỉ. Cả hai: `SUMMARY pass=11 fail=0 skip=4`, Maven 9 test xanh, `HEAD/PUT/GET/DELETE` chỉ trong tiền tố lần chạy (16 khoá ghi nhận, 16 xoá, còn lại 0). Sau lần chạy: hai object lạ còn nguyên và nội dung đúng, bucket không còn policy (vốn không có, bước policy MinIO nhận rồi khôi phục bằng `DELETE ?policy`). Grep giá trị secret và access key ngẫu nhiên trong repo, `target/`, log và đầu ra của lần chạy: 0 file. Thử với một "mvn giả" in ra secret, host `r2.cloudflarestorage.com` và `X-Amz-Signature`: đầu ra của script đã che cả ba. Ba ca offline: bucket sai (`stopped before any request`, thoát 2), thiếu biến (chỉ nêu tên), `--check-only`. Bước expiry: URL 60 giây bị từ chối 403 sau 66 giây.

Kiểm tra: `mvn -B verify` (qua `ak host gate`, có MinIO đang chạy): sdk 268 test (10 skip: lớp e2e endpoint ngoài khi không đặt `S3_E2E_PROFILE`), admin 117, web 1, BUILD SUCCESS. Test mới: 8 test an toàn offline + 7 test policy admin; trước lát sdk 250, admin 110.

## Còn thiếu / rủi ro
- Chưa có bằng chứng R2 thật, việc của lát 6.2. Không có key nào được mở hay đọc ở lát này.
- `e2e-verify.sh` (e2e nền tảng, 64/64 ở phase 4) không sửa nên hành vi mặc định không đổi, nhưng chưa chạy lại lần này: môi trường test `/private/tmp/ezy-s3-test` đã bị dọn một phần (thiếu `cli.sh`, JDK của nó thiếu `jre/lib/jvm.cfg`) nên không chạy được nền tảng; cần dựng lại theo `task.md` nếu muốn chạy lại.
- Chưa có e2e mức nền tảng (upload qua web, trang cài đặt, chuyển dữ liệu) cho endpoint ngoài; bộ này kiểm lớp client và dịch vụ cài đặt, đủ cho câu hỏi "plugin nói chuyện đúng với R2". Nếu chủ nhân muốn thêm, cần một bản EzyPlatform test cấu hình trỏ vào R2.
- Phản hồi thật của R2 với `GET/PUT ?policy` chưa biết; nếu R2 trả mã lạ (ví dụ 404 cho `GET ?policy`) plugin vẫn báo lỗi chung `s3Error` hoặc xử lý như bucket chưa có policy; lát 6.2 ghi lại.
- Test presigned hết hạn chờ 66 giây, cả lần chạy khoảng 1,5 đến 2,5 phút.
- Mỗi lần chạy ghi khoảng 16 khoá nhỏ và xoá hết; nếu tiến trình bị kill cứng (SIGKILL) thì khoá còn lại nằm dưới tiền tố `e2e-<ngày giờ>-<mã>/` trong bucket, xoá tay theo tiền tố đó.

## Bằng chứng
- `flow/s3-storage/bang-chung/261216-p06-s01-e2e-endpoint-ngoai-minio.txt` (profile custom trên MinIO, không phải R2).
- `mvn -B verify` BUILD SUCCESS: sdk 268 (10 skip), admin 117, web 1.
- PR: https://github.com/tuntran/ezyplatform-s3-storage/pull/14 (check `verify` xanh).
