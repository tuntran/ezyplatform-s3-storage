---
kind: phase
id: s3-storage.p06
title: Kiểm với Cloudflare R2, sửa media công khai và đăng 1.0.2
status: todo                # thường để công cụ tự tính từ các lát
depends_on: []
related: []
tags: []
owner: chủ nhân
updated: 2026-12-16
---

## Tóm tắt
Chủ nhân quyết định: kiểm plugin với Cloudflare R2 thật trước. Ngày 16/12/2026, sau khi lát 6.2 đạt và đọc code, chủ nhân quyết định đổi hướng: không đăng 1.0.1, sửa lỗi media công khai trên kho không cho đọc ẩn danh (như R2) trước rồi phát hành 1.0.2; tag `v1.0.1` giữ nguyên. Phase gồm bảy lát: bộ e2e endpoint ngoài (6.1), chạy với R2 thật (6.2), tài liệu theo kết quả R2 (6.3, phần đăng 1.0.1 bỏ), sửa lỗi redirect media công khai (6.4), chạy 1.0.2 trong EzyPlatform với R2 thật (6.5), review, tài liệu và đăng 1.0.2 (6.6), và lát 6.7 sửa lỗi chặn do review tìm ra (kiểm `public/` chạy nền).

## Done means
- E2E chạy được với endpoint ngoài (R2) và đạt; kết luận rõ về bucket policy trên R2 và hành vi của plugin.
- README, `docs/`, `marketplace/` khớp kết quả R2.
- Media công khai xem được trên kho không cho đọc ẩn danh (qua link có ký); kho mở `public/` đúng cách vẫn dùng link không ký.
- Bản 1.0.2 đã đăng và công khai trên chợ (1.0.1 không đăng).

## Đã làm
- Lát 6.1: bộ e2e endpoint ngoài, chốt an toàn, test bucket policy bị từ chối, chạy thử với MinIO local (xem file lát).
- Lát 6.2: chạy e2e với R2 thật ngày 16/12/2026, đạt (10 đạt, 0 trượt, 4 bỏ qua); R2 không hỗ trợ bucket policy.
- Lát 6.3 (phần tài liệu): README, `docs/`, `marketplace/` đã cập nhật theo kết quả R2. Phần đăng 1.0.1 bỏ theo quyết định ngày 16/12/2026.
- Lát 6.4: sửa `S3StorageMediaUpDownloader` chỉ redirect tới link không ký khi `public/` đã kiểm là đọc được (kết quả có nhớ); còn lại dùng link có ký; số phiên bản 1.0.2; chữ trang admin. Xem file lát.
- Lát 6.5: chạy 1.0.2 trong EzyPlatform thử với R2 thật ngày 16/12/2026: e2e-verify với MinIO 64/64; với R2 qua admin và web thật 16 đạt, 0 trượt (media công khai ra link có ký `private, no-store`, nút mở quyền báo không hỗ trợ, media riêng tư và secret đạt); đã dọn tiền tố. Xem file lát.
- Lát 6.6 (phần tài liệu): README, `docs/`, `marketplace/` khớp 1.0.2 và kết quả R2, có `notes-1.0.2.txt`, `PUBLISHING.txt` sang 1.0.2. Chủ nhân đã duyệt đăng 1.0.2 nếu đạt hết (16/12/2026 14:09).
- Lát 6.7: kiểm `public/` chuyển sang luồng nền, ba loại kết quả (đọc được, bị từ chối, không kiểm được), giữ kết quả cũ, object thử luôn được xoá, hỏi region có timeout ngắn; test tái hiện trượt 10/14 trước sửa; `mvn verify` xanh; MinIO 64/64; R2 thật 16 đạt, đã dọn.

## Còn thiếu / rủi ro
- Lát 6.7 (sau review độc lập ngày 16/12/2026): kiểm `public/` chạy nền, ba loại kết quả, giữ kết quả cũ; không làm trong bản này: link có ký đổi từng giây (trình duyệt không dùng lại ảnh, video xem lâu có thể lỗi khi tua), `Cache-Control` dài qua link có ký, admin và web nhớ riêng, bằng chứng 3g gián tiếp, policy của bucket test khi bị tắt ngang, thứ tự phát hành docs lên chợ. Xem file lát 6.7.
- Tag `v1.0.1` đã có trên commit `d4ad0e4`; KHÔNG dời tag. 1.0.1 không đăng (quyết định 16/12/2026).
- Tài liệu (README, `docs/`, `marketplace/`) đã sửa theo 1.0.2 ở lát 6.6 (xong phần tài liệu); còn review mã, merge, tag và đăng chợ.
- Bản 1.0.0 (cùng code với 1.0.1, chỉ khác số) đã phát hành trên chợ ngày 15/12/2026.
- Key R2 chỉ do chủ nhân cấp qua biến môi trường hoặc file; không ghi vào repo, log hay bằng chứng.

## Bằng chứng
- commit, link PR của từng lát
