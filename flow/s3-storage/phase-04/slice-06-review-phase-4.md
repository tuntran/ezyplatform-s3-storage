---
kind: slice
id: s3-storage.p04.s06
title: Review toàn phase 4 trước khi mở PR
status: done                # todo | doing | review | done | blocked | dropped
depends_on: [s3-storage.p04.s05]   # phải xong trước
related: []      # liên quan, không chặn
tags: [s3, review]
model: opus             # sonnet | opus | haiku (model cuối cùng của lát)
kind_of_work: review  # code | research | design | debug | data | docs | review
rework: 0                   # số lần bị review/QA trả về phải sửa
rework_cause: []            # mỗi lần rework một giá trị: context | spec | gate | model | other
escalations: []             # các lần nâng model, vd [sonnet>opus]
tasks: [task_cd7b9d6cbd48]                   # task id Orca của các worker đã làm lát này
owner: worker             # worker | bot:<tên> | chủ nhân
updated: 2026-12-14
---

## Tóm tắt
Review độc lập toàn bộ thay đổi của phase 4 (từ `0d91192` đến đầu nhánh `tuntran/s3-drop-aws-sdk`): đúng chuẩn SigV4 và S3, giữ hợp đồng công khai, xử lý lỗi, bảo mật, build và bundle. Ghi phát hiện theo mức độ; lỗi Critical/Major trả về lát tương ứng.

## Bối cảnh
- Mục tiêu phase: bỏ MinIO Java SDK (thư viện S3 duy nhất trước đây), gọi S3 qua ezyhttp `HttpClient` 1.6.7 với SigV4 tự ký, kể cả presigned; Java 8; không sửa core; một client chạy được với MinIO, AWS, Wasabi, path-style và virtual-host; phát hành 1.0.1. Góp ý gốc từ EzyPlatform: thư viện S3 nặng, dễ xung đột.
- Thiết kế và quyết định: `flow/s3-storage/phase-04/context/thiet-ke-client-s3.md`. Các lát đã làm: `phase-04/slice-02` đến `slice-05` (đọc Đã làm, Còn thiếu của từng lát).
- Điểm cần soi kỹ:
  - Ký: canonical URI không chuẩn hoá và không mã hoá hai lần; query sắp đúng, tham số rỗng; header ký khớp header thật gửi đi (JDK tự thêm `Host` có cổng khi không mặc định); `x-amz-content-sha256` khớp body (file băm và stream cùng nội dung); presigned dùng `UNSIGNED-PAYLOAD`, hạn kẹp đúng.
  - Endpoint: path-style, virtual-host, base path trong endpoint, bucket có dấu chấm qua https, `s3.amazonaws.com` theo region, region rỗng dò bằng GetBucketLocation và cache an toàn luồng.
  - ezyhttp: không có body nhị phân nào đi qua `HttpClient.request` (serializer `toString()`); CopyObject có độ dài 0; header response đọc không phân biệt hoa thường; HEAD lỗi map đúng mã; `200` có `<Error>` khi copy.
  - Hợp đồng: method công khai của `S3StorageClient`, `S3StorageClientFactory` giữ tên và ngữ nghĩa (mục 3.2 thiết kế); thông điệp `bucket not found: ...` không cause; `AdminS3StorageFailures` phân loại như trước (credentials, access denied, not supported, bucket not found, unreachable).
  - Bảo mật: parse XML tắt DTD/XXE; không log secret (kiểm log DEBUG của `HttpClient.request` chỉ có `Authorization` không chứa secret); không commit bí mật; bundle không có jar nền tảng hay ezyhttp.
  - Build: không còn MinIO và phụ thuộc trong pom và zip; `ezyhttp-client` provided; phiên bản 1.0.1; tài liệu khớp.
- Dùng skill `ak-code-review` hoặc `/code-review` nếu có; chạy lại test cần thiết thay vì tin báo cáo.

## Phạm vi file được sửa
- Chỉ file lát này và file báo cáo review trong `flow/s3-storage/bang-chung/` (ví dụ `261211-phase4-review.md`). Không sửa code; lỗi thì ghi và trả lát.
- Điều phối viên (2026-12-14) cho phép tự sửa lỗi nhỏ và rõ kèm test; lát này chỉ thêm một test tích hợp.

## Done means
- [x] Báo cáo review liệt kê phát hiện theo Critical, Major, Minor, có file:dòng và cách tái hiện.
- [x] Tự chạy lại `mvn -B verify` (với MinIO) và kiểm bundle (kích thước, không còn jar MinIO); ghi kết quả.
- [x] Không còn Critical/Major chưa xử lý, hoặc đã trả về lát tương ứng (tăng `rework` của lát đó).
- [x] File lát ghi Đã làm, Còn thiếu, Bằng chứng; `flowboard check flow` sạch; commit lên nhánh `tuntran/s3-drop-aws-sdk`.

## Lệnh kiểm tra
- `git diff 0d91192...HEAD --stat`, `git diff 0d91192...HEAD -- s3-storage-*`.
- `ak host gate -- bash /tmp/s3skill/pkg/scripts/ezydev.sh run --dir /private/tmp/ezy-s3-test --dev-dir /private/tmp/ezy-s3-test/dev mvn -B verify`.
- `unzip -l marketplace/s3-storage-1.0.1.zip`.
- `flowboard check flow`.

## Đã làm
- Review `git diff main...HEAD` (mã sdk, admin, pom, bundle) đối chiếu source `ezyhttp-client` 1.6.7: ký SigV4, URI encoding, presigned, path-style/virtual-host, lỗi XML và mã HTTP, stream, timeout, log, Java 8, thread-safety, tương thích cấu hình 1.0.0, ezyhttp có trong `lib` của EzyPlatform. Báo cáo: `flow/s3-storage/bang-chung/261214-phase4-review.md`.
- Không có Critical/Major. Bổ sung `S3StorageClientIntegrationTest.specialCharacterKeyTest` (key có dấu cách, `+`, unicode, ký tự phụ: put file, stat, presigned GET/PUT, GetObject, copy, list, delete trên MinIO).
- Chạy lại `mvn -B verify` với MinIO, mở PR vào `main`.

## Còn thiếu / rủi ro
- Năm điểm Minor không chặn (region dò lỗi nhớ `us-east-1`, upload lớn bị từ chối sớm báo IOException, GET theo redirect, host AWS theo region cấu hình, URL công khai bucket có dấu chấm có từ trước); chi tiết trong báo cáo.
- Chưa thử AWS, Wasabi, R2 thật; chưa kiểm presigned hết hạn thật; không multipart (tối đa 5 GiB).
- Bundle không build lại vì lát này chỉ đổi test; `marketplace/s3-storage-1.0.1.zip` vẫn là bản của lát 4.5. Chưa tạo tag v1.0.1, chưa đăng chợ.

## Bằng chứng
- `mvn -B verify`: sdk 250 (thêm 1), admin-plugin 110, web-plugin 1, 0 lỗi, 0 skip, 0 vi phạm checkstyle, BUILD SUCCESS (log `/tmp/s3-slice46-verify.log`); `specialCharacterKeyTest` PASS.
- Bundle 1.0.1: 283 609 byte (1.0.0: 19 518 102 byte), 31 mục, không jar MinIO hay ezyhttp (`unzip -l`).
- Báo cáo review `flow/s3-storage/bang-chung/261214-phase4-review.md`, PR (link trong mô tả task Orca).
