Tài liệu này nêu các giới hạn của plugin và cách xử lý những lỗi thường gặp khi kết nối, bật hoặc dùng S3 Storage.

# Giới hạn

- **Dung lượng một tệp tối đa 5 GiB.** Mỗi tệp được tải lên S3 bằng một yêu cầu duy nhất, và 5 GiB là giới hạn của S3 cho một yêu cầu như vậy. Plugin không dùng tải lên nhiều phần (multipart). Giới hạn dung lượng tải lên của nền tảng vẫn áp dụng và thường nhỏ hơn nhiều.
- Hạn mức tải lên, hạn mức lưu trữ và tự động giảm dung lượng ảnh của nền tảng vẫn áp dụng như bình thường.
- Plugin không tạo bucket, không quản lý vòng đời hay CORS của bucket, và không xoá bộ nhớ đệm CDN.
- MinIO và Cloudflare R2 đã được thử nghiệm (ngày 16/12/2026, bản 1.0.2 chạy trong EzyPlatform 1.6.3 với R2 thật: cài đặt, upload, xem ảnh, media riêng tư, đổi công khai/riêng tư, thay file và xoá). Amazon S3 và Wasabi chưa được thử với plugin, nên hãy kiểm tra bằng **Kiểm tra kết nối** và thử tải một tệp trước khi dùng thật.
- Cloudflare R2 không hỗ trợ bucket policy, nên nút **Mở quyền đọc public/** không dùng được với R2, và bạn cũng không cần nó: từ bản 1.0.2, khi `public/` không đọc được mà không cần đăng nhập, media công khai xem được qua link có ký (các bản trước 1.0.2 không hiển thị được trên R2). CDN không cache các link đó. Tên miền tuỳ chỉnh hoặc r2.dev mở cả bucket, kể cả `private/`, nên plugin báo media riêng tư bị lộ và không cho bật. Xem tài liệu "Kết nối MinIO, AWS S3 và Wasabi".
- Object cũ đang chờ xoá nhớ bucket nơi chúng được tạo. Sau khi bạn đổi bucket hoặc endpoint, chúng không bị xoá khỏi bucket mới mà bị bỏ qua lặng lẽ (không tính số lần thử, không ghi lỗi): hãy xoá chúng khỏi bucket cũ bằng tay. Viết endpoint khác đi (thêm dấu `/` cuối, chữ hoa, cổng mặc định) không tính là đổi bucket.
- Một media đang lưu dưới tiền tố cũ vẫn mở được bằng link ký. Lần tới media đó được cập nhật, xoá hoặc thử lại, các tệp của nó được chuyển vào tiền tố hiện tại. Media hạn chế mà tệp chưa chuyển ra được khỏi tiền tố cũ thì không được phục vụ (404).
- Đổi bucket, endpoint hoặc tiền tố sau khi đã có media trên S3 làm media cũ không mở được cho tới khi bạn sao chép object sang nơi mới (riêng đổi tiền tố, media cũ vẫn mở được bằng link ký và được chuyển dần vào tiền tố mới khi cập nhật, xoá hoặc thử lại).

# Lỗi khi kiểm tra kết nối

| Thông báo hoặc hiện tượng | Nguyên nhân và cách xử lý |
|---|---|
| Bị từ chối truy cập | Secret key sai hoặc thiếu quyền. MinIO báo secret sai cũng là từ chối truy cập. Nhập lại secret và kiểm tra chính sách của khoá. |
| Access key hoặc secret key không hợp lệ | Dịch vụ từ chối khoá. Nhập lại cả hai. |
| Không tìm thấy bucket | Tên bucket hoặc region sai, hoặc bucket chưa tạo. Plugin không tự tạo bucket. |
| Không kết nối được endpoint | Sai host hoặc cổng, tường lửa, hoặc lẫn `http` với `https`. Endpoint phải truy cập được từ máy chủ EzyPlatform. Thử đổi công tắc path-style. |
| Dịch vụ không hỗ trợ | Dịch vụ không hỗ trợ thao tác mà phép kiểm tra cần. Xem tài liệu của nhà cung cấp. |

# Lỗi khi bật và khi dùng

| Hiện tượng | Nguyên nhân và cách xử lý |
|---|---|
| Không bật được | Lưu đủ cài đặt rồi làm cho phép kiểm tra kết nối thành công. Cũng không bật được khi trạng thái đọc ẩn danh là **Media riêng tư đang bị lộ**. |
| **Đọc ẩn danh** là **Không đọc được** | `public/` không đọc được mà không cần đăng nhập. Từ bản 1.0.2 media công khai vẫn xem được qua link có ký, nhưng CDN không cache các link đó. Muốn link trực tiếp, cache được thì dùng **Mở quyền đọc public/** hoặc đổi policy ở trang quản lý của nhà cung cấp; nếu có URL CDN, kiểm tra cả nguồn CDN. Website có thể mất tối đa 5 phút để nhận ra thay đổi. |
| "Không đổi được bucket policy" | Khoá thiếu quyền về policy hoặc nhà cung cấp chặn policy công khai. Đổi policy ở trang quản lý của nhà cung cấp. |
| **Đọc ẩn danh** là **Media riêng tư đang bị lộ** | `private/` đọc được không cần khoá. Gỡ policy hoặc ACL mở công khai cả bucket, chỉ giữ câu lệnh `S3StoragePublicRead`, rồi **Kiểm tra lại**. |
| Tải lên ở trang web bị từ chối với `fileUpload: disabled` | Thêm `resources.upload.enable=true` vào `web/settings/config.properties` rồi khởi động lại web. |
| Media trả 404 ngay sau khi bật hoặc tắt | Chờ khoảng 15 giây để nền tảng nhận thay đổi. Khi plugin đang tắt, media chỉ có trên S3 sẽ trả 404. |
| Khi chuyển tệp local báo "Thiếu tệp local" | Dòng media còn nhưng tệp không có trong `upload/`. Không có gì để sao chép, và media cũng không mở được ở nơi nào khác. |
| Một media không còn công khai trả 404 cho chủ sở hữu | Tệp chưa chuyển ra khỏi `public/` được, thường vì dịch vụ lưu trữ không kết nối được hoặc chậm. Việc chuyển được thử lại nền (xem thẻ **Thử lại nền**) và khi có yêu cầu, tối đa 30 giây một lần. Sửa kết nối và chờ. |
| **Thử lại nền** luôn lớn hơn 0 | Dịch vụ lưu trữ từ chối việc chuyển hoặc xoá. Xem nhật ký admin để biết nguyên nhân. Một media mà tệp đã mất khỏi bucket sẽ lỗi mãi cho tới khi bạn khôi phục tệp hoặc xoá media. |

Mẹo khi chạy EzyPlatform thử trên macOS: khởi động với `JAVA_TOOL_OPTIONS=-Djava.awt.headless=true`, nếu không việc giảm dung lượng ảnh của nền tảng có thể bị treo khi tải lên. Đây là hành vi của nền tảng chứ không riêng S3 Storage.
