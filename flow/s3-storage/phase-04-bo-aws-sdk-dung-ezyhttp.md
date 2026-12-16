---
kind: phase
id: s3-storage.p04
title: Bỏ AWS SDK, dùng ezyhttp
status: doing               # thường để công cụ tự tính từ các lát
depends_on: [s3-storage.p03]
related: []
tags: [s3, sigv4, ezyhttp, release]
owner: chủ nhân
updated: 2026-12-14
---

## Tóm tắt
Item 216, góp ý của EzyPlatform: thư viện S3 quá nặng, dễ xung đột. Plugin thật ra dùng MinIO Java SDK (không phải AWS SDK), kéo theo okhttp, kotlin, guava... chiếm gần hết bundle 18,6 MiB. Phase này thay bằng client S3 tự ký SigV4 trên ezyhttp `HttpClient` có sẵn trong EzyPlatform, giữ nguyên hành vi plugin, ra bản 1.0.1.

## Done means
- Không còn MinIO SDK (hay AWS SDK) trong mã, pom và bundle; `ezyhttp-client` scope `provided`.
- Một client chạy được với MinIO, AWS, Wasabi; path-style và virtual-host; presigned GET đúng chuẩn.
- `mvn -B verify` xanh, e2e MinIO 64/64 PASS, bundle 1.0.1 đo và so với 19 518 102 byte của 1.0.0.
- Review Opus không còn Critical/Major.

## Đã làm
- Lát 4.1: đọc mã, thiết kế (`phase-04/context/thiet-ke-client-s3.md`), chia lát, đo bundle 1.0.0.
- Lát 4.2 đến 4.5: signer SigV4, client object, list, policy, presigned trên ezyhttp; gỡ MinIO SDK; bản 1.0.1, bundle 283 609 byte; e2e MinIO 64/64.
- Lát 4.6: review Opus không còn Critical/Major, thêm test key ký tự đặc biệt, verify xanh (sdk 250, admin 110, web 1), mở PR vào `main`.

## Còn thiếu / rủi ro
- PR #11 đã merge. Tag `v1.0.1` có trên `d4ad0e4`. Chợ đã phát hành bản 1.0.0 (cùng code với 1.0.1) ngày 15/12/2026; việc đăng 1.0.1 chuyển sang phase-06, sau khi kiểm với Cloudflare R2.
- Không làm multipart (object tối đa 5 GiB); chưa thử AWS, Wasabi thật.

## Bằng chứng
- `phase-04/slice-01-doc-va-thiet-ke.md`
