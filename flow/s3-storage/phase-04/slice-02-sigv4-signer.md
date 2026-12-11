---
kind: slice
id: s3-storage.p04.s02
title: SigV4 signer, mã hoá URI và test vector chính thức
status: review               # todo | doing | review | done | blocked | dropped
depends_on: [s3-storage.p04.s01]   # phải xong trước
related: []      # liên quan, không chặn
tags: [s3, sigv4]
model: sonnet             # sonnet | opus | haiku (model cuối cùng của lát)
kind_of_work: code  # code | research | design | debug | data | docs | review
rework: 0                   # số lần bị review/QA trả về phải sửa
rework_cause: []            # mỗi lần rework một giá trị: context | spec | gate | model | other
escalations: []             # các lần nâng model, vd [sonnet>opus]
tasks: [task_7248ebf3d264]                   # task id Orca của các worker đã làm lát này
owner: worker             # worker | bot:<tên> | chủ nhân
updated: 2026-12-11
---

## Tóm tắt
Viết bộ ký AWS Signature V4 thuần Java 8 (không I/O) cho S3: ký header và presigned query, cùng hàm mã hoá URI chuẩn S3. Kiểm bằng các ví dụ ký S3 trong tài liệu AWS và các ca phù hợp của `aws-sig-v4-test-suite`. Chưa nối vào client.

## Bối cảnh
- Plugin đang dùng MinIO Java SDK, phase 4 thay bằng client tự ký trên ezyhttp. Thiết kế chung: `flow/s3-storage/phase-04/context/thiet-ke-client-s3.md` (đọc mục 3.4, 3.5, 4). Lát này chỉ làm phần ký.
- Module `s3-storage-sdk`, package `com.tuntran.ezyplatform.s3storage.client`. Java 8, Lombok có sẵn, 4 dấu cách, dòng tối đa 100, checkstyle chạy ở `verify` (`checkstyle.xml`), không viết comment trong code (quy ước dự án, `AGENTS.md` mục 5). Test dùng TestNG (`org.testng`), xem test có sẵn trong `s3-storage-sdk/src/test/java/com/tuntran/ezyplatform/s3storage/test/` để theo cách đặt tên.
- Đã có `S3StorageUrls.encodeSegment(String)` (URLEncoder + sửa `+`→`%20`, `*`→`%2A`, `%7E`→`~`) và `encodeKey(String)` (mã hoá từng đoạn, giữ `/`). Kết quả trùng chuẩn S3 (giữ `A-Z a-z 0-9 - _ . ~`, còn lại `%XX` chữ hoa, UTF-8). Dùng lại, chỉ thêm hàm mã hoá cho query (mã hoá cả `/`) nếu cần; không đổi hành vi hai hàm cũ (đang dùng cho URL công khai lưu trong DB).
- API đề xuất (được chỉnh nếu có lý do, ghi vào Đã làm):
  - `S3Signer(String accessKey, String secretKey)`.
  - `Map<String, String> signHeaders(String method, String host, String canonicalUri, Map<String, String> query, Map<String, String> headers, String payloadHash, String region, Date now)` trả các header cần thêm: `x-amz-date`, `x-amz-content-sha256`, `Authorization`. `host` là giá trị header Host (đã gồm `:port` khi cổng không mặc định); `canonicalUri` đã mã hoá; `query` là giá trị thô (chưa mã hoá), signer tự mã hoá và sắp.
  - `String presign(String method, String host, String canonicalUri, Map<String, String> query, String region, Date now, int expirySeconds)` trả chuỗi query đã mã hoá (có `X-Amz-Algorithm`, `X-Amz-Credential`, `X-Amz-Date`, `X-Amz-Expires`, `X-Amz-SignedHeaders=host`, cuối cùng `X-Amz-Signature`), payload `UNSIGNED-PAYLOAD`.
  - Hằng `EMPTY_SHA256 = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"`, `UNSIGNED_PAYLOAD = "UNSIGNED-PAYLOAD"`; tiện ích `sha256Hex(byte[])`, `sha256Hex(File)` (đọc stream, buffer 64 KiB).
