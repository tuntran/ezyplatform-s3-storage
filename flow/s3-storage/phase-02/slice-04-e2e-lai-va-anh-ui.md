---
kind: slice
id: s3-storage.p02.s04
title: Chạy lại e2e, review vòng 4, cập nhật ảnh UI
status: blocked
depends_on: [s3-storage.p02.s01]
related: []      # liên quan, không chặn
tags: []
model: opus             # sonnet | opus | haiku
owner: worker
updated: 2026-12-10
---

## Tóm tắt
Sau khi sửa vòng 3: deploy lên bản test, chạy lại e2e, review độc lập vòng 4 cho tới khi sạch, chụp bổ sung ảnh UI mới.

## Done means
- `scripts/e2e-verify.sh` toàn PASS; review vòng 4 (subagent mới, context tách riêng) không còn lỗi; ảnh cho thẻ "Thử lại nền" và cảnh báo `PRIVATE_EXPOSED` trong `docs/screenshots/e2e/` (vi và en).

## Đã làm
- Chưa chụp ảnh mới. Bị chặn: Chrome DevTools MCP chưa kết nối được nên không điều khiển trình duyệt để chụp ảnh thẻ "Thử lại nền" và cảnh báo `PRIVATE_EXPOSED`. Sẽ làm sau; PR #6 ghi rõ "sẽ bổ sung".

## Còn thiếu / rủi ro
- Deploy: `bash /tmp/s3skill/pkg/scripts/ezydev.sh export --dir /private/tmp/ezy-s3-test --dev-dir /private/tmp/ezy-s3-test/dev` rồi khởi động lại headless (xem task.md).
- Ảnh: chỉ dùng Chrome profile key `ezy` (`chrome-profile open --json --no-activate ezy <url>`, bind theo `bind_selector`), đóng tab khi xong; `git add -f docs/screenshots/e2e/...` vì gitignore toàn cục chặn thư mục này.

## Bằng chứng
- log e2e, báo cáo review vòng 4, ảnh
