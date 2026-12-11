---
kind: slice
id: s3-storage.p01.s07
title: Test tích hợp, e2e curl, E2E giao diện
status: done
depends_on: [s3-storage.p01.s04, s3-storage.p01.s05, s3-storage.p01.s06]
related: []      # liên quan, không chặn
tags: []
model: opus             # sonnet | opus | haiku
owner: worker
updated: 2026-12-10
---

## Tóm tắt
Test đơn vị + tích hợp MinIO trong Maven, script e2e curl cho Done means 1-8, E2E giao diện qua Chrome profile `ezy`.

## Done means
- Issue #1 Done means 8 (test tích hợp xanh).

## Đã làm
- `mvn -B verify`: sdk 163, admin 97, web 1 test, 0 lỗi, test MinIO chạy thật (không skip), checkstyle sạch (lần chạy cuối của lát 1.9).
- `scripts/e2e-verify.sh`: 62/62 PASS trên bản test (lần chạy cuối của lát 1.9).
- E2E giao diện 12 bước PASS, 29 ảnh trong `docs/screenshots/e2e/`.

## Còn thiếu / rủi ro
- Ảnh UI chưa có thẻ "Thử lại nền" và cảnh báo `PRIVATE_EXPOSED` thêm ở vòng 2 (lát 2.4).

## Bằng chứng
- `bang-chung/261210-phase6-e2e-evidence.md`, `bang-chung/261210-phase6-ui-evidence.md`, `bang-chung/261210-1600-fix-round2-evidence.md`.
- Commit `05ca1d8`, `9089ffe`, `bf9baf8`, `c73fa61`, `de2b5b1`, `5fc34b9`.
