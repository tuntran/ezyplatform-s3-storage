# Phase 6b: kiểm thử giao diện end-to-end trên trình duyệt thật (issue #1)

Thời gian: 2026-12-10, 14:35-14:48 (Asia/Saigon). Nhánh `tuntran/feat-s3-storage-plugin`.
Trình duyệt: Google Chrome, chỉ dùng profile `ezy` ("Ezy Bot"). Mỗi tab được mở bằng `chrome-profile open --json --no-activate ezy <url>`
rồi gắn vào Chrome DevTools MCP theo mã `cdp-open=<token>`. Không đụng tới tab nào khác. Các tab đã mở đều đã đóng khi xong.
Môi trường: bản sao EzyPlatform 1.6.3 để thử nghiệm (admin http://localhost:9290, web http://localhost:8280), MinIO `127.0.0.1:9100`,
bucket `ezy-media`, prefix `site`. Báo cáo này không ghi mật khẩu, token hay secret.

Ảnh chụp nằm trong `docs/screenshots/e2e/`. Đây là ảnh vùng nhìn thấy, thu về rộng 1512 px, bảng màu 256 màu.
Ở ảnh 03 và 04, khung thông báo của tiện ích Bitwarden ("Unlock to save this login") đã bị tô trắng. Khung này không thuộc trang.

## 1. Bảng kết quả

| # | Bước | Kết quả | Ảnh chụp | Kiểm chứng (DB / MinIO / network) |
|---|---|---|---|---|
| 1 | Đăng nhập admin bằng form, mở trang cài đặt S3 Storage (vi) | PASS (B1 đã sửa, kiểm lại đạt) | `01-admin-settings-vi.png` | Đủ các trường: endpoint, region, bucket, access key, secret key, path-style, prefix, thời hạn link ký, URL công khai/CDN. Ô secret có `type=password`, giá trị rỗng (độ dài 0) và có nhãn "Đã lưu". Công tắc ở trạng thái bật ("Đang bật: tệp media mới được lưu trên S3"). Lỗi: dòng cảnh báo "Hãy lưu endpoint… trước khi bật" vẫn hiện dù cài đặt đã đủ (B1). |
| 2a | Nút "Kiểm tra kết nối" | PASS | `02-test-connection-success.png` | `#s3TestResult` có class `text-success`, nội dung "Kết nối thành công". |
| 2b | Gõ secret sai rồi kiểm tra kết nối, sau đó tải lại trang mà không lưu | PASS | `03-test-connection-wrong-secret.png` | Kết quả `text-danger`: "Kết nối thất bại: Bị từ chối truy cập: hãy kiểm tra access key, secret key và quyền của chúng (AccessDenied)". Sau khi tải lại, ô secret rỗng. `s3_storage_secret_key` không đổi (`updated_at` vẫn là 11:20:12, 44 ký tự đã mã hoá). |
| 3 | Trạng thái đọc công khai và nút mở quyền | PASS | `04-public-read-not-readable.png`, `05-make-public-confirm-dialog.png`, `06-public-read-readable.png` | Để thử, tôi gỡ policy bằng `mc anonymous set none loc/ezy-media/site/public/` (policy thành `{}`). Tải lại trang, trạng thái tự nhận ra "Không đọc được". Bấm "Mở quyền đọc public/" thì hộp xác nhận "Cho phép đọc ẩn danh" hiện ra. Bấm "Huỷ": hộp đóng, policy vẫn `{}`, trạng thái vẫn "Không đọc được". Bấm lại rồi chọn "Đổi bucket policy": trạng thái thành "Đọc được". Policy trở lại đúng một câu lệnh `S3StoragePublicRead`, `s3:GetObject` trên `arn:aws:s3:::ezy-media/site/public/*`. |
| 4 | Tắt rồi bật công tắc | PASS | `07-switch-off.png`, `08-switch-on.png` | Sau khi tắt: chữ "Đang tắt: tệp media được lưu trên ổ đĩa local", DB `ezyplatform_media_up_down_loader_name` = `` (14:37:44). Sau khi bật: chữ "Đang bật", DB = `s3-storage` (14:37:55). Cả hai chiều đều không có hộp xác nhận (xem O2). Trạng thái cuối: bật. |
| 5 | Thư viện media admin: upload một ảnh và một tệp | PASS | `09-admin-add-media-dialog.png`, `10-admin-media-uploaded.png` | Ô "Chỉ người có quyền mới xem được" (`notPublicMedia`) mặc định không tick. Hai request `POST /api/v1/media/add?notPublic=false` trả 200. Id 3051 `b.jpg` (image/jpeg, 42775 B) có key `site/public/images/20261210073849830-aca4830e/9c74…beb.jpg`. Id 3050 `c.ico` (image/vnd.microsoft.icon, 8318 B) có key `site/public/images/20261210073849828-e202691b/ca6e…c6.ico`. `mc stat` khớp kích thước và Content-Type, có `Cache-Control: public, max-age=31536000, immutable`. Thư mục `upload/` không có tệp mới. Thumbnail: `GET /api/v1/media/…ico` trả 302 (`cache-control: public, max-age=60`, `location` là object public), sau đó object trả 200. Với `.jpg` cũng là 302 rồi 200. Ghi chú: danh sách MIME admin chấp nhận chỉ gồm `image/png,image/jpeg,image/vnd.microsoft.icon`, không có PDF, nên tệp thứ hai là `.ico`. |
| 6 | Chi tiết media: tick "Chỉ người có quyền mới xem được", lưu, rồi bỏ tick | PASS (B2 đã sửa, kiểm lại đạt) | `11-admin-media-private-detail.png`, `12-admin-media-public-again.png` | Sau khi tick và bấm "Cập nhật": DB `public_media=0`, key mới `site/private/images/20261210073938761-a5a040ca/…`, chỉ còn một object nằm trong `private/`. Ảnh trong admin vẫn xem được. `fetch(…, {cache:'no-store'})` trả 200 qua link ký (`X-Amz-Signature`). Sau khi bỏ tick: `public_media=1`, key mới `site/public/images/20261210074014323-e2542288/…`, object trong private/ đã bị xoá. Lỗi B2: trong 60 giây đầu, fetch thường của trình duyệt đi theo lệnh 302 đã cache tới key public cũ (đã bị xoá) và nhận 404. |
| 7 | Thay ảnh từ giao diện admin ("Thay thế") | PASS | `13-admin-media-replaced.png` | Key đổi từ `…74014323-e2542288/…` sang `…74033730-871392c9/…` (8234 B). Object cũ đã bị xoá, tên media giữ nguyên. Hộp chi tiết hiện ảnh mới 400x300 "REPLACED" (giao diện core thêm `?v=`). Một fetch không có `?v=` trong vòng 60 giây vẫn đi theo 302 cũ và nhận ảnh cũ từ cache (B2). `upload/` không có tệp mới. |
| 8 | Xoá media trong giao diện admin, rồi xoá vĩnh viễn | PASS | `14-admin-media-removed-list.png`, `15-admin-media-permanently-deleted.png` | Lần "Xoá" đầu: `status=REMOVED`, object còn. Lọc "Trạng thái: Đã loại bỏ", mở media, bấm "Xoá" lần hai: `ezy_medias` và `ezy_unique_data` của id 3051 không còn dòng nào, MinIO không còn object `9c74bb9a…`. Cả hai lần xoá đều không có hộp xác nhận (đây là hành vi của core). |
| 9 | Web: alice đăng nhập, upload, chuyển private, xem, rồi public lại | PASS, nhưng phải chạy bằng JS fetch (không có giao diện web) | `16-web-home-no-login-ui.png`, `17-web-alice-upload-public.png`, `18-web-alice-private-view.png`, `19-web-alice-public-again.png` | Bản thử nghiệm không có giao diện đăng nhập hay tài khoản trên web. Theme `welcome` chỉ có `home.html` và `page.html`. `/login`, `/account`, `/account/edit` đều ra trang 404 "Không tìm thấy". ezylogin không có controller GET cho trang login, vì login modal là fragment của theme. Vì vậy tôi chạy JS trong tab web: `POST /ezylogin/api/v1/login` trả 200 và đặt cookie `accessToken`. Tệp được chọn bằng một `<input type=file>` gắn thêm vào trang, gửi bằng `FormData` tới `POST /api/v1/media/add`, trả 200: id 3052, `uploadFrom=USER`, `publicMedia=true`, key `site/public/…c1a89532/…`, `upload/` không có tệp mới. Ảnh hiện trong tab. `PUT /api/v1/media/<tên>/unpublic` trả 204. Key mới nằm trong `site/private/…f7780528/…`. Alice xem được (200 qua link ký). curl ẩn danh trả 404, bob trả 404, URL object không ký trả 403. `PUT …/public` trả 204, key mới nằm trong `site/public/…32c9f963/…`. |
| 10 | Mở `http://localhost:8280/api/v1/media/<tên>` của media public ngay trong tab | PASS (B2 đã sửa, kiểm lại đạt) | `21-web-public-media-url-renders.png`, `20-cached-redirect-fixed.png` | Mở lần đầu lúc 14:44:00, 36 giây sau khi upload: Chrome dùng 302 đã cache và tới key cũ `…c1a89532…`. Key này đã bị xoá khi chuyển private, nên MinIO trả 404 `NoSuchKey` (B2). Mở lại lúc 14:44:33, khi cache đã hết hạn: chuỗi redirect là `localhost:8280/api/v1/media/…` 302 tới object `…32c9f963…` 200, `image/png`, `cache-control: public, max-age=31536000, immutable`, ảnh hiện ra. curl ẩn danh: `HTTP/1.1 302`, `Cache-Control: public, max-age=60`, `Location` trỏ tới object public. Object trả `200`, `Cache-Control: public, max-age=31536000, immutable`, `Content-Type: image/png`. |
| 11 | Chuyển tệp local cũ | PASS | `22-legacy-local-media-served-locally.png`, `23-migration-confirm-dialog.png`, `24-migration-running.png`, `25-migration-completed.png` | Lúc 14:44:43, tôi đặt loader thành `''` và `updated_at=now()`, rồi chờ 20 giây. Upload `legacy.png` qua giao diện admin được id 3053, chưa có khóa meta, tệp mới nằm ở `upload/images/8c8696e5….png` (sha256 `2764c80d…`). Lúc 14:45:17, đặt lại `s3-storage` với `updated_at=now()` và chờ 20 giây. Media cũ hiện từ local: fetch trả 200 thẳng từ `localhost:9290`, không redirect. Bấm "Chuyển tệp local lên S3" thì hiện hộp xác nhận "Tải lên mọi tệp media local chưa có trên S3. Tệp local được giữ nguyên. Tiếp tục?". Chọn "Bắt đầu chuyển". Tiến độ ghi lại được: "Đang chạy 0 / 29" rồi "Hoàn tất 29 / 29, Đã chuyển 1, Bỏ qua 28, Thiếu 0, Lỗi 0". Thanh tiến độ hiện 100%. Media 3053 có key `site/public/images/20261210074601444-63410df5/…`, object nằm trong MinIO. Tệp local vẫn còn, `shasum -c` báo OK. Web ẩn danh nhận 302 tới object S3. |
| 12 | Đổi ngôn ngữ vi/en bằng nút chọn ngôn ngữ của admin | PASS | `26-admin-language-switcher.png`, `27-admin-settings-en.png`, `28-admin-settings-en-public-migration.png`, `29-admin-settings-vi-public-migration.png` | Nút hình địa cầu mở menu ngôn ngữ. Chọn "Tiếng Anh / English" thì vào `?lang=en`, tiêu đề là "Settings / S3 Storage settings / Connection / Public access / Migrate local files", trạng thái "Active: new media files are stored on S3". Không còn khóa thô nào (`??…??`, `#{…}`, `js.s3_storage.*`). Quay về `?lang=vi` thì các tiêu đề trở lại tiếng Việt. Console không có lỗi hay cảnh báo. |

Tổng: 12/12 bước đạt yêu cầu chức năng. Lần chạy đầu tìm ra hai lỗi (B1, B2). Cả hai đã được sửa và kiểm lại đạt lúc 14:52-14:54 (mục 2). Các quan sát O1-O6 liệt kê bên dưới.

Ghi chú: ô bước 1, 6 và 10 mô tả lần chạy đầu (trước khi sửa). Ảnh `01-admin-settings-vi.png` và `27-admin-settings-en.png` đã được chụp lại sau khi sửa. Ảnh `20-bug-cached-redirect-old-key-404.png` đã bị xoá, thay bằng `20-cached-redirect-fixed.png`.

## 2. Lỗi tìm thấy

### B1. Dòng cảnh báo "cài đặt chưa đủ" luôn hiện (lỗi giao diện, mức nhẹ nhưng gây hiểu nhầm). ĐÃ SỬA

- Kiểm lại lúc 14:52, sau khi bản sửa được triển khai và admin/web khởi động lại lúc 14:51. Plugin đang bật, mở `/s3-storage/settings?lang=vi` và `?lang=en`.
  `#s3IncompleteText` và `#s3StatusMessage` giờ là `div` với class `small text-warning d-none` / `small text-danger d-none`,
  và `display` tính ra là `none`. Dòng cảnh báo không còn hiện. Ảnh chụp lại: `01-admin-settings-vi.png`, `27-admin-settings-en.png`. Kết quả: PASS.
- Mô tả lỗi ban đầu:

- Tái hiện: cài đặt đã đủ và plugin đang bật (`complete=true`, `active=true`). Mở `/s3-storage/settings`.
- Kỳ vọng: dòng "Hãy lưu endpoint, bucket, access key và secret key trước khi bật." / "Save the endpoint, bucket… before enabling" bị ẩn.
- Thực tế: dòng này vẫn hiện bằng chữ vàng, ngay dưới trạng thái "Đang bật" (`01-admin-settings-vi.png`, `27-admin-settings-en.png`).
- Nguyên nhân (đã kiểm chứng trong DOM): phần tử `#s3IncompleteText` có cả class `d-block` và `d-none`
  (`s3-storage-admin-plugin/src/main/resources/templates/s3-storage/settings.html` dòng 43-44, và `settings.js` dòng 67
  bật tắt `d-none`). Trong Bootstrap 4, `d-block` được khai báo sau `d-none` và cả hai đều có `!important`, nên `display` tính ra là `block`.
  `#s3StatusMessage` (dòng 47) cũng dùng `d-block d-none`. Hiện phần tử này rỗng nên không thấy gì, nhưng `display` của nó cũng là `block`.
- Hướng sửa gợi ý (phase này không sửa): không để `d-block` và `d-none` cùng nằm trên một phần tử. Ví dụ, bọc nội dung trong một phần tử
  chỉ bật tắt `d-none`, hoặc để JS bật tắt `d-block` thay cho `d-none`.

### B2. Lệnh 302 được cache 60 giây trỏ tới key đã bị xoá sau khi đổi public/private hoặc replace (chức năng, mức trung bình). ĐÃ SỬA

- Bản sửa: lệnh 302 tới link public giờ gửi `Cache-Control: public, no-cache`. Object vẫn giữ cache dài `public, max-age=31536000, immutable`.
  curl ẩn danh lúc 14:53 cho kết quả: `HTTP/1.1 302`, `Cache-Control: public, no-cache`, sau đó object trả `200`, `Cache-Control: public, max-age=31536000, immutable`.
- Kiểm lại trong admin lúc 14:53:11 với media 3050 `c.ico`: fetch thường để trình duyệt cache 302 tới key public. Mở chi tiết, tick "Chỉ người có quyền mới xem được", bấm "Cập nhật".
  Fetch thường ngay sau đó trả 200 tới `site/private/images/20261210075309106-c725da3f/…` qua link ký, không còn 404.
  Bỏ tick thì fetch thường trả 200 tới key public mới `…075315350-8abdf308/…`. Media 3050 trở lại public.
- Kiểm lại trên web lúc 14:53:24-14:53:35 với media 3052 của alice: fetch thường tới key public `…32c9f963…`, rồi `PUT …/unpublic` trả 204.
  Fetch thường trả 200 tới key private `…075324802-35386553…` qua link ký. `PUT …/public` trả 204. Fetch thường trả 200 tới key public mới `…075325672-299337bf…`.
  Sau đó mở `http://localhost:8280/api/v1/media/<tên>` trong tab, khoảng 10 giây sau lần tải đầu, tức là vẫn trong khoảng 60 giây cũ.
  Network cho thấy chuỗi redirect tới đúng key mới `…299337bf…` và trả 200 `image/png`, ảnh hiện ra. Lỗi 403 duy nhất là của `/favicon.ico` trên MinIO.
  Ảnh: `20-cached-redirect-fixed.png`. Kết quả: PASS.
- Mô tả lỗi ban đầu:

- Tái hiện 1 (web, ảnh cũ `20-bug-cached-redirect-old-key-404.png`, đã thay bằng ảnh sau khi sửa): alice upload ảnh public và trình duyệt tải ảnh qua `/api/v1/media/<tên>`.
  Trong vòng 60 giây, chuyển ảnh sang private rồi về public. Mở lại `http://localhost:8280/api/v1/media/<tên>`.
  Chrome dùng 302 đã cache (`Cache-Control: public, max-age=60`) và tới key cũ `…c1a89532…`, đã bị xoá khi chuyển prefix. Kết quả là 404 `NoSuchKey` từ MinIO.
  Sau 60 giây thì mở được (ảnh 21).
- Tái hiện 2 (admin): ảnh public đã hiện trong thư viện. Tick "không công khai" rồi lưu. `fetch('/api/v1/media/<tên>')` trả 404 vì đi tới key public cũ.
  Thêm `cache:'no-store'` thì được 200 qua link ký.
- Tái hiện 3 (replace): sau khi replace, fetch thường trong vòng 60 giây vẫn đi theo 302 cũ và trả ảnh cũ nếu trình duyệt đã cache object cũ.
  Nếu chưa cache thì trả 404. Giao diện chi tiết của core không bị ảnh hưởng vì nó thêm `?v=`. Thumbnail trong danh sách không có `?v=`.
- Kỳ vọng: sau khi đổi trạng thái hoặc replace, mở URL media phải ra nội dung đúng ngay, hoặc ít nhất không bị 404.
- Liên quan tới điểm chờ chủ sở hữu quyết định ở `261210-phase6-e2e-evidence.md` mục 5.1 (Cache-Control của 302).
  Hướng xử lý có thể chọn: dùng `no-cache` hoặc `max-age=0` cho 302, hoặc giữ object cũ thêm một thời gian ngắn trước khi xoá.
  Đây là quyết định thiết kế. Phase này không sửa mã.

## 3. Quan sát khác (không phải lỗi của plugin hoặc chỉ là chi tiết nhỏ)

- O1. Trong khoảng tối đa 15 giây sau khi bật lại plugin (bộ nhớ đệm loader của core), cũng như suốt thời gian plugin tắt, mọi media chỉ có trên S3 trả 404.
  Tôi thấy 18-20 lỗi 404 ở trang Media ngay sau khi bật, và khi loader là `''` ở bước 11. Tải lại sau 15 giây thì hết lỗi. Đúng như dòng hướng dẫn trên trang đã nói.
- O2. Tắt công tắc không có hộp xác nhận, dù việc tắt làm mọi media chỉ có trên S3 không mở được ngay. Nên cân nhắc thêm bước xác nhận cho chiều tắt.
- O3. Trong bản thử nghiệm, `admin_url=http://localhost:9090` và `web_url=http://localhost:8080` là cài đặt của core, chép từ bản EzyPlatform thật.
  Vì vậy hộp chi tiết media hiện link "Admin - URL…" / "Web - URL…" trỏ sang cổng của bản thật. Đây là cấu hình môi trường, không phải lỗi plugin.
  Tôi không bấm vào các link này.
- O4. Bản thử nghiệm không có giao diện đăng nhập hay tài khoản trên web (theme `welcome`), nên bước 9 được làm bằng JS fetch trong tab web đã đăng nhập.
  Tệp vẫn do người dùng chọn qua input file. Bước này kiểm chứng API web và hành vi plugin, nhưng không kiểm chứng giao diện của ezyaccount.
- O5. Admin chỉ chấp nhận `image/png, image/jpeg, image/vnd.microsoft.icon`, nên không thử được PDF hay tài liệu. Tệp thứ hai là `.ico`, có `media_type=IMAGE`.
- O6. Lúc 14:35:03, Chrome tự khởi động lại ngay sau khi tôi mở tab đầu tiên. Tab đó mất và MCP báo 403 trong khoảng 30 giây.
  Tôi mở lại tab bằng `chrome-profile open` và làm tiếp. Không đụng tới tab nào khác.

## 4. Trạng thái cuối của bản thử nghiệm

- Loader `ezyplatform_media_up_down_loader_name = s3-storage`. Cài đặt S3 không đổi. Secret không đổi (`updated_at` 11:20:12).
- Policy của bucket giống lúc bắt đầu: `site/public/*` đọc được công khai.
- Media thử còn lại: 3050 `c.ico` (public, S3), 3052 ảnh của alice (public, S3), 3053 `legacy.png` (đã chuyển lên S3, tệp local vẫn giữ theo thiết kế).
  Media 3051 đã bị xoá vĩnh viễn ở bước 8. Thư mục `upload/` chỉ thêm đúng một tệp, là tệp local cũ của bước 11, tạo có chủ đích.
- Tab Chrome: hai tab do tôi mở (admin và web) đã đóng bằng `close_page`. Tab đầu tiên mất khi Chrome khởi động lại.
  Lần kiểm lại cũng mở hai tab mới (admin và web) bằng `chrome-profile open` và đã đóng cả hai.
- Sau lần kiểm lại: media 3050 và 3052 vẫn public, mỗi media chỉ còn một object nằm trong `public/` (key mới).
- Fixture tạm nằm ở `target/ui-fixtures/` (đã nằm trong `.gitignore`) và `/private/tmp/ezy-s3-test/fixtures/`.
