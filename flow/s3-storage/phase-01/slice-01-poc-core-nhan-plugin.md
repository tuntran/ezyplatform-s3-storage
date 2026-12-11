---
kind: slice
id: s3-storage.p01.s01
title: Chứng minh core nhận MediaUpDownloader của plugin
status: done
depends_on: []
related: []      # liên quan, không chặn
tags: []
model: opus             # sonnet | opus | haiku
owner: worker
updated: 2026-12-10
---

## Tóm tắt
Chứng minh core EzyPlatform nhận singleton `MediaUpDownloader` của plugin ở cả admin và web mà không sửa core.

## Done means
- Upload ở admin và web đi qua plugin, không sinh file trong `upload/`.
- Download `/api/v1/media/<tên>` do plugin trả (302).

## Đã làm
- PoC `@EzySingleton` trong module sdk (cả admin-plugin và web-plugin quét package), setting `ezyplatform_media_up_down_loader_name = s3-storage`.
- Phát hiện: web bản cài mới có `resources.upload.enable=false` (plugin phải trả `fileUpload: disabled` như core); endpoint upload web do theme/plugin bật (bản test dùng ezyaccount); `assembly.xml` của template SDK loại trừ sai groupId (issue #2).

## Còn thiếu / rủi ro
- Không.

## Bằng chứng
- `bang-chung/261210-1012-poc-core-accepts-plugin-updownloader.md`: admin và web upload 200 qua plugin, `upload/` 0 file; GET admin/web 302.
- Commit `5d90de1`.
