---
kind: slice
id: s3-storage.p02.s03
title: Build lại bundle chợ và quét bí mật
status: todo
depends_on: [s3-storage.p02.s01]
related: []      # liên quan, không chặn
tags: []
model: opus             # sonnet | opus | haiku
owner: worker
updated: 2026-12-10
---

## Tóm tắt
Bundle trong `marketplace/s3-storage-1.0.0.zip` được build trước các vòng sửa lỗi nên đã cũ. Build lại sau lát 2.1 và quét bí mật.

## Done means
- `marketplace/s3-storage-1.0.0.zip` build từ commit cuối, dưới 30 MB, đúng cấu trúc, không có jar nền tảng, không có test class, không có bí mật; cập nhật sha256 trong `marketplace/PUBLISHING.txt`.

## Đã làm
- Đã có sẵn: `marketplace/icon.png` 512x512, `marketplace/banner.png` 1640x720 (nguồn SVG cạnh bên), `description.vi.html`, `description.en.html`, `project.json`, `notes-1.0.0.txt`, `PUBLISHING.txt`.

## Còn thiếu / rủi ro
- Build: từ gốc repo, `ezydev.sh run --dir /private/tmp/ezy-s3-test --dev-dir /private/tmp/ezy-s3-test/dev mvn -B clean install -Pexport,!test` cho sdk, admin-plugin, web-plugin rồi `ezy.sh package` (xem `export.sh`); kết quả ở `target/project/s3-storage-1.0.0.zip`.
- Bắt buộc quét: không có `/Users/`, `setup.properties`, `encryption-keys`, `platform-key`, `config.properties` của nền tảng trong zip và trong jar admin. Lần đầu từng bị lẫn do có build khác chạy cùng lúc với profile `test`.
- KHÔNG đăng lên chợ; bot điều phối đăng sau khi chủ nhân duyệt.

## Bằng chứng
- sha256, kích thước, danh sách lib
