---
kind: slice
id: s3-storage.p01.s04
title: Đổi public/private và cache
status: done
depends_on: [s3-storage.p01.s03]
related: []      # liên quan, không chặn
tags: []
model: opus             # sonnet | opus | haiku
owner: worker
updated: 2026-12-10
---

## Tóm tắt
Đổi public/private hai chiều thì object chuyển đúng tiền tố; quyết định về Cache-Control.

## Done means
- Issue #1 Done means 4 (nửa đầu) và 2 (Cache-Control).

## Đã làm
- Handler `MediaUpdatedEvent` và `MediaRemovedEvent` (admin + web) đồng bộ tiền tố theo một điều kiện "đọc ẩn danh được" (public, trạng thái công khai, không owner-only, không trả phí).
- Đổi 302 public từ `max-age=60` sang `no-cache`: E2E giao diện cho thấy trình duyệt giữ 302 cũ trỏ vào key đã xoá (404).

## Còn thiếu / rủi ro
- Cần chủ nhân duyệt cách hiểu "Cache-Control dài" (xem lát 2.2).

## Bằng chứng
- `bang-chung/261210-phase3-evidence.md`, `bang-chung/261210-phase6-ui-evidence.md` (lỗi B2 và retest).
- Commit `ee41c76`, `54d706c`.
