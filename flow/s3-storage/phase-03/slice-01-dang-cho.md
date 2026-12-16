---
kind: slice
id: s3-storage.p03.s01
title: Đăng plugin 1.0.0 lên chợ
status: done
depends_on: [s3-storage.p02.s05]
related: []      # liên quan, không chặn
tags: [marketplace]
model: sonnet             # sonnet | opus | haiku
owner: worker             # worker | bot:<tên> | chủ nhân
updated: 2026-12-11
---

## Tóm tắt
Tạo project S3 Storage trên chợ ezyplatform.com (miễn phí) và upload bundle 1.0.0. Bản đang chờ nhân viên chợ duyệt; sau khi được duyệt cần chạy `release` để công khai.

## Done means
- Trang S3 Storage trên chợ hiện công khai, bản 1.0.0, miễn phí.
- project.json ghi categoryId, id icon, id banner.

## Đã làm
- Tải skill `dua-plugin-va-theme-len-cho-ezyplatform` mới nhất và gói `ezymarket.py`, dùng token đã đăng nhập sẵn.
- Chọn category Utilities (id 10). Upload icon 512x512 (media 10716) và banner 1640x720 (media 10717).
- Mô tả en/vi (`marketplace/description.*.html`) nêu cách cấu hình MinIO, S3, Wasabi và CDN.
- Tạo project `s3-storage` (projectId 106, giá 0), upload `s3-storage-1.0.0.zip` (sha256 `6f9ea231...c190ee`, khớp), version id 1487.
- Ghi categoryId, iconImageId, bannerImageId vào `marketplace/project.json`.

- Thêm 3 bài tài liệu qua trang web https://ezyplatform.com/account/projects/s3-storage/docs (profile Ezy Bot), đều Đã xuất bản: `Hướng dẫn sử dụng S3 Storage` (vi, Hướng dẫn người dùng), `S3 Storage user guide` (en, Hướng dẫn người dùng), `S3 Storage architecture` (en, Tài liệu kỹ thuật). 13 ảnh trong `docs/screenshots` đã upload lên media của chợ và bài dùng link `https://ezyplatform.com/api/v1/media/...`.
- Mô tả project viết song ngữ trong cùng trường `description` (`marketplace/description.html`: Việt, đường kẻ, English), đã `update` lên chợ; trang lang=vi hiện phần Việt trước.

## Còn thiếu / rủi ro
- Cập nhật 16/12/2026: bản 1.0.0 đã được duyệt và phát hành ngày 15/12/2026; các mục dưới đây là ghi chú lúc đang chờ duyệt.
- Bản 1.0.0 đang `REVIEWING`, chờ nhân viên chợ duyệt và ký bundle; tác giả không tự duyệt được. Khi thành `RELEASABLE` cần chạy `ezymarket.py release --name s3-storage`, rồi kiểm lại trang công khai và đổi status lát thành done.
- Tab Tài liệu: bản public của API (`/api/v1/projects/s3-storage/docs`) trả `project: notFound` cho tới khi bản 1.0.0 được release (cùng lý do trang chợ chưa có bản released), nên tab sẽ chỉ hiện bài sau khi chợ duyệt và release. Cần kiểm lại tab sau release.
- Bài tài liệu: trong bài, các link tương đối tới `user-guide.*.md` và `architecture.md` (đầu bài) không mở được trên chợ.
- Ảnh gallery: ảnh đã có trong `docs/screenshots` (PR #8), chưa thêm vào gallery bằng `add-gallery`.
- API `released-projects/s3-storage` đã trả thông tin project, nhưng chưa có bản released.

## Bằng chứng
- Trang quản lý: https://ezyplatform.com/account/projects/s3-storage
- Trang chợ (sẽ hiện bản 1.0.0 sau release): https://ezyplatform.com/market/items/s3-storage
