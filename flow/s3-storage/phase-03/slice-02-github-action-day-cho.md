---
kind: slice
id: s3-storage.p03.s02
title: GitHub Action tự đẩy plugin lên chợ
status: review                # todo | doing | review | done | blocked | dropped
depends_on: [s3-storage.p03.s01]   # phải xong trước
related: []      # liên quan, không chặn
tags: [ci, marketplace]
model: sonnet             # sonnet | opus | haiku
owner: worker             # worker | bot:<tên> | chủ nhân
updated: 2026-12-11
---

## Tóm tắt
Thêm GitHub Actions: `ci.yml` chạy `mvn verify` (Java 8) trên push và PR vào main; `market-publish.yml` build bundle khi đẩy tag `vX.Y.Z`, upload lên chợ bằng `ezymarket.py` tải lúc chạy, release nếu chợ cho phép và gắn zip vào GitHub Release. Token chợ lấy từ secret `EZY_MARKET_CREDENTIALS`, hết hạn khoảng 7 ngày và CI không tự làm mới được.

## Bối cảnh
Kết luận về xác thực không cần người (đọc `ezymarket.py` bản mới nhất, chỉ xem tên trường):
- Script chỉ đăng nhập bằng EzyLogin CLI (OAuth code + PKCE, duyệt trong trình duyệt tại `127.0.0.1`). Không có API key, không có refresh token, không có biến môi trường cho token (chỉ có `EZYMARKET_BASE_URL`).
- Token đọc từ `~/.ezyplatform/credentials.json`, dạng `{"<base-url>": {"accessToken", "savedAt"}}`. Token là chuỗi đục (không phải JWT), không đọc được hạn từ phía client; chủ nhân cho biết khoảng 7 ngày. Khi gặp 401 script mở trình duyệt chờ đăng nhập tới 10 phút, trong CI sẽ treo nếu không chặn.
- Cách làm cho CI: secret `EZY_MARKET_CREDENTIALS` chứa mục JSON của `https://ezyplatform.com`; workflow ghi ra `~/.ezyplatform/credentials.json` (mode 600), tự kiểm token bằng một request đọc trước khi build (401 thì fail với hướng dẫn làm mới), và chạy `ezymarket.py` với `timeout` và stdin rỗng để không bao giờ chờ đăng nhập.
- Hệ quả: cứ ~7 ngày chủ nhân phải `login --force` ở máy cá nhân rồi thay secret. Muốn hết việc này cần chợ cấp API key hoặc refresh token.
- Build cần nền tảng thật: `mvn verify` dùng jar hệ thống trong `EZYPLATFORM_HOME`. Composite action `.github/actions/setup-ezyplatform` tải EzyPlatform 1.6.3, skill phát triển (`ezydev.sh setup`) để có SDK và thư viện phát triển, rồi ghi `local.properties` (cần cho `ezy.sh package`).

## Done means
- Hai workflow có trong PR, actionlint sạch, `ci.yml` chạy xanh trên PR.
- Docs phát hành có trong PR.
- File lát ghi Đã làm, Còn thiếu, Bằng chứng; `flowboard check` sạch.

## Đã làm
- `.github/workflows/ci.yml`, `.github/workflows/market-publish.yml`, composite action `setup-ezyplatform`, `.github/scripts/check-version.py` và `market-auth.py`.
- Kiểm version: tag khớp pom gốc, ba pom con, hai `module.properties`, có `marketplace/notes-X.Y.Z.txt`, tên bundle `s3-storage-X.Y.Z.zip`; lệch thì fail. `project.json` hiện không có trường version nên chỉ kiểm khi trường này xuất hiện.
- Quy trình: build bằng đúng lệnh Maven + `ezy.sh package` của lần đăng 1.0.0, upload, gắn zip vào GitHub Release, rồi đọc `status`: `RELEASABLE` thì `release`, `REVIEWING` thì job vẫn xanh và ghi trạng thái vào job summary. Có `workflow_dispatch` với `mode = release-only` để release sau khi chợ duyệt.
- Thử cục bộ với một bản EzyPlatform 1.6.3 mới tải: `mvn verify` BUILD SUCCESS, `ezy.sh package` ra `s3-storage-1.0.0.zip`.
- Mục "Release / Phát hành" trong README (tạo tag, secret, cách làm mới token).

## Còn thiếu / rủi ro
- Chủ nhân phải đặt secret `EZY_MARKET_CREDENTIALS`; chưa đặt nên `market-publish.yml` chưa từng chạy thật (không đẩy tag, không upload).
- Token hết hạn khoảng 7 ngày, phải thay secret thủ công mỗi lần phát hành sau đó.
- Phiên bản 1.0.0 đang `REVIEWING` trên chợ nên tag `v1.0.0` sẽ bị chợ từ chối upload; workflow dành cho các phiên bản tiếp theo.
- Workflow tải EzyPlatform, skill phát triển và `ezymarket.py` bản mới nhất từ ezyplatform.com lúc chạy; nếu chợ đổi cách đóng gói hay đổi CLI thì cần chỉnh lại.

## Bằng chứng
- PR: https://github.com/tuntran/ezyplatform-s3-storage/pull/9
- CI trên PR: workflow CI xanh (181 + 110 + 1 test chạy, BUILD SUCCESS, khoảng 1,5 phút): run 48695118573.
- actionlint 1.7.12: không có lỗi.
- Build cục bộ: `mvn -B verify` BUILD SUCCESS (sdk, admin, web), `ezy.sh package` tạo `target/project/s3-storage-1.0.0.zip` (19,5 MB).
