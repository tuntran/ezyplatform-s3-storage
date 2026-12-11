---
kind: slice
id: s3-storage.p01.s02
title: Khung plugin, MinIO, S3 client, settings
status: done
depends_on: [s3-storage.p01.s01]
related: []      # liên quan, không chặn
tags: []
model: opus             # sonnet | opus | haiku
owner: worker
updated: 2026-12-10
---

## Tóm tắt
Khung plugin (sdk + admin-plugin + web-plugin), MinIO bằng docker-compose, client S3 và dịch vụ settings có mã hoá secret.

## Done means
- Build xanh, checkstyle sạch, bundle không chứa jar của nền tảng.
- MinIO chạy cổng 9100 (API) và 9101 (console).

## Đã làm
- Xoá code demo của template; sửa `assembly.xml` loại jar nền tảng.
- `docker-compose.yml`: image `bitnamilegacy/minio:2025.7.23` (image minio chính thức không kéo được), mặc định test `minioadmin/minioadmin`, ghi đè bằng `.env` (đã gitignore).
- `io.minio:minio:8.5.17` (bytecode Java 8), loại bcprov, commons-codec/lang3, các jar annotation; giữ snappy và commons-compress (minio nạp lúc tạo client).
- Settings JSON `s3_storage_settings`; secret lưu bằng `setPasswordValue("s3_storage_secret_key")` (mã hoá), đọc bằng `getDecryptionValue`; bật/tắt ghi `ezyplatform_media_up_down_loader_name` và nhớ giá trị cũ ở `s3_storage_previous_media_up_down_loader_name`.

## Còn thiếu / rủi ro
- Không.

## Bằng chứng
- Commit `406a010`, `170b6a3`, `f9c1ccf`, `07451f0`, `d9d440a`.
