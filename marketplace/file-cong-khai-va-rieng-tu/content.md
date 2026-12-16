S3 Storage tự quyết định mỗi media nằm ở thư mục công khai hay riêng tư trong bucket, dựa trên cài đặt của chính media đó trong EzyPlatform. Tài liệu này cho bạn biết quy tắc đó, cách chuẩn bị thư mục công khai và điều gì xảy ra khi bạn đổi chế độ, thay thế hoặc xoá một media.

# Hai thư mục trong bucket

Mỗi tệp được lưu với đường dẫn `<tiền tố>/<public|private>/<thư mục>/<phiên bản>/<tên tệp>`. `<phiên bản>` là mã mới mỗi lần tải lên, thay thế hoặc đổi chế độ, nên trình duyệt và CDN không bao giờ hiện bản cũ đã lưu đệm.

- Thư mục **`public/`** chứa media mà website cho khách vãng lai xem: media công khai (không đánh dấu "không công khai"), có trạng thái website hiển thị công khai (`ADDED`, cộng các trạng thái bạn thêm ở cài đặt `web_additional_public_media_statuses`), không giới hạn cho chủ sở hữu và không yêu cầu thanh toán. Ai biết địa chỉ đều đọc được.
- Thư mục **`private/`** chứa mọi media còn lại: riêng tư, đã xoá, đã lưu trữ, bị bảo vệ, giới hạn cho chủ sở hữu hoặc trả phí.

Địa chỉ media trên website không đổi: `/api/v1/media/<tên>`. Địa chỉ này chuyển hướng (302) tới tệp:

| Media | Kết quả |
|---|---|
| Media công khai nằm trong `public/`, và `public/` đọc được không cần đăng nhập | Chuyển tới địa chỉ công khai hoặc CDN của tệp. |
| Media công khai nằm trong `public/`, nhưng `public/` không đọc được không cần đăng nhập (từ bản 1.0.2) | Chuyển tới link ký. Link gửi kèm `private, no-store` nên CDN không cache. |
| Loại khác, người xem có quyền | Chuyển tới link ký có thời hạn theo ô **Thời hạn link ký**. |
| Người xem không có quyền | 404 (nền tảng kiểm tra quyền trước). |

Mở tệp riêng tư mà không có chữ ký thì dịch vụ lưu trữ từ chối.

# Chuẩn bị thư mục public/

Khi `<tiền tố>/public/` đọc được mà không cần đăng nhập, tệp công khai được phục vụ bằng link trực tiếp mà trình duyệt và CDN cache được. Từ bản 1.0.2, khi thư mục này không đọc được (ví dụ trên Cloudflare R2), tệp công khai vẫn xem được qua link có ký, có hạn và CDN không cache; các bản trước 1.0.2 không hiển thị được. Vì vậy bạn chỉ cần mở `public/` nếu muốn link trực tiếp, cache được. Thẻ **Truy cập công khai** hiện thư mục này và trạng thái **Đọc ẩn danh**. Website kiểm tra ở luồng nền và nhớ kết quả dứt khoát 5 phút (không kết luận được thì thử lại sau 1 phút, trong lúc đó giữ kết quả cũ); khi chưa có kết quả, có Public base URL thì dùng link trực tiếp, không có thì dùng link có ký. Sau khi bạn đổi quyền ở trang quản lý của nhà cung cấp, website có thể mất tối đa 5 phút mới chuyển.

![Thẻ Truy cập công khai](media/s3-storage-public-readable.png)

- **Đọc được**: plugin đã ghi một object thử vào `public/`, tải lại không cần khoá và nhận đúng nội dung, rồi xoá object thử.
- **Media riêng tư đang bị lộ** (màu đỏ): thư mục `private/` cũng đọc được không cần khoá, thường do một chính sách hoặc ACL mở công khai cả bucket, hoặc do nguồn CDN ký mọi yêu cầu. Khi đó media riêng tư, bị hạn chế và trả phí có thể bị đọc bởi bất kỳ ai biết đường dẫn. Hãy gỡ quy tắc đó ở trang quản lý của nhà cung cấp rồi bấm **Kiểm tra lại**. Trong lúc trạng thái này còn, bạn không bật được plugin, và không lưu được thay đổi cài đặt làm lộ `private/`.
- **Không đọc được**: tải ẩn danh thất bại hoặc trả về nội dung khác. Media công khai vẫn xem được qua link có ký.
- **Không rõ**: không kiểm tra được, ví dụ cài đặt chưa đủ hoặc không kết nối được endpoint.

