---
kind: slice
id: s3-storage.p06.s05
title: Chạy 1.0.2 trong EzyPlatform với R2 thật
status: done                # todo | doing | review | done | blocked | dropped
depends_on: [s3-storage.p06.s04]   # phải xong trước
related: []      # liên quan, không chặn
tags: []
model: sonnet             # sonnet | opus | haiku (model cuối cùng của lát)
kind_of_work: qa  # code | research | design | debug | data | docs | review | qa
rework: 0                   # số lần bị review/QA trả về phải sửa
rework_cause: []            # mỗi lần rework một giá trị: context | spec | gate | model | other
escalations: []             # các lần nâng model, vd [sonnet>opus]
tasks: [task_1394df000501]                   # task id Orca của các worker đã làm lát này
owner: worker
updated: 2026-12-16
---

## Tóm tắt
Cài bản 1.0.2 vào EzyPlatform 1.6.3 thử (`/tmp/ezy-s3-test`) và chạy với bucket R2 `s3-storage-plugin-e2e` của chủ nhân: lưu cài đặt qua API admin, upload media công khai và riêng tư từ admin và web, kiểm link có ký, đổi công khai/riêng tư, thay file, xoá, bảo mật secret, rồi dọn. Không ghi key, account ID, endpoint hay link ký vào repo, PR hay log.

## Done means
- [x] Media công khai trên R2 xem được trong trình duyệt qua link có ký, `Cache-Control: private, no-store` (3c).
- [x] Media riêng tư vẫn bị từ chối khi chưa đăng nhập đúng quyền (3e).
- [x] Trang cài đặt hiện đúng trạng thái "Không đọc được (dùng link có ký, không cache qua CDN)" và chữ hướng dẫn mới trên R2 (3a, 3b, kiểm bằng văn bản).
- [x] Bằng chứng đã che, ghi vào `bang-chung/`.
- [x] `scripts/e2e-verify.sh` với MinIO trên 1.0.2: 64 đạt, 0 trượt, 0 bỏ qua (không có test nào phải sửa vì giả định cũ; kho MinIO của bản thử đã mở `public/`, nên media công khai vẫn ra link không ký).

## Đã làm
Ngày 16/12/2026:
- Dựng lại bản thử: state, cài đặt và mật khẩu cũ đã mất nên thư mục cũ đổi tên `/tmp/ezy-s3-test.old`, cài lại sạch bằng `ezyplatform-ctl.sh install` (1.6.3, admin 9290, web 8280, MySQL riêng 3316), cài ezylogin và ezyaccount, build và cài 1.0.2 từ HEAD bằng `ezydev.sh export`, tạo user `alice`, `bob`, bật `resources.upload.enable` cho web, chạy headless. Bản `~/ezyplatform`, DB dev khác và container dovekie không bị đụng.
- Chạy `e2e-verify.sh` với MinIO: 64/64 (`261216-p06-s05-e2e-minio-1-0-2.txt`).
- Token R2: `--check-only` đạt. Chạy lại bộ e2e lớp client với R2 cho thấy xác thực còn hiệu lực (PASS connection, upload, presigned, sai secret, policy, dọn, guard); một bước (`list-pagination`) trượt do `connect timed out` nhất thời của mạng, không phải lỗi xác thực hay lỗi plugin; không đưa vào bằng chứng.
- Thêm `scripts/e2e-r2-platform.py` (lệnh `run` và `cleanup`): nạp key lúc chạy, dừng với mã 2 trước request đầu tiên nếu bucket khác `s3-storage-plugin-e2e`, mọi request tới R2 phải nằm dưới `/<bucket>/<tiền-tố-lần-chạy>/`, che account ID, key, secret, endpoint và chữ ký trước khi ghi.
- Lần chạy chính, tiền tố `e2e-261216141546-b64e03eb`: `SUMMARY pass=16 fail=0` (`261216-p06-s05-e2e-r2-1-0-2.txt`). Lần chạy đầu (tiền tố khác) có 2 mục trượt do test coi mã 403 là duy nhất, trong khi R2 trả `400 InvalidArgument` cho GET không ký; đã sửa test (nhận 400, 401, 403 và nội dung không phải ảnh), đã dọn tiền tố đó, rồi chạy lại.

