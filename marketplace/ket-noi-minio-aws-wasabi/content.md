Mỗi dịch vụ lưu trữ tương thích S3 có endpoint, region và kiểu địa chỉ riêng. Tài liệu này cho bạn giá trị gợi ý cho MinIO, Amazon S3, Wasabi và Cloudflare R2, và giải thích ô **Truy cập kiểu path-style** để bạn chọn đúng khi dịch vụ của bạn không có trong danh sách.

# Giá trị gợi ý cho từng dịch vụ

**MinIO** và **Cloudflare R2** đã được thử nghiệm với plugin. Amazon S3 và Wasabi chưa thử, hai dòng đó chỉ là điểm xuất phát: hãy dùng **Kiểm tra kết nối** để xác nhận, và đối chiếu với tài liệu của nhà cung cấp.

| Dịch vụ | Endpoint | Region | Path-style | Ghi chú |
|---|---|---|---|---|
| MinIO | `http://127.0.0.1:9100` (hoặc địa chỉ MinIO của bạn) | để trống hoặc `us-east-1` | Bật | Đã thử nghiệm. |
| Amazon S3 (chưa thử) | `https://s3.<region>.amazonaws.com` | region của bucket, ví dụ `ap-southeast-1` | Tắt | Cần tắt chế độ chặn truy cập công khai (Block Public Access) cho chính sách đọc công khai thì nút **Mở quyền đọc public/** mới có tác dụng. |
| Wasabi (chưa thử) | `https://s3.<region>.wasabisys.com` | region của bucket | Bật | Có thể cần bật truy cập công khai ở tài khoản. |
| Cloudflare R2 (đã thử) | `https://<ACCOUNT_ID>.r2.cloudflarestorage.com` | `auto` | Bật | R2 không hỗ trợ bucket policy nên nút **Mở quyền đọc public/** không dùng được, và bạn cũng không cần nó. Xem mục "Cloudflare R2" bên dưới. |

Với Amazon S3, nếu bạn nhập endpoint chung `https://s3.amazonaws.com` cùng một region khác `us-east-1`, plugin tự dùng địa chỉ theo region (`s3.<region>.amazonaws.com`). Cách ổn nhất vẫn là nhập luôn endpoint theo region như bảng trên.

# Cloudflare R2

Ngày 16/12/2026 bản 1.0.2 đã được thử trong EzyPlatform 1.6.3 với Cloudflare R2 thật (region `auto`, path-style): lưu cài đặt, bật plugin, upload từ admin và từ website, xem ảnh trong trình duyệt, media riêng tư, đổi media giữa công khai và riêng tư, thay file và xoá (16 mục đạt, 0 mục trượt). Nút **Mở quyền đọc public/** báo R2 không hỗ trợ. AWS S3 và Wasabi chưa thử.

Cấu hình:

- **Endpoint**: `https://<ACCOUNT_ID>.r2.cloudflarestorage.com`, thay `<ACCOUNT_ID>` bằng account ID của bạn.
- **Region**: `auto`. **Truy cập kiểu path-style**: bật.
- **Access key**: tạo API token R2 chỉ cấp quyền cho đúng một bucket (bucket của plugin), quyền đọc và ghi object.

Media công khai trên R2:

- R2 không hỗ trợ bucket policy: nó trả `501 NotImplemented` khi plugin đọc policy, và plugin dừng ở đó, không gửi lệnh ghi policy. Nút **Mở quyền đọc public/** vì vậy không dùng được với R2, và trạng thái đọc ẩn danh là **Không đọc được**.
- Bạn không cần mở gì để dùng R2. Từ bản 1.0.2, media công khai vẫn xem được qua link có ký, có hạn. CDN không cache các link này. Các bản trước 1.0.2 không hiển thị được media công khai trên bucket đóng như R2.
- Nếu muốn link trực tiếp, cache được, gắn tên miền tuỳ chỉnh hoặc bật `r2.dev` cho bucket rồi điền địa chỉ đó vào ô **URL công khai hoặc CDN**. Cách này không bắt buộc và có một điểm cần lưu ý, nêu ngay dưới đây.
- Cả hai cách đều mở cả bucket, không giới hạn theo thư mục. Plugin ghi một object thử vào `private/` rồi tải nó qua URL công khai; nếu tải được, trạng thái là **Media riêng tư bị lộ** và plugin không bật được (khi đã bật, lưu thay đổi kết nối cũng bị chặn). Vậy với tên miền hoặc `r2.dev` mở cả bucket, plugin không bật được, vì mở như vậy làm lộ media riêng tư, media hạn chế và media trả phí.
- Chỉ dùng link trực tiếp trên R2 khi phía Cloudflare chỉ cho đọc ẩn danh `<tiền tố>/public/` và chặn `private/`. Cách làm đó nằm ngoài plugin và chưa được thử trong dự án này. Bấm **Kiểm tra lại**: trạng thái phải là **Đọc được**.

# Path-style và virtual-host

Cùng một object có hai cách đặt địa chỉ, và ô **Truy cập kiểu path-style** chọn giữa hai cách đó:

- **Bật (path-style)**: `endpoint/bucket/key`, ví dụ `http://127.0.0.1:9100/ezy-media/site/public/images/...`. Đây là giá trị mặc định, dùng cho MinIO và phần lớn dịch vụ tự triển khai.
- **Tắt (virtual-host)**: `bucket.endpoint/key`, ví dụ `https://ezy-media.s3.ap-southeast-1.amazonaws.com/site/public/images/...`. Amazon S3 dùng kiểu này.

Hai điểm cần nhớ:

- Kiểu virtual-host đặt tên bucket vào tên miền, nên máy chủ phải phân giải được `bucket.endpoint`. Với MinIO chạy theo địa chỉ IP hoặc `localhost` thì để path-style.
- Khi endpoint dùng `https` và tên bucket có dấu chấm (ví dụ `media.example.com`), chứng chỉ của dịch vụ không phủ được tên miền `media.example.com.s3...`. Plugin vì thế luôn dùng path-style cho trường hợp này, dù bạn tắt công tắc.

Nếu **Kiểm tra kết nối** báo không kết nối được endpoint hoặc không tìm thấy bucket, hãy thử đổi công tắc này trước.

# Region

Điền region đúng với bucket khi dịch vụ yêu cầu, ví dụ Amazon S3 và Wasabi. Với MinIO và các dịch vụ không dùng region, để trống hoặc điền `us-east-1`. Region chỉ gồm chữ, số, `_` và `-`, tối đa 64 ký tự.

# Phục vụ tệp công khai qua CDN

Muốn tệp công khai đi qua CDN, tạo một bản phân phối CDN có nguồn (origin) là gốc của bucket, ví dụ `https://<bucket>.<endpoint>` hoặc `http://<endpoint>/<bucket>`. Sau đó điền địa chỉ CDN, ví dụ `https://cdn.example.com`, vào ô **URL công khai hoặc CDN**, lưu và bấm **Kiểm tra lại** ở thẻ **Truy cập công khai**. Plugin nối đường dẫn đầy đủ của object, gồm cả `<tiền tố>/public/`, vào địa chỉ này.

- Cho CDN đọc nguồn ẩn danh. Đừng đưa cho CDN khoá của cả bucket, nếu không các object trong `private/` sẽ đọc được qua CDN.
- Plugin không xoá bộ nhớ đệm của CDN. Sau khi một media chuyển sang riêng tư hoặc bị thay thế, bản đã nằm trong CDN có thể còn truy cập được cho tới khi CDN tự loại bỏ.
- Object công khai được lưu với `Cache-Control: public, max-age=31536000, immutable`. Cache dài an toàn vì đường dẫn đổi mỗi lần thay thế hoặc đổi chế độ công khai/riêng tư.
