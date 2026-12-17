---
kind: slice
id: s3-storage.p06.s06
title: Review, cập nhật tài liệu và đăng 1.0.2
status: done                # todo | doing | review | done | blocked | dropped
depends_on: [s3-storage.p06.s05, s3-storage.p06.s07]   # phải xong trước
related: []      # liên quan, không chặn
tags: []
model: sonnet             # sonnet | opus | haiku (model cuối cùng của lát)
kind_of_work: docs  # code | research | design | debug | data | docs | review | qa
rework: 0                   # số lần bị review/QA trả về phải sửa
rework_cause: []            # mỗi lần rework một giá trị: context | spec | gate | model | other
escalations: []             # các lần nâng model, vd [sonnet>opus]
tasks: []                   # task id Orca của các worker đã làm lát này
owner: worker             # worker | bot:<tên> | chủ nhân
updated: 2026-12-17
---

## Tóm tắt
Review PR #14, cập nhật README, `docs/`, `marketplace/` theo hành vi 1.0.2 (link có ký cho media công khai khi `public/` không đọc được; chữ trạng thái trang admin), merge, rồi đăng 1.0.2 lên chợ. Gồm phần đăng bản mới mà lát 03 đã bỏ (1.0.1 không đăng). Đăng chợ là việc công khai: chỉ làm khi chủ nhân xác nhận.

## Done means
- [x] README, `docs/`, `marketplace/` (kể cả ghi chú phát hành `notes-1.0.2.txt` thay `notes-1.0.1.txt`) khớp hành vi 1.0.2 và kết quả lát 05.
- [x] Review mã đã xong; `flowboard check flow` sạch; PR #14 merge.
- [x] Tag `v1.0.2` tạo sau khi chủ nhân duyệt; tag `v1.0.1` giữ nguyên ở `d4ad0e4`.
- [x] 1.0.2 đã đăng và công khai trên chợ.

## Đã làm
Ngày 16/12/2026, phần tài liệu:
- Chủ nhân đã duyệt lúc 14:09 ngày 16/12/2026: "đạt hết thì đăng luôn 1.0.2". Điều kiện "đạt hết" là lát 05 (16 đạt, 0 trượt trên R2; MinIO 64/64), đã thoả. Việc tag và đăng chợ vẫn chỉ làm sau khi PR #14 được merge, không làm trong phần tài liệu này.
- README (vi, en), `docs/user-guide.en.md`, `docs/user-guide.vi.md`, `docs/architecture.md`: nói rõ từ 1.0.2, khi `public/` không đọc được ẩn danh thì media công khai vẫn xem được qua link có ký có hạn, link này không cache qua CDN; kho đã mở `public/` vẫn dùng link thường và CDN; kết quả kiểm được nhớ 5 phút (đã chỉnh ở lát 6.7: kiểm chạy nền, 1 phút thử lại khi không kết luận, chưa có kết quả thì theo Public base URL) nên đổi quyền đọc có thể mất tối đa 5 phút mới có hiệu lực; các bản trước 1.0.2 không hiển thị được media công khai trên kho đóng như R2. Mục Cloudflare R2 viết lại theo kết quả thử 1.0.2 trong EzyPlatform 1.6.3 (16 đạt, 0 trượt; nút "Mở quyền đọc public/" báo không hỗ trợ; MinIO 64/64; AWS S3 và Wasabi chưa thử). Phần r2.dev và tên miền tuỳ chỉnh giữ nguyên ý (mở cả bucket nên lộ `private/`, plugin không cho bật), thêm rằng giờ không cần mở gì để dùng R2. Sơ đồ tuần tự và bảng tải xuống thêm nhánh link có ký.
- `marketplace/`: `description.html`, `description.en.html`, `description.vi.html`, bốn bài `bat-dau-nhanh`, `ket-noi-minio-aws-wasabi`, `file-cong-khai-va-rieng-tu`, `gioi-han-va-xu-ly-su-co` (bản vi và en khớp nhau, giữ slug và tiêu đề). Chỗ nói về hành vi mới ghi "từ bản 1.0.2" vì bản công khai trên chợ lúc merge vẫn là 1.0.0. `description.html` còn 5862 ký tự, dưới giới hạn 6000.
- Thêm `marketplace/notes-1.0.2.txt` (en và vi, 2895 ký tự, viết so với 1.0.0); xoá `marketplace/notes-1.0.1.txt` vì 1.0.1 không đăng và không workflow hay script nào cần nó (`market-publish.yml` và `check-version.py` chỉ đọc `notes-<phiên bản hiện tại>.txt`). Không sửa `notes-1.0.0.txt`.
- `marketplace/PUBLISHING.txt`: chuyển sang 1.0.2, bỏ số kích thước và SHA của 1.0.1 (không còn đúng), đường dẫn zip trỏ `target/project/`.
- Sửa nhận diện lỗi của dry-run: bốn dòng "WOULD create doc" là lỗi thật của `.github/scripts/market-sync.py` (không phải trạng thái bình thường), vì merge sẽ tạo trùng bốn bài đang công khai (1723 `get-started-with-s3-storage`, 1724 `connect-minio-aws-s3-and-wasabi`, 1725 `public-and-private-files`, 1726 `limits-and-troubleshooting`, đều PUBLISHED lúc 14:35). Nguyên nhân: script tìm bài bằng tiêu đề tiếng Việt, mà sau khi bản dịch en được ghi chợ liệt kê bài theo tiêu đề và slug tiếng Anh. Đã sửa:
  - Khớp bài theo tiêu đề của mọi ngôn ngữ trong `meta.json` (`doc_titles`, `find_live`), ở `doc_links`, chỗ tìm bài hiện có và chỗ tìm lại bài vừa tạo (chỉ xét id mới sau khi tạo). Bài ARCHIVED bị bỏ qua; khớp nhiều bài còn sống thì dừng với lỗi nêu slug và id. Không khớp theo slug vì slug do chợ sinh và đã đổi theo tiêu đề.
  - So tiêu đề và nội dung bản mặc định với cả hai biến thể (vi, en): chợ hiện trả bản en cho cả `?docLang=` trống, `en` và `vi` (đã đọc thử, chỉ đọc), nên so với riêng bản vi sẽ báo đổi tiêu đề và nội dung mãi. Khi vẫn phải PUT (nội dung đổi thật), tiêu đề gửi lên là tiêu đề đang có trên chợ nếu nó thuộc các tiêu đề đã biết, để không đổi slug công khai.
  - Chưa kiểm được trực tiếp việc chợ có đổi slug theo tiêu đề khi PUT (cần ghi lên chợ thật, không làm). Suy từ dữ liệu: bài được tạo bằng tiêu đề vi nhưng nay slug là tiếng Anh, nên nhiều khả năng có. Hệ quả cần biết: chợ không còn giữ riêng nội dung vi của bốn bài; một sửa chỉ ở `content.md` (vi) mà `content.en.md` không đổi sẽ không bị script phát hiện.
  - Test không gọi mạng: `python3 -I .github/scripts/test_market_sync.py` (5 ca, Market giả: tiêu đề en thì cập nhật chứ không tạo mới, lần chạy thứ hai không báo gì, chợ trống thì tạo đúng 5 bài, bài ARCHIVED bị bỏ qua, hai bài sống cùng khớp thì dừng).
  - Dry-run với chợ thật (chỉ đọc) sau sửa: không còn dòng create doc; link trong bài kiến trúc trỏ tới `.../docs/get-started-with-s3-storage` trên chợ, không về GitHub. Dòng WOULD còn lại: cập nhật mô tả dự án, nội dung và bản dịch en của ba bài (ket-noi, file-cong-khai, gioi-han) và bài kiến trúc, đúng với các sửa tài liệu của lát này.
