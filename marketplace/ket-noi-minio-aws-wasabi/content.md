Mỗi dịch vụ lưu trữ tương thích S3 có endpoint, region và kiểu địa chỉ riêng. Tài liệu này cho bạn giá trị gợi ý cho MinIO, Amazon S3, Wasabi và Cloudflare R2, và giải thích ô **Truy cập kiểu path-style** để bạn chọn đúng khi dịch vụ của bạn không có trong danh sách.

# Giá trị gợi ý cho từng dịch vụ

Chỉ **MinIO** đã được thử nghiệm đầy đủ với plugin. Các dòng còn lại là điểm xuất phát: hãy dùng **Kiểm tra kết nối** để xác nhận, và đối chiếu với tài liệu của nhà cung cấp.

| Dịch vụ | Endpoint | Region | Path-style | Ghi chú |
|---|---|---|---|---|
| MinIO | `http://127.0.0.1:9100` (hoặc địa chỉ MinIO của bạn) | để trống hoặc `us-east-1` | Bật | Đã thử nghiệm. |
| Amazon S3 (chưa thử) | `https://s3.<region>.amazonaws.com` | region của bucket, ví dụ `ap-southeast-1` | Tắt | Cần tắt chế độ chặn truy cập công khai (Block Public Access) cho chính sách đọc công khai thì nút **Mở quyền đọc public/** mới có tác dụng. |
| Wasabi (chưa thử) | `https://s3.<region>.wasabisys.com` | region của bucket | Bật | Có thể cần bật truy cập công khai ở tài khoản. |
| Cloudflare R2 (chưa thử) | `https://<account-id>.r2.cloudflarestorage.com` | `auto` | Bật | R2 có thể không hỗ trợ bucket policy. Nếu bạn mở công khai cả bucket thì mọi object đều công khai, kể cả `private/`. |

Với Amazon S3, nếu bạn nhập endpoint chung `https://s3.amazonaws.com` cùng một region khác `us-east-1`, plugin tự dùng địa chỉ theo region (`s3.<region>.amazonaws.com`). Cách ổn nhất vẫn là nhập luôn endpoint theo region như bảng trên.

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
