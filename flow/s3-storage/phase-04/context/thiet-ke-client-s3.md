# Thiết kế: client S3 tự ký SigV4 trên ezyhttp (phase 4)

File bối cảnh dùng chung cho các lát 4.2 đến 4.6. Viết từ mã ở commit `0d91192` (nhánh `tuntran/s3-drop-aws-sdk`) và mã nguồn `ezyhttp-client`/`ezyhttp-core` 1.6.7 (source jar trên Maven Central).

## 1. Hiện trạng: thư viện S3 đang dùng

Plugin không dùng AWS SDK. Thư viện S3 duy nhất là **MinIO Java SDK `io.minio:minio:8.5.17`** (khai ở `pom.xml` gốc qua `minio.version`, phụ thuộc ở `s3-storage-sdk/pom.xml`). "Bỏ AWS SDK" trong phase này nghĩa là bỏ MinIO SDK và cả chuỗi phụ thuộc của nó (okhttp, okio, kotlin-stdlib, guava, simple-xml-safe, snappy, commons-compress).

### 1.1 Mã chính (main)

| File | Dùng gì của MinIO | Thao tác S3 |
|---|---|---|
| `s3-storage-sdk/.../client/S3StorageClientFactory.java` | `MinioClient.builder().endpoint().credentials().region()`, `enable/disableVirtualStyleEndpoint()`, `setTimeout(10s, 5m, 5m)` | tạo client |
| `s3-storage-sdk/.../client/S3StorageClient.java` | `uploadObject(UploadObjectArgs)` | PutObject từ file (MinIO tự chia multipart khi file > 5 MiB) |
| | `putObject(PutObjectArgs)` | PutObject từ `byte[]` (ảnh phụ, probe) |
| | `copyObject(CopyObjectArgs, CopySource, Directive.REPLACE)` | CopyObject cùng bucket, thay metadata (Content-Type, Cache-Control) |
| | `removeObject(RemoveObjectArgs)` | DeleteObject |
| | `statObject(StatObjectArgs)` → `size()`, `contentType()`, `headers().get("Cache-Control")`, `etag()` | HeadObject; mã lỗi `NoSuchKey`, `NoSuchObject`, `NotFound`, `ResourceNotFound` coi là không có |
| | `getPresignedObjectUrl(GetPresignedObjectUrlArgs, Method.GET)` | presigned GET (60..604800 giây) |
| | `bucketExists(BucketExistsArgs)` | HeadBucket (trong `testConnection`) |
| | `getBucketPolicy` / `setBucketPolicy` | GetBucketPolicy (lỗi `NoSuchBucketPolicy` → chuỗi rỗng), PutBucketPolicy |
| | `ErrorResponseException.errorResponse().code()/message()` | đọc mã lỗi S3 trong `describe()` và `statObject` |
| | `minioClient.close()` | đóng |
| `s3-storage-admin-plugin/.../util/AdminS3StorageFailures.java` | `io.minio.errors.ErrorResponseException` | duyệt chuỗi cause, lấy mã lỗi S3 để phân loại (`invalidCredentials`, `accessDenied`, `notSupported`, `bucketNotFound`, `s3Error`) |

Không có chỗ nào khác gọi MinIO. Phần còn lại của plugin chỉ gọi `S3StorageClient` và `S3StorageClientFactory`:
- `S3StorageMediaFiles`: `putObject(File|byte[], key, contentType, cacheControl)`, `removeObject(key)`.
- `S3StorageMediaUpDownloader`: `publicUrl(key)`, `presignedGetUrl(key)`, `statObject(key)` (lấy size), `getPrefix()`.
- `S3StorageMediaVisibilityService`: `copyObject(src, dst, null, cacheControl)`, `removeObject`, `getLocation()`, `getPrefix()`.
- `S3StorageSettingService`: tạo/đóng client, `testConnection()`, `isPrivatePrefixReadable()`, `isPublicPrefixReadable()`.
- `AdminS3StorageSettingControllerService`: `makePublicPrefixReadable()`, `testConnection()`, `isPrivatePrefixReadable()`.
- `AdminS3StoragePendingRetryService`: `getLocation()`.

