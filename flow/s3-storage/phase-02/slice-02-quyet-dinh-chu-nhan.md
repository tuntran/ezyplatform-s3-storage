---
kind: slice
id: s3-storage.p02.s02
title: Quyết định của chủ nhân về cache 302, chặn bật khi lộ private/, backoff
status: done
depends_on: []
related: []      # liên quan, không chặn
tags: []
model: sonnet            # sonnet | opus | haiku
owner: worker
updated: 2026-12-10
---

## Tóm tắt
Ba điểm cần chủ nhân quyết định trước khi chốt PR.

## Done means
- Chủ nhân trả lời ba câu dưới đây; câu trả lời được ghi vào lát này và vào PR.
- Ba quyết định nằm trong code, test và tài liệu vi/en.

## Câu trả lời của chủ nhân (2026-12-10)
1. Cache 302: giữ nguyên. `/api/v1/media/...` trả 302 với `Cache-Control: public, no-cache`; object công khai giữ `public, max-age=31536000, immutable`. Cách hiểu Done means 2: 302 không cache, file thì cache dài.
2. `PRIVATE_EXPOSED`: chặn không cho bật plugin, trang cài đặt hiện lỗi rõ bằng vi và en. Nếu plugin đang bật mà lần kiểm tra sau phát hiện bị lộ thì xử lý như luồng hiện có (chỉ cảnh báo).
3. Backoff: rút tối đa từ 1 giờ xuống 5 phút và sửa R3-1 theo giới hạn mới.

## Đã làm
- Quyết định 1: không đổi code; `docs/user-guide.en.md`, `docs/user-guide.vi.md` ghi rõ "302 không cache, file cache dài".
- Quyết định 2: `AdminS3StorageSettingControllerService.enable` chạy thêm `isPrivatePrefixReadable` sau `testConnection`; nếu đọc được thì trả 400 `privateExposed` với `reason=privateExposed` và không bật. Probe lỗi thì trả lỗi `connection`. Khoá `js.s3_storage.reason.private_exposed` trong `messages.properties` và `messages_vi.properties`, nối vào `reasonTexts.privateExposed` của `settings.html` nên `settings.js` hiện lỗi qua toast và dòng trạng thái. `checkPublicRead` không đổi nên plugin đang bật vẫn chỉ nhận cảnh báo. Test `enableIsBlockedWhenPrivatePrefixIsExposedTest`, `enableFailsWhenPrivateProbeFailsTest`; e2e `DM7.enable-blocked-when-private-exposed`. Tài liệu vi/en/architecture đã sửa.
- Quyết định 3: `MAX_RETRY_DELAY_MILLIS` = 5 phút và R3-1 như trong lát 2.1; tài liệu vi/en/architecture cập nhật.

## Còn thiếu / rủi ro
- Chưa chụp lại ảnh UI cho lỗi chặn bật plugin; việc đó thuộc lát 2.4. Kiểm tra bằng API/e2e và test đơn vị.
- Object hạn chế còn ở `public/` có thể đọc được tối đa khoảng 5 phút sau khi S3 hồi phục (kèm giới hạn 30 giây mỗi yêu cầu đã ghi trong tài liệu).

## Bằng chứng
- Câu trả lời của chủ nhân: phần "Câu trả lời của chủ nhân" ở trên (nhận qua bot điều phối, 2026-12-10).
- `mvn -B verify` xanh: sdk 175, admin-plugin 103, web-plugin 1 test, 0 bỏ qua, checkstyle sạch (`/tmp/s3-verify4.log`).
- e2e MinIO 63 đạt, 0 lỗi, 0 bỏ qua (`/tmp/s3-e2e2.log`), gồm `DM7.enable-blocked-when-private-exposed` (400, `reason=privateExposed`), `DM7.private-exposed-detected`, `DM7.disable-switches-loader`, `DM7.enable-switches-loader`, `RETRY.*`.
