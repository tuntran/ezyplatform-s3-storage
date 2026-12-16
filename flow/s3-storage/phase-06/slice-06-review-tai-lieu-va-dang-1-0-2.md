---
kind: slice
id: s3-storage.p06.s06
title: Review, cập nhật tài liệu và đăng 1.0.2
status: doing               # todo | doing | review | done | blocked | dropped
depends_on: [s3-storage.p06.s05]   # phải xong trước
related: []      # liên quan, không chặn
tags: []
model: sonnet             # sonnet | opus | haiku (model cuối cùng của lát)
kind_of_work: docs  # code | research | design | debug | data | docs | review | qa
rework: 0                   # số lần bị review/QA trả về phải sửa
rework_cause: []            # mỗi lần rework một giá trị: context | spec | gate | model | other
escalations: []             # các lần nâng model, vd [sonnet>opus]
tasks: []                   # task id Orca của các worker đã làm lát này
owner: worker             # worker | bot:<tên> | chủ nhân
updated: 2026-12-16
---

## Tóm tắt
Review PR #14, cập nhật README, `docs/`, `marketplace/` theo hành vi 1.0.2 (link có ký cho media công khai khi `public/` không đọc được; chữ trạng thái trang admin), merge, rồi đăng 1.0.2 lên chợ. Gồm phần đăng bản mới mà lát 03 đã bỏ (1.0.1 không đăng). Đăng chợ là việc công khai: chỉ làm khi chủ nhân xác nhận.

## Done means
- [x] README, `docs/`, `marketplace/` (kể cả ghi chú phát hành `notes-1.0.2.txt` thay `notes-1.0.1.txt`) khớp hành vi 1.0.2 và kết quả lát 05.
- [ ] Review mã đã xong; `flowboard check flow` sạch; PR #14 merge.
- [ ] Tag `v1.0.2` tạo sau khi chủ nhân duyệt; tag `v1.0.1` giữ nguyên ở `d4ad0e4`.
- [ ] 1.0.2 đã đăng và công khai trên chợ.

## Đã làm
Ngày 16/12/2026, phần tài liệu:
- Chủ nhân đã duyệt lúc 14:09 ngày 16/12/2026: "đạt hết thì đăng luôn 1.0.2". Điều kiện "đạt hết" là lát 05 (16 đạt, 0 trượt trên R2; MinIO 64/64), đã thoả. Việc tag và đăng chợ vẫn chỉ làm sau khi PR #14 được merge, không làm trong phần tài liệu này.
- README (vi, en), `docs/user-guide.en.md`, `docs/user-guide.vi.md`, `docs/architecture.md`: nói rõ từ 1.0.2, khi `public/` không đọc được ẩn danh thì media công khai vẫn xem được qua link có ký có hạn, link này không cache qua CDN; kho đã mở `public/` vẫn dùng link thường và CDN; kết quả kiểm được nhớ 5 phút (1 phút khi lần kiểm lỗi) nên đổi quyền đọc có thể mất tối đa 5 phút mới có hiệu lực; các bản trước 1.0.2 không hiển thị được media công khai trên kho đóng như R2. Mục Cloudflare R2 viết lại theo kết quả thử 1.0.2 trong EzyPlatform 1.6.3 (16 đạt, 0 trượt; nút "Mở quyền đọc public/" báo không hỗ trợ; MinIO 64/64; AWS S3 và Wasabi chưa thử). Phần r2.dev và tên miền tuỳ chỉnh giữ nguyên ý (mở cả bucket nên lộ `private/`, plugin không cho bật), thêm rằng giờ không cần mở gì để dùng R2. Sơ đồ tuần tự và bảng tải xuống thêm nhánh link có ký.
- `marketplace/`: `description.html`, `description.en.html`, `description.vi.html`, bốn bài `bat-dau-nhanh`, `ket-noi-minio-aws-wasabi`, `file-cong-khai-va-rieng-tu`, `gioi-han-va-xu-ly-su-co` (bản vi và en khớp nhau, giữ slug và tiêu đề). Chỗ nói về hành vi mới ghi "từ bản 1.0.2" vì bản công khai trên chợ lúc merge vẫn là 1.0.0. `description.html` còn 5862 ký tự, dưới giới hạn 6000.
- Thêm `marketplace/notes-1.0.2.txt` (en và vi, 2895 ký tự, viết so với 1.0.0); xoá `marketplace/notes-1.0.1.txt` vì 1.0.1 không đăng và không workflow hay script nào cần nó (`market-publish.yml` và `check-version.py` chỉ đọc `notes-<phiên bản hiện tại>.txt`). Không sửa `notes-1.0.0.txt`.
- `marketplace/PUBLISHING.txt`: chuyển sang 1.0.2, bỏ số kích thước và SHA của 1.0.1 (không còn đúng), đường dẫn zip trỏ `target/project/`.
- `python3 -I .github/scripts/market-sync.py --dry-run` chỉ thấy các thay đổi mong muốn (mô tả dự án, tài liệu kiến trúc); bốn bài hướng dẫn hiện "WOULD create" cả ở HEAD trước khi sửa nên không do lát này.

## Còn thiếu / rủi ro
- Hai file zip `marketplace/s3-storage-1.0.0.zip` và `marketplace/s3-storage-1.0.1.zip` đang được git theo dõi (commit `99bf461` thêm bản 1.0.1). Không workflow nào dùng chúng (`market-publish.yml` build ra `target/project/`). Không xoá trong lát này; chủ nhân quyết định có gỡ khỏi repo không.
- Review mã, merge PR #14, tag `v1.0.2` và đăng chợ chưa làm. Chưa kiểm AWS S3 và Wasabi.
- Phụ thuộc lát 05. Cách đăng: xem `phase-04/slice-07-sua-loi-dang-cho.md` (workflow `market-publish.yml`).

## Bằng chứng
- chờ
