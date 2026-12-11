# Review vòng 4 (cuối): plugin S3 Storage

Ngày: 2026-12-10 (Asia/Saigon). Branch `feat/s3-storage-plugin`, commit `7690cd3`, so với `main`.
Chỉ đọc code: không sửa code, không build, không chạy test (các log `mvn -B verify` và e2e
mới nhất đã có sẵn nên không cần chạy lại). `marketplace/` và `docs/screenshots/` không review.

Phạm vi:

- Toàn bộ diff so với `main` (223 file). Phần lớn code đã qua 3 vòng review, nên vòng này
  đọc kỹ từng dòng hai commit sau vòng 3 (`37d7644`, `7690cd3`), rồi rà lại các điểm rủi ro
  cao trên toàn diff: luồng download (lộ file private), xoá object, secret, Java 8, i18n,
  tài liệu.
- Xác nhận R3-1 đến R3-9 và 3 quyết định của chủ nhân (lát 2.2).
- Đối chiếu Done means 1 đến 8 của issue #1.

## Tóm tắt

| Mức | Số lỗi |
|---|---|
| Critical | 0 |
| Important | 0 |
| Minor | 5 |

Không có lỗi chặn PR. R3-1 đến R3-9 đều đã sửa đúng và có test. Done means 1 đến 8 đều đạt.
Các lỗi Minor dưới đây có thể sửa sau hoặc chỉ cần ghi vào tài liệu.

## 1. Trạng thái R3-1 đến R3-9

| ID | Kết luận | Bằng chứng (code hiện tại) |
|---|---|---|
| R3-1 backoff dài sau khi S3 hồi phục | **Đã sửa** theo quyết định 3 | `S3StorageConstants.MAX_RETRY_DELAY_MILLIS = 5 * 60 * 1000L`. `S3StorageMediaPendingService.markPending` kéo dòng có `nextAttemptAt > now + 5 phút` về `now + 5 phút`, giữ số lần thử. Test `retryDelayIsCappedTest`, `markPendingPullsLongBackoffInToTheCapTest`. Tài liệu `docs/user-guide.en.md:236`, `docs/user-guide.vi.md:232`, `docs/architecture.md:25,259,346` ghi "tối đa 5 phút". |
| R3-2 con trỏ retry bỏ sót dòng | **Đã sửa** | `AdminS3StoragePendingRetryService.retryDueItems` cộng `offset += index - removed`, với `removed` là số dòng `retry()` trả `true` (dòng đã bị xoá). `index >= removed` nên offset không âm. Test `cursorAccountsForRowsRemovedInThePassTest` dùng danh sách bị xoá thật. Ghi chú: khi `retryMedia` chạy lần hai thất bại thì dòng được ghi lại nhưng `retry` trả `false`, nên không bị đếm là đã xoá; không có lệch. |
| R3-3 copy mất phản hồi, save commit rồi ném lỗi | **Đã sửa** | `copyAndSave` thêm key đích vào `copiedKeys` trước `copyObject`. `handleCopyAndSaveFailure` đọc lại meta: bằng `moved` thì coi là đã lưu và trả `true` (nơi gọi `syncOnce` sau đó xoá key nguồn); khác thì chỉ xoá key mà meta không trỏ tới, rồi trả `false` nếu meta đổi đồng thời hoặc ném lại lỗi. Đọc meta lỗi thì ném lỗi gốc kèm suppressed. Migrator dùng `removeUnreferencedObjectsOrTrack`. Rollback upload một phần trong `S3StorageMediaFiles.store`/`storeLocalFiles` thêm key trước khi `putObject` và đưa key xoá lỗi vào `failedRemovalHandler` (ghi hàng stale media id 0). Hàng stale đọc lại meta trước khi xoá (`isKeyReferenced`). Test `copyWithLostResponseTracksDestinationWhenRemovalFailsTest`, `saveCommittedBeforeErrorKeepsCopiesAndRemovesSourcesTest`, `saveFailureKeepsCopiesReferencedByAnotherWriterTest`, `saveFailureWithUnchangedMetaRemovesCopiesAndThrowsTest`, `S3StorageMediaFilesRollbackTest`, `staleObjectReferencedByMediaIsNotRemovedTest`. |
| R3-4 probe `private/` chỉ đọc qua CDN | **Đã sửa** | `S3StorageClient.isAnonymouslyReadable(keyPrefix, alsoProbeOrigin)`: với `private/` và có `publicBaseUrl` thì đọc thêm qua `originUrl` (endpoint + bucket, không qua CDN). Test tích hợp `wholeBucketPolicyExposesPrivatePrefixBehindCdnTest`. |
| R3-5 cờ "nhiều hơn N" dùng chung | **Đã sửa** | `S3StoragePendingCount` có `mediaCapped`, `staleObjectsCapped`; response có `mediaCapped`, `objectsCapped`; `settings.js renderPending` dùng từng cờ. |
| R3-6 hàng stale bị xoá nhầm bucket | **Đã sửa** | Hàng stale lưu `<endpoint>/<bucket>` trong `metadata` (cột `mediumtext` trong DDL core), khoá duy nhất băm cả vị trí và key. `retryStaleObject` ném lỗi (giữ hàng, đếm là failing) khi vị trí khác bucket hiện tại. Hàng cũ không có vị trí giữ hành vi cũ (băm như trước). Test `staleObjectOfAnotherBucketIsKeptTest`, `staleObjectOfCurrentBucketIsRemovedTest`. Xem thêm R4-2, R4-3. |
| R3-7 thứ tự khoá i18n | **Đã sửa** | Đã kiểm: trong cả `messages.properties` và `messages_vi.properties`, nhóm `s3_storage.*` và nhóm `js.*` đều xếp a-z; hai file có cùng 114 khoá; giá trị vi dùng `\uXXXX`. |
| R3-8 test phụ thuộc thời gian thực | **Đã sửa** | `tryWithMediaLockFailsFastWhenBusyTest`, `syncForRequestGivesUpWhenMediaIsBusyTest`, `syncForRequestDoesNotWaitForSlowS3Test` chỉ còn khẳng định hành vi, không còn chặn trên thời gian. |
| R3-9 `removeObjectsQuietly` thừa | **Đã sửa** | Không còn trong `src/`; test dùng `removeObjects`. |

