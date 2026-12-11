---
kind: slice
id: s3-storage.p03.s01
title: Đăng plugin 1.0.0 lên chợ
status: blocked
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

## Còn thiếu / rủi ro
- Bản 1.0.0 đang `REVIEWING`, chờ nhân viên chợ duyệt và ký bundle; tác giả không tự duyệt được. Khi thành `RELEASABLE` cần chạy `ezymarket.py release --name s3-storage`, rồi kiểm lại trang công khai và đổi status lát thành done.
- Tab Tài liệu trên chợ đang trống (project 106 chưa có bài PROJECT_DOCUMENT / PROJECT_TECHNICAL_DOCUMENT). Skill `dua-plugin-va-theme-len-cho-ezyplatform` và `ezymarket.py` (bản mới nhất, kiểm 2026-12-11) không có lệnh hay endpoint nào để tạo bài tài liệu hay upload ảnh cho bài; skill chỉ ghi các bài được quản lý tại https://ezyplatform.com/account/projects/s3-storage/docs. Không đoán endpoint, nên chưa thêm Hướng dẫn người dùng (vi/en) và Tài liệu kỹ thuật (`docs/user-guide.*.md`, `docs/architecture.md`, ảnh `docs/screenshots`).
- Mô tả project chỉ có một trường `description` (API tạo/sửa project không có bản dịch theo ngôn ngữ), nên `?lang=vi` và `?lang=en` đều trả bản tiếng Anh. Muốn trang vi hiện tiếng Việt cần chợ hỗ trợ mô tả đa ngôn ngữ, hoặc chủ nhân đổi sang mô tả song ngữ.
- Ảnh gallery: ảnh đã có trong `docs/screenshots` (PR #8), chưa thêm vào gallery bằng `add-gallery`.
- API `released-projects/s3-storage` đã trả thông tin project, nhưng chưa có bản released.

## Bằng chứng
- Trang quản lý: https://ezyplatform.com/account/projects/s3-storage
- Trang chợ (sẽ hiện bản 1.0.0 sau release): https://ezyplatform.com/market/items/s3-storage
