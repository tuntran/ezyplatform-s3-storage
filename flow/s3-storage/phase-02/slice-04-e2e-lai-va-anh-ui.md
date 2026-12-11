---
kind: slice
id: s3-storage.p02.s04
title: Chạy lại e2e, review vòng 4, cập nhật ảnh UI
status: done
depends_on: [s3-storage.p02.s01]
related: []      # liên quan, không chặn
tags: []
model: opus             # sonnet | opus | haiku
owner: worker
updated: 2026-12-11
---

## Tóm tắt
Sau khi sửa vòng 3: deploy lên bản test, chạy lại e2e, review độc lập vòng 4 cho tới khi sạch, chụp bổ sung ảnh UI mới.

## Done means
- `scripts/e2e-verify.sh` toàn PASS; review vòng 4 (subagent mới, context tách riêng) không còn lỗi; ảnh cho thẻ "Thử lại nền" và cảnh báo `PRIVATE_EXPOSED` trong `docs/screenshots/e2e/` (vi và en).

## Đã làm
- Chụp 8 ảnh giao diện từ bản test riêng (`/private/tmp/ezy-s3-test`, MinIO), plugin lấy từ `marketplace/s3-storage-1.0.0.zip` (jar admin, web, sdk trùng byte với bản đã cài). Mỗi màn hình được kiểm bằng văn bản (`take_snapshot` hoặc `evaluate_script`) trước khi chụp: trang cài đặt vi và en, kiểm tra kết nối báo "Kết nối thành công", lỗi chặn bật khi `private/` bị lộ (policy public toàn bucket, công tắc tự về tắt, HTTP 400), thư viện media có ảnh trên S3, đổi public sang private (object chuyển từ `public/` sang `private/` trong MinIO), tiến độ chuyển dữ liệu (6 tệp local mới: đã chuyển 6, bỏ qua 36, lỗi 0).
- Thêm link ảnh vào `docs/user-guide.vi.md` và `docs/user-guide.en.md`. Đã trả policy bucket về `S3StoragePublicRead`, tắt EzyPlatform test và MinIO, đóng tab đã mở.

## Còn thiếu / rủi ro
- Ảnh "kiểm tra kết nối OK" chụp ngay sau khi toast hiện; theo yêu cầu không mở lại PNG để tự kiểm.
- Ảnh nằm ở `docs/screenshots/` (không phải `e2e/`); gitignore toàn cục chặn thư mục này nên commit bằng `git add -f`.
- `scripts/e2e-verify.sh` và review vòng 4 không thuộc lượt này (đã xong ở các lát trước).

## Bằng chứng
- Ảnh: `docs/screenshots/01-settings-vi.png`, `01-settings-en.png`, `02-test-connection-ok.png`, `03-enable-blocked-private-exposed.png`, `04-media-library-on-s3.png`, `05-media-public-detail.png`, `06-media-private-detail.png`, `07-migration-progress.png`.
- `mc ls` cho thấy object ảnh mới nằm ở `public/images/...` rồi `private/images/...` sau khi đổi; xem PR docs/s3-screenshots.
