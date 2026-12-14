---
kind: slice
id: s3-storage.p04.s07
title: Sửa lỗi đăng chợ 1.0.1
status: done                # todo | doing | review | done | blocked | dropped
depends_on: []   # phải xong trước
related: [s3-storage.p03.s02, s3-storage.p04.s05]      # liên quan, không chặn
tags: [market, ci]
model: opus             # sonnet | opus | haiku (model cuối cùng của lát)
kind_of_work: debug  # code | research | design | debug | data | docs | review
rework: 0                   # số lần bị review/QA trả về phải sửa
rework_cause: []            # mỗi lần rework một giá trị: context | spec | gate | model | other
escalations: []             # các lần nâng model, vd [sonnet>opus]
tasks: [task_b4541dbdd180, task_cfc50e98a731]                   # task id Orca của các worker đã làm lát này
owner: worker             # worker | bot:<tên> | chủ nhân
updated: 2026-12-14
---

## Tóm tắt
Tag `v1.0.1` chạy workflow đăng chợ và hỏng ở bước upload với `HTTP 400 {"fileName":"invalid"}`. Nguyên nhân nằm ở trạng thái project trên chợ, không ở repo: bản 1.0.0 đã bị chợ từ chối (không còn REVIEWING) và vẫn là "phiên bản mới nhất chưa phát hành", nên chợ chỉ nhận lại file `s3-storage-1.0.0.zip`. Không sửa code. Theo lệnh chủ nhân, đã tải lại khe 1.0.0 bằng code mới (bỏ MinIO SDK, build từ `main` với version tạm 1.0.0); chợ chuyển 1.0.0 sang Đang xem xét (REVIEWING).

## Done means
- [x] Tìm được nguyên nhân lỗi `fileName: invalid`, có bằng chứng từ log run và trang project trên chợ (chỉ đọc).
- [x] Xác định sửa được trong repo hay phải làm phía chợ; nếu phía chợ thì không đổi code.
- [x] Ghi cách chạy lại đăng chợ sau khi xử lý.
- [x] `flowboard check flow/s3-storage` sạch; commit lát này qua PR vào `main`.
- [x] Tải lại khe 1.0.0 trên chợ bằng bundle không còn MinIO SDK; xác nhận trạng thái trên trang dự án.

## Đã làm
- Đọc log run 49197312933 (tag `v1.0.1`, commit `d4ad0e4`): build và `ezy.sh package` thành công, `target/project/s3-storage-1.0.1.zip` 0,3 MB, sha256 `a5552a84...48073064`. Bước "Upload the version to the market" chạy `ezymarket.py upload-version --name s3-storage --version 1.0.1` và nhận `HTTP 400 {"fileName":"invalid"}`.
- Tải skill `dua-plugin-va-theme-len-cho-ezyplatform` mới nhất vào thư mục tạm, đọc `scripts/ezymarket.py`. Phía client tên file đã đúng: script tự kiểm `basename == <tên url project>-<phiên bản>.zip` (`s3-storage-1.0.1.zip`) và định dạng `X.Y.Z` trước khi gửi, nên lỗi do máy chủ chợ trả về. Script gửi multipart tới `POST /api/v1/account/projects/106/versions/newest/create-or-update` với trường `projectVersion`, `releaseNotes` và file.
- So cấu trúc zip 1.0.1 với 1.0.0 (`marketplace/s3-storage-1.0.0.zip` đã được chợ nhận): cùng gốc `s3-storage/`, cùng `info.properties`, `admin/plugins/s3-storage`, `web/plugins/s3-storage`; chỉ khác là không còn jar MinIO và phụ thuộc. Định dạng tên file giống hệt 1.0.0, nên không phải lỗi định dạng tên hay nội dung bundle.
- Đọc trạng thái project trên chợ (chỉ GET, token có sẵn trên máy):
  - `GET /api/v1/account/projects/s3-storage/simple`: project id 106, status `SETUP_DONE`.
  - Trang `/account/projects/s3-storage`: "Phiên bản 1.0.0, Trạng thái: Bị từ chối", "Lý do từ chối: Em bỏ s3 sdk dùng EzyHTTP HttpClient cho nhẹ nhàng nhé". Nút trên trang là "Sửa phiên bản 1.0.0"; modal upload có tiêu đề "Tải lên phiên bản 1.0.0" và form web chỉ gửi `file` và `releaseNotes`, không có ô phiên bản, tức chợ lấy phiên bản từ tên file và gắn khe "newest" với 1.0.0.
  - `GET /api/v1/released-projects/s3-storage`: `latestVersion: null` (chưa phát hành bản nào).
- Kết luận: khe "phiên bản mới nhất chưa phát hành" của project đang là 1.0.0 (bị từ chối). Endpoint `versions/newest/create-or-update` chỉ cho tải lại đúng phiên bản đó (SKILL ghi "REJECTED: fix, upload-version again with the same version"), nên file `s3-storage-1.0.1.zip` bị báo `fileName: invalid`. Không thử upload để kiểm chứng vì nhiệm vụ cấm gọi API ghi.
- Phát hiện phụ: lệnh `ezymarket.py status` báo `newest version: none` cho project này dù 1.0.0 đang bị từ chối. Regex `showReleaseProjectModal\('[^']+'\)` trong script không khớp markup hiện tại của chợ (`showReleaseProjectModal(this.dataset.projectNewestVersionName)`), nên bước "Release when the market allows it" của workflow cũng sẽ không nhận ra trạng thái REJECTED. Đây là lỗi của skill phía EzyPlatform, không sửa trong repo.

