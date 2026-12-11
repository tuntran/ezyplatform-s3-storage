---
kind: slice
id: s3-storage.p01.s03
title: Upload, download, delete
status: done
depends_on: [s3-storage.p01.s02]
related: []      # liên quan, không chặn
tags: []
model: opus             # sonnet | opus | haiku
owner: worker
updated: 2026-12-10
---

## Tóm tắt
Upload (thêm, replace), download (302) và xoá media qua S3, giống luồng gốc của core.

## Done means
- Issue #1 Done means 1, 2, 3, 5 và nửa sau của 4 (replace đổi key).

## Đã làm
- Lớp trừu tượng `S3StorageMediaUpDownloader` (sdk) và hai singleton Admin/Web. Upload: ghi file tạm qua `fileUploader`, kiểm tra dung lượng đĩa, giảm dung lượng như core, PutObject kèm Content-Type và Cache-Control, tạo Media, phát `MediaUploadedEvent`/`MediaReplacedEvent`, trả JSON như core, xoá file tạm ở mọi nhánh.
- Key: `<prefix>/<public|private>/<thư-mục>/<version>/<tên>`; key lưu ở `ezy_unique_data` (`ezy_medias`, `s3_storage_object_key`).
- Public: 302 sang link công khai/CDN, 302 mang `Cache-Control: public, no-cache`, object mang `public, max-age=31536000, immutable`. Private: 302 sang link ký, `private, no-store`. Không quyền: 404 (core kiểm tra trước).
- `getMediaDetails` trả kích thước và chiều rộng/cao thật.

## Còn thiếu / rủi ro
- Upload-from-URL và nút "giảm dung lượng" thủ công vẫn do core xử lý cục bộ (đã ghi vào tài liệu).

## Bằng chứng
- `bang-chung/261210-phase2-evidence.md`, `bang-chung/261210-phase6-e2e-evidence.md`.
- Commit `3145028`, `d65d1c9`, `ba47249`.