Ba quyết định của chủ nhân (lát 2.2):

| Quyết định | Kết luận | Bằng chứng |
|---|---|---|
| 1. 302 không cache, file cache dài | Đúng | `PUBLIC_REDIRECT_CACHE_CONTROL = "public, no-cache"`; object công khai `public, max-age=31536000, immutable`. User guide vi/en ghi rõ. |
| 2. Chặn bật khi `private/` bị lộ; đang bật thì chỉ cảnh báo | Đúng | `AdminS3StorageSettingControllerService.enable` chạy `isPrivatePrefixReadable` sau `testConnection`; bị lộ thì 400 `privateExposed`, `reason=privateExposed`, không đổi loader. Probe lỗi thì trả `connection`. `checkPublicRead` không đổi. Khoá `js.s3_storage.reason.private_exposed` có vi/en và nối vào `reasonTexts`. Test `enableIsBlockedWhenPrivatePrefixIsExposedTest`, `enableFailsWhenPrivateProbeFailsTest`; e2e `DM7.enable-blocked-when-private-exposed` PASS. |
| 3. Backoff tối đa 5 phút | Đúng | Xem R3-1. |

## 2. Lỗi mới

### Critical

Không có. Đã rà lại các đường có thể lộ file private:

- `S3StorageMediaUpDownloader.download`: media không đọc được ẩn danh mà key không nằm dưới
  `private/` hiện tại thì thử sync rồi trả 404; chỉ cấp URL công khai khi `readable` và key
  nằm dưới `public/` hiện tại. Không đổi so với vòng 3.
- Probe `private/` khi bật plugin đọc cả qua CDN lẫn endpoint gốc.
- Mọi lần xoá object sau khi đổi key (move, replace, rollback upload, migrate) đều xoá được
  hoặc được ghi hàng stale; hàng stale không xoá key mà meta đang trỏ tới, và không xoá ở
  bucket khác.

### Important

Không có.

### Minor

**R4-1. Lưu cài đặt khi plugin đang bật không chạy kiểm tra `private/`, nên có thể chuyển
sang bucket hoặc tiền tố đang bị lộ mà không bị chặn.**

- Nơi: `AdminS3StorageSettingControllerService.saveSettings`
  (`s3-storage-admin-plugin/.../controller/service/AdminS3StorageSettingControllerService.java:68`)
  giữ nguyên `enabled` hiện tại và lưu luôn.
- Tình huống: plugin đang bật với bucket A. Admin đổi sang bucket B có policy công khai cả
  bucket rồi bấm Lưu. Lưu thành công, plugin vẫn bật trên B, media private mới tải lên nằm
  trong `private/` đọc được ẩn danh. Trang có hiện cảnh báo đỏ (`settings.js:111` gọi
  `checkPublicRead` sau khi lưu), nhưng không chặn.
- Điều này khớp chữ của quyết định 2 ("đang bật thì chỉ cảnh báo"), nhưng thực chất là cấu
  hình mới, đi vòng qua chặn khi bật.
- Gợi ý: khi `enabled` và endpoint/bucket/prefix đổi, chạy `isPrivatePrefixReadable` với
  client mới trước khi lưu và trả 400 `privateExposed` nếu bị lộ. Nếu chủ nhân muốn giữ như
  hiện tại thì thêm một câu vào user guide vi/en: "Lưu cài đặt khi plugin đang bật không bị
  chặn; hãy xem trạng thái đọc ẩn danh sau khi lưu".

