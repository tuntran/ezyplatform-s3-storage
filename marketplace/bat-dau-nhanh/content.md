S3 Storage đưa tệp media của website EzyPlatform (ảnh, tệp tải lên ở trang quản trị và ở trang web) sang Amazon S3 hoặc một dịch vụ tương thích S3 như MinIO, Wasabi. Địa chỉ tệp trên website giữ nguyên, bạn không phải sửa bài viết hay trang nào. Tài liệu này đưa bạn từ lúc cài plugin đến lúc tệp đầu tiên nằm trên S3.

# Chuẩn bị

Trước khi mở trang cài đặt, bạn cần có ba thứ ở phía dịch vụ lưu trữ và một thứ ở phía EzyPlatform.

- Một **bucket** đã tạo sẵn. Plugin không tự tạo bucket.
- Một **access key** và **secret key** của dịch vụ. Khoá cần quyền kiểm tra bucket, ghi, sao chép, đọc thông tin và xoá object. Nếu muốn dùng nút **Mở quyền đọc public/** (xem tài liệu "File công khai và riêng tư"), khoá cần thêm quyền đọc và ghi bucket policy.
- URL **endpoint** của dịch vụ, ví dụ `https://s3.ap-southeast-1.amazonaws.com`. Mỗi dịch vụ có giá trị riêng, xem tài liệu "Kết nối MinIO, AWS S3 và Wasabi".
- Tài khoản quản trị có quyền `settings_management`.

# Cài plugin

Plugin gồm hai phần: plugin cho trang quản trị (trang cài đặt, chuyển tệp) và plugin cho trang web (phục vụ media và nhận tệp tải lên ở trang web công khai). Cài cả hai từ chợ vào EzyPlatform rồi khởi động lại admin và web. Sau đó menu **S3 Storage > Cài đặt** xuất hiện ở trang quản trị.

# Điền thông tin kết nối

Mở **S3 Storage > Cài đặt** và điền thẻ **Kết nối**, rồi bấm **Lưu**. Chưa lưu thì chưa có gì được dùng. Giá trị đã lưu được cả admin và web nhận trong vài giây, không cần khởi động lại.

![Trang cài đặt S3 Storage](media/s3-storage-settings-vi.png)

Ý nghĩa từng ô:

| Ô | Nhập gì |
|---|---|
| **Endpoint** (bắt buộc) | URL dịch vụ S3, không có đường dẫn, ví dụ `https://s3.us-east-1.amazonaws.com` hoặc `http://127.0.0.1:9100`. |
| **Region** | Tuỳ chọn, ví dụ `us-east-1`. Để trống nếu dịch vụ không dùng region. |
| **Bucket** (bắt buộc) | Tên bucket, 3 đến 63 ký tự: chữ thường, chữ số, dấu chấm và dấu gạch ngang, bắt đầu và kết thúc bằng chữ hoặc số. |
| **Access key** (bắt buộc) | Không có khoảng trắng. |
| **Secret key** (bắt buộc) | Được mã hoá khi lưu và không bao giờ hiển thị lại: ô luôn trống và nhãn **Đã lưu** cho biết đã có khoá. Để trống khi sửa các ô khác để giữ khoá cũ. |
| **Truy cập kiểu path-style** | Bật là mặc định. Xem tài liệu "Kết nối MinIO, AWS S3 và Wasabi". |
| **Tiền tố** | Thư mục tuỳ chọn trong bucket, ví dụ `media` hoặc `site/media`. Gồm chữ, số, `.`, `_`, `-` và `/`, tối đa 200 ký tự. Dấu `/` ở đầu và cuối bị bỏ. |
| **Thời hạn link ký (giây)** | Link tới tệp riêng tư còn hiệu lực bao lâu, từ 60 đến 604800 giây (7 ngày). |
| **URL công khai hoặc CDN** | Tuỳ chọn. Để trống thì tệp công khai được liên kết thẳng tới endpoint và bucket. |

Hãy chọn bucket, endpoint và tiền tố trước khi tải media lên. Plugin luôn đọc từ bucket trong cài đặt hiện tại, nên đổi sang bucket hoặc endpoint khác về sau khiến media đã nằm trên S3 không mở được cho tới khi bạn tự sao chép các object sang nơi mới.

# Kiểm tra kết nối

Bấm **Kiểm tra kết nối**. Phép kiểm tra dùng các giá trị đang có trong biểu mẫu, kể cả thay đổi chưa lưu. Nó kiểm tra bucket tồn tại, rồi ghi và xoá một object thử nhỏ dưới tiền tố của bạn. Khi thành công bạn thấy **Kết nối thành công**.

![Kết nối thành công](media/s3-storage-test-connection.png)

Khi lỗi, thông báo nói rõ nguyên nhân: khoá sai, bị từ chối truy cập, không tìm thấy bucket, không kết nối được endpoint, cài đặt không hợp lệ hoặc dịch vụ không hỗ trợ. Xem tài liệu "Giới hạn và xử lý sự cố".

# Bật S3 Storage

Công tắc **Dùng S3 Storage cho media** ở đầu trang quyết định nơi lưu media mới. Bạn chỉ bật được khi đã lưu đủ endpoint, bucket, access key, secret key và phép kiểm tra kết nối thành công.

- Khi bật, tệp tải lên mới (từ thư viện Media của admin và từ trang web) đi thẳng lên S3, không để lại tệp trong thư mục `upload/`.
- Khi tắt, plugin khôi phục nơi lưu đã dùng trước khi bật, hoặc ổ đĩa local nếu trước đó không có. Tệp tải lên mới lại vào ổ đĩa, còn tệp chỉ có trên S3 sẽ không mở được (lỗi 404) cho tới khi bạn bật lại.
- Nền tảng nhận thay đổi trong khoảng 15 giây, nên ngay sau khi bật hoặc tắt một số yêu cầu có thể còn dùng nơi lưu cũ.

Media đã có trước khi bật chưa có trên S3 nhưng vẫn mở bình thường từ thư mục `upload/` như trước, kể cả các tệp `original_*` và `replaced_*` của chúng. Bật plugin không làm hỏng gì, bạn chuyển chúng lên S3 khi tiện.

# Chuyển tệp local lên S3

Thẻ **Chuyển tệp local** có nút **Chuyển tệp local lên S3**, chuyển media hiện có lên S3 ở chế độ chạy nền.

1. Bật S3 Storage trước, để tệp tải lên trong lúc chuyển cũng vào S3. Trang cảnh báo bạn khi chưa bật.
2. Bấm **Chuyển tệp local lên S3** và xác nhận.
3. Theo dõi tiến độ: đã xử lý trên tổng số, đã chuyển, bỏ qua, thiếu tệp local, lỗi và các lỗi gần đây. Bạn có thể rời trang, việc vẫn chạy trong máy chủ admin.

Quá trình này:

- Đi qua mọi media (mọi trạng thái), tải lên tệp chính cùng các tệp `original_*` và `replaced_*` còn lại ở local, với cách đặt đường dẫn và chế độ công khai/riêng tư giống tệp tải lên mới.
- Bỏ qua media đã có trên S3 và media dạng liên kết thêm từ URL. Báo **Thiếu tệp local** khi tệp không có trong `upload/`.
- Không bao giờ xoá hay sửa tệp local. Media đã chuyển giữ bản local như lúc chuyển.
- Có thể **Dừng** và chạy lại bất cứ lúc nào, mỗi lần chạy bỏ qua những gì đã có trên S3. Nếu máy chủ admin khởi động lại giữa chừng, trang báo lần chạy trước bị gián đoạn, bạn chạy lại để tiếp tục.
- Cần cài đặt đủ và kết nối thành công mới bắt đầu được, và chỉ một lần chuyển chạy tại một thời điểm.

Tải tệp từ trang web công khai còn cần hai điều ngoài plugin này: một theme hoặc plugin cung cấp API tải lên ở web (ví dụ tính năng tải media của plugin tài khoản), và dòng `resources.upload.enable=true` trong `web/settings/config.properties` của EzyPlatform. Thiếu dòng này, việc tải lên bị từ chối với `{"fileUpload":"disabled"}`.
