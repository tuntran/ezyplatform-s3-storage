---
kind: slice
id: s3-storage.p06.s02
title: Chạy e2e với R2 thật
status: done                # todo | doing | review | done | blocked | dropped
depends_on: [s3-storage.p06.s01]   # phải xong trước
related: []      # liên quan, không chặn
tags: []
model: sonnet             # sonnet | opus | haiku (model cuối cùng của lát)
kind_of_work: data  # code | research | design | debug | data | docs | review | qa
rework: 0                   # số lần bị review/QA trả về phải sửa
rework_cause: []            # mỗi lần rework một giá trị: context | spec | gate | model | other
escalations: []             # các lần nâng model, vd [sonnet>opus]
tasks: [task_1cfa6fd8344a, task_c76690c7e69c]  # task id Orca của các worker đã làm lát này
owner: chủ nhân             # worker | bot:<tên> | chủ nhân
updated: 2026-12-16
---

## Tóm tắt
Chạy `scripts/e2e-external.sh --profile r2` với bucket và key R2 của chủ nhân, ghi bằng chứng đã che, và chốt hành vi thật của R2 với bucket policy. Đã chạy ngày 16/12/2026, đạt.

## Bối cảnh
- Bộ chạy và các chốt an toàn: lát 6.1. Đọc "Đã làm" của lát đó trước khi chạy.
- Token R2 mở được mọi bucket của tài khoản, nên script chỉ chạy với bucket `s3-storage-plugin-e2e` và dừng trước request đầu tiên nếu tên khác. Không gọi ListBuckets, CreateBucket, DeleteBucket. Bước policy gửi `GET ?policy` rồi `PUT ?policy` (statement chỉ cho `bucket/<tiền-tố-lần-chạy>/public/*`); nếu R2 nhận thì bộ test tự khôi phục policy gốc.
- Không ghi account ID, key, secret hay URL ký vào repo, PR hay bằng chứng (repo công khai).

## Done means
- [x] Bucket `s3-storage-plugin-e2e` đã có trên R2; file env 600 ngoài repo.
- [x] Offline: `--check-only` đạt.
- [x] Chạy thật: `SUMMARY fail=0`, mọi bước PASS hoặc SKIP có lý do; còn lại 0 khoá dưới tiền tố lần chạy (R2 dashboard hoặc dòng `cleanup` trong báo cáo).
- [x] Ghi vào lát này phản hồi thật của R2 với `GET/PUT ?policy` (mã trạng thái và mã lỗi, không ghi ID tài khoản) và kết luận plugin có báo rõ không.
- [x] Nếu phải sửa code plugin: dừng và hỏi chủ nhân số phiên bản; tag `v1.0.1` đã ở `d4ad0e4`, không dời.

## Đã làm
Ngày 16/12/2026, worker rà lại chốt trước khi dùng key và chưa chạm vào file key:
- Rà `scripts/e2e-external.sh`, `GuardedS3HttpClient`, `S3ExternalE2EConfig`, cleanup, báo cáo che secret và bước policy. Phát hiện một chốt hở: request presigned đi bằng `HttpURLConnection` nên không qua `GuardedS3HttpClient`. Đã thêm `requireRunUrl` trong `S3ExternalEndpointE2ETest`: URL phải nằm dưới `/s3-storage-plugin-e2e/<tiền-tố-lần-chạy>/` mới được gửi.
- Chạy lại với MinIO local (profile custom, thông tin truyền bằng biến môi trường): `SUMMARY pass=11 fail=0 skip=4`, Maven 9 test xanh, 16 khoá ghi, 16 xoá, còn lại 0. Không phải bằng chứng R2.
- `S3ExternalE2ESafetyTest` 8 test offline xanh.
- Chưa chạy `--check-only` và chưa chạy thật với R2: hook bảo vệ file nhạy cảm chặn việc đọc file key và đòi người dùng duyệt; worker không có kênh đó. Coordinator quyết định chủ nhân tự chạy script trong Terminal.


Chạy thật ngày 16/12/2026 (worker, file env 600 ngoài repo, chủ nhân duyệt qua hook): `--check-only` đạt; chạy thật `SUMMARY pass=10 fail=0 skip=4`, Maven 9 test xanh, thoát 0. Tiền tố lần chạy `e2e-261216115712-03074003`.