Không có thao tác GET object (tải nội dung) hay ListObjects trong mã chính: tải media là redirect 302 sang URL công khai hoặc presigned. `isAnonymouslyReadable` đọc probe bằng `HttpURLConnection` của JDK (không qua MinIO, giữ nguyên).

### 1.2 Mã test

| File | Dùng MinIO cho |
|---|---|
| `s3-storage-sdk/src/test/.../client/S3StorageClientIntegrationTest.java` | `MinioClient` quản trị: `makeBucket`, `bucketExists`, `listObjects` (recursive) + `removeObject` + `removeBucket` để dọn, `setBucketPolicy` (dựng tình huống bucket công khai) |
| `s3-storage-sdk/src/test/.../media/S3StorageMediaFilesIntegrationTest.java` | `makeBucket`, `bucketExists`, `listObjects`, `removeObject`, `removeBucket` |
| `s3-storage-sdk/src/test/.../service/S3StorageMediaVisibilityIntegrationTest.java` | như trên |
| `s3-storage-admin-plugin/src/test/.../service/AdminS3StorageMediaMigratorIntegrationTest.java` | như trên |
| `s3-storage-admin-plugin/src/test/.../util/AdminS3StorageFailuresTest.java` | dựng `ErrorResponseException(new ErrorResponse(code, ...))` |

Các test unit khác (`S3StorageSettingServiceTest`, `S3StorageMediaFilesRollbackTest`, `S3StorageMediaUpDownloaderTest`, `S3StorageMediaUploadFlowTest`, `S3StorageMediaVisibilityServiceTest`, `AdminS3StorageSettingControllerServiceTest`, `AdminS3StoragePendingRetryServiceTest`, `AdminS3StorageMediaMigratorTest`, `AdminS3StorageMigrationServiceTest`) chỉ `mock(S3StorageClient.class)` nên không đổi nếu giữ tên và chữ ký method công khai.

### 1.3 Build, đóng gói, script, tài liệu

- `pom.xml` gốc: `<minio.version>8.5.17</minio.version>`; `version` 1.0.0.
- `s3-storage-sdk/pom.xml`: dependency `io.minio:minio` cùng 9 exclusion (jackson, bouncycastle, commons-lang3, commons-codec, jsr305, checker-qual, error_prone, j2objc, jetbrains annotations). Không có shade; `ezy.sh package` chép jar runtime (trừ jar nền tảng) vào `admin|web/plugins/s3-storage/lib/`.
- `export.sh`: không nhắc MinIO, không đổi.
- `scripts/e2e-verify.sh`: dùng `mc` trong container MinIO và `curl`, không dùng Java SDK; không đổi.
- `docker-compose.yml`: dịch vụ MinIO để test; không đổi.
- Tài liệu nhắc MinIO SDK: `docs/architecture.md`; `marketplace/PUBLISHING.txt`, `marketplace/notes-1.0.0.txt` (ghi chú phát hành) cần bản 1.0.1.

## 2. ezyhttp HttpClient: có gì, thiếu gì

### 2.1 Có sẵn trong classpath runtime

- EzyPlatform cài local (`~/ezyplatform/ezyplatform/lib/` và `/private/tmp/ezy-s3-test/ezyplatform/lib/`) có `ezyhttp-client-1.6.7.jar`, `ezyhttp-core-1.6.7.jar`.
- `ezyplatform-parent:0.0.2` đặt `ezy.http.version=1.6.7`. `ezyplatform-common-sdk:0.0.2` (sdk đang phụ thuộc compile) kéo `com.tvd12:ezyhttp-client` scope compile, nên plugin đã biên dịch được với `HttpClient` mà không thêm gì. Bundle hiện tại không chứa jar ezyhttp nào (gói loại jar nền tảng).
- Core có bean `org.youngmonkeys.ezyplatform.config.HttpClientConfig#httpClient()` (`readTimeout` 15 s). Không dùng bean này: `S3StorageClientFactory` được tạo bằng `new` và cần timeout riêng; tạo `HttpClient` riêng bằng builder rẻ và không có trạng thái.

**Quyết định:** khai rõ `com.tvd12:ezyhttp-client:${ezy.http.version}` scope `provided` trong `s3-storage-sdk/pom.xml` (để phụ thuộc không chỉ nhờ bắc cầu), không đóng gói. Kiểm bằng danh sách file trong zip: không có `ezyhttp-*.jar`.