**R4-2. Hàng stale của bucket cũ bị thử lại mãi mãi, mỗi 5 phút ghi một dòng ERROR, và không
có cách xoá hàng.**

- Nơi: `AdminS3StoragePendingRetryService.retryStaleObject`
  (`s3-storage-admin-plugin/.../service/AdminS3StoragePendingRetryService.java:203-209`) ném
  `IllegalStateException`, `retry()` gọi `recordFailure` và ghi ERROR.
- Tình huống: admin đổi bucket khi còn 300 hàng stale. Mỗi hàng đến hạn sau tối đa 5 phút, nên
  mỗi phút có khoảng 60 dòng ERROR "object belongs to another bucket", kéo dài vô hạn. Các
  hàng này cũng chiếm chỗ trong lô 100 hàng mỗi lượt, làm chậm hàng thật. Tài liệu
  (`docs/user-guide.en.md:57-62`, bản vi tương ứng) bảo xoá object ở bucket cũ bằng tay,
  nhưng dù đã xoá thì hàng vẫn còn và vẫn đếm là failing.
- Gợi ý: khi vị trí khác bucket hiện tại thì bỏ qua hàng mà không tăng số lần thử và không
  ghi ERROR (hoặc chỉ ghi INFO một lần mỗi lượt), không tính vào lô; và cho admin cách xoá
  hàng (nút "Bỏ các hàng của bucket khác" hoặc câu lệnh SQL trong user guide).

**R4-3. Vị trí của hàng stale là chuỗi endpoint thô, nên đổi hình thức endpoint cũng bị coi là
bucket khác; và vị trí có thể rỗng.**

- Nơi: `S3StorageClient.getLocation`
  (`s3-storage-sdk/.../client/S3StorageClient.java:85`) trả
  `settings.getEndpoint() + "/" + bucket`; endpoint chỉ được `trim`
  (`AdminS3StorageRequestToModelConverter.java:15`), không chuẩn hoá.
  `S3StorageMediaVisibilityService.currentLocation`
  (`s3-storage-sdk/.../service/S3StorageMediaVisibilityService.java:251`) trả `null` khi
  không lấy được client.
- Tình huống A: admin sửa `http://127.0.0.1:9100` thành `http://127.0.0.1:9100/` (cùng
  máy chủ). Mọi hàng stale cũ thành "bucket khác" và rơi vào R4-2, object không bao giờ được
  xoá.
- Tình huống B: hàng được ghi lúc không tạo được client (ví dụ cài đặt vừa bị xoá trắng) thì
  không có vị trí, nên sẽ bị xoá ở bất kỳ bucket nào là hiện tại khi thử lại (hành vi cũ của
  R3-6).
- Gợi ý: chuẩn hoá vị trí (chữ thường scheme và host, bỏ `/` cuối, bỏ cổng mặc định) trước
  khi so; khi không lấy được vị trí thì vẫn có thể dùng vị trí từ cài đặt đã lưu thay vì
  `null`.

**R4-4. Thông báo khi bị chặn bật lặp ý.**

- Nơi: `settings.js:276` ghép `failedTitle + ': ' + text`; `js.s3_storage.status.enable_failed`
  = "Could not enable S3 Storage", còn `js.s3_storage.reason.private_exposed` bắt đầu bằng
  "Not enabled: ..." (`messages.properties:106`; bản vi "Không thể bật: ...").
- Tình huống: dòng trạng thái hiện "Could not enable S3 Storage: Not enabled: the private/
  folder ...".
- Gợi ý: bỏ phần "Not enabled:" / "Không thể bật:" ở đầu khoá `reason.private_exposed` trong
  cả hai file.

**R4-5. Bằng chứng cho commit `7690cd3` chỉ nằm ở `/tmp`, và chưa có ảnh UI cho lỗi chặn bật.**

- Nơi: lát 2.1 và 2.2 dẫn `/tmp/s3-verify4.log` và `/tmp/s3-e2e2.log`. Hai file đang có
  trên máy này (verify: sdk 175, admin 103, web 1 test, 0 lỗi, 0 bỏ qua, 0 vi phạm
  checkstyle; e2e: 63 PASS, `exit=0`), nhưng sẽ mất khi `/tmp` bị dọn. Lần e2e chạy lúc
  22:44, trước khi commit `7690cd3` lúc 22:49, nên chỉ kiểm được cây làm việc lúc đó.
- Gợi ý: ở lát 2.4 (e2e lại và ảnh UI), chạy lại trên đúng commit cuối, chép phần tóm tắt
  kết quả vào `bang-chung/` và chụp ảnh lỗi chặn bật plugin bằng vi và en.

## 3. Các mục không có lỗi