- `notes-1.0.2.txt`: bỏ dòng "tự ký SigV4, không có MinIO SDK" (vi và en) vì 1.0.0 công khai trên chợ đã như vậy.

Ngày 16–17/12/2026, phần phát hành:
- Review độc lập lần hai kết luận phát hành được; PR #14 merge thành `6554935`; tag `v1.0.2` (annotated) trỏ vào commit đó; `v1.0.1` giữ nguyên ở `d4ad0e4`.
- Workflow `market-publish.yml` (run 49769930431) build và tải 1.0.2 lên chợ lúc 17:05 ngày 16/12, tạo GitHub Release kèm `s3-storage-1.0.2.zip`. `market-sync.yml` (run 49769549995) và CI trên `main` xanh.
- Chợ duyệt 1.0.2 và bản này công khai lúc 11:21 ngày 17/12/2026 (không cần chạy `mode=release-only`).

## Còn thiếu / rủi ro
- Để bản sau: CDN trả 301/403 cho máy chủ làm plugin coi kho là đóng; Region để trống và kho trả lời hỏi region chậm hơn 3 giây thì upload hoặc bật plugin lỗi; `e2e-verify.sh` nên chờ sau khi bật plugin; bốn bài hướng dẫn trên chợ chỉ hiện bản tiếng Anh.
- Hai file zip `marketplace/s3-storage-1.0.0.zip` và `marketplace/s3-storage-1.0.1.zip` đang được git theo dõi (commit `99bf461` thêm bản 1.0.1). Không workflow nào dùng chúng (`market-publish.yml` build ra `target/project/`). Không xoá trong lát này; chủ nhân quyết định có gỡ khỏi repo không.
- Lát 6.7 sửa lỗi chặn do review tìm ra (kiểm `public/` chặn request, kho mở có CDN bị chuyển sang link có ký); cần review lại bản sửa trước khi merge.
- Review mã, merge PR #14, tag `v1.0.2` và đăng chợ chưa làm. Chưa kiểm AWS S3 và Wasabi.
- Phụ thuộc lát 05. Cách đăng: xem `phase-04/slice-07-sua-loi-dang-cho.md` (workflow `market-publish.yml`).

## Bằng chứng
- Chợ: `GET https://ezyplatform.com/api/v1/market/items` trả `s3-storage` với `latestVersion.name = 1.0.2`, `updatedAt` 17/12/2026 11:21 (+07); `ezymarket.py status` báo dự án RELEASED, trang công khai HTTP 200.
- GitHub Release: https://github.com/tuntran/ezyplatform-s3-storage/releases/tag/v1.0.2
- Run `market-publish.yml` 49769930431 (success), run `market-sync.yml` 49769549995 (success).
- `flow/s3-storage/bang-chung/261216-p06-review-doc-lap-1-0-2.md`.