### 2.2 Hành vi HttpClient 1.6.7 (đọc từ source)

| Việc | Hỗ trợ | Ghi chú thiết kế |
|---|---|---|
| Method | `HttpMethod` có GET, POST, PUT, DELETE, PATCH, HEAD, OPTIONS | đủ cho S3 |
| Header tuỳ chỉnh | `RequestEntity.builder().header(...)`, `UploadRequest.setHeaders(MultiValueMap)` | không đặt được header bị JDK cấm (`Host`, `Content-Length`); JDK tự đặt |
| Body trong `request(...)` | **Không dùng được cho nhị phân**: body đi qua `BodySerializer` theo Content-Type; loại lạ rơi vào `TextBodyConverter` gọi `body.toString()` (byte[] thành `[B@...`). Content-Type rỗng thì bị ép `application/json` | mọi request có body (kể cả body rỗng) đi qua `upload(...)` |
| Body stream | `upload(UploadRequest)` không multipart: `setMethod(PUT)`, `setInputStream(...)` hoặc `setFilePath(...)`, `setContentLength(n)` → `setFixedLengthStreamingMode(n)`, ghi theo buffer 8 KiB; tự đặt `Content-Type: application/octet-stream` nếu thiếu | dùng cho PutObject (file, byte[]), CopyObject (body rỗng, độ dài 0), PutBucketPolicy |
| Body rỗng với PUT qua `request(...)` | `setDoOutput(true)` nhưng không ghi gì, không đặt độ dài | tránh; dùng `upload` với `ByteArrayInputStream(new byte[0])`, `setContentLength(0)` |
| Response | `ResponseEntity(status, MultiValueMap headers, body)`; **không ném lỗi** theo status (chỉ `call`/`callUpload` ném) | tự xử lý status |
| Header response | `MultiValueMap.of(connection.getHeaderFields())`, `getValue` **phân biệt hoa thường**, có khoá `null` (status line) | chép sang `TreeMap(String.CASE_INSENSITIVE_ORDER)`, bỏ khoá null |
| Body response | đọc hết vào bộ nhớ; với `responseTypes.get(status) == null` sẽ thử parse thành `Map` (policy JSON sẽ thành Map) | truyền map trả `String.class` cho mọi status để luôn nhận chuỗi; chỉ dùng cho XML/JSON nhỏ |
| HEAD | body luôn `null` | lỗi HEAD chỉ có status, map sang mã lỗi (mục 3.6) |
| GET nội dung lớn | `download(DownloadRequest{url, headers, timeouts}, OutputStream)` stream ra `OutputStream`; status >= 400 ném `HttpRequestException`/`HttpNotFoundException`... có `getBody()` là chuỗi XML lỗi; không trả header response | dùng cho GetObject |
| Redirect | `request` bật follow redirect chỉ với GET | redirect sang host khác làm chữ ký sai; báo lỗi như S3 trả về |
| Gzip | `request` tự thêm `Accept-Encoding: gzip` và giải nén | header không ký, không ảnh hưởng chữ ký |
| Timeout | builder `connectTimeout/readTimeout`; ghi đè từng request | connect 10 s, read 5 phút (giữ giá trị cũ). JDK không có write timeout như okhttp |
| Log | `request(...)` log DEBUG cả header (có `Authorization`); `upload(...)` không log header | `Authorization` chỉ chứa access key id và chữ ký một lần, không có secret; ghi vào rủi ro |

**Chỗ không dùng HttpClient:** chỉ `anonymousGet` (probe đọc ẩn danh) giữ `HttpURLConnection` của JDK như hiện tại, vì cần đọc tối đa 1024 byte và không theo redirect lạ, còn `HttpClient.request` đọc hết body. Mọi gọi S3 có ký đều qua `HttpClient`.

## 3. Thiết kế lớp thay thế

Tất cả trong `s3-storage-sdk`, package `com.tuntran.ezyplatform.s3storage.client` (lớp mới để `public` để test và admin-plugin dùng). Java 8, Jackson chỉ dùng cho policy như hiện tại, XML parse bằng `javax.xml.parsers` của JDK.

### 3.1 Danh sách lớp