Trạng thái dùng cài đặt đã lưu, nên hãy bấm **Kiểm tra lại** sau khi đổi cài đặt.

Nếu trạng thái là **Không đọc được** và bạn muốn link trực tiếp, bấm **Mở quyền đọc public/** và xác nhận. Plugin chỉ thêm một câu lệnh có `Sid` là `S3StoragePublicRead` vào bucket policy, cho phép mọi người đọc (`s3:GetObject`) đúng `<bucket>/<tiền tố>/public/*`. Các câu lệnh khác của policy được giữ nguyên, chạy lại chỉ thay câu lệnh này, còn `private/` và phần còn lại của bucket vẫn được bảo vệ.

![Hộp thoại xác nhận](media/s3-storage-make-public-confirm.png)

Nếu nhà cung cấp không có bucket policy hoặc chặn policy công khai (ví dụ Block Public Access của Amazon S3), bạn có thể mở quyền đọc `<tiền tố>/public/` ở trang quản lý của nhà cung cấp, hoặc phục vụ qua CDN; nếu không thì không cần làm gì, media công khai dùng link có ký.

# Đổi chế độ công khai và riêng tư

Khi một media đổi giữa đọc ẩn danh được và không, plugin chuyển các tệp của nó sang thư mục kia dưới một phiên bản mới, rồi xoá tệp cũ. Việc này xảy ra khi bạn:

- chuyển một media giữa công khai và không công khai (ô "không công khai" ở chi tiết media, hoặc nút công khai/bỏ công khai ở admin và web);
- lưu chi tiết media, gồm "chỉ chủ sở hữu truy cập" và "yêu cầu thanh toán";
- xoá lần đầu (đánh dấu đã xoá) hoặc khôi phục;
- thay thế tệp.

Khi media thôi đọc ẩn danh được và việc chuyển thành công, địa chỉ công khai cũ ngừng hoạt động ngay khi tệp cũ bị xoá.

Nếu việc chuyển lỗi (ví dụ dịch vụ lưu trữ đang sập), nền tảng vẫn lưu thay đổi và tệp ở nguyên chỗ cũ. Plugin ghi lại việc cần làm và máy chủ admin thử lại mỗi phút, với khoảng chờ tăng dần cho việc cứ lỗi. Trong lúc chờ, tệp vẫn đọc được ở địa chỉ công khai cũ, còn người xem có quyền nhận 404 thay vì link, vì tệp vẫn nằm trong `public/`. Thẻ **Thử lại nền** ở trang cài đặt cho biết bao nhiêu media và object cũ đang chờ; bấm **Tải lại** để cập nhật. Máy chủ admin phải đang chạy thì việc thử lại mới diễn ra.

# Thay thế và xoá

- **Thay thế**: media giữ nguyên tên nhưng tệp mới được lưu dưới đường dẫn mới, tệp cũ bị xoá, trừ khi bạn bật cài đặt giữ media đã thay thế của nền tảng.
- **Xoá lần đầu**: media chỉ được đánh dấu đã xoá và giữ tệp. Tệp của media công khai chuyển sang `private/` nên địa chỉ công khai ngừng hoạt động. Khôi phục thì chuyển lại.
- **Xoá vĩnh viễn** (khi nền tảng cho phép): xoá media và mọi tệp của nó khỏi S3. Nếu S3 từ chối xoá một tệp, plugin giữ lại đường dẫn và thử lại mỗi phút cho tới khi xoá hết.
- Media bị xoá trong lúc S3 Storage đang tắt do nơi lưu lúc đó xử lý, nên tệp của chúng trên S3 vẫn còn trong bucket.
