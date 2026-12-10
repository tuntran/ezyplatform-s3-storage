---
kind: slice
id: s3-storage.p02.s02
title: Quyết định của chủ nhân về cache 302, chặn bật khi lộ private/, backoff
status: todo
depends_on: []
related: []      # liên quan, không chặn
tags: []
model: opus             # sonnet | opus | haiku
owner: chủ nhân
updated: 2026-12-10
---

## Tóm tắt
Ba điểm cần chủ nhân quyết định trước khi chốt PR.

## Done means
- Chủ nhân trả lời ba câu dưới đây; câu trả lời được ghi vào lát này và vào PR.

## Đã làm
- Chưa.

## Còn thiếu / rủi ro
- Cache 302: Done means 2 ghi "302 ... có Cache-Control dài". Plugin đặt `public, max-age=31536000, immutable` trên object công khai và `public, no-cache` trên chính 302, vì 302 bị cache thì sau khi đổi private/replace trình duyệt vẫn trỏ vào key đã xoá (đã tái hiện, ảnh `docs/screenshots/e2e/20-cached-redirect-fixed.png`). Hỏi: chấp nhận cách hiểu này không?
- Khi phát hiện `private/` đọc ẩn danh được (`PRIVATE_EXPOSED`), hiện chỉ cảnh báo. Hỏi: có chặn nút bật plugin không?
- Sau khi S3 hồi phục, object hạn chế còn sót ở `public/` có thể còn đọc được tới 1 giờ (backoff tối đa). Hỏi: chấp nhận hay rút ngắn (liên quan R3-1 ở lát 2.1)?

## Bằng chứng
- link câu trả lời của chủ nhân