| Lớp | Trách nhiệm | Lát |
|---|---|---|
| `S3Signer` | thuần (không I/O): tính canonical request, string to sign, signing key, `Authorization` header; presign query. Nhận `Clock`/thời điểm để test | 4.2 |
| `S3UriEncoder` (hoặc thêm method vào `S3StorageUrls`) | `encode(String, boolean encodeSlash)` theo chuẩn S3: giữ `A-Z a-z 0-9 - _ . ~`, còn lại `%XX` hoa, UTF-8 | 4.2 |
| `S3Endpoint` | từ `S3StorageSettings`: scheme, host, port, basePath, bucket, pathStyle hiệu lực; dựng URL, giá trị `Host` để ký, canonical URI cho mức bucket và object | 4.3 |
| `S3Request` | method, key (null = mức bucket), query (map đã sắp), header thêm, body: không có / `byte[]` / `File` | 4.3 |
| `S3Response` | status, header không phân biệt hoa thường, body chuỗi | 4.3 |
| `S3HttpClient` | bọc `com.tvd12.ezyhttp.client.HttpClient`: ký rồi gửi (`request` cho GET/HEAD/DELETE không body; `upload` cho mọi request có body; `download` cho GetObject); đổi status lỗi thành `S3ErrorResponseException` | 4.3 |
| `S3ErrorResponseException extends Exception` | `statusCode`, `code`, `message`, `requestId`, `resource`, `bucketRegion` (từ header `x-amz-bucket-region`) | 4.3 |
| `S3Xml` | parse an toàn (tắt DTD/XXE): `<Error>`, `<ListBucketResult>`, `<LocationConstraint>` | 4.3 (Error), 4.4 (list, location) |
| `S3ObjectSummary` | key, size (kết quả ListObjectsV2) | 4.4 |
| `S3StorageClient` (sửa) | giữ nguyên mọi method công khai, đổi phần thân sang `S3HttpClient` | 4.3, 4.4 |
| `S3StorageClientFactory` (sửa) | giữ `create`, `validate`, hằng số timeout; dựng `HttpClient` và `S3HttpClient` | 4.3 |
| `AdminS3StorageFailures` (sửa) | thay `ErrorResponseException` bằng `S3ErrorResponseException` (`getCode()`) | 4.3 |

### 3.2 Hợp đồng công khai giữ nguyên

`S3StorageClient`: hằng `HEADER_CACHE_CONTROL`, `HEADER_CONTENT_TYPE`, `PROBE_CONTENT_TYPE`, `PROBE_CACHE_CONTROL`, `ANONYMOUS_READ_TIMEOUT_MILLIS`, `MAX_PROBE_BODY_LENGTH`; method `getBucket()`, `getPrefix()`, `getLocation()`, `putObject(File, key, contentType, cacheControl)`, `putObject(byte[], ...)`, `copyObject(src, dst, contentType, cacheControl)`, `removeObject(key)`, `statObject(key)` (null khi không có), `exists(key)`, `presignedGetUrl(key)`, `presignedGetUrl(key, seconds)`, `publicUrl(key)`, `testConnection()`, `isPublicPrefixReadable()`, `isPrivatePrefixReadable()`, `makePublicPrefixReadable()`, `getBucketPolicy()` (chuỗi rỗng khi chưa có), `close()`, `static normalizeExpirySeconds(int)`. Mọi lỗi vẫn là `S3StorageException` với thông điệp dạng `can not <action>: <key> in bucket: <bucket>, <Code>: <message>`, cause là `S3ErrorResponseException` (lỗi S3) hoặc `IOException` (mạng). Constructor đổi tham số đầu từ `MinioClient` sang `S3HttpClient` (chỉ factory gọi). Lớp không `final` để Mockito vẫn mock được.

`S3StorageClientFactory`: `create(settings)`, `validate(settings)`, `CONNECT_TIMEOUT_MILLIS`, `WRITE_TIMEOUT_MILLIS` (giữ hằng dù JDK không có write timeout), `READ_TIMEOUT_MILLIS`, hai constructor.