Kết quả từng mục (R2 thật, qua admin và web thật):
| Mục | Kết quả |
|---|---|
| 3a Kết nối, `public/` không đọc được, `private/` không lộ, bật | Đạt: test kết nối thành công; trạng thái `NOT_READABLE` (không phải `PRIVATE_EXPOSED`); bật trả 200. |
| 3b Nút "Mở quyền đọc public/" | Đạt: API trả 400 `notSupported` (chi tiết `NotImplemented`), không 500; qua giao diện hiện toast "Không thể đổi bucket policy: Dịch vụ lưu trữ này không hỗ trợ (NotImplemented)"; trạng thái vẫn "Không đọc được"; cài đặt và trang cài đặt (200) nguyên vẹn, plugin vẫn bật. |
| 3c Upload công khai từ admin và web; link ẩn danh | Đạt: cả hai key nằm trong `public/`; web ẩn danh và admin có token đều nhận 302 tới link có ký trong `<tiền-tố>/public/`, `Cache-Control: private, no-store`, tải về trùng SHA-256 với file gốc, `Content-Type: image/png`. Trình duyệt: ảnh `naturalWidth=150`, `naturalHeight=150`. |
| 3d Link không ký | Đạt: R2 từ chối, `400 InvalidArgument`, thân không phải ảnh. |
| 3e Media riêng tư | Đạt: key trong `private/`; khách và bob nhận 404; chủ sở hữu (alice) nhận 302 link có ký và tải trùng SHA-256; link không ký của object riêng tư bị từ chối (400). |
| 3f Đổi công khai/riêng tư, thay file, xoá | Đạt: unpublic 204, key sang `private/`, object cũ biến mất, ẩn danh 404; public lại 204, key về `public/`, object `private/` biến mất; thay file đổi key, object cũ mất, tải trùng SHA của file mới; xoá lần 1 (REMOVED, 404 ẩn danh) rồi lần 2 (vĩnh viễn): mọi object của media đó biến mất. |
| 3g Lần tải thứ hai trong hạn nhớ | Đạt, chứng cứ gián tiếp: lần tải đầu (có kiểm `public/`) 590 ms, lần thứ hai 10 ms; một luồng liệt kê `public/` và `private/` liên tục không thấy object thử nào ở cả hai lần (object thử sống quá ngắn nên không bắt được ở lần đầu, nên chưa chứng minh trực tiếp). Hành vi nhớ được chứng minh trực tiếp bởi `S3StoragePublicReadMemoTest`. |
| 3h Secret | Đạt: API (lưu và đọc cài đặt) không chứa secret; DB lưu kiểu `PASSWORD`, không chứa secret rõ; `secretKeySet=true`; ô secret trên trang rỗng. |

- Kiểm UI bằng văn bản (không mở lại PNG để tự kiểm): trường cài đặt đúng giá trị (bucket, region `auto`, path-style bật, prefix, Public base URL trống); "Kiểm tra lại" giữ "Không đọc được (dùng link có ký, không cache qua CDN)"; hộp xác nhận "Cho phép đọc ẩn danh" hiện đúng bucket và tiền tố; không có lỗi trang.
- Trình duyệt: `chrome-profile` không có khoá `ak-chromeprofile`, và Chrome DevTools MCP đang gắn với Chrome chính của chủ nhân (không được dùng), nên dùng `agent-browser` (trình duyệt riêng, phiên `p06s5`, đã đóng).
- Ảnh cho chủ nhân (ngoài repo, endpoint và access key trong ô đã che trước khi chụp): `/Users/tuntran/s3-storage-e2e-screenshots/admin-settings-r2.png` và `/Users/tuntran/s3-storage-e2e-screenshots/web-public-image-r2.png`.
- Dọn: `cleanup` xoá media của lần chạy và xác nhận tiền tố trống (0 object); plugin tắt, cài đặt R2 trong DB bị ghi đè bằng cài đặt MinIO local, quét DB không còn giá trị R2; quét log thử, tệp tạm và toàn bộ file thay đổi trong repo: không có account ID, access key hay secret. Đã tắt admin, web, MySQL thử, MinIO và máy chủ cookie tạm; xoá thư mục tạm của lần chạy. File key và bucket giữ nguyên.
- Không có lỗi ở `src/main`, không đổi `src/test`.

## Còn thiếu / rủi ro
- Chưa đo trực tiếp (chỉ gián tiếp qua thời gian và luồng liệt kê) việc lần tải thứ hai không ghi object thử lên R2; cần proxy ghi request nếu muốn chứng minh trực tiếp.
- Hạn nhớ 5 phút giữa admin và web vẫn như mô tả ở lát 6.4.
- Tài liệu phải sửa ở lát 6.6 (không sửa trong lát này): `docs/user-guide.en.md` dòng 384-387 và 401-404; `docs/user-guide.vi.md` dòng 372-375 và 390-392; `docs/architecture.md` dòng 414-415 (còn nói R2 mới thử ở lớp client, "chưa thử trang cài đặt và luồng upload"; nay đã thử cả hai); `README.md` dòng 20-21 và 152 (nên ghi đã thử trong EzyPlatform thật); `marketplace/description.html` dòng 21 và 51, `marketplace/description.en.html` dòng 21, `marketplace/description.vi.html` dòng 21, `marketplace/gioi-han-va-xu-ly-su-co/content.md` dòng 8 và `content.en.md` dòng 8 (câu "lớp client S3, chưa thử trang cài đặt và luồng upload"); `marketplace/notes-1.0.1.txt` dòng 1-6 (1.0.1 không đăng, cần ghi chú 1.0.2: media công khai trên R2 ra link có ký, không cache CDN). README và docs cũng cần nói rõ mới: trên kho không cho đọc ẩn danh, media công khai vẫn xem được qua link có ký.

## Bằng chứng
- `flow/s3-storage/bang-chung/261216-p06-s05-e2e-minio-1-0-2.txt` (MinIO local, 64/64).
- `flow/s3-storage/bang-chung/261216-p06-s05-e2e-r2-1-0-2.txt` (R2 thật, đã che, 16 đạt).
- `scripts/e2e-r2-platform.py`; PR #14.
