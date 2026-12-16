# Hướng dẫn sử dụng S3 Storage

[English](user-guide.en.md) | [Kiến trúc](architecture.md)

S3 Storage lưu tệp media của EzyPlatform lên Amazon S3 hoặc dịch vụ tương thích
S3, thay cho thư mục `upload/` trên máy chủ. Tài liệu này dành cho quản trị viên
trang.

## Mục lục

- [Trước khi bắt đầu](#trước-khi-bắt-đầu)
- [Cài đặt](#cài-đặt)
- [Kiểm tra kết nối](#kiểm-tra-kết-nối)
- [Truy cập công khai](#truy-cập-công-khai)
- [Bật và tắt](#bật-và-tắt)
- [Media hoạt động thế nào](#media-hoạt-động-thế-nào)
- [Chuyển tệp local](#chuyển-tệp-local)
- [CDN](#cdn)
- [Ví dụ endpoint](#ví-dụ-endpoint)
- [Xử lý sự cố](#xử-lý-sự-cố)
- [Giới hạn](#giới-hạn)

## Trước khi bắt đầu

- Cài cả hai module là admin plugin và web plugin, rồi khởi động lại admin và
  web. Web plugin là phần phục vụ media và nhận tệp tải lên ở trang web công
  khai.
- Tạo bucket trong dịch vụ lưu trữ. Plugin không bao giờ tự tạo bucket.
- Tạo access key cho plugin. Plugin dùng các thao tác S3 sau: kiểm tra bucket
  tồn tại, ghi, sao chép, đọc thông tin và xoá object, và ký link tải. Nút
  **Mở quyền đọc public/** cần thêm quyền đọc và ghi bucket policy; bỏ quyền này
  nếu bạn tự quản lý policy. Cloudflare R2 không hỗ trợ bucket policy nên nút này
  không dùng được với R2, và bạn cũng không cần nó: xem [Cloudflare R2](#cloudflare-r2).
- Trang cài đặt nằm ở **S3 Storage > Cài đặt** trong menu admin, và cần quyền
  admin `settings_management`.

![Trang cài đặt](screenshots/01-settings-vi.png)

## Cài đặt

Điền thẻ **Kết nối** rồi bấm **Lưu**. Chưa lưu thì chưa có gì được dùng. Thay
đổi đã lưu được admin và web nhận trong vài giây, không cần khởi động lại.

| Trường | Cần nhập gì |
|---|---|
| Endpoint | URL của dịch vụ S3, không có đường dẫn, ví dụ `https://s3.us-east-1.amazonaws.com` hoặc `http://127.0.0.1:9100`. Bắt buộc. |
| Region | Tuỳ chọn, ví dụ `us-east-1`. Để trống nếu dịch vụ không dùng region. Gồm chữ, số, `_` và `-`, tối đa 64 ký tự. |
| Bucket | Tên bucket, từ 3 đến 63 ký tự: chữ thường, chữ số, dấu chấm và dấu gạch ngang, bắt đầu và kết thúc bằng chữ hoặc số. Bắt buộc. |
| Access key | Bắt buộc, không có khoảng trắng. |
| Secret key | Được mã hoá bằng cơ chế mã hoá setting của nền tảng khi lưu, và không bao giờ hiển thị lại, kể cả gửi về trình duyệt. Ô này luôn rỗng; nhãn **Đã lưu** cho biết đã có secret. Để trống để giữ secret key đã lưu. |
| Truy cập kiểu path-style | Bật: `endpoint/bucket/key` (MinIO và phần lớn dịch vụ tự triển khai). Tắt: `bucket.endpoint/key` (kiểu virtual-hosted). Mặc định bật. |
| Tiền tố | Thư mục tuỳ chọn trong bucket, ví dụ `media` hoặc `site/media`. Gồm chữ, số, `.`, `_`, `-` và `/`, không có `..`, tối đa 200 ký tự. Dấu gạch chéo ở đầu và cuối sẽ bị bỏ. |
| Thời hạn link ký (giây) | Thời gian link ký tới tệp riêng tư còn hiệu lực, từ 60 đến 604800 (7 ngày). Mặc định 3600. Giá trị nhỏ hơn do bản cũ lưu sẽ được dùng như 60, để link không hết hạn ngay khi đồng hồ của máy chủ và dịch vụ lưu trữ lệch nhau một chút. |
| URL công khai hoặc CDN | Tuỳ chọn. Tệp công khai được liên kết bằng URL này nối với toàn bộ key của object, ví dụ `https://cdn.example.com`. Để trống để liên kết thẳng tới endpoint và bucket. Xem [CDN](#cdn). |

Hãy chọn xong bucket, endpoint và tiền tố trước khi tải media lên. Mỗi media ghi
nhớ toàn bộ key của object, nhưng plugin luôn đọc từ bucket trong cài đặt hiện
tại. Nếu sau này đổi sang bucket hoặc endpoint khác, media cũ trên S3 sẽ không
mở được cho tới khi bạn tự chép object sang. Các object cũ trong mục **Thử lại
nền** nhớ bucket nơi chúng được tạo; sau khi đổi bucket hoặc endpoint chúng không bị xoá
khỏi bucket mới mà bị bỏ qua lặng lẽ (không tăng số lần thử, không ghi log ERROR). Bạn tự xoá
chúng khỏi bucket cũ. Để dọn các dòng này, xoá trong bảng `ezy_unique_data` các dòng có
`data_type = 's3_storage_stale_object'` (sao lưu bảng trước). Viết endpoint khác kiểu
(thêm dấu `/` cuối, chữ hoa, cổng mặc định) không bị coi là bucket khác. Media nằm dưới tiền tố cũ vẫn mở
được qua link ký. Lần tới khi media đó được cập nhật, bị xoá hoặc được thử lại,
các object của nó sẽ được chuyển vào tiền tố hiện tại. Media bị giới hạn mà
object không chuyển ra khỏi tiền tố cũ được thì không được phục vụ (404).

## Kiểm tra kết nối

**Kiểm tra kết nối** dùng các giá trị đang có trong biểu mẫu, kể cả thay đổi
chưa lưu. Ô secret để trống thì dùng secret đã lưu. Phép kiểm tra xác nhận bucket
tồn tại, rồi ghi và xoá một object thử nhỏ dưới tiền tố.

![Kiểm tra kết nối thành công](screenshots/02-test-connection-ok.png)

Khi thất bại, thông báo nêu rõ nguyên nhân: sai key, bị từ chối truy cập, không
tìm thấy bucket, không kết nối được tới endpoint, cài đặt không hợp lệ, dịch vụ
không hỗ trợ, hoặc lỗi khác từ dịch vụ lưu trữ. Xem
[Xử lý sự cố](#xử-lý-sự-cố).

## Truy cập công khai

Từ bản 1.0.2, media công khai dùng được dù `<tiền tố>/public/` trong bucket có
đọc được mà không cần thông tin đăng nhập hay không:

- Nếu thư mục này đọc được, media công khai được trỏ thẳng tới nó (hoặc tới URL
  CDN), nên trình duyệt và CDN cache được.
- Nếu không đọc được (ví dụ trên Cloudflare R2), media công khai vẫn xem được qua
  link có ký, có hạn. CDN không cache các link này.

Các bản trước 1.0.2 không hiển thị được media công khai trên bucket không cho
khách ẩn danh đọc `public/`, như R2.

Thẻ **Truy cập công khai** hiện thư mục công khai (`<bucket>/<tiền tố>/public/`)
và trạng thái **Đọc ẩn danh**:

- **Đọc được**: plugin ghi một object thử vào `public/`, tải nó về mà không cần
  thông tin đăng nhập qua URL công khai (là URL CDN nếu có đặt), và nhận lại đúng
  nội dung. Sau đó object thử bị xoá.
- **Media riêng tư bị lộ** (màu đỏ): plugin ghi thêm một object thử vào
  `private/` và tải được nó mà không cần thông tin đăng nhập. Khi có URL CDN, plugin thử cả URL CDN
  lẫn endpoint của bucket. Có thứ khác ngoài
  plugin (câu lệnh policy hoặc ACL cho cả bucket, hoặc origin CDN ký mọi yêu cầu)
  đang mở công khai `private/`, nên ai biết key đều đọc được media riêng tư, media
  bị hạn chế và media trả phí. Trang hiện cảnh báo. Hãy gỡ quy tắc đó trong trang
  của nhà cung cấp rồi bấm **Kiểm tra lại**. Trạng thái này thay cho **Đọc được**,
  kể cả khi `public/` đọc được. Khi ở trạng thái này, không bật được plugin: công tắc
  báo lỗi cho tới khi gỡ quy tắc đó. Khi plugin đang bật, việc lưu cài đặt cũng bị
  chặn tương tự nếu bạn đổi endpoint, bucket, tiền tố, access key, secret hoặc URL CDN
  mà vị trí mới làm lộ `private/` (hoặc không kết nối được); cài đặt đã lưu giữ nguyên.
  Nếu plugin đã bật mà lần kiểm tra sau trên cài đặt đã lưu thấy `private/` bị lộ,
  plugin vẫn chạy và trang chỉ hiện cảnh báo.
- **Không đọc được**: tải ẩn danh thất bại hoặc trả về nội dung khác. Media công
  khai vẫn xem được qua link có ký, và CDN không cache các link đó.
- **Không rõ**: không chạy được phép kiểm tra, ví dụ vì cài đặt chưa đủ hoặc
  không kết nối được endpoint.

Trạng thái dùng cài đặt đã lưu. Bấm **Kiểm tra lại** sau khi đổi cài đặt.

Website kiểm tra ở luồng nền nên không request tải nào phải chờ. Kết quả dứt khoát
(đọc được hoặc bị từ chối) được nhớ 5 phút và vẫn được dùng trong lúc kiểm lại;
nếu lần kiểm lại không kết luận được (lỗi mạng, timeout, lỗi 5xx), plugin giữ kết
quả cũ và thử lại sau 1 phút. Khi chưa có kết quả nào: có Public base URL thì dùng
link trực tiếp, không có thì dùng link có ký. Nếu bạn mở hoặc đóng quyền đọc ẩn
danh của `public/` trong trang của nhà cung cấp, website có thể mất tối đa 5 phút
mới chuyển giữa link trực tiếp và link có ký; trong lúc đó không media nào bị mất.

**Mở quyền đọc public/** hỏi xác nhận, rồi đổi bucket policy:

- Thêm một câu lệnh có `Sid` là `S3StoragePublicRead`, chỉ cho phép đọc ẩn danh
  `s3:GetObject` trên `arn:aws:s3:::<bucket>/<tiền tố>/public/*`.
- Mọi câu lệnh khác trong policy hiện có được giữ nguyên. Chạy lại thì chỉ câu
  lệnh `S3StoragePublicRead` được thay.
- `private/` và phần còn lại của bucket vẫn được bảo vệ.

![Hộp xác nhận](screenshots/e2e/05-make-public-confirm-dialog.png)

Nếu nhà cung cấp không hỗ trợ bucket policy (Cloudflare R2 là trường hợp đã
kiểm: trả `501 NotImplemented`), hoặc chặn policy công khai (ví dụ Block Public
Access của AWS S3), bạn không phải làm gì thêm: từ bản 1.0.2 media công khai vẫn
xem được qua link có ký. Chỉ cần mở quyền đọc cho `<tiền tố>/public/` trong trang
quản trị của nhà cung cấp, hoặc phục vụ thư mục này qua CDN, nếu bạn muốn link
trực tiếp cache được. Với R2 xem [Cloudflare R2](#cloudflare-r2).

## Bật và tắt

Công tắc **Dùng S3 Storage cho media** quyết định media mới được lưu ở đâu.

- **Bật** cần cài đặt đã lưu đủ (endpoint, bucket, access key, secret key) và
  kiểm tra kết nối thành công. Plugin ghi nhớ nơi lưu media đang dùng trước đó,
  rồi đặt S3 Storage làm bộ tải lên và tải xuống media của nền tảng (setting
  `ezyplatform_media_up_down_loader_name`).
- **Tắt** trả lại nơi lưu đã dùng trước khi bật, hoặc ổ đĩa local mặc định nếu
  trước đó không có. Tệp tải lên mới lại lưu trên ổ đĩa local. Media chỉ có trên
  S3 sẽ không mở được (404) cho tới khi bật lại. Tắt không có bước xác nhận.
- Nền tảng nhận thay đổi trong khoảng 15 giây. Trong lúc đó một số yêu cầu có
  thể vẫn dùng nơi lưu cũ.

![Đang bật](screenshots/e2e/08-switch-on.png)

![Lỗi chặn bật khi private/ bị lộ](screenshots/03-enable-blocked-private-exposed.png)

## Media hoạt động thế nào

### Key của object

Mỗi tệp được lưu với key `<tiền tố>/<public|private>/<thư mục>/<phiên bản>/<tên>`:

- `<thư mục>` là thư mục media của nền tảng theo loại media, ví dụ `images` hoặc
  `files`.
- `<phiên bản>` là mốc thời gian UTC cộng một chuỗi ngẫu nhiên, tạo mới ở mỗi
  lần tải lên, thay thế và đổi công khai hay riêng tư.
- `<tên>` là tên media do nền tảng sinh ra.

Khi nền tảng giảm dung lượng ảnh lúc tải lên, bản gốc được giữ với tên
`original_<tên>` trong cùng thư mục phiên bản.

### Tải lên

Tệp tải lên từ thư viện media của admin và từ trang web đi thẳng lên S3; không
có tệp nào nằm lại trong `upload/`. Media là công khai trừ khi người tải lên
chọn tuỳ chọn "không công khai" của nền tảng. Tệp mới chỉ được lưu trong
`public/` khi media đọc được ẩn danh, xem [Ai đọc được tệp](#ai-đọc-được-tệp).
Giới hạn dung lượng tải lên, giới hạn lưu trữ và tự động giảm dung lượng ảnh của
nền tảng vẫn được áp dụng. Giới hạn dung lượng luôn lấy từ setting giới hạn tải
lên của nền tảng: khi plugin khác gọi luồng tải lên của nền tảng với giới hạn
riêng nhỏ hơn, S3 Storage bỏ qua giới hạn đó và dùng setting của nền tảng.

Tải lên từ trang web cần hai điều kiện nằm ngoài plugin này:

- theme hoặc plugin có mở API tải media lên cho web (ví dụ chức năng tải media
  của plugin tài khoản), và
- `resources.upload.enable=true` trong cài đặt máy chủ web
  (`web/settings/config.properties` của bản cài EzyPlatform).

Thiếu điều kiện thứ hai thì tệp tải lên bị từ chối với `{"fileUpload":"disabled"}`.

### Tải xuống

URL media giữ nguyên: `/api/v1/media/<tên>` ở admin và web.

| Media | Phản hồi |
|---|---|
| Media công khai nằm trong `public/`, và `public/` đọc được mà không cần đăng nhập | `302` tới URL công khai hoặc CDN của object |
| Media công khai nằm trong `public/`, nhưng `public/` không đọc được mà không cần đăng nhập hoặc chưa kiểm xong (từ bản 1.0.2) | `302` tới link ký, gửi kèm `Cache-Control: private, no-store` nên CDN không cache |
| Mọi media khác, người xem có quyền | `302` tới link ký, còn hiệu lực theo thời hạn đã cài |
| Người xem không có quyền | `404` (nền tảng kiểm tra quyền trước khi gọi plugin) |
| Không đọc được ẩn danh nhưng object chưa nằm trong `private/` của tiền tố hiện tại | Plugin thử chuyển và chờ tối đa 2 giây. Chuyển xong thì `302` tới link ký. Nếu không thì `404` cho tới khi chuyển xong; plugin không bao giờ cấp link ký cho object như vậy, vì link đó cũng để lộ URL công khai |
| Đọc được ẩn danh nhưng object còn nằm dưới tiền tố cũ (đã đổi tiền tố) | `302` tới link ký cho tới khi object được chuyển vào tiền tố hiện tại |
| Chưa có trên S3 | Phục vụ từ `upload/` như trước, xem [Đọc dự phòng từ local](#đọc-dự-phòng-từ-local) |

Mở URL của object riêng tư mà không có chữ ký sẽ bị dịch vụ lưu trữ từ chối.

### Ai đọc được tệp

Ai biết URL đều đọc được object trong `public/`, nên chỉ media mà trang web cho
khách ẩn danh xem mới được lưu ở đó. Một media **đọc được ẩn danh** khi thoả cả
bốn điều kiện:

- media công khai (không tick ô "không công khai");
- trạng thái của media là trạng thái trang web cho xem công khai: `ADDED`, cộng
  các trạng thái liệt kê trong setting `web_additional_public_media_statuses` của
  nền tảng;
- media không bị giới hạn cho chủ sở hữu ("chỉ chủ sở hữu được truy cập");
- media không yêu cầu thanh toán.

Object của mọi media khác nằm trong `private/` và được phục vụ bằng link ký cho
người xem mà nền tảng cho phép. Gồm media riêng tư, đã loại bỏ, đã lưu trữ, được
bảo vệ, media chỉ chủ sở hữu được xem, và media phải trả phí.

### Công khai và riêng tư

Plugin chuyển các object của media sang thư mục còn lại, với phiên bản mới, mỗi
khi khả năng đọc ẩn danh của media thay đổi, rồi xoá object cũ:

- đổi giữa công khai và riêng tư (ô "không công khai" trong chi tiết media, hoặc
  thao tác public/unpublic ở admin và web);
- lưu chi tiết media, thao tác này lưu cả "chỉ chủ sở hữu được truy cập" và "yêu
  cầu thanh toán";
- xoá lần đầu (đã loại bỏ) và khôi phục;
- thay thế tệp và chuyển tệp local lên S3.

Khi media không còn đọc được ẩn danh và việc chuyển thành công, URL công khai cũ
ngừng hoạt động ngay khi object cũ bị xoá. Nếu dịch vụ lưu trữ từ chối xoá,
plugin ghi lại object cũ đó và máy chủ admin xoá sau (xem bên dưới); trong lúc
đó URL công khai cũ vẫn mở được, nhưng plugin không bao giờ đưa nó ra nữa.

Nếu việc chuyển thất bại (ví dụ dịch vụ lưu trữ đang ngừng), nền tảng vẫn lưu
thay đổi và object giữ nguyên chỗ cũ. Plugin ghi media đó vào danh sách chờ, và
máy chủ admin thử lại (xem bên dưới). Trong lúc đó:

- object vẫn đọc được ở URL công khai cũ;
- người xem có quyền nhận `404` thay vì link, vì object còn nằm trong `public/`.
  Mỗi media chỉ được thử chuyển lại từ yêu cầu tối đa một lần mỗi 30 giây, và
  yêu cầu không bao giờ chờ quá 2 giây.

### Thử lại nền

Máy chủ admin thử lại các việc đang chờ mỗi phút: media chưa chuyển hoặc chưa
xoá được object, và object cũ chưa xoá được sau khi chuyển, thay thế hoặc tải lên
lỗi. Việc lỗi liên tục sẽ chờ lâu dần giữa các lần thử (1, 2, 4, ... phút, tối đa
5 phút), và log admin có một dòng ERROR cho mỗi lần thử lỗi. Không việc nào bị bỏ;
nó được thử lại tới khi thành công. Mỗi lượt xử lý tối đa 100 media và 100 object
cũ, và tiếp tục từ chỗ lượt trước dừng, nên vài việc hỏng không chặn các việc
khác.

Thẻ **Thử lại nền** trên trang cài đặt hiện số media và object cũ đang chờ, và số
việc đã lỗi ít nhất một lần. Bấm **Tải lại** để cập nhật. Máy chủ admin phải đang
chạy thì việc thử lại mới diễn ra.

Cờ do plugin khác đổi mà không qua cập nhật media (ví dụ plugin thanh toán đánh
dấu media phải trả phí trực tiếp) không kích hoạt việc chuyển. Object sẽ được
chuyển ở lần tải xuống kế tiếp của người xem có quyền, hoặc ở lần cập nhật media
kế tiếp. Trước đó object vẫn đọc được ở URL công khai.

### Thay thế

Thay tệp giữ nguyên tên media nhưng lưu tệp mới ở key mới, nên trình duyệt và
CDN không bao giờ hiện tệp cũ đã cache. Object cũ bị xoá, trừ khi setting giữ
media đã thay thế của nền tảng đang bật; khi đó object cũ được giữ và vẫn mở
được bằng tên `replaced_...`. Nếu dịch vụ lưu trữ từ chối xoá, object cũ được
thử xoá lại ở nền.

### Xoá

Nền tảng xoá media theo hai bước. Lần xoá đầu đánh dấu media là đã loại bỏ và
giữ nguyên tệp; plugin chuyển object của media công khai sang `private/`, nên URL
công khai của nó không còn dùng được. Khôi phục media thì object được chuyển
lại. Lần xoá thứ hai, được phép khi cài đặt của nền tảng cho xoá vĩnh viễn media,
sẽ xoá media cùng các object của nó (kể cả object `original_*` và `replaced_*`
được giữ) khỏi S3. Giống nền tảng, plugin cũng xoá tệp chính của media trong
`upload/` nếu tệp đó vẫn còn, ví dụ media đã được chuyển lên S3 hoặc media local
được thay thế sau khi bật S3 Storage. Các tệp local khác (`original_*`,
`replaced_*`) được giữ nguyên, như nền tảng vẫn làm.

Nếu S3 từ chối xoá một object, plugin giữ lại key object của media và máy chủ
admin thử xoá lại mỗi phút cho tới khi mọi object đều đã xoá.

Media bị xoá khi S3 Storage đang tắt sẽ do nơi lưu đang dùng lúc đó xử lý, nên
object trên S3 của chúng vẫn nằm lại trong bucket.

### Đọc dự phòng từ local

Media tải lên trước khi bật S3 Storage không có key S3. Chúng vẫn được phục vụ
từ `upload/` y như trước, kể cả các tệp `original_*` và `replaced_*`. Bật plugin
không làm hỏng gì; hãy chuyển chúng lên S3 khi thuận tiện.

![Media cũ vẫn phục vụ từ local](screenshots/e2e/22-legacy-local-media-served-locally.png)

![Thư viện media có ảnh đã lên S3](screenshots/04-media-library-on-s3.png)

![Media công khai](screenshots/05-media-public-detail.png)

![Media riêng tư sau khi đổi](screenshots/06-media-private-detail.png)

## Chuyển tệp local

**Chuyển tệp local lên S3** chép media local hiện có lên S3 ở chế độ chạy nền.

1. Bật S3 Storage trước, để tệp tải lên trong lúc chuyển cũng được lưu trên S3.
   Trang sẽ cảnh báo nếu chưa bật.
2. Bấm **Chuyển tệp local lên S3** và xác nhận bằng **Bắt đầu chuyển**.
3. Theo dõi tiến độ: đã xử lý / tổng, đã chuyển, bỏ qua, thiếu tệp local, lỗi, và
   lỗi gần đây. Bạn có thể rời trang; quá trình chuyển vẫn chạy trên máy chủ
   admin.

![Chuyển xong](screenshots/e2e/29-admin-settings-vi-public-migration.png)

![Tiến độ chuyển tệp local](screenshots/07-migration-progress.png)

Quá trình chuyển làm gì:

- Duyệt mọi media (mọi trạng thái), tải lên tệp chính cùng các tệp local
  `original_*` và `replaced_*` được giữ, với cùng cách đặt key và chế độ công
  khai như tệp tải lên mới.
- Bỏ qua media đã có trên S3 và media dạng link thêm từ URL. Báo **Thiếu tệp
  local** khi tệp không có trong `upload/`.
- Không bao giờ xoá hay sửa tệp local. Media đã chuyển vẫn giữ bản local như lúc
  chuyển.
- Có thể dừng bằng **Dừng** và chạy lại bất cứ lúc nào. Mỗi lần chạy bỏ qua những
  gì đã có trên S3.
- Nếu máy chủ admin khởi động lại giữa chừng, trang sẽ báo lần chạy trước bị
  gián đoạn. Chạy lại để tiếp tục.
- Muốn bắt đầu thì cần cài đặt đủ và kiểm tra kết nối thành công. Mỗi lúc chỉ
  chạy một lượt chuyển.

## CDN

Để phục vụ media công khai qua CDN:

1. Tạo CDN có origin là gốc của bucket, ví dụ `http://<endpoint>/<bucket>`
   (path-style) hoặc `https://<bucket>.<endpoint>`. Plugin nối toàn bộ key của
   object, gồm cả `<tiền tố>/public/`, vào sau URL gốc.
2. Đặt **URL công khai hoặc CDN** là URL của CDN, ví dụ `https://cdn.example.com`,
   rồi bấm **Kiểm tra lại** ở mục Truy cập công khai.

Lưu ý:

- Object trong `public/` được lưu với
  `Cache-Control: public, max-age=31536000, immutable`. Cache lâu như vậy là an
  toàn vì key đổi ở mỗi lần thay thế và đổi công khai hay riêng tư, nên object
  đã cache không bao giờ bị sửa tại chỗ.
- Lệnh `302` từ `/api/v1/media/<tên>` tới URL công khai có
  `Cache-Control: public, no-cache`, nên trình duyệt kiểm tra lại mỗi lần và luôn
  đi tới key mới nhất. Lệnh chuyển tới link ký dùng `private, no-store`. Nói gọn: bản thân lệnh
  chuyển hướng không được cache, còn tệp mà nó trỏ tới được cache lâu.
- CDN chỉ có tác dụng khi `public/` đọc được mà không cần đăng nhập. Khi không
  đọc được, từ bản 1.0.2 media công khai xem qua link có ký, và CDN không cache
  các link đó.
- Để CDN đọc origin ở chế độ ẩn danh. Đừng cấp cho CDN thông tin đăng nhập vào
  cả bucket, nếu không object trong `private/` sẽ mở được qua CDN.
- Plugin không purge CDN. Sau khi media chuyển sang riêng tư hoặc bị thay thế,
  bản CDN đã cache theo key cũ vẫn có thể mở được cho tới khi CDN tự loại bỏ.

## Giới hạn dung lượng

Mỗi file được tải lên S3 trong một yêu cầu duy nhất nên một file tối đa 5 GiB
(giới hạn của S3 cho một lệnh PUT). Plugin không dùng multipart upload.

## Ví dụ endpoint

Đã thử với MinIO và Cloudflare R2. AWS S3 và Wasabi chưa thử, hai dòng đó chỉ là
điểm khởi đầu; hãy đối chiếu tài liệu của nhà cung cấp.

| Dịch vụ | Endpoint | Region | Path-style | Ghi chú |
|---|---|---|---|---|
| MinIO (`docker-compose.yml` của repo này) | `http://127.0.0.1:9100` | để trống hoặc `us-east-1` | Bật | Đã thử. Console ở `http://127.0.0.1:9101`. |
| AWS S3 (chưa thử) | `https://s3.<region>.amazonaws.com` | region của bucket, ví dụ `ap-southeast-1` | Tắt | Block Public Access phải cho phép bucket policy công khai thì thao tác mở quyền đọc mới chạy. |
| Cloudflare R2 (đã thử) | `https://<ACCOUNT_ID>.r2.cloudflarestorage.com` | `auto` | Bật | R2 không hỗ trợ bucket policy nên nút **Mở quyền đọc public/** không dùng được, và bạn cũng không cần nó. Xem [Cloudflare R2](#cloudflare-r2). |
| Wasabi (chưa thử) | `https://s3.<region>.wasabisys.com` | region của bucket | Bật | Có thể phải bật quyền truy cập công khai cho tài khoản. |

### Cloudflare R2

Ngày 16/12/2026 bản 1.0.2 đã được thử trong EzyPlatform 1.6.3 với Cloudflare R2
thật (region `auto`, path-style): lưu cài đặt, bật plugin, upload từ admin và từ
website, xem ảnh trong trình duyệt, media riêng tư, đổi media giữa công khai và
riêng tư, thay file và xoá (16 mục đạt, 0 mục trượt). Nút **Mở quyền đọc public/**
báo R2 không hỗ trợ. Bộ e2e với MinIO đạt 64 trên 64 mục. AWS S3 và Wasabi chưa
thử.

Cấu hình:

- **Endpoint**: `https://<ACCOUNT_ID>.r2.cloudflarestorage.com`, thay
  `<ACCOUNT_ID>` bằng account ID của bạn.
- **Region**: `auto`. **Truy cập kiểu path-style**: bật.
- **Access key**: tạo API token R2 chỉ cấp quyền cho đúng một bucket (bucket của
  plugin), quyền đọc và ghi object.

Media công khai trên R2:

- R2 không hỗ trợ bucket policy: nó trả `501 NotImplemented` khi plugin đọc policy,
  và plugin dừng ở đó, không gửi lệnh ghi policy. Nút **Mở quyền đọc public/** vì
  vậy không dùng được với R2. Trang báo dịch vụ không hỗ trợ và trạng thái đọc ẩn
  danh là **Không đọc được**.
- Bạn không cần mở gì để dùng R2. Từ bản 1.0.2, khi `public/` không đọc được mà
  không cần đăng nhập, media công khai vẫn xem được qua link có ký, có hạn. CDN
  không cache các link này. Các bản trước không hiển thị được media công khai trên
  bucket đóng như R2.
- Nếu muốn link trực tiếp, cache được, gắn tên miền tuỳ chỉnh hoặc bật `r2.dev`
  cho bucket rồi điền địa chỉ đó vào **URL công khai hoặc CDN**. Cách này không bắt
  buộc và có một điểm cần lưu ý, nêu ngay dưới đây.
- Cả tên miền tuỳ chỉnh lẫn `r2.dev` mở cả bucket, không giới hạn theo thư mục. Plugin
  ghi một object thử vào `private/` rồi tải nó qua URL công khai; nếu tải được, trạng
  thái là **Media riêng tư bị lộ** và plugin không bật được (công tắc báo lỗi; khi đã
  bật, lưu thay đổi kết nối cũng bị chặn). Vậy với tên miền hoặc `r2.dev` mở cả
  bucket, plugin không bật được: đúng như thiết kế, vì mở như vậy làm lộ media riêng
  tư, media hạn chế và media trả phí.
- Chỉ dùng link trực tiếp trên R2 khi phía Cloudflare chỉ cho đọc ẩn danh
  `<tiền tố>/public/`, còn `private/` bị chặn. Cách làm đó nằm ngoài plugin và chưa
  được thử trong dự án này. Hãy bấm **Kiểm tra lại**: trạng thái phải là **Đọc được**.

## Xử lý sự cố

| Hiện tượng | Nguyên nhân thường gặp và cách xử lý |
|---|---|
| Kiểm tra kết nối báo "Bị từ chối truy cập" | Sai secret key hoặc thiếu quyền. MinIO báo sai secret là bị từ chối truy cập. Nhập lại secret và kiểm tra policy của key. |
| "Access key hoặc secret key không đúng" | Dịch vụ từ chối key. Nhập lại cả hai. |
| "Không tìm thấy bucket" | Sai tên bucket hoặc region, hoặc bucket chưa tồn tại. Plugin không tự tạo bucket. |
| "Không kết nối được tới endpoint" | Sai host hoặc cổng, bị tường lửa chặn, hoặc nhầm `http`/`https`. Máy chủ EzyPlatform phải gọi được tới endpoint. |
| Đọc ẩn danh là "Không đọc được" | `public/` không đọc được mà không cần đăng nhập. Media công khai vẫn xem được qua link có ký (từ bản 1.0.2), nhưng CDN không cache các link đó. Muốn link trực tiếp, cache được thì dùng **Mở quyền đọc public/**, hoặc đổi policy trong trang của nhà cung cấp; nếu có URL CDN, kiểm tra cả origin của CDN. Sau khi đổi, chờ tối đa 5 phút để website nhận ra. |
| "Không thể đổi bucket policy" | Key thiếu quyền với policy, hoặc nhà cung cấp chặn policy công khai. Đổi policy trong trang của nhà cung cấp. |
| Không bật được | Lưu đủ cài đặt trước, rồi sửa cho kiểm tra kết nối thành công. |
| Tải lên từ web bị từ chối với `fileUpload: disabled` | Đặt `resources.upload.enable=true` trong `web/settings/config.properties` rồi khởi động lại web. |
| Media trả 404 ngay sau khi bật hoặc tắt | Chờ khoảng 15 giây để nền tảng nhận thay đổi. Khi đang tắt, media chỉ có trên S3 trả 404. |
| Quá trình chuyển báo "Thiếu tệp local" | Media có trong cơ sở dữ liệu nhưng tệp không có trong `upload/`. Không có gì để chép; media này vốn cũng không mở được. |
| Media không còn công khai trả 404 cho cả chủ sở hữu | Object của nó chưa chuyển ra khỏi `public/` được, thường do không kết nối được hoặc dịch vụ lưu trữ chậm. Log admin có dòng ERROR "can not move s3 objects of media" hoặc WARN báo việc chuyển không xong kịp. Việc chuyển được thử lại ở nền (xem **Thử lại nền** trên trang cài đặt) và từ yêu cầu tối đa mỗi 30 giây; hãy sửa kết nối rồi chờ. |
| Đọc ẩn danh là "Media riêng tư bị lộ" | `private/` đọc được không cần đăng nhập, thường do policy hoặc ACL công khai cả bucket, hoặc bật "public bucket" ở nhà cung cấp. Hãy gỡ nó, chỉ giữ câu lệnh `S3StoragePublicRead`, rồi kiểm tra lại. Khi còn ở trạng thái này, plugin không bật được. |
| **Thử lại nền** mãi lớn hơn 0 | Dịch vụ lưu trữ từ chối chuyển hoặc xoá. Tìm các dòng ERROR của luồng `s3-storage-retry` trong log admin. Xoá một object cũ đã không còn thì được tính là xong. Media có object bị mất khỏi bucket sẽ tiếp tục lỗi (với thời gian chờ tăng dần) cho tới khi object được khôi phục hoặc media bị xoá. |

Chỉ dành cho môi trường phát triển: trên macOS, hãy chạy EzyPlatform local với
`JAVA_TOOL_OPTIONS=-Djava.awt.headless=true`, nếu không bước giảm dung lượng ảnh
của nền tảng có thể bị treo khi tải lên. Đây là hành vi của nền tảng và môi
trường, không riêng gì S3 Storage.

## Giới hạn

Không hỗ trợ:

- Tải tệp thẳng từ trình duyệt lên S3 (presigned PUT). Tệp luôn đi qua máy chủ
  EzyPlatform.
- Quản lý lifecycle hay CORS của bucket.
- Hạn mức dung lượng trên S3.
- Purge CDN.
- "Lưu media từ URL" phía máy chủ: khi một plugin nhờ nền tảng tải tệp từ một URL
  vào thư viện media, nền tảng lưu tệp đó vào `upload/`. Tệp được phục vụ qua đọc
  dự phòng và có thể chuyển lên S3 sau bằng cách chạy lại quá trình chuyển.
- "Giảm dung lượng tệp" thủ công với media đã nằm trên S3: nền tảng chỉ giảm tệp
  local trong `upload/`, nên object trên S3 không đổi. Giảm dung lượng tự động
  lúc tải lên vẫn hoạt động.
- Giới hạn dung lượng tải lên do plugin gọi truyền vào: tải lên luôn dùng setting
  giới hạn tải lên của nền tảng.

Điểm còn hở:

- Đổi `web_additional_public_media_statuses` không chuyển các media hiện có.
  Media ở trạng thái vừa bị bỏ khỏi danh sách vẫn để object trong `public/` cho
  tới khi được cập nhật, được người xem có quyền tải xuống, hoặc bị thay thế.
- Máy chủ admin không thấy các trạng thái mà plugin web thêm lúc chạy, và quy tắc
  truy cập mà plugin khác áp dụng mà không dùng cờ chỉ chủ sở hữu hoặc cờ thanh
  toán thì plugin không thấy. Các media đó có thể nằm sai thư mục.
- Máy chủ admin và web chỉ khoá media trong tiến trình của mình. Nếu cả hai cùng
  chuyển một media đúng cùng lúc, một bộ bản sao có thể nằm lại trong bucket mà
  không được theo dõi.
- Mỗi lượt xem media trên S3 tốn ba lần đọc nhỏ từ cơ sở dữ liệu (key object, cờ
  chỉ chủ sở hữu, cờ thanh toán).
