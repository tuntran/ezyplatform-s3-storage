---
kind: phase
id: s3-storage.p06
title: Kiểm với Cloudflare R2 và đăng 1.0.1
status: todo                # thường để công cụ tự tính từ các lát
depends_on: []
related: []
tags: []
owner: chủ nhân
updated: 2026-12-16
---

## Tóm tắt
Chủ nhân quyết định: kiểm plugin với Cloudflare R2 thật trước, đạt rồi mới đăng 1.0.1 lên chợ. Phase gồm ba lát: chuẩn bị bộ e2e chạy được với endpoint ngoài (không cần key), chạy với R2 thật (chờ bucket và key của chủ nhân), rồi cập nhật tài liệu theo kết quả và đăng 1.0.1.

## Done means
- E2E chạy được với endpoint ngoài (R2) và đạt; kết luận rõ về bucket policy trên R2 và hành vi của plugin.
- README, `docs/`, `marketplace/` khớp kết quả R2.
- Bản 1.0.1 đã đăng và công khai trên chợ (nếu không phải sửa code plugin).

## Đã làm
- Lát 6.1: bộ e2e endpoint ngoài, chốt an toàn, test bucket policy bị từ chối, chạy thử với MinIO local (xem file lát).
- Lát 6.2: chạy e2e với R2 thật ngày 16/12/2026, đạt (10 đạt, 0 trượt, 4 bỏ qua); R2 không hỗ trợ bucket policy.
- Lát 6.3 (phần tài liệu): README, `docs/`, `marketplace/` đã cập nhật theo kết quả R2; còn chờ merge PR #14 và đăng 1.0.1.

## Còn thiếu / rủi ro
- Tag `v1.0.1` đã có trên commit `d4ad0e4`; KHÔNG dời tag.
- Nếu kiểm với R2 buộc phải sửa code plugin (`src/main`), chủ nhân chọn số phiên bản mới (không tự đặt).
- Bản 1.0.0 (cùng code với 1.0.1, chỉ khác số) đã phát hành trên chợ ngày 15/12/2026.
- Key R2 chỉ do chủ nhân cấp qua biến môi trường hoặc file; không ghi vào repo, log hay bằng chứng.

## Bằng chứng
- commit, link PR của từng lát
