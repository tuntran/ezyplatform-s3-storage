---
kind: slice
id: s3-storage.p02.s01
title: Sửa lỗi review vòng 3 (R3-1..R3-9)
status: done
depends_on: [s3-storage.p01.s09]
related: []      # liên quan, không chặn
tags: []
model: sonnet            # sonnet | opus | haiku
owner: worker
updated: 2026-12-10
---

## Tóm tắt
Sửa 9 lỗi Minor của review vòng 3. Chi tiết và file:line ở `flow/s3-storage/bang-chung/261210-2113-code-review-round3.md`.

## Done means
- R3-1 đến R3-9 được sửa (hoặc ghi rõ vào tài liệu nếu chủ nhân chọn không sửa ở lát 2.2), có test, `mvn -B verify` xanh, checkstyle sạch.

## Đã làm
- R3-2: con trỏ retry trừ đi số hàng đã xoá trong lượt (`AdminS3StoragePendingRetryService.retryDueItems`); test `cursorAccountsForRowsRemovedInThePassTest` dùng danh sách bị xoá thật.
- R3-3: `copyAndSave` ghi key đích vào `copiedKeys` trước khi copy; khi save lỗi thì đọc lại meta: nếu meta đã là bản mới thì giữ bản copy và coi là đã chuyển, nếu không thì chỉ xoá các key mà meta không trỏ tới (qua `removeObjectsOrTrack`). Migrator dùng `removeUnreferencedObjectsOrTrack`. Rollback upload một phần trong `S3StorageMediaFiles.store/storeLocalFiles` thử xoá cả key đang ghi dở và ghi hàng stale (media id 0) cho key xoá thất bại. Hàng stale cũng đọc lại meta trước khi xoá (`isKeyReferenced`).
- R3-4: khi có `publicBaseUrl`, probe `private/` đọc cả qua CDN lẫn endpoint gốc của bucket (`S3StorageClient.originUrl`); test tích hợp `wholeBucketPolicyExposesPrivatePrefixBehindCdnTest`.
- R3-5: bộ đếm trả `mediaCapped` và `objectsCapped` riêng; UI dùng từng cờ.
- R3-6: hàng stale lưu `<endpoint>/<bucket>` trong `metadata` (khoá duy nhất băm cả vị trí và key); retry bỏ qua và giữ hàng ở trạng thái lỗi khi vị trí khác bucket hiện tại. Hàng cũ không có vị trí giữ hành vi cũ. Tài liệu en/vi/architecture đã cập nhật.
- R3-7: xếp lại khoá a-z trong cả hai file messages của admin-plugin.
- R3-8: bỏ khẳng định thời gian tuyệt đối khỏi ba test; chỉ kiểm hành vi.
- R3-9: xoá `S3StorageMediaFiles.removeObjectsQuietly`; test dùng `removeObjects`.

## Chờ quyết định (không sửa theo yêu cầu)
- R3-1: thời gian backoff tối đa cho media hạn chế còn ở `public/`: giữ nguyên, chờ chủ nhân quyết.
- Cache-Control của 302 và hành vi khi `PRIVATE_EXPOSED`: giữ nguyên, chờ chủ nhân quyết.

## Còn thiếu / rủi ro
- R3-1 như trên. Review vòng 4, PR và build bundle thuộc các lát sau.
- Nếu `markStaleObjects` lỗi vì DB hỏng thì key chỉ được ghi log (đã nêu từ vòng 2).

## Bằng chứng
- `mvn -B verify` xanh qua `ak host gate`: sdk 174 test, admin-plugin 101 test, web-plugin 1 test, 0 lỗi, 0 bỏ qua (gồm test tích hợp MinIO), checkstyle sạch. Log: `/tmp/s3-verify2.log`.
- e2e MinIO `scripts/e2e-verify.sh`: 62 đạt, 0 lỗi, 0 bỏ qua (log `/tmp/s3-e2e.log`); `/settings/pending` trả `mediaCapped` và `objectsCapped`.
- commit: xem `git log` của branch `feat/s3-storage-plugin`.
