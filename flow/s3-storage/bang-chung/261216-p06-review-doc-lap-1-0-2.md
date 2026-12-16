# Review độc lập S3 Storage 1.0.2 (PR #14)

Ngày 16/12/2026. Code đã review: `origin/main...51969ab`. Trong lúc review, nhánh có thêm `380b30f` và `425a0a8`; hai commit này không đổi `src/`, `pom.xml`, `module.properties` hay `scripts/`.

**Kết luận: CHƯA được phát hành; cần sửa điểm 1 (website đã mở `public/` có thể vỡ ảnh sau khi nâng cấp), các điểm còn lại không chặn.**

Không tìm thấy đường nào làm lộ media riêng tư, và không thấy secret hay định danh tài khoản R2 trong lịch sử nhánh.

## Chặn phát hành

### 1. Kho đã mở bị chuyển sang link có ký khi nhiều ảnh tải cùng lúc, hoặc khi server không tự đọc được CDN

Vị trí: `S3StoragePublicReadMemo.get` (`if (!probing.compareAndSet(false, true)) return false;`) và `S3ClientUtils.anonymousGet` (mọi `IOException` trả `null`, được hiểu là "không đọc được").

Khi kết quả nhớ chưa có hoặc vừa hết hạn 5 phút, chỉ một request đi kiểm tra. Các request khác nhận ngay "không đọc được" và chuyển sang link có ký, kể cả khi lần kiểm tra trước đã cho kết quả "đọc được".

Cách gây lỗi (đã chạy thật với S3 giả, kho mở, có URL CDN, 20 request cùng lúc, mỗi lần ghi object thử chậm 300 ms):

| Thời điểm | Link công khai | Link có ký |
|---|---|---|
| Lần tải đầu | 1 | 19 |
| Trong hạn 5 phút | 20 | 0 |
| Ngay sau khi hết hạn 5 phút | 1 | 19 |

Hậu quả tuỳ cấu hình:

- **Endpoint chỉ server truy cập được**, ví dụ `http://127.0.0.1:9100` hoặc `http://minio:9000`, còn khách xem qua `https://cdn...`: link có ký trỏ về endpoint nội bộ nên ảnh vỡ. Với 1.0.1, media công khai ở cấu hình này vẫn hiển thị. Lỗi lặp lại mỗi khi hết hạn nhớ và có nhiều ảnh tải cùng lúc.
- **Server không đọc được CDN của chính nó** (DNS nội bộ, NAT, CDN chặn client Java): media công khai luôn nhận link tới endpoint. Tôi đã chạy thật với host CDN không phân giải được. Nếu endpoint là nội bộ thì ảnh vỡ hẳn, không tự hồi phục.
- **Endpoint công khai**: ảnh vẫn hiện, nhưng một phần lượt xem bỏ qua CDN và cache.

Hướng sửa:

1. Đang có kết quả cũ thì tiếp tục dùng trong lúc một request kiểm tra lại.
2. Chưa có kết quả nào thì các request khác chờ lần kiểm tra đang chạy, có giới hạn khoảng 2 giây.
3. Tách "bị từ chối" (có phản hồi HTTP 4xx) khỏi "không kiểm tra được" (lỗi mạng, 5xx). Nếu không kiểm tra được mà có `publicBaseUrl` thì giữ link công khai như 1.0.1. Lưu ý R2 trả `400` cho link không ký, nên `400` phải tính là bị từ chối.
4. Thêm test cho cả ba trường hợp. `S3StoragePublicReadMemoTest` hiện chưa có test giữ kết quả cũ trong lúc kiểm tra lại.

## Nên sửa sau

### 2. Request tải media công khai có thể treo lâu khi kho không phản hồi

Vị trí: `S3StorageClientFactory.READ_TIMEOUT_MILLIS` (5 phút), `S3HttpClient.lookupRegion`.

