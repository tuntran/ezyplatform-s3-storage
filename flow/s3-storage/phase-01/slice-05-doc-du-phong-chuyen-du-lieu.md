---
kind: slice
id: s3-storage.p01.s05
title: Đọc dự phòng và chuyển dữ liệu nền
status: done
depends_on: [s3-storage.p01.s03]
related: []      # liên quan, không chặn
tags: []
model: opus             # sonnet | opus | haiku
owner: worker
updated: 2026-12-10
---

## Tóm tắt
File cũ trong `upload/` vẫn mở được; nút chuyển dữ liệu chạy nền, có tiến độ, chạy lại được, không xoá file local.

## Done means
- Issue #1 Done means 6.

## Đã làm
- Media chưa có key được phục vụ từ local như core (gồm `original_*`, `replaced_*`).
- API admin `POST /s3-storage/api/v1/migration/start|stop`, `GET .../migration/progress`; tiến độ lưu ở setting `s3_storage_migration_progress`; lần chạy bị ngắt hiện STOPPED + interrupted và chạy lại được.

## Còn thiếu / rủi ro
- Không.

## Bằng chứng
- `bang-chung/261210-phase4-evidence.md`: lần 1 migrated 7, lần 2 migrated 0; hash `upload/` trước và sau giống nhau; thử kill admin giữa chừng với 3000 bản ghi.
- Commit `2511a21`.
