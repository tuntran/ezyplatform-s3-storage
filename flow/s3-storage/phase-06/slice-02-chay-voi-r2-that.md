---
kind: slice
id: s3-storage.p06.s02
title: Chạy e2e với R2 thật
status: doing               # todo | doing | review | done | blocked | dropped
depends_on: [s3-storage.p06.s01]   # phải xong trước
related: []      # liên quan, không chặn
tags: []
model: sonnet             # sonnet | opus | haiku (model cuối cùng của lát)
kind_of_work: data  # code | research | design | debug | data | docs | review | qa
rework: 0                   # số lần bị review/QA trả về phải sửa
rework_cause: []            # mỗi lần rework một giá trị: context | spec | gate | model | other
escalations: []             # các lần nâng model, vd [sonnet>opus]
tasks: [task_1cfa6fd8344a]  # task id Orca của các worker đã làm lát này
owner: chủ nhân             # worker | bot:<tên> | chủ nhân
updated: 2026-12-16
---

## Tóm tắt
Chạy `scripts/e2e-external.sh --profile r2` với bucket và key R2 của chủ nhân, ghi bằng chứng đã che, và chốt hành vi thật của R2 với bucket policy. Chờ chủ nhân (bucket và key); một worker khác chạy.

## Bối cảnh
- Bộ chạy và các chốt an toàn: lát 6.1. Đọc "Đã làm" của lát đó trước khi chạy.
- Token R2 mở được mọi bucket của tài khoản, nên script chỉ chạy với bucket `s3-storage-plugin-e2e` và dừng trước request đầu tiên nếu tên khác. Không gọi ListBuckets, CreateBucket, DeleteBucket. Bước policy gửi `GET ?policy` rồi `PUT ?policy` (statement chỉ cho `bucket/<tiền-tố-lần-chạy>/public/*`); nếu R2 nhận thì bộ test tự khôi phục policy gốc.
- Không ghi account ID, key, secret hay URL ký vào repo, PR hay bằng chứng (repo công khai).

## Done means
- [ ] Bucket `s3-storage-plugin-e2e` đã có trên R2; file env 600 ngoài repo.
- [ ] Offline: `--check-only` đạt.
- [ ] Chạy thật: `SUMMARY fail=0`, mọi bước PASS hoặc SKIP có lý do; còn lại 0 khoá dưới tiền tố lần chạy (R2 dashboard hoặc dòng `cleanup` trong báo cáo).
- [ ] Ghi vào lát này phản hồi thật của R2 với `GET/PUT ?policy` (mã trạng thái và mã lỗi, không ghi ID tài khoản) và kết luận plugin có báo rõ không.
- [ ] Nếu phải sửa code plugin: dừng và hỏi chủ nhân số phiên bản; tag `v1.0.1` đã ở `d4ad0e4`, không dời.

## Đã làm
Ngày 16/12/2026, worker rà lại chốt trước khi dùng key và chưa chạm vào file key:
- Rà `scripts/e2e-external.sh`, `GuardedS3HttpClient`, `S3ExternalE2EConfig`, cleanup, báo cáo che secret và bước policy. Phát hiện một chốt hở: request presigned đi bằng `HttpURLConnection` nên không qua `GuardedS3HttpClient`. Đã thêm `requireRunUrl` trong `S3ExternalEndpointE2ETest`: URL phải nằm dưới `/s3-storage-plugin-e2e/<tiền-tố-lần-chạy>/` mới được gửi.
- Chạy lại với MinIO local (profile custom, thông tin truyền bằng biến môi trường): `SUMMARY pass=11 fail=0 skip=4`, Maven 9 test xanh, 16 khoá ghi, 16 xoá, còn lại 0. Không phải bằng chứng R2.
- `S3ExternalE2ESafetyTest` 8 test offline xanh.
- Chưa chạy `--check-only` và chưa chạy thật với R2: hook bảo vệ file nhạy cảm chặn việc đọc file key và đòi người dùng duyệt; worker không có kênh đó. Coordinator quyết định chủ nhân tự chạy script trong Terminal.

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
- Chờ chủ nhân chạy; kết quả đã che sẽ ở file `flow/s3-storage/bang-chung/<yymmdd>-p06-s02-e2e-r2.txt`, commit, link PR.
