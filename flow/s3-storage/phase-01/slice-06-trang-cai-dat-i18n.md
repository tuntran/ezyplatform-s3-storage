---
kind: slice
id: s3-storage.p01.s06
title: Trang cài đặt và i18n vi/en
status: done
depends_on: [s3-storage.p01.s02]
related: []      # liên quan, không chặn
tags: []
model: opus             # sonnet | opus | haiku
owner: worker
updated: 2026-12-10
---

## Tóm tắt
Trang cài đặt admin đủ trường, kiểm tra kết nối, phát hiện `public/` đọc được, nút mở public có xác nhận, công tắc bật/tắt, bảng chuyển dữ liệu; giao diện vi/en.

## Done means
- Issue #1 Done means 7 và phần UI của 8.

## Đã làm
- API `/s3-storage/api/v1/settings` (GET/PUT), `/settings/test-connection`, `/settings/public-read` (GET/POST), `/settings/enable`, `/settings/disable`, `/settings/pending`; đều `@Authenticated` + `settings_management`. Secret không bao giờ trả về (chỉ `secretKeySet`).
- Phát hiện cả `private/` bị lộ (trạng thái `PRIVATE_EXPOSED`, chỉ cảnh báo).
- Menu dùng icon `fas fa-cloud-upload-alt`.

## Còn thiếu / rủi ro
- Khoá message mới được thêm cuối file, chưa xếp a-z theo `AGENTS.md` (R3-7, lát 2.1).

## Bằng chứng
- `bang-chung/261210-phase5-evidence.md`; ảnh `docs/screenshots/e2e/01..08, 26..29`.
- Commit `b78f822`, `3094740`, `2e369db`, `59fc114`.