Ở 1.0.1, tải media công khai không gọi tới kho. Nay có gọi. Đã chạy thật với kho nhận kết nối nhưng không trả lời, 20 request cùng lúc, đo sau 8 giây:

- Có điền Region: 1 request còn treo, 19 request trả link có ký ngay. Theo code, request đó có thể treo tới 5 phút ở bước ghi.
- Để trống Region (giá trị mặc định): cả 20 request còn treo, vì mỗi request tự đi hỏi region để ký link. Việc này chỉ xảy ra khi tiến trình chưa từng lấy được region, tức sau khi khởi động lại hoặc đổi cài đặt. Nếu kho từ chối kết nối thì request báo lỗi thay vì trả link (chỉ đọc code).

Hướng sửa: dùng timeout riêng khoảng 2 đến 3 giây cho object thử và cho bước hỏi region; chỉ để một request hỏi region. Nên làm cùng điểm 1, vì cách chờ ở điểm 1 sẽ kéo nhiều request vào thời gian treo này nếu không có giới hạn.

### 3. Object thử có thể bị sót và tích dần

Vị trí: `S3StorageClient.isAnonymouslyReadable`. Lệnh ghi nằm ngoài khối `try/finally`, và lỗi xoá chỉ được ghi log.

- Kho đã ghi nhưng phản hồi quá hạn: 3 lần kiểm tra để lại 3 object (đã chạy thật).
- Khoá không có quyền xoá: 5 lần kiểm tra để lại 5 object (đã chạy thật). Khi có khách xem liên tục, mức tối đa khoảng 288 object mỗi ngày cho mỗi tiến trình.
- Bucket bật versioning sẽ giữ lại phiên bản cũ và delete marker của mỗi lần thử (suy từ cách S3 hoạt động, chưa chạy).

Object thử chỉ chứa tên của chính nó nên không lộ dữ liệu. Trước đây việc thử chỉ xảy ra khi admin bấm; nay tự chạy theo lượt xem. Hướng sửa: đưa lệnh ghi vào trong `try`, hoặc dùng một key thử cố định cho mỗi tiến trình.

### 4. Một lỗi CDN thoáng qua bị nhớ 5 phút, không phải 1 phút

`anonymousGet` nuốt lỗi mạng và 5xx, nên hạn nhớ 1 phút chỉ áp dụng khi bước ghi lỗi. Đã chạy thật: CDN trả `503` một lần, 60 giây sau vẫn dùng link có ký, sau 5 phút mới trở lại. Câu "1 phút nếu bản thân lần kiểm tra bị lỗi" trong tài liệu vì vậy chưa đúng hết. Cách tách kết quả ở điểm 1 sẽ sửa luôn lỗi này.

### 5. Kho đóng: trình duyệt không dùng lại được ảnh đã tải

Link có ký đổi theo từng giây, nên mỗi lượt xem là một URL mới và ảnh bị tải lại. Giao diện mới chỉ nói CDN không cache. Có thể làm tròn thời điểm ký để link giữ nguyên trong vài phút. Ngoài ra, video công khai xem lâu hơn hạn link có thể lỗi khi tua. Chỉ đọc code.

## Nhỏ

