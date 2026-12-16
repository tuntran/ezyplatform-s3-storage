---
kind: slice
id: s3-storage.p06.s04
title: Sửa media công khai trên kho không cho đọc ẩn danh (1.0.2)
status: done    # todo | doing | review | done | blocked | dropped
depends_on: [s3-storage.p06.s03]   # phải xong trước
related: []      # liên quan, không chặn
tags: []
model: sonnet             # sonnet | opus | haiku (model cuối cùng của lát)
kind_of_work: code  # code | research | design | debug | data | docs | review | qa
rework: 0                   # số lần bị review/QA trả về phải sửa
rework_cause: []            # mỗi lần rework một giá trị: context | spec | gate | model | other
escalations: []             # các lần nâng model, vd [sonnet>opus]
tasks: [task_21b437d5a454]  # task id Orca của các worker đã làm lát này
owner: worker             # worker | bot:<tên> | chủ nhân
updated: 2026-12-16
---

## Tóm tắt
Trên kho không cho đọc ẩn danh `public/` (R2 không có bucket policy), media công khai bị redirect tới link không ký nên ảnh hỏng. Sửa để plugin chỉ dùng link không ký khi đã kiểm là đọc được; còn lại dùng link có ký (xem được nhưng CDN không cache). Chủ nhân quyết định ngày 16/12/2026: sửa trước và phát hành 1.0.2, không đăng 1.0.1, giữ nguyên tag `v1.0.1`.

## Bối cảnh
- Lỗi lộ ra khi đọc code sau lát 6.2: `S3StorageMediaUpDownloader.download()` chọn `client.publicUrl(key)` mỗi khi media công khai nằm trong `public/`, không hỏi kho có cho đọc ẩn danh không.
- Chỗ khác trả `publicUrl` ra ngoài: không có. `publicUrl(` chỉ được gọi ở downloader và bên trong `S3StorageClient` (thăm dò đọc ẩn danh).

## Cách tái hiện lỗi
Chạy `S3StorageMediaDownloadIntegrationTest` (cần MinIO local: `docker compose up -d`) trên code trước khi sửa: bucket mới, không có policy, một media công khai có khoá `site/public/images/v1/a.png`. `download()` ghi `Location` là `http://127.0.0.1:9100/<bucket>/site/public/images/v1/a.png` không có `X-Amz-Signature`, mà link đó trả 403 khi tải ẩn danh. Test `publicMediaWithClosedPublicPrefixRedirectsToSignedUrlTest` trượt ở dòng kiểm `X-Amz-Signature=`. Đã chạy được ngày 16/12/2026 trước khi sửa.

## Done means
- [x] Public/ không đọc được hoặc chưa biết: redirect bằng `presignedGetUrl`; chỉ dùng `publicUrl` khi đã kiểm là đọc được.
- [x] Kho mở `public/` đúng cách vẫn dùng `publicUrl` như cũ, kể cả Public base URL.
- [x] `Cache-Control` của redirect theo loại link thật (link có ký: `private, no-store`, nên không bị cache lâu hơn hạn link).
- [x] Media riêng tư giữ nguyên: không bao giờ ra `publicUrl`, vẫn bị từ chối khi key chưa nằm trong `private/`.
- [x] Kết quả kiểm được nhớ; không kiểm mỗi lượt tải.
- [x] Chữ trạng thái "Không đọc được" và hướng dẫn trên trang admin đúng với hành vi mới, đủ vi và en; không đổi điều kiện chặn bật khi `private/` bị lộ.
- [x] Unit test cho từng mục; integration test MinIO ở hai trạng thái; `mvn -B verify` xanh; `scripts/e2e-external.sh` chạy với MinIO local.
- [x] Check `verify` của PR #14 xanh trên commit `254a156` và `1c15580`.

## Đã làm
Ngày 16/12/2026:
- `S3StorageClient.canServePublicUrl()` trả về kết quả nhớ của `isPublicPrefixReadable()`. Bản nhớ (`S3StoragePublicReadMemo`) nằm trong từng `S3StorageClient`, nên đổi cài đặt (client mới) thì kiểm lại. Hạn nhớ: 5 phút cho kết quả kiểm được (đọc được hay không), 1 phút khi lần kiểm lỗi (lúc đó dùng link có ký, không kiểm dồn dập). Nhiều request cùng lúc chỉ có một request đi kiểm; các request còn lại không chờ mà dùng link có ký. Lần kiểm lỗi được bắt, ghi log cảnh báo, không làm hỏng request tải file.
- `isPublicPrefixReadable()` (nút "Kiểm tra lại" của admin) cũng ghi kết quả vào bản nhớ của client đang dùng trong tiến trình admin. Admin và web chạy riêng tiến trình, mỗi bên có bản nhớ riêng: bên web biết kết quả mới sau tối đa 5 phút (hạn nhớ), không dựa vào bên admin báo.
- `S3StorageMediaUpDownloader.download()`: `publicUrl = readable && isPublicKey && client.canServePublicUrl()`; media riêng tư hoặc key chưa trong `private/` không đi qua nhánh này. `redirectCacheControl` giữ nguyên, nay nhận cờ đúng với link thật.
- Trang admin: đổi hướng dẫn "Truy cập công khai", chữ trạng thái "Không đọc được" (nay nêu dùng link có ký, không cache qua CDN) và mô tả "Thời hạn link có ký" ở `messages.properties` và `messages_vi.properties`. Không đổi điều kiện chặn bật khi `private/` bị lộ.
- Số phiên bản 1.0.2 ở `pom.xml` (4 file) và `module.properties` (2 file). Không sửa README, `docs/`, `marketplace/` (thuộc lát 6).
- `S3ExternalEndpointE2ETest`: bước bucket policy kiểm thêm `canServePublicUrl()` khớp kết quả đọc ẩn danh và ghi loại link media công khai vào báo cáo.
- Chuyển `describe(...)` từ `S3StorageClient` sang `S3ClientUtils` để không vượt giới hạn số phương thức của checkstyle.

## Còn thiếu / rủi ro
- Đã thay bằng lát 6.7: lần kiểm nay chạy ở luồng nền, các mục dưới đây về lần kiểm trên luồng request và về "dùng link có ký khi request khác đang kiểm" không còn đúng.
- Request đầu tiên sau mỗi hạn nhớ chạy lần kiểm ngay trên luồng của nó (ghi, đọc, xoá một object thử, tối đa vài giây nếu kho chậm). Chưa chuyển sang kiểm nền để tránh thêm luồng; nếu thấy chậm thì làm sau.
- Sau khi admin mở quyền đọc `public/`, bên web có thể còn dùng link có ký tối đa 5 phút; ngược lại nếu quyền đọc bị gỡ ngoài plugin, ảnh có thể hỏng tối đa 5 phút trước khi bản nhớ hết hạn.
- Chưa thử với R2 thật và với EzyPlatform thật: thuộc lát 05.

## Bằng chứng
- Test: `S3StoragePublicReadMemoTest` (7), `S3StorageMediaUpDownloaderTest` (3 ca mới), `S3StorageMediaDownloadIntegrationTest` (3, MinIO), `mvn -B install` xanh (sdk 281 test, 10 bỏ qua do bộ e2e ngoài; admin 117; web 1).
- `flow/s3-storage/bang-chung/261216-p06-s04-e2e-minio-sua-redirect.txt` (MinIO local, không phải R2): `SUMMARY pass=11 fail=0 skip=4`, bước policy báo `publicMediaLink=unsigned`.
- PR #14: https://github.com/tuntran/ezyplatform-s3-storage/pull/14
