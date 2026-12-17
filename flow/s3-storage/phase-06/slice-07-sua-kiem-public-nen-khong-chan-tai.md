---
kind: slice
id: s3-storage.p06.s07
title: Sửa lần kiểm public/ không chặn request tải (lỗi chặn 1.0.2)
status: done                 # todo | doing | review | done | blocked | dropped
depends_on: [s3-storage.p06.s05]   # phải xong trước
related: []      # liên quan, không chặn
tags: []
model: sonnet             # sonnet | opus | haiku (model cuối cùng của lát)
kind_of_work: code  # code | research | design | debug | data | docs | review | qa
rework: 0                   # số lần bị review/QA trả về phải sửa
rework_cause: []            # mỗi lần rework một giá trị: context | spec | gate | model | other
escalations: []             # các lần nâng model, vd [sonnet>opus]
tasks: [task_27af4c1d42ac]                   # task id Orca của các worker đã làm lát này
owner: worker             # worker | bot:<tên> | chủ nhân
updated: 2026-12-17
---

## Tóm tắt
Review độc lập ngày 16/12/2026 tìm ra lỗi chặn phát hành 1.0.2: khi nhiều ảnh tải cùng lúc hoặc server không đọc được CDN, kho đã mở `public/` bị chuyển sang link có ký trỏ về endpoint nội bộ nên ảnh vỡ. Lát này chuyển lần kiểm `public/` sang luồng nền, tách kết quả kiểm thành ba loại và giữ kết quả cũ, để không request tải nào phải chờ và một lỗi CDN thoáng qua không đổi link.

## Done means
- [x] Không request tải nào chờ lần kiểm `public/`; lần kiểm chạy ở luồng nền daemon, mỗi client tối đa một lần cùng lúc, dừng khi client đóng.
- [x] Kết quả kiểm có ba loại: đọc được, bị từ chối (3xx/4xx, hoặc 200 sai nội dung), không kiểm được (lỗi mạng, timeout, 5xx, 429, ghi object thử lỗi).
- [x] Kết quả dứt khoát (đọc được hoặc bị từ chối) nhớ 5 phút, vẫn dùng trong lúc kiểm lại và khi lần kiểm lại không kết luận; không kiểm được thì thử lại sau 1 phút.
- [x] Chưa có kết quả dứt khoát: có Public base URL thì link công khai, không thì link có ký.
- [x] Nút admin vẫn kiểm trực tiếp và ghi kết quả dứt khoát vào bản nhớ; `isPrivatePrefixReadable` và điều kiện chặn bật không nới.
- [x] Object thử luôn được xoá, kể cả khi ghi quá hạn; request của lần kiểm nền dùng timeout 3 giây.
- [x] Region để trống: hỏi region dùng timeout 3 giây, một request hỏi cùng lúc, lỗi nhớ 10 giây; upload vẫn dùng timeout dài.
- [x] Test tái hiện (trượt trước khi sửa, đạt sau khi sửa); `mvn -B verify` xanh; `e2e-verify.sh` 64/64; chạy lại R2 thật và dọn sạch.