- Quy tắc ký (tóm tắt mục 3.4 thiết kế): `AWS4-HMAC-SHA256`, service `s3`, scope `yyyyMMdd/region/s3/aws4_request`, ngày theo UTC. Canonical URI không chuẩn hoá `.`/`..` và không mã hoá hai lần. Canonical query mã hoá tên và giá trị, sắp theo tên đã mã hoá, tham số rỗng ghi `name=`. Header ký: `host`, `x-amz-*`, `content-type`, `cache-control`, `content-md5` có trong `headers`; tên chữ thường, giá trị trim và gộp khoảng trắng, sắp theo tên. Không ký `User-Agent`, `Accept-Encoding`, `Content-Length`.
- Vector S3 (tài liệu AWS "Examples: Signature Calculations in AWS Signature Version 4" cho S3, mục header-based auth và query-string auth; https://docs.aws.amazon.com/AmazonS3/latest/API/sig-v4-header-based-auth.html và https://docs.aws.amazon.com/AmazonS3/latest/API/sigv4-query-string-auth.html). Khoá `AKIAIOSFODNN7EXAMPLE` / `wJalrXUtnFEMI/K7MDENG/bPxRfiCYEXAMPLEKEY`, region `us-east-1`, host `examplebucket.s3.amazonaws.com`, thời điểm `20130524T000000Z`. Chữ ký kỳ vọng (phải đối chiếu lại với trang tài liệu trước khi đưa vào test):
  - GET `/test.txt`, header `Range: bytes=0-9`, payload rỗng → `f0e8bdb87c964420e857bd35b5d6ed310bd44f0170aba48dd91039c6036bdb41`.
  - PUT `/test$file.text`, body `Welcome to Amazon S3.`, header `Date: Fri, 24 May 2013 00:00:00 GMT`, `x-amz-storage-class: REDUCED_REDUNDANCY` → `98ad721746da40c64f1a55b78f14c238d841ea1380cd77a1b5971af0ece108bd`.
  - GET `/?lifecycle` → `fea454ca298b7da1c68078a5d1bdbfbbe0d65c699e0f91ac7a200a0136783543`.
  - GET `/?max-keys=2&prefix=J` → `34b48302e7b5fa45bde8084f4b7868a86f0a534bc59db6670ed5711ef69dc6f7`.
  - Presigned GET `/test.txt`, hạn 86400 → `aeeed9bbccd4d02ee5c0109b86d86835f995330da4c265957d157751f604d404`.
  - Ví dụ có header `Range` và `Date`: signer phải cho phép ký thêm header bất kỳ khi test truyền vào (ví dụ tham số `Set<String> extraSignedHeaders` hoặc ký mọi header trong map); chọn cách nào thì ghi lại, nhưng client thật chỉ truyền các header ở trên.
- `aws-sig-v4-test-suite`: bản hiện hành ở https://github.com/awslabs/aws-c-auth/tree/main/tests/aws-signing-test-suite/v4 (mỗi ca có `request.txt`, `context.json`, `header-canonical-request.txt`, `header-string-to-sign.txt`, `header-signature.txt`, `query-*`). Service `service`, region `us-east-1`, khoá `AKIDEXAMPLE` / `wJalrXUtnFEMI/K7MDENG+bPxRfiCYEXAMPLEKEY`, thời điểm `20150830T123600Z`. Chép vào `s3-storage-sdk/src/test/resources/sigv4/<ca>/` các ca không phụ thuộc chuẩn hoá đường dẫn: `get-vanilla`, `get-vanilla-query`, `get-vanilla-query-order-key-case`, `get-vanilla-query-unreserved`, `get-vanilla-utf8-query`, `get-header-key-duplicate`, `get-header-value-order`, `get-header-value-trim`, `post-vanilla`, `post-header-key-sort`, `post-x-www-form-urlencoded` (ca nào không có trong repo thì bỏ và ghi lại). Bỏ `normalize-path`, `get-space`, `get-slash*`, `get-utf8` dạng double-encode vì S3 không chuẩn hoá. Để signer dùng chung được service `service`, cho phép truyền service (mặc định `s3`) qua constructor hay method nội bộ. Ghi nguồn và commit hash của aws-c-auth trong README ngắn hoặc trong Đã làm (không phải comment code).

## Phạm vi file được sửa
- Mới: `s3-storage-sdk/src/main/java/com/tuntran/ezyplatform/s3storage/client/S3Signer.java`.
- Sửa nếu cần: `s3-storage-sdk/src/main/java/com/tuntran/ezyplatform/s3storage/util/S3StorageUrls.java` (chỉ thêm hàm).
- Mới: `s3-storage-sdk/src/test/java/com/tuntran/ezyplatform/s3storage/test/client/S3SignerTest.java`, `s3-storage-sdk/src/test/resources/sigv4/**`.
- File lát này.

## Done means
- [x] `S3Signer` ký header và presigned đúng 5 vector S3 ở trên (sau khi đối chiếu tài liệu) và mọi ca `aws-sig-v4-test-suite` đã chọn (so cả canonical request, string to sign và chữ ký).
- [x] Test có ca key có ký tự đặc biệt (`a b+c/ä~*.txt`, `//`), query rỗng giá trị, header gộp khoảng trắng, cổng không mặc định trong host.
- [x] Không phụ thuộc mới (chỉ JDK `javax.crypto.Mac`, `MessageDigest`); không đụng MinIO.
- [x] `mvn -B verify` của sdk xanh, 0 vi phạm checkstyle.
- [x] File lát ghi Đã làm, Còn thiếu, Bằng chứng; `flowboard check flow` sạch; commit lên nhánh `tuntran/s3-drop-aws-sdk`.

## Lệnh kiểm tra
- Từ gốc repo: `ak host gate -- bash /tmp/s3skill/pkg/scripts/ezydev.sh run --dir /private/tmp/ezy-s3-test --dev-dir /private/tmp/ezy-s3-test/dev mvn -B -pl s3-storage-sdk verify` (không `-o`; nếu `/tmp/s3skill` mất thì tải lại theo `task.md`; cần `mvn -pl . install` gốc trước nếu báo thiếu parent).
- Chạy riêng: thêm `-Dtest=S3SignerTest` (bỏ qua integration test cần MinIO).
- `flowboard check flow`.

## Đã làm
- `S3Signer` (package `client`): constructor `(accessKey, secretKey)` và `(accessKey, secretKey, service)`; `signHeaders(...)` đúng API đề xuất, trả `x-amz-date`, `x-amz-content-sha256`, `Authorization` (định dạng `Credential=..., SignedHeaders=..., Signature=...`); `presign(method, host, canonicalUri, query, region, now, expirySeconds)` trả chuỗi query đã mã hoá, `X-Amz-Signature` cuối; hằng `EMPTY_SHA256`, `UNSIGNED_PAYLOAD`; `sha256Hex(byte[])`, `sha256Hex(File)` (buffer 64 KiB).
- Lệch/bổ sung so với đề xuất: thêm hai method công khai `sign(...)` và `presign(..., headers, payloadHash, ..., expirySeconds)` trả `SignResult` (canonical request, string to sign, chữ ký) để test đối chiếu từng bước với bộ test suite. Signer ký mọi header trong map `headers` cộng `host` và `x-amz-date` (cách chọn: ký mọi header truyền vào); client thật chỉ truyền `x-amz-*`, `content-type`, `cache-control`, `content-md5`. Query rỗng giá trị ghi `name=`. Không đụng `S3StorageUrls` (dùng lại `encodeSegment`).
- Test `S3SignerTest`: 13 ca `aws-sig-v4-test-suite` x 2 (header và query/presign, so canonical request, string to sign, chữ ký) + 5 vector S3 + ca key đặc biệt (`a b+c/ä~*.txt`, `//`, `../`), query rỗng, header gộp khoảng trắng, host có cổng, sha256 file.
- Vector: chép nguyên văn từ aws-c-auth commit `e7aab8cc40218f0cdba895c44f21b821516b8327` vào `s3-storage-sdk/src/test/resources/sigv4/` (có README ghi nguồn); 13 ca: `get-vanilla`, `get-vanilla-query`, `get-vanilla-query-order-key-case`, `get-vanilla-query-unreserved`, `get-vanilla-utf8-query`, `get-vanilla-empty-query-key`, `get-header-key-duplicate`, `get-header-value-order`, `get-header-value-trim`, `get-header-value-multiline`, `post-vanilla`, `post-header-key-sort`, `post-x-www-form-urlencoded` (đều có trong repo).
- Đối chiếu 5 chữ ký S3 với trang AWS (bản Wayback 2026-04-25 của sig-v4-header-based-auth và sigv4-query-string-auth; trang gốc hiện chuyển hướng về Welcome nên không tải thẳng được): cả 5 chữ ký trong Bối cảnh đều khớp, kể cả sha256 body PUT `44ce7dd6...b072`.

## Còn thiếu / rủi ro
- Chưa nối vào client (lát sau). `Authorization` dùng `, ` giữa các phần (AWS chấp nhận; trang tài liệu viết liền không cách).
- Chưa chạy toàn bộ test sdk (integration test cần MinIO), chỉ `-Dtest=S3SignerTest` theo lệnh của lát.

## Bằng chứng
- Test: `S3SignerTest` 37 test, 0 lỗi ; `mvn -B -pl s3-storage-sdk verify -Dtest=S3SignerTest` BUILD SUCCESS, 0 vi phạm checkstyle (2026-12-11).
- commit: xem `git log` nhánh `tuntran/s3-drop-aws-sdk`.
