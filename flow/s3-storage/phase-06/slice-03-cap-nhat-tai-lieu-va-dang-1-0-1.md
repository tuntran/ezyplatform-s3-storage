---
kind: slice
id: s3-storage.p06.s03
title: Cập nhật tài liệu theo kết quả R2 và đăng 1.0.1
status: doing               # todo | doing | review | done | blocked | dropped
depends_on: [s3-storage.p06.s02]   # phải xong trước
related: []      # liên quan, không chặn
tags: []
model: sonnet             # sonnet | opus | haiku (model cuối cùng của lát)
kind_of_work: docs  # code | research | design | debug | data | docs | review | qa
rework: 0                   # số lần bị review/QA trả về phải sửa
rework_cause: []            # mỗi lần rework một giá trị: context | spec | gate | model | other
escalations: []             # các lần nâng model, vd [sonnet>opus]
tasks: [task_d2e512f2616e]  # task id Orca của các worker đã làm lát này
owner: worker             # worker | bot:<tên> | chủ nhân
updated: 2026-12-16
---

## Tóm tắt
Cập nhật README, `docs/` và `marketplace/` theo kết quả chạy R2 (R2 không nhận bucket policy, cách mở file public bằng tên miền tuỳ chỉnh hoặc `r2.dev` và điền "Public base URL"), rồi đăng 1.0.1. Phụ thuộc lát 6.2.

## Bối cảnh
- Bản 1.0.0 (cùng code với 1.0.1, chỉ khác số) đã phát hành trên chợ ngày 15/12/2026. Tag `v1.0.1` có trên `d4ad0e4`, không dời tag. Nếu lát 6.2 buộc phải sửa code plugin thì chủ nhân chọn số phiên bản.
- Cách đăng 1.0.1 khi code không đổi: xem `phase-04/slice-07-sua-loi-dang-cho.md` (workflow `market-publish.yml` với `--ref v1.0.1`). Đăng chợ là việc công khai: chỉ làm khi chủ nhân xác nhận.
- Ghi chú R2 để đưa vào tài liệu: link và kết luận ở lát 6.1 ("Bucket policy trên R2"); presigned của R2 không dùng được với tên miền tuỳ chỉnh.

## Done means
- [x] README, `docs/`, `marketplace/` nêu R2 (region `auto`, path-style, endpoint theo account, cách mở public), khớp kết quả lát 6.2.
- [ ] `flowboard check flow` sạch; PR merge.
- [ ] 1.0.1 đã đăng và công khai (hoặc chủ nhân chọn số phiên bản khác nếu có sửa code).

## Đã làm
Ngày 16/12/2026, phần tài liệu (PR #14, nhánh `tuntran/s3-r2-e2e`), chưa merge, chưa đăng:
- Sửa theo kết quả lát 6.2: README (mục yêu cầu, vi và en), `docs/architecture.md`, `docs/user-guide.{vi,en}.md`, `marketplace/description{,.en,.vi}.html`, hai bài `ket-noi-minio-aws-wasabi` và `gioi-han-va-xu-ly-su-co` (vi, en), `marketplace/notes-1.0.1.txt`. Giữ nguyên slug và tiêu đề bài. `notes-1.0.0.txt` không sửa (bản đã đăng).
- Nội dung chính: R2 đã thử ở lớp client S3 ngày 16/12/2026 (10 đạt, 0 trượt, 4 bỏ qua chỉ áp dụng cho MinIO); R2 trả 501 NotImplemented cho `GET ?policy`, plugin dừng ở đó nên nút "Mở quyền đọc public/" không dùng được với R2; chưa thử trang cài đặt và luồng upload trong EzyPlatform với R2 thật (phần "không hỗ trợ" chỉ thử với server giả); AWS S3 và Wasabi chưa thử. Có mục "Cloudflare R2" trong hướng dẫn và bài kết nối: endpoint `https://<ACCOUNT_ID>.r2.cloudflarestorage.com`, region `auto`, path-style, token chỉ một bucket.
- Mở công khai trên R2, đọc từ code (`AdminS3StorageSettingControllerService.enable`, `S3StorageClient.isPrivatePrefixReadable`): tên miền tuỳ chỉnh và `r2.dev` mở cả bucket, nên object thử trong `private/` tải được qua Public base URL, trạng thái là "Media riêng tư bị lộ" và plugin không bật được (đang bật thì lưu đổi kết nối cũng bị chặn). Vậy cách này không dùng được nguyên trạng; tài liệu ghi rõ và chỉ cho bật khi phía Cloudflare chỉ mở `<tiền tố>/public/` (cách làm ngoài plugin, chưa thử) và nút "Kiểm tra lại" ra "Đọc được". Không sửa `src/main`.
- `notes-1.0.1.txt`: bỏ câu "nhẹ hơn / giảm dung lượng" (bản 1.0.0 trên chợ đã không còn MinIO SDK); ghi cùng code plugin với 1.0.0, khớp số phiên bản với repo, đã test với R2.
- `python3 -I .github/scripts/market-sync.py --dry-run` chạy được, chỉ đọc, thấy đúng các thay đổi mô tả và tài liệu ở trên.

## Cách đăng sau khi merge (chủ nhân duyệt)
Sau khi merge PR #14, chạy workflow `market-publish` với `mode=publish` từ `main` để dùng ghi chú và tài liệu mới. Code plugin trên `main` giống hệt tag `v1.0.1` (tag không dời). Đăng chợ là việc công khai, chỉ làm khi chủ nhân xác nhận.

## Còn thiếu / rủi ro
- Còn chờ: chủ nhân duyệt và merge PR #14, rồi đăng 1.0.1 (chưa làm). Lát chưa `done` cho tới khi 1.0.1 công khai trên chợ.

## Bằng chứng
- PR #14: https://github.com/tuntran/ezyplatform-s3-storage/pull/14. Trang chợ: chờ đăng.