Kết quả từng mục (profile r2, region `auto`, path-style, lớp client `S3StorageClient` và test, không qua giao diện hay trang admin):
| Mục | Kết quả |
|---|---|
| Kiểm tra kết nối (HEAD bucket, ghi và xoá object thăm dò) | Đạt |
| Upload, tải về so nội dung (65543 byte), xoá | Đạt |
| Liệt kê có phân trang (5 object, trang 2) | Đạt |
| Khoá ký tự đặc biệt (khoảng trắng, `+ ( ) ~ = & ' ! * @ $ , ;`, tiếng Việt, `%41`): put, get, copy, list, presigned get/put, xoá | Đạt |
| Presigned URL dùng được (200), sửa chữ ký bị 403, presigned PUT 200 | Đạt |
| Presigned hết hạn thật (URL 60 giây, 403 sau 66 giây) | Đạt |
| Sai secret bị từ chối | Đạt: 403 `AccessDenied`, lỗi không lộ secret |
| Bucket policy | Đạt (cách xử lý), xem dưới |
| `private/` không đọc được công khai | Đạt: `privateReadable=false`, `publicReadable=false` |
| Dọn dẹp | Đạt: ghi 16 khoá, xoá 16, còn lại 0 dưới tiền tố |
| Chốt guard | Đạt: mọi request trong bucket và tiền tố; chỉ có HEAD bucket, list theo tiền tố, `GET ?policy`, và PUT/GET/HEAD/DELETE object; không ListBuckets, CreateBucket, DeleteBucket |
| Bỏ qua (không tính đạt) | `missing-bucket-connection` (cần bucket thứ hai), `bucket-without-policy` (tạo/xoá bucket), `whole-bucket-policy-exposes-private` (ghi policy cả bucket), `platform-e2e-verify-sh` (chỉ MinIO và EzyPlatform local) |

Phản hồi thật của R2 với bucket policy: `GET ?policy` trả HTTP 501, mã lỗi `NotImplemented`. Plugin gọi `GET ?policy` trước nên không bao giờ gửi `PUT ?policy` (`PUT bucket?policy` = 0 trong thống kê request); bộ test không tự gửi PUT riêng nên phản hồi thật với `PUT ?policy` chưa đo, và không có policy nào được ghi lên bucket (không cần khôi phục). Plugin báo ra đúng: lỗi nêu policy với trạng thái `NotImplemented`, trạng thái đọc ẩn danh là không đọc được. Ở lớp admin, ánh xạ `NotImplemented` sang `notSupported` và `NOT_READABLE` chỉ được kiểm bằng server giả (`AdminS3StorageBucketPolicyRefusedTest`, lát 6.1), chưa kiểm với R2 thật qua `AdminS3StorageSettingControllerService` hay giao diện. Không có lỗi ở `src/main`.

Quét rò rỉ: so khớp ba giá trị nhạy cảm (account ID, access key ID, secret) với toàn cây repo (kể cả `target/` và file bằng chứng) và thư mục tạm của script: 0 file chứa. Không ghi đường dẫn file key vào repo. File key và bucket giữ nguyên.

Chỗ tài liệu cần sửa theo kết quả (chưa sửa, thuộc lát 6.3): R2 đã thử và đạt ở lớp client; R2 không hỗ trợ bucket policy (`GET ?policy` 501), nên nút "Mở quyền đọc public/" không dùng được trên R2, cần tên miền tuỳ chỉnh hoặc `r2.dev` kèm "Public base URL". Các dòng "chưa thử/not tested" và câu "R2 có thể không hỗ trợ" cần đổi thành khẳng định.

## Còn thiếu / rủi ro
- Tên biến cần có (profile r2): `R2_ACCOUNT_ID`, `R2_BUCKET` (đúng `s3-storage-plugin-e2e`), `R2_ACCESS_KEY_ID`, `R2_SECRET_ACCESS_KEY`. Có thể để trong file KEY=VALUE hoặc biến môi trường; không truyền qua tham số dòng lệnh.
- Maven cần JDK 8 và `EZYPLATFORM_HOME`. Lát 6.1 chạy bằng script bọc `/tmp/p06-mvn.sh` (nếu mất thì tạo lại): `JAVA_HOME=$HOME/ezyplatform/jdk/Contents/Home`, `EZYPLATFORM_HOME=/private/tmp/ezy-s3-test/ezyplatform`, rồi `exec /private/tmp/ezy-s3-test/dev/maven/bin/mvn "$@"`. `ezydev.sh run` không chạy được vì bản test thiếu `cli.sh`. Nếu máy có `mvn` và JDK 8 sẵn thì không cần `E2E_MVN_CMD`.
- Token hết hạn 17/12/2026.

Lệnh cần chạy, từ gốc repo (đường dẫn file env do chủ nhân chỉ):
```
scripts/e2e-external.sh --profile r2 --env-file <file-env> --check-only
E2E_MVN_CMD=/tmp/p06-mvn.sh ak host gate -- scripts/e2e-external.sh --profile r2 --env-file <file-env> --evidence flow/s3-storage/bang-chung/<yymmdd>-p06-s02-e2e-r2.txt
```
Thoát 0 là đạt; 1 là có bước FAIL; 2 là thiếu biến hoặc bucket sai (chưa gửi request nào).

## Bằng chứng
- file `flow/s3-storage/bang-chung/261216-p06-s02-e2e-r2.txt` (đã che), commit, PR #14.
