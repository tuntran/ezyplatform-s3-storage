---
kind: slice
id: s3-storage.p02.s05
title: Mở PR Closes #1 và theo dõi tới khi sẵn sàng merge
status: todo
depends_on: [s3-storage.p02.s02, s3-storage.p02.s03, s3-storage.p02.s04]
related: []      # liên quan, không chặn
tags: []
model: opus             # sonnet | opus | haiku
owner: worker
updated: 2026-12-10
---

## Tóm tắt
Mở PR từ `feat/s3-storage-plugin` vào `main`, gắn `Closes #1`, đổi label issue #1 từ "in progress" sang "in review", theo dõi checks và review tới khi sẵn sàng merge.

## Done means
- PR mở, body có bằng chứng cho Done means 1-8 (tóm từ `flow/s3-storage/bang-chung/`), đường dẫn bundle/icon/banner, quyết định không hiển nhiên, rủi ro còn lại; issue #1 mang label "in review"; checks xanh.

## Đã làm
- Chưa. Đã mở sẵn issue #2-#5 (label `ai-handle`) cho lỗi không liên quan phát hiện dọc đường.

## Còn thiếu / rủi ro
- `gh pr create --base main --head feat/s3-storage-plugin`; `gh issue edit 1 --remove-label "in progress" --add-label "in review"`.
- Quyết định đáng ghi trong PR: chọn minio 8.5.17 và loại các phụ thuộc không dùng; image MinIO `bitnamilegacy` vì image chính thức không kéo được; replace giữ tên media, đổi key qua thư mục version; điều kiện "đọc ẩn danh được"; retry nền; Cache-Control 302; web upload cần theme/plugin bật `WebApiMediaDetailsController` và `resources.upload.enable=true`.
- Không merge; không đăng chợ (Done means 9 do bot làm sau khi chủ nhân duyệt).

## Bằng chứng
- link PR