Mới thêm vào `S3StorageClient` cho test và cho đủ thao tác (không bắt buộc phần còn lại dùng): `getObject(key, OutputStream)`, `listObjects(prefix)` → `List<S3ObjectSummary>`, `presignedPutUrl(key, seconds)`, `setBucketPolicy(String)`. `makeBucket`/`removeBucket` cho test thì gọi `S3HttpClient.execute` trực tiếp trong helper test (không thêm vào client chính).

### 3.3 Endpoint, path-style và virtual-host

- Endpoint parse bằng `S3StorageUrls.parseHttpUrl` (đã có). Chuẩn hoá: scheme và host chữ thường, bỏ cổng mặc định (80 với http, 443 với https), `basePath` bỏ `/` cuối.
- Giá trị `Host` để ký = `host` + (`:port` nếu có cổng không mặc định). Phải khớp cách `HttpURLConnection` của JDK 8 tự đặt header `Host` (`url.getHost()` + `":" + port` khi `port != -1 && port != defaultPort`). URL gửi đi dựng từ chính giá trị đã chuẩn hoá nên hai bên khớp.
- Path-style: URL `scheme://host[:port]{basePath}/{bucket}/{encodedKey}`, canonical URI `{basePath}/{bucket}/{encodedKey}`; mức bucket: `{basePath}/{bucket}` (không có `/` cuối; MinIO SDK cũng vậy).
- Virtual-host: host `{bucket}.{host}`, canonical URI `{basePath}/{encodedKey}`; mức bucket: `{basePath}/` (ít nhất `/`).
- Giữ hành vi MinIO SDK: bucket có dấu `.` mà scheme là `https` thì dùng path-style dù bật virtual-host (tránh lỗi chứng chỉ wildcard).
- AWS: host đúng là `s3.amazonaws.com` và region khác rỗng, khác `us-east-1` thì đổi sang `s3.{region}.amazonaws.com` (MinIO SDK cũng làm vậy). Host khác giữ nguyên như người dùng nhập.
- `getLocation()`, `publicUrl()`, `originUrl()` giữ code hiện tại (`S3StorageLocations`, `S3StorageUrls.buildPublicUrl`), không đổi chuỗi lưu trong DB.

### 3.4 Ký SigV4 (header)

- Thuật toán `AWS4-HMAC-SHA256`, service `s3`, scope `{yyyyMMdd}/{region}/s3/aws4_request`, `x-amz-date` dạng `yyyyMMdd'T'HHmmss'Z'` theo UTC.
- Canonical request: `METHOD\n{canonicalUri}\n{canonicalQuery}\n{canonicalHeaders}\n{signedHeaders}\n{payloadHash}`.
- Canonical URI: key mã hoá theo từng đoạn (giữ `/`), **không** chuẩn hoá `.`/`..`, **không** mã hoá hai lần (khác các service AWS khác). Key `a//b` giữ nguyên.
- Canonical query: mã hoá cả tên và giá trị (mã hoá cả `/`), sắp theo tên đã mã hoá (byte order), tham số không giá trị ghi `name=` (ví dụ `policy=`, `location=`).
- Header ký: `host`, `x-amz-content-sha256`, `x-amz-date`, cùng mọi header `x-amz-*`, `content-type`, `cache-control`, `content-md5` có trong request. Tên chữ thường, giá trị trim và gộp khoảng trắng liên tiếp thành một, sắp theo tên. Header JDK hay ezyhttp tự thêm (`User-Agent`, `Accept`, `Accept-Encoding`, `Connection`, `Content-Length`) **không** ký.
- Signing key: `HMAC("AWS4"+secret, date)` → region → `s3` → `aws4_request`. Có thể cache theo (ngày, region).
- `Authorization: AWS4-HMAC-SHA256 Credential={accessKey}/{scope}, SignedHeaders={signedHeaders}, Signature={hex}`.

### 3.5 Payload hash

- Request ký bằng header: luôn sha256 hex thật của body. `byte[]`, policy và body rỗng (`e3b0c442...b855`) tính trực tiếp; file thì đọc file một lần để băm rồi stream lần hai khi gửi. Lý do: chạy được qua `http://` với MinIO và các dịch vụ S3-compatible khắt khe; có kiểm toàn vẹn; chi phí là đọc file hai lần (chấp nhận được với media).
- Presigned URL: `UNSIGNED-PAYLOAD` (theo chuẩn, không có header `x-amz-content-sha256` trong URL).

