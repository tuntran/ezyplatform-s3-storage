---
kind: slice
id: s3-storage.p03.s03
title: CI tự đồng bộ trang chợ từ repo
status: review               # todo | doing | review | done | blocked | dropped
depends_on: [s3-storage.p03.s02]   # phải xong trước
related: []      # liên quan, không chặn
tags: [ci, marketplace]
model: sonnet             # sonnet | opus | haiku
owner: worker             # worker | bot:<tên> | chủ nhân
updated: 2026-12-11
---

## Tóm tắt
Thêm `.github/scripts/market-sync.py` (Python stdlib) và workflow `market-sync.yml` để CI đồng bộ trang chợ của S3 Storage từ repo: ba bài tài liệu, mô tả, các field của `project.json`, icon, banner và gallery. Script chạy lại nhiều lần không đổi gì, có `--dry-run`. Workflow chạy khi push vào main đổi `docs/**`, `marketplace/**`, `README.md`, chạy tay được, và được gọi ở cuối `market-publish.yml`.

## Bối cảnh
API tài liệu tìm được bằng trang web (profile Ezy Bot, DevTools MCP) và kiểm bằng Bearer token trong `~/.ezyplatform/credentials.json`: API nhận Bearer, không chỉ cookie phiên. Project id 106; bên dưới `P = /api/v1/account/projects/106`.
- Liệt kê: `GET P/docs?limit=100[&nextPageToken=]` trả `items[{id,title,type,priority,updatedAt,status,slug}]`, `pageToken.next`, `continuation.hasNext`.
- Mở: `GET P/docs/{id}/simple[?docLang=vi|en]` trả `{title, content}`. `content` là markdown nguyên văn, không phải HTML. Không có `docLang` hoặc không có bản dịch thì trả bản mặc định.
- Lưu: `PUT P/docs/{id}` (204, thân rỗng), JSON `{title, content, status, postType, language, priority}`. `status`: `PUBLISHED`, `ARCHIVED`, ... ; `postType`: `PROJECT_DOCUMENT` (Hướng dẫn người dùng) hoặc `PROJECT_TECHNICAL_DOCUMENT` (Tài liệu kỹ thuật); `language`: rỗng ghi bản mặc định, `vi` hoặc `en` ghi bản dịch theo ngôn ngữ; `priority` là chuỗi số. Slug do chợ giữ, không sửa qua PUT.
- Tạo: `POST P/docs/create` cùng thân, trả `{createdId}`.
- Đã lưu lại bài 1712 đúng nội dung cũ qua nút Lưu (thân: title, content 23897 ký tự, status PUBLISHED, postType PROJECT_DOCUMENT, language rỗng, priority 1); nội dung trước và sau giống hệt. Chỉ `updatedAt` đổi.
- Media: `POST /api/v1/media/add` (multipart `file`), `GET /api/v1/media/list?limit=100[&nextPageToken=]`, `PUT /api/v1/media/{name}` (form urlencoded: alternativeText, title, caption, description, groupName, fileSize, notPublic, accessToOwnerOnly). Tên media không phải sha256 của file nguồn nên script ghi `description = sha256:<hex>` vào media làm cache; media đã upload từ trước được nhận theo (kích thước, tên gốc) rồi gắn nhãn.
- Project: `GET /api/v1/account/projects/s3-storage`, `PUT /api/v1/account/projects/106` (thân như `ezymarket.py update`).
- Gallery: chỉ có `PUT`/`DELETE P/medias/{mediaId}`, luôn trả 204, không có API liệt kê. Script đánh dấu ảnh gallery bằng `groupName = market-gallery:s3-storage` trên media để biết ảnh nào cần bỏ.
- Chợ không có trang README (tab chỉ có mô tả, tài liệu, phiên bản, đánh giá), nên README không được đồng bộ.
- Đồng bộ bài: ghi bản mặc định rồi, nếu bản dịch (`vi`) còn khác thì ghi thêm bản dịch. Bài vi trước đó có bản dịch `vi` cũ còn link tương đối; nay đã sửa.

## Done means
- PR đã mở, CI xanh, actionlint sạch.
- Chạy thật xong; lần chạy hai báo không có thay đổi.
- File lát ghi Đã làm, Còn thiếu, Bằng chứng; `flowboard check` sạch.
- Đã đóng các tab mình mở.

## Đã làm
- `market-sync.py`: đồng bộ ba bài theo slug (markdown, ảnh đổi sang URL media, link giữa các bài đổi sang URL chợ, link file khác sang GitHub blob/main hoặc tree/main), mô tả và field project, icon và banner khi file đổi, gallery tối đa 12 ảnh từ `docs/screenshots` (thêm ảnh mới, bỏ ảnh không còn). `--dry-run` in diff; ghi kết quả vào job summary; token hết hạn thì thoát mã 1 với cách làm mới, không in token.
- `market-sync.yml` (push vào main theo path, workflow_dispatch có `dry-run`) và bước đồng bộ ở cuối `market-publish.yml`.
- Mục Release / Phát hành trong README (vi và en) có phần đồng bộ trang chợ.
- Chạy thật từ máy: tag 13 media đã có, sửa bản dịch `vi` của bài hướng dẫn, thêm 8 ảnh vào gallery.

## Còn thiếu / rủi ro
- Gallery không liệt kê được qua API nên trạng thái ghi trong `groupName` của media; ai đổi `groupName` tay sẽ làm script lệch.
- Token vẫn hết hạn khoảng 7 ngày; sync trên CI cần chủ nhân thay secret `EZY_MARKET_CREDENTIALS` đã đặt.
- Chưa kiểm tab công khai vì 1.0.0 còn `REVIEWING`; kiểm qua API account.
- Thay đổi tay trên trang chợ sẽ bị lần đồng bộ sau ghi đè.

## Bằng chứng
- Chạy thật lần 1 sửa bản dịch vi và thêm 8 ảnh gallery; chạy lần 2 in "No changes: the market page already matches the repository."
- Kiểm qua API account: ba bài PUBLISHED, đúng loại, tiêu đề khớp H1, không còn link tương đối; mô tả khớp `description.html`; icon 10716, banner 10717; 8 ảnh gallery đúng `docs/screenshots`.
- Thử xoá ảnh trong bản sao: dry-run báo "remove gallery image".
- actionlint 1.7.12 sạch.
- PR: https://github.com/tuntran/ezyplatform-s3-storage/pull/10
