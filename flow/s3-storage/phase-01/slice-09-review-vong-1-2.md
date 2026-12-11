---
kind: slice
id: s3-storage.p01.s09
title: Review vòng 1, 2 và sửa lỗi
status: done
depends_on: [s3-storage.p01.s07]
related: []      # liên quan, không chặn
tags: []
model: opus             # sonnet | opus | haiku
owner: worker
updated: 2026-12-10
---

## Tóm tắt
Hai vòng review độc lập và sửa lỗi; vòng 3 không còn lỗi Critical/Important.

## Done means
- Mọi lỗi Critical/Important của vòng 1 và 2 được sửa và kiểm chứng.

## Đã làm
- Vòng 1: media bị gỡ/owner-only/trả phí nằm ở `public/`; chuyển private thất bại vẫn để lộ link; race; xoá nuốt lỗi; thiếu test upload. Đã sửa.
- Vòng 2: object cũ xoá thất bại không theo dõi; download chặn luồng; không phát hiện `private/` lộ; retry không backoff. Đã sửa.
- Vòng 3 (`bang-chung/261210-2113-code-review-round3.md`): 0 Critical, 0 Important, 9 Minor (lát 2.1).

## Còn thiếu / rủi ro
- Không (phần còn lại ở phase 2).

## Bằng chứng
- `bang-chung/261210-1500-code-review-round1.md`, `261210-1510-fix-round1-evidence.md`, `261210-1600-code-review-round2.md`, `261210-1600-fix-round2-evidence.md`, `261210-2113-code-review-round3.md`.
- Commit `b023cbd` đến `de2b5b1`.