### 3.6 Lỗi

- Status `2xx`: thành công, trừ CopyObject: S3 có thể trả `200` mà body là `<Error>`; kiểm phần tử gốc của body, là `Error` thì ném.
- Status `>= 300` có body XML `<Error><Code/><Message/><Resource/><RequestId/></Error>`: parse thành `S3ErrorResponseException`. Body rỗng hoặc không phải XML (HEAD, proxy): map theo status như MinIO SDK: `301` `PermanentRedirect`, `307` `Redirect`, `400` `BadRequest`, `403` `AccessDenied`, `404` `NoSuchKey` khi có key hoặc `NoSuchBucket` ở mức bucket (với GetBucketPolicy là `NoSuchBucketPolicy`), `405` `MethodNotAllowed`, `409` `Conflict`, `501` `NotImplemented`, khác thì `UnknownError`. Header `x-amz-bucket-region` đưa vào thông điệp để gợi ý region đúng.
- XML parse an toàn: `DocumentBuilderFactory` bật `XMLConstants.FEATURE_SECURE_PROCESSING`, `disallow-doctype-decl`, tắt external entities, `setNamespaceAware(true)` và tìm theo local name (ListBucketResult có namespace).
- Lỗi mạng giữ là `IOException` (ví dụ `ConnectException`, `UnknownHostException`, `SocketTimeoutException`) để `AdminS3StorageFailures` vẫn phân loại `unreachable`.

### 3.7 Region

- `settings.region` khác rỗng: dùng luôn.
- Rỗng: như MinIO SDK, lần đầu cần ký thì gọi GetBucketLocation (`GET {bucket}?location=`, ký với `us-east-1`), cache trong client (`volatile`). Kết quả rỗng → `us-east-1`; `EU` → `eu-west-1`; lỗi (ví dụ `AccessDenied`, `NotImplemented`) → `us-east-1`. Presigned GET cũng cần region nên cũng qua đường này.

### 3.8 Thao tác

| Thao tác | Request | Header ký thêm | Kết quả |
|---|---|---|---|
| PutObject (file) | `PUT /{key}` qua `upload(setFilePath, setContentLength(file.length()))` | `content-type` (nếu có), `cache-control` (nếu có) | 200; file > 5 GiB ném `S3StorageException("object is too large for a single put: ...")` trước khi gửi |
| PutObject (byte[]) | `PUT /{key}` qua `upload(setInputStream(ByteArrayInputStream))` | như trên | 200 |
| GetObject | `GET /{key}` qua `download(DownloadRequest.setHeaders, OutputStream)` | | lỗi đọc từ `HttpRequestException.getBody()` |
| HeadObject | `HEAD /{key}` | | `Content-Length`, `Content-Type`, `Cache-Control`, `ETag` (bỏ dấu `"` hai đầu như MinIO SDK) → `S3StorageObjectInfo`; 404 → `null` |
| DeleteObject | `DELETE /{key}` | | 204 (xoá key không có cũng 204) |
| CopyObject | `PUT /{dst}` qua `upload` body rỗng, độ dài 0 | `x-amz-copy-source: /{bucket}/{encodeKey(src)}`, `x-amz-metadata-directive: REPLACE`, `content-type`, `cache-control` | 200 + kiểm `<Error>` trong body |
| HeadBucket | `HEAD /` (mức bucket) | | 200 → có; 404 → không có; khác → lỗi |
| GetBucketLocation | `GET ?location=` | | `<LocationConstraint>` |
| ListObjectsV2 | `GET ?list-type=2&prefix=..&max-keys=1000[&continuation-token=..]` | | lặp theo `IsTruncated`/`NextContinuationToken`, trả `Key`, `Size` |
| GetBucketPolicy | `GET ?policy=` | | body JSON nguyên văn; `NoSuchBucketPolicy` → `""` |
| PutBucketPolicy | `PUT ?policy=` qua `upload`, body UTF-8 | `content-type: application/json` | 204 |
| Presigned GET/PUT | không gửi; query `X-Amz-Algorithm`, `X-Amz-Credential`, `X-Amz-Date`, `X-Amz-Expires`, `X-Amz-SignedHeaders=host`, `X-Amz-Signature` (cuối) | chỉ `host` | URL; hạn 60..604800 giây qua `normalizeExpirySeconds` |
| MakeBucket / RemoveBucket (chỉ test) | `PUT /` (body rỗng; region khác `us-east-1` thì body `CreateBucketConfiguration`) / `DELETE /` | | helper test |

