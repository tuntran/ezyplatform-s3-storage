---
kind: task
id: s3-storage
title: Plugin S3 Storage cho EzyPlatform (issue #1)
status: doing
approval: approved
approved_at: 2026-12-11   # 16:46 (+07)
depends_on: []
related: []
tags: [ezyplatform, s3, plugin]
owner: chủ nhân
updated: 2026-12-16
---
## Tóm tắt
Plugin EzyPlatform "S3 Storage" (admin + web, Java 8) lưu media lên dịch vụ tương thích S3. Hợp đồng: https://github.com/tuntran/ezyplatform-s3-storage/issues/1. Code ở branch `feat/s3-storage-plugin`. Phase 1 đến 3 xong (xây, hoàn thiện, đăng chợ 1.0.0). Phase 4 (item 216, nhánh `tuntran/s3-drop-aws-sdk`): bỏ MinIO SDK, gọi S3 qua ezyhttp `HttpClient` với SigV4 tự ký, ra 1.0.1; thiết kế ở `phase-04/context/thiet-ke-client-s3.md`. Phase 5 viết tài liệu chợ (đã đăng). Phase 6: kiểm với Cloudflare R2 thật (đạt ở lớp client, 2026-12-16), rồi chủ nhân quyết định (2026-12-16) không đăng 1.0.1 mà sửa lỗi media công khai trên kho không cho đọc ẩn danh trước và phát hành 1.0.2; tag `v1.0.1` giữ nguyên; bản 1.0.0 đã phát hành trên chợ ngày 15/12/2026.

## Mục tiêu
- Implement `MediaUpDownloader` của SDK 0.0.2 để upload/download/xoá media qua S3 (MinIO, AWS S3, Wasabi, R2...), có UI và tài liệu vi/en, rồi đăng lên chợ ezyplatform.com.

## Done means
- 9 mục Done means của issue #1. Mục 1-8 đã có bằng chứng (`phase-01/`, `bang-chung/`); mục 9 (đăng chợ) do bot điều phối làm sau khi chủ nhân duyệt.

## Ngoài phạm vi
- Presigned PUT từ trình duyệt; quản lý lifecycle/CORS; hạn mức dung lượng trên S3; purge CDN; thử với AWS/Wasabi thật; tự đăng lên chợ.

## Ràng buộc
- Java 8, không sửa core, chỉ một client S3. Đến 1.0.0 là `io.minio:minio:8.5.17`; từ 1.0.1 (phase 4; số này không đăng, bản đăng kế tiếp là 1.0.2) là client tự ký SigV4 trên `com.tvd12:ezyhttp-client` (provided, có sẵn trong EzyPlatform), không đóng gói thư viện S3. Tên `s3-storage`, hiển thị "S3 Storage", package `com.tuntran.ezyplatform.s3storage`, miễn phí.
- `~/ezyplatform` chỉ đọc (đang phục vụ dự án Synkao): không cài plugin, không đổi setting, không đụng DB.
- Không commit bí mật; credential MinIO chỉ ở `.env` local (đã gitignore) hoặc giá trị mặc định cho test.
- Lỗi không liên quan: mở issue riêng label `ai-handle` (đã có #2-#5).

## Môi trường test (đã tắt hết lúc 2026-12-10 21:30)
- Bản EzyPlatform 1.6.3 riêng: `/private/tmp/ezy-s3-test` (admin http://127.0.0.1:9290, web http://127.0.0.1:8280, MySQL riêng cổng 3316, user admin; user web `alice`, `bob`; plugin ezylogin + ezyaccount đã cài để có đăng nhập và upload phía web; web đã bật `resources.upload.enable=true`). Mật khẩu ở `.admin-pass`, `.user-pass` trong thư mục đó, không in ra.
- Helper trong thư mục đó: `./sql.sh -e "..."` (DB test), `./admin-login.sh` (ghi `.admin-token`), `./user-login.sh alice|bob`, `processes.txt` (nhật ký tiến trình).
- Skill phát triển (script `ezydev.sh`): tải lại nếu `/tmp/s3skill` mất: `mkdir -p /tmp/s3skill/pkg && curl -sL -o /tmp/s3skill/dev.zip https://ezyplatform.com/api/v1/skill-library/skills/phat-trien-theme-va-plugin-ezyplatform/download && unzip -oq /tmp/s3skill/dev.zip -d /tmp/s3skill/pkg`.
- Nếu `/private/tmp` bị dọn (khởi động lại máy) thì dựng lại bằng `ezyplatform-ctl.sh install --dir /private/tmp/ezy-s3-test --version 1.6.3 --admin-port 9290 --web-port 8280 --mysql-port 3316 --mysql-home ~/ezyplatform/mysql` (chép `~/ezyplatform/ezyplatform-ctl.sh` và `~/ezyplatform/jdk` sang trước), rồi `ezydev.sh install-plugin ezylogin ezyaccount`, bật upload web, tạo user.

## Khởi động lại
1. Kiểm tra cổng trống: `for p in 9100 9101 9290 8280 3316; do lsof -nP -iTCP:$p -sTCP:LISTEN; done`.
2. MinIO: từ gốc repo `docker compose up -d` (container `s3-storage-minio`, API 9100, console 9101, dữ liệu trong volume compose, bucket `ezy-media`). Kiểm tra `curl -s -o /dev/null -w '%{http_code}' http://127.0.0.1:9100/minio/health/live` = 200.
3. EzyPlatform test, bắt buộc headless trên macOS (core giảm dung lượng ảnh bị treo nếu không, issue #3): `cd /private/tmp/ezy-s3-test && JAVA_TOOL_OPTIONS=-Djava.awt.headless=true ./ezyplatform-ctl.sh start --dir /private/tmp/ezy-s3-test`. Ghi PID vào `processes.txt`.
4. Build + deploy (từ gốc repo): `bash /tmp/s3skill/pkg/scripts/ezydev.sh export --dir /private/tmp/ezy-s3-test --dev-dir /private/tmp/ezy-s3-test/dev`, sau đó dừng và chạy lại bước 3 (export khởi động lại không headless).
5. Test: `bash /tmp/s3skill/pkg/scripts/ezydev.sh run --dir /private/tmp/ezy-s3-test --dev-dir /private/tmp/ezy-s3-test/dev mvn -B verify` (không dùng `-o`, bị treo; không chạy hai build Maven cùng lúc trong một cây). E2E: `bash scripts/e2e-verify.sh`.
6. Tắt khi xong: `cd /private/tmp/ezy-s3-test && ./ezyplatform-ctl.sh stop --dir /private/tmp/ezy-s3-test`; MinIO: `docker compose stop` (từ gốc repo).
7. Test giao diện: chỉ Chrome profile key `ezy` (`chrome-profile open --json --no-activate ezy <url>`, bind theo `bind_selector` qua Chrome DevTools MCP), đóng tab đã mở khi xong.