- **Cache-Control của object qua link có ký:** object công khai vẫn mang `public, max-age=31536000, immutable`, nên cache trung gian có thể giữ bản sao sau khi link hết hạn hoặc media chuyển sang riêng tư. Rủi ro tương đương link công khai trước đây. Chỉ đọc code.
- **Admin và web nhớ riêng:** bấm "Kiểm tra lại" ở admin không cập nhật tiến trình web, có thể lệch tới 5 phút. Tài liệu mới đã nêu độ trễ này.
- **Bằng chứng `3g` của R2 yếu:** bộ theo dõi thấy 0 object thử ở cả lần tải đầu, nên con số 0 ở lần hai không chứng minh được "không thử lại". Phần này đã có `S3StoragePublicReadMemoTest` kiểm. Một số chi tiết như `objectsExist=true` là chuỗi ghi cứng, dù điều kiện vẫn được kiểm.
- **`e2e-r2-platform.py cleanup`** tin tiền tố trong file `--state` mà không kiểm định dạng `e2e-...`. Sửa file sai có thể xoá object khác, nhưng chỉ trong bucket test. Script cũng không chặn `E2E_ADMIN_URL` trỏ ra ngoài máy local, trong khi `cleanup` ghi đè cài đặt và xoá media theo ID.
- **Policy của bucket test:** bước mở `public/` đi qua plugin nên có thể ghi policy nếu nhà cung cấp hỗ trợ. Bộ test Java có khôi phục, nhưng không khôi phục được nếu bị tắt ngang. Script Python không khôi phục. R2 từ chối nên chưa xảy ra.
- **Đường dẫn máy cá nhân** đường dẫn thư mục máy cá nhân có trong hồ sơ `flow/`. Không phải secret.
- **Thứ tự phát hành:** push lên `main` có thay đổi trong `docs/` hoặc `marketplace/` sẽ đồng bộ trang chợ ngay, nên mô tả 1.0.2 có thể hiện trước khi bản 1.0.2 được duyệt.

## Đã kiểm và không thấy lỗi

| Nội dung | Kết quả | Cách kiểm |
|---|---|---|
| Quyền media riêng tư | Điều kiện mới chỉ thu hẹp việc dùng link công khai. Media bị hạn chế vẫn phải có key trong `private/`, nếu không trả 404. | Đọc code; unit test chạy xanh |
| Redirect | Link công khai dùng `public, no-cache`; link có ký dùng `private, no-store`. | Test với MinIO thật |
| Hạn link có ký | Giữ trong khoảng 60 giây đến 7 ngày. | Đọc code |
| Đổi cài đặt | Client mới có bộ nhớ kết quả mới, không dùng lại kết quả của kho cũ; web nhận cài đặt mới sau khoảng 5 giây. | Đọc code |
| Phiên bản | 4 `pom.xml` và 2 `module.properties` đều là 1.0.2. `check-version.py v1.0.2` đạt ở `425a0a8`. Ở `51969ab` script báo thiếu `notes-1.0.2.txt`; commit `380b30f` đã bổ sung. | Chạy thật |
| Secret trong lịch sử 9 commit tới `51969ab` | Không có access key, private key, JWT, account ID R2, địa chỉ `r2.dev` hay chữ ký thật. Chỉ có giá trị mẫu và giá trị đã che. | Quét bằng mẫu regex, không có gitleaks |
| Phạm vi script | Sai tên bucket thì dừng trước request đầu tiên. Request trực tiếp từ script Python bị giới hạn trong tiền tố của lần chạy. Bộ test Java còn được gọi thêm vài lệnh cấp bucket: HEAD, location và policy. | Đọc code; `S3ExternalE2ESafetyTest` chạy xanh |

## Đã chạy

- `mvn verify` trên bản clone của `51969ab`, MinIO riêng: BUILD SUCCESS. SDK 281 test (10 bỏ qua, đều là bộ test endpoint ngoài), admin 117, web 1; không có test lỗi, không có lỗi checkstyle.
- 7 kịch bản gây lỗi tự viết với S3 giả, chạy ở lớp client và dùng đúng biểu thức chọn link của `download()`. Các test này không được thêm vào repo.

## Chưa kiểm

- Chưa dựng EzyPlatform và trình duyệt để xem ảnh vỡ ở điểm 1; phần "ảnh vỡ" suy từ việc link trỏ về endpoint nội bộ.
- Không gọi R2 và không mở file khoá. Kết quả R2 trong repo chỉ được đọc lại, không chạy lại.
- Chưa review kỹ `market-sync.py` và test của nó trong `425a0a8`, vì nằm ngoài phạm vi và xuất hiện giữa lúc review.