`testConnection()` giữ logic: HeadBucket (lỗi bọc thành `can not connect to bucket: ...`), không có thì `bucket not found: ...` (không cause), rồi put/remove probe.

Không làm multipart upload trong 1.0.1. MinIO SDK hiện chia multipart khi file > 5 MiB (part 5 MiB), nên ETag của object lớn đổi từ dạng `md5-N` sang md5; plugin không dùng ETag ngoài `S3StorageObjectInfo` nên không ảnh hưởng.

## 4. Kiểm chứng

- Vector chính thức trong lát 4.2: các ví dụ ký S3 trong tài liệu AWS (khoá `AKIAIOSFODNN7EXAMPLE`, bucket `examplebucket`, ngày `20130524T000000Z`, region `us-east-1`): GET object có `Range`, PUT object `test$file.text`, GET `?lifecycle`, GET `?max-keys=2&prefix=J`, và presigned GET `test.txt` hạn 86400. Thêm các ca không phụ thuộc chuẩn hoá đường dẫn của `aws-sig-v4-test-suite` (bản hiện hành ở `awslabs/aws-c-auth`, thư mục `tests/aws-signing-test-suite/v4`): `get-vanilla`, `get-vanilla-query`, `get-vanilla-query-order-key-case`, `get-vanilla-query-unreserved`, `get-vanilla-utf8-query`, `get-header-key-duplicate`, `get-header-value-multiline` (nếu có), `get-header-value-order`, `get-header-value-trim`, `post-vanilla`, `post-header-key-sort`, `post-x-www-form-urlencoded`. Bỏ các ca `normalize-path`/double-encode vì S3 không chuẩn hoá đường dẫn.
- Test unit lớp HTTP: `com.sun.net.httpserver.HttpServer` của JDK làm server giả trên cổng ngẫu nhiên để kiểm header gửi đi, body nhị phân, độ dài 0 khi copy, parse lỗi XML, HEAD 404/403, header response khác hoa thường, `200` có `<Error>`.
- Tích hợp MinIO (docker compose, cổng 9100): các test `*IntegrationTest` hiện có chạy bằng client mới, kể cả path-style và virtual-host (MinIO cần `MINIO_DOMAIN` cho virtual-host; nếu container hiện tại không bật thì ghi rõ và chỉ kiểm virtual-host bằng server giả).
- E2E `scripts/e2e-verify.sh` 64/64 PASS trên bản EzyPlatform test.

## 5. Kích thước bundle trước khi đổi (để so sau)

- Bundle build lại từ commit `0d91192` trong worktree này (xem cách đo ở slice 4.1): `target/project/s3-storage-1.0.0.zip` = **19 518 102 byte** (khoảng 18,6 MiB), sha256 `dd8f5d4830ae9065a6d6cc906956e4f5f68019adb5f07c2260f6f9bc647fadd7`, 59 mục. Bản trong `marketplace/s3-storage-1.0.0.zip` là 19 518 118 byte (cùng nội dung, khác dấu thời gian trong zip).
- Tổng jar trong hai thư mục `lib/` (chưa nén): 21 055 939 byte, trong đó jar của chính plugin (sdk, admin-plugin, web-plugin) chỉ 247 357 byte. Phần còn lại là MinIO và phụ thuộc, mỗi bên admin và web một bản: guava 3 079 289, snappy-java 2 338 496, kotlin-stdlib 1 670 468, commons-compress 1 087 319, okhttp 789 531, simple-xml-safe 417 640, minio 402 213, okio-jvm 359 580, kotlin-stdlib-common 225 141, okio 25 744, failureaccess 4 740, listenablefuture 2 199, kotlin-stdlib-jdk8 968, kotlin-stdlib-jdk7 963.
- Dự kiến sau phase: khoảng 0,3 MB (chỉ jar plugin và tài nguyên). Lát 4.5 đo lại cùng cách.
