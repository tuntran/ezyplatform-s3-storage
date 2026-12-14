# Review phase 4: bỏ MinIO SDK, client S3 tự ký SigV4 trên ezyhttp

Phạm vi: `git diff main...HEAD` của nhánh `tuntran/s3-drop-aws-sdk` (tới `99bf461`), mã nguồn `ezyhttp-client` 1.6.7 (source jar Maven Central) và thư mục `lib` của bản EzyPlatform test.

## Kết luận

Không có lỗi Critical hay Major. Có một lỗ hổng kiểm thử (key có ký tự đặc biệt chưa chạy với MinIO thật), đã bổ sung test. Các điểm Minor bên dưới không chặn PR.

## Đã soi và đạt

- Ký SigV4 (`S3Signer`): canonical URI lấy từ `S3Endpoint.canonicalUri`, mã hoá một lần theo từng đoạn, không chuẩn hoá `.`/`..`; query mã hoá rồi sắp theo tên và giá trị, tham số rỗng thành `name=`; header chữ thường, trim, gộp khoảng trắng, sắp theo tên. Test vector chính thức của AWS chạy trong `S3SignerTest`.
- URI encoding (`S3StorageUrls.encodeSegment`): `URLEncoder` rồi đổi `+`→`%20`, `*`→`%2A`, `%7E`→`~`; dấu `+` trong key thành `%2B`, unicode thành UTF-8 hex hoa. Dùng chung cho ký và URL gửi đi nên không lệch. `java.net.URL` và `HttpURLConnection` không mã hoá lại hay chuẩn hoá đường dẫn.
- Header ký khớp header gửi: `Host` không đặt tay, JDK tự gửi `host[:port]` và chỉ kèm cổng khi khác mặc định, giống `S3Endpoint.hostHeader`. Header ezyhttp tự thêm (`Accept-Encoding`, `User-Agent`, `Content-Type: application/octet-stream` khi upload không có content type) không nằm trong danh sách ký nên không làm hỏng chữ ký.
- Payload: mọi body đi qua `HttpClient.upload` (stream file với `setFixedLengthStreamingMode`, buffer cố định, không nạp cả file vào bộ nhớ); không body nào đi qua `HttpClient.request`. File được băm SHA-256 bằng stream trước khi gửi. CopyObject gửi body rỗng độ dài 0 với hash rỗng.
- Presigned: `UNSIGNED-PAYLOAD`, chỉ ký `host`, hạn kẹp 60 giây đến 7 ngày (`normalizeExpirySeconds`).
- Endpoint: path-style, virtual-host, base path, bucket có dấu chấm qua https ép path-style, `s3.amazonaws.com` đổi theo region cấu hình.
- Lỗi: status ≥ 300 thành `S3ErrorResponseException` với mã từ `<Error>` hoặc suy từ status (HEAD không có body); `200` có `<Error>` khi copy được bắt. Body lỗi của upload là chuỗi (ezyhttp thử parse Map, lỗi thì giữ chuỗi). `AdminS3StorageFailures` đổi sang lớp mới, giữ phân loại.
- XML: tắt DTD, entity ngoài, XInclude, bật secure processing.
- Tài nguyên: ezyhttp đóng stream và `disconnect` trong `finally`; `anonymousGet` đọc tối đa 1 KiB. Timeout kết nối 10 giây, đọc 5 phút.
- Log: không log secret. `HttpClient.request` log DEBUG URL và header, trong đó `Authorization` chỉ chứa access key và chữ ký; URL presigned không đi qua ezyhttp.
- Thread-safety: `S3Signer` không trạng thái (tạo `Mac` mỗi lần), `detectedRegion` là `volatile`, đua chỉ dẫn tới dò lại một lần.
- Java 8: không dùng API sau Java 8; bundle class major 52 (lát 4.5).
- Tương thích cấu hình 1.0.0: `S3StorageSettings` không đổi; region rỗng vẫn dò bằng GetBucketLocation như MinIO SDK.
- Runtime: `ezyhttp-client-1.6.7.jar` và `ezyhttp-core-1.6.7.jar` có trong `$EZYPLATFORM_HOME/lib` của bản test (EzyPlatform dùng chính ezyhttp làm web server), khớp `ezy.http.version` của `ezyplatform-parent:0.0.2`; bundle không chứa jar ezyhttp.

## Đã sửa trong lát này

- Thiếu test tích hợp cho key có dấu cách, `+`, unicode, `(`, `)`, `=`, `&`, `'`, `!`, `*`, `@`, `$`, `,`, `;`, `%41`. Thêm `S3StorageClientIntegrationTest.specialCharacterKeyTest`: put file, stat, presigned GET, GetObject, copy, list, presigned PUT, delete trên MinIO.

## Minor (không chặn)

1. `S3HttpClient.lookupRegion` (dòng 111-125): khi region để trống và GetBucketLocation bị từ chối (ví dụ IAM thiếu `s3:GetBucketLocation`), client nhớ `us-east-1` cho tới khi tạo lại client; bucket ở region khác sẽ lỗi chữ ký với thông điệp kèm `bucket region` nếu dịch vụ trả header đó. Cách tránh: nhập region. Hành vi gần giống MinIO SDK cũ.
2. `S3HttpClient.send` (dòng 143-158): upload file lớn mà dịch vụ từ chối sớm (403, 400) có thể ném `IOException` (đứt kết nối khi đang ghi) thay vì mã S3, nên admin thấy lý do "không kết nối được" thay vì "bị từ chối". Không có `Expect: 100-continue`.
3. GET qua ezyhttp bật theo redirect (`setInstanceFollowRedirects(GET)`); redirect của `HttpURLConnection` có thể gửi lại header `Authorization` (chữ ký gắn host và thời điểm, không chứa secret). Chỉ xảy ra nếu endpoint đã cấu hình trả redirect.
4. `S3Endpoint` chỉ đổi host AWS theo region cấu hình, không theo region dò được; bucket ngoài `us-east-1` trên `s3.amazonaws.com` nên nhập region. Chưa thử AWS, Wasabi, R2 thật.
5. Có sẵn từ trước, không do phase 4: `S3StorageUrls.buildPublicUrl` dùng `settings.isPathStyle()`, không theo quy tắc ép path-style cho bucket có dấu chấm qua https, nên URL công khai virtual-host của bucket như vậy có thể lỗi chứng chỉ.

## Giới hạn đã biết

- Không multipart, object tối đa 5 GiB (đã ghi trong `docs/`).
- Chưa kiểm URL presigned hết hạn thật, chỉ kiểm kẹp hạn và chữ ký sai trả 403.