## Đã làm
Ngày 16/12/2026:
- `S3StoragePublicReadMemo` viết lại: `get(probe)` không bao giờ chờ, trả kết quả dứt khoát gần nhất hoặc `UNKNOWN`, và khi đến hạn thì đẩy lần kiểm sang một luồng daemon (`s3-storage-public-read-probe`, một luồng, tự thôi sau 5 giây rảnh). `close()` đặt cờ đóng và ngắt luồng; sau khi đóng không còn lần kiểm nào.
- `S3StorageClient`: `canServePublicUrl()` trả `true` khi kết quả cũ là đọc được; `false` khi bị từ chối; chưa có thì `true` nếu có Public base URL (như 1.0.1), `false` nếu không. Phép kiểm chung `probeAnonymousRead` đặt lệnh ghi vào trong `try` để lệnh xoá luôn chạy; lần kiểm nền dùng timeout 3 giây cho ghi, xoá và tải ẩn danh. `isPublicPrefixReadable()` (nút admin) vẫn kiểm trực tiếp với timeout cũ và chỉ ghi vào bản nhớ khi kết quả dứt khoát. `isPrivatePrefixReadable()` giữ nguyên ý nghĩa (chỉ `true` khi đọc được).
- `S3ClientUtils.anonymousRead` phân loại: 200 đúng nội dung là đọc được; 200 sai nội dung, 3xx, 4xx (kể cả 400 của R2) là bị từ chối; lỗi mạng, timeout, 5xx và 429 là không kiểm được.
- `S3Request` có `timeoutMillis` tuỳ chọn; `S3HttpClient` dùng nó cho cả hai kiểu gửi. `resolveRegion()` khoá một request hỏi region (timeout 3 giây); nếu hỏi lỗi thì trong 10 giây các request sau lỗi ngay thay vì hỏi lại. Lệnh upload và tải vẫn dùng timeout dài.
- Hằng `PUBLIC_READ_FAILURE_TTL_MILLIS` đổi tên thành `PUBLIC_READ_RETRY_TTL_MILLIS`.
- Test mới `S3StoragePublicReadBackgroundTest` (14 ca, S3 giả và CDN giả bằng HTTP server): 20 request cùng lúc ở ba thời điểm với kho mở có Public base URL; CDN lỗi 503 hoặc không phân giải được vẫn link công khai; kho đóng không Public base URL ra link có ký; đổi từ mở sang đóng; kho treo không giữ request (có và không Public base URL, region trống chỉ hỏi một lần); đóng client dừng luồng nền; ghi quá hạn vẫn bị xoá; `isPrivatePrefixReadable` không nới; nút admin ghi kết quả vào bản nhớ. `S3StoragePublicReadMemoTest` viết lại (10 ca). `S3StorageMediaDownloadIntegrationTest` thêm ca chuyển sang link thường sau lần kiểm nền với MinIO.
- `scripts/e2e-r2-platform.py cleanup`: dừng với mã 2 trước request đầu tiên nếu tiền tố trong `--state` không đúng dạng `e2e-<12 số>-<8 hex>`, nếu `mediaIds` không phải số nguyên, hoặc nếu `E2E_ADMIN_URL` không trỏ tới máy local.
- Tài liệu (`docs/architecture.md`, hai hướng dẫn người dùng, hai bài chợ về file công khai, `notes-1.0.2.txt`) sửa câu về hạn nhớ 5 phút, 1 phút và lúc chưa có kết quả.
- Báo cáo review đưa vào `bang-chung/261216-p06-review-doc-lap-1-0-2.md` (bỏ đường dẫn máy cá nhân).

## Còn thiếu / rủi ro
- Không làm trong bản này (theo quyết định của chủ nhân): điểm 5 của báo cáo (link có ký đổi từng giây nên trình duyệt không dùng lại ảnh đã tải; video xem lâu hơn hạn link có thể lỗi khi tua) và các điểm nhỏ: `Cache-Control` dài của object qua link có ký; admin và web nhớ riêng; bằng chứng 3g của R2 còn gián tiếp; policy của bucket test không khôi phục được nếu bị tắt ngang; thứ tự phát hành (docs hoặc `marketplace/` lên `main` đồng bộ trang chợ ngay).
- Lần đầu chạy `e2e-verify.sh` ngay sau khi khởi động lại bản thử có 9 mục trượt (media công khai upload từ admin nằm trong `upload/` cục bộ); chạy lại ngay thì 64/64. Chưa xác định chắc nguyên nhân (nghi plugin admin chưa nhận cài đặt kịp lúc khởi động); upload không đi qua phần đã sửa.
- Mốc thời gian vẫn là hai phía (admin và web) nhớ riêng: bên web có thể dùng kết quả cũ tối đa 5 phút sau khi quyền đọc đổi.
- Hỏi region với timeout 3 giây cũng áp dụng cho lần upload đầu khi Region để trống; kho phản hồi hỏi region chậm hơn 3 giây sẽ lỗi trong 10 giây rồi thử lại.
- Chưa dựng trình duyệt cho kịch bản kho có CDN riêng và endpoint nội bộ; kịch bản đó chỉ được kiểm ở lớp client bằng S3 giả.

## Bằng chứng
- `flow/s3-storage/bang-chung/261216-p06-s07-test-tai-hien-truoc-sau.txt`: trước khi sửa 10/14 ca trượt, sau khi sửa 23/23 đạt (cùng bộ memo).
- `mvn -B verify` (qua `ak host gate`): sdk 298 test (10 bỏ qua do bộ e2e ngoài), admin 117, web 1; checkstyle sạch.
- `flow/s3-storage/bang-chung/261216-p06-s07-e2e-minio-kiem-nen.txt`: MinIO, 64 đạt, 0 trượt.
- `flow/s3-storage/bang-chung/261216-p06-s07-e2e-r2-kiem-nen.txt`: R2 thật, 16 đạt, 0 trượt; lần tải đầu 65 ms (không chờ lần kiểm), bộ theo dõi thấy một object thử đang được kiểm nền; đã dọn tiền tố (0 object còn lại).
- `flow/s3-storage/bang-chung/261216-p06-review-doc-lap-1-0-2.md`.
- PR #14 (merge `6554935`), phát hành trong 1.0.2 công khai trên chợ ngày 17/12/2026.
