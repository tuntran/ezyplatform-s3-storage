---
kind: slice
id: s3-storage.p02.s01
title: Sửa lỗi review vòng 3 (R3-1..R3-9)
status: todo
depends_on: [s3-storage.p01.s09]
related: []      # liên quan, không chặn
tags: []
model: opus             # sonnet | opus | haiku
owner: worker
updated: 2026-12-10
---

## Tóm tắt
Sửa 9 lỗi Minor của review vòng 3. Chi tiết và file:line ở `flow/s3-storage/bang-chung/261210-2113-code-review-round3.md`.

## Done means
- R3-1 đến R3-9 được sửa (hoặc ghi rõ vào tài liệu nếu chủ nhân chọn không sửa ở lát 2.2), có test, `mvn -B verify` xanh, checkstyle sạch.

## Đã làm
- Chưa.

## Còn thiếu / rủi ro
- R3-3 (làm trước): trong `S3StorageMediaVisibilityService.copyAndSave` (khoảng dòng 335-351) và catch của `AdminS3StorageMediaMigrator`, ghi key đích vào danh sách object cũ (stale) trước khi copy; khi save đã commit rồi mới ném lỗi thì không được xoá object mà bản ghi đang trỏ tới (đọc lại meta trước khi xoá). Rollback upload một phần trong `S3StorageMediaFiles` phải theo dõi object xoá thất bại.
- R3-4: khi có CDN/public base URL, probe `private/` phải đọc cả qua endpoint gốc của bucket, không chỉ qua `publicUrl`.
- R3-1: media có nội dung hạn chế còn ở `public/` thì rút ngắn backoff (ví dụ tối đa 5 phút) hoặc ghi rõ tối đa 1 giờ vào tài liệu, tuỳ lát 2.2.
- R3-2: con trỏ retry trong `AdminS3StoragePendingRetryService` bỏ sót hàng khi các hàng trước bị xoá trong cùng lượt; sửa con trỏ và thêm test với danh sách thay đổi.
- R3-5: UI chỉ hiện "hơn N" cho bộ đếm thật sự bị chặn trần.
- R3-6: hàng stale-object phải nhớ bucket/endpoint; đổi bucket thì không xoá nhầm ở bucket mới.
- R3-7: xếp khoá message a-z trong từng nhóm ở `messages.properties` và `messages_vi.properties` của admin-plugin.
- R3-8: bỏ khẳng định thời gian tuyệt đối (dưới 1 s, dưới 4 s) trong unit test hoặc nới rộng.
- R3-9: xoá `S3StorageMediaFiles.removeObjectsQuietly` (chỉ test dùng).
- Không chạy `mvn -o` (treo trên máy này). Không build Maven song song trong cùng cây: profile `test` mặc định chép settings của bản EzyPlatform test vào `target/classes`.

## Bằng chứng
- commit, kết quả test