- **Java 8:** các class đã build có major version 52. Không dùng API sau Java 8 (`var`,
  `List.of`, `isBlank()` của `String`, `readAllBytes`...) trong các file `.java` của diff.
  `io.minio:minio:8.5.17`.
- **Secret:** không commit `.env` (có trong `.gitignore`); `docker-compose.yml` chỉ có giá
  trị mặc định cho MinIO test chạy ở `127.0.0.1`. Log mới (`object belongs to another
  bucket: <endpoint>/<bucket>`, `anonymous get: <url>`) không chứa khoá, chữ ký hay secret.
- **Tương thích luồng media gốc:** không đổi so với vòng 3. Upload, download, đổi
  public/private, xoá vẫn đi qua `MediaUpDownloader` và sự kiện của core; e2e DM1 khẳng định
  bộ khoá JSON khớp core.
- **Nâng cấp từ bản trước:** hàng stale cũ (không có vị trí) băm khoá như cũ nên không bị
  nhân đôi; hàng pending có backoff dài được kéo về 5 phút ở lần `markPending` tiếp theo.
- **Tài liệu:** user guide vi/en và `docs/architecture.md` khớp code về: chặn bật khi
  `private/` bị lộ, probe qua cả CDN và endpoint gốc, backoff 5 phút, hàng stale giữ vị trí
  bucket, 302 không cache.

## 4. Done means 1 đến 8

| # | Nội dung | Đạt? | Bằng chứng |
|---|---|---|---|
| 1 | Upload admin và web tạo object trong MinIO, không sinh file trong `upload/`; `Media` và `MediaUploadedEvent` giống luồng gốc | Đạt | e2e `DM1.*` PASS (`/tmp/s3-e2e2.log`, 63/63); `261210-phase2-evidence.md:50-58` (listener tạm ghi `MediaUploadedEvent` cho admin và web); `S3StorageMediaUploadFlowTest`. |
| 2 | Public ở `<prefix>/public/...`; `/api/v1/media/<tên>` trả 302 sang link công khai/CDN; mở không đăng nhập được 200 | Đạt (theo quyết định 1: 302 `public, no-cache`, object `max-age=31536000, immutable`) | e2e `DM2.*`; `261210-phase6-e2e-evidence.md` mục 4; lát 2.2 quyết định 1. |
| 3 | Private ở `<prefix>/private/...`; có quyền 302 sang link ký, không quyền 404; không có link ký thì không mở được | Đạt | e2e `DM3.*` (chủ 302 link ký, người khác và ẩn danh 404, object không ký 403); luồng `download` đã rà ở mục 2; probe `private/` chặn bật khi bị lộ. |
| 4 | Đổi public/private hai chiều chuyển tiền tố; replace đổi key | Đạt | e2e `DM4.*`, `RETRY.*`; `S3StorageMediaVisibilityServiceTest`, `S3StorageMediaVisibilityIntegrationTest`. |
| 5 | Xoá media thì xoá object (khi cho phép xoá vĩnh viễn) | Đạt | e2e `DM5.*`; ảnh `15-admin-media-permanently-deleted.png` (`261210-phase6-ui-evidence.md`); `deleteMediaObjectsKeepsMetaWhenRemovalFailsTest` và hàng pending khi xoá lỗi. |
| 6 | File cũ trong `upload/` mở được; chuyển dữ liệu chạy nền, có tiến độ, chạy lại được, không xoá file local | Đạt | e2e `DM6.*` (chạy lại `migrated=0`, file local không đổi); ảnh 22-25 trong `261210-phase6-ui-evidence.md`. |
| 7 | Trang cài đặt đủ trường, secret mã hoá, kiểm tra kết nối, tự phát hiện `public/`, nút mở public có xác nhận, công tắc bật/tắt | Đạt | e2e `DM7.*` (gồm `DM7.enable-blocked-when-private-exposed`); ảnh 01, 04-08 trong `261210-phase6-ui-evidence.md`. Chưa có ảnh UI cho lỗi chặn bật (R4-5, thuộc lát 2.4). |
| 8 | Test tích hợp MinIO xanh; UI và tài liệu vi/en | Đạt | `/tmp/s3-verify4.log`: sdk 175, admin 103, web 1 test, 0 lỗi, 0 bỏ qua, checkstyle 0 vi phạm, `BUILD SUCCESS`; `docs/user-guide.en.md`, `docs/user-guide.vi.md`; 114 khoá i18n vi/en khớp nhau. |

## 5. Việc còn lại ngoài review

- Lát 2.3 (build lại bundle), 2.4 (e2e lại trên commit cuối và ảnh UI), 2.5 (mở PR) vẫn
  `todo`.
- R4-1 cần chủ nhân xác nhận: chặn cả khi lưu cài đặt lúc đang bật, hay chỉ ghi vào tài liệu.