- Tải lại 1.0.0 (chủ nhân cho phép một lần ghi, 2026-12-14):
  - Worktree tạm tách từ `origin/main` (`d4ad0e4`, sau PR #11), đổi tạm version 1.0.1 thành 1.0.0 trong 4 pom và 2 `module.properties`; không commit, không tag, worktree tạm đã xoá.
  - Build qua `ezydev.sh run --dir /private/tmp/ezy-s3-test` theo các lệnh của `export.sh` (root và sdk với `-DskipTests`, code giống `main` đã xanh CI; admin và web với `-Pexport,!test`) rồi `ezy.sh package`.
  - Bundle `s3-storage-1.0.0.zip`: 283 613 byte, sha256 `c4e8cf2e970536f041292f307375e8bee89265a16c7ec4fadf24a3f453a9550a`, 4 jar (`s3-storage-sdk`, `s3-storage-admin-plugin`, `s3-storage-web-plugin` bản 1.0.0); không có minio, okhttp, okio, kotlin, guava, snappy, simple-xml, commons-compress; ezyhttp chỉ nằm trong `dependencies.xml` (provided), không đóng gói; jar sdk không có lớp `io/minio`.
  - Release notes: `notes-1.0.0.txt` thêm một dòng mỗi ngôn ngữ về việc bỏ MinIO SDK, dùng EzyHTTP HttpClient (khoảng 2 000 ký tự, chỉ để tạm, không commit).
  - `ezymarket.py upload-version --name s3-storage --version 1.0.0` (skill mới nhất, token sẵn có trên máy, không cần đăng nhập lại): "uploaded: version id 1487, name 1.0.0".
  - Đọc lại trang dự án: "Phiên bản 1.0.0, Trạng thái: Đang xem xét", không còn lý do từ chối, chỉ còn nút "Huỷ phiên bản 1.0.0"; `ezymarket.py status`: `REVIEWING`.

## Còn thiếu / rủi ro
- Chờ nhân viên chợ duyệt 1.0.0. Khi thành `RELEASABLE`, chạy workflow `market-publish.yml` với `mode=release-only` (hoặc `ezymarket.py release --name s3-storage`) sau khi chủ nhân xác nhận.
- Lệch phiên bản: `main` và tag `v1.0.1` mang 1.0.1, còn chợ có 1.0.0 với cùng code. Khi 1.0.0 đã phát hành, có thể đăng 1.0.1 (cùng code, chỉ khác số) bằng `gh workflow run market-publish.yml --ref v1.0.1 -f mode=publish`, không cần tag mới; hoặc bỏ qua 1.0.1 và đăng thay đổi kế tiếp dưới 1.0.2. Trong lúc 1.0.0 còn REVIEWING thì mọi upload 1.0.1 sẽ bị từ chối.
- Các mục dưới đây là phương án trước khi chủ nhân chọn tải lại 1.0.0, giữ để tham khảo:
- Việc của chủ nhân (phía chợ), chọn một trong hai:
  1. Khuyên dùng: xoá bản 1.0.0 bị từ chối, giữ 1.0.1. Trên máy đã đăng nhập chợ: `python3 <skill-dir>/scripts/ezymarket.py delete-newest --name s3-storage` (hoặc nút tương ứng trên trang project), kiểm lại trang chỉ còn nút tải lên bản mới. Sau đó chạy lại workflow cho tag có sẵn, không cần tag mới: `gh workflow run market-publish.yml -R tuntran/ezyplatform-s3-storage --ref v1.0.1 -f mode=publish`. Chạy theo ref tag nên bước gắn zip vào GitHub Release vẫn chạy.
  2. Hoặc tải lại dưới số 1.0.0: phải hạ phiên bản pom, `module.properties` và notes về 1.0.0 trong khi `main` và tag đã là 1.0.1, nên không khuyên.
- Chưa kiểm chứng thực nghiệm giả thuyết "chợ đòi đúng tên phiên bản của khe newest" vì không được upload; bằng chứng là trang chợ và tài liệu skill. Nếu sau khi xoá 1.0.0 mà vẫn lỗi `fileName`, hỏi phía EzyPlatform.
- Nếu `delete-newest` bị chợ từ chối với bản REJECTED, nhờ phía EzyPlatform xoá hoặc cho phép đổi phiên bản.
- Token CI (`EZY_MARKET_CREDENTIALS`) sống khoảng 7 ngày; nếu hết hạn trước lần chạy lại thì đăng nhập lại và cập nhật secret theo README.
- Nên báo phía EzyPlatform lỗi regex trạng thái trong `ezymarket.py status` (mục Đã làm).
- README hiện ghi mỗi lần phát hành cần số phiên bản mới, chưa nói trường hợp bản trước bị từ chối phải xoá trước; có thể bổ sung sau khi chủ nhân xác nhận cách xử lý.

## Bằng chứng
- Run lỗi: https://github.com/tuntran/ezyplatform-s3-storage/actions/runs/49197312933 (bước "Upload the version to the market": `ERROR: upload version failed: HTTP 400 {"fileName":"invalid"}`).
- Trang project (cần đăng nhập): https://ezyplatform.com/account/projects/s3-storage, đọc ngày 2026-12-14: 1.0.0 "Bị từ chối", nút "Sửa phiên bản 1.0.0".
- Public API: `GET https://ezyplatform.com/api/v1/released-projects/s3-storage` trả `latestVersion: null`.
- Không đổi code, workflow hay tag; không gọi API ghi của chợ.
