---
kind: slice
id: s3-storage.p06.s03
title: Cập nhật tài liệu theo kết quả R2 và đăng 1.0.1
status: todo                # todo | doing | review | done | blocked | dropped
depends_on: [s3-storage.p06.s02]   # phải xong trước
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
Cập nhật README, `docs/` và `marketplace/` theo kết quả chạy R2 (R2 không nhận bucket policy, cách mở file public bằng tên miền tuỳ chỉnh hoặc `r2.dev` và điền "Public base URL"), rồi đăng 1.0.1. Phụ thuộc lát 6.2.

## Bối cảnh
- Bản 1.0.0 (cùng code với 1.0.1, chỉ khác số) đã phát hành trên chợ ngày 15/12/2026. Tag `v1.0.1` có trên `d4ad0e4`, không dời tag. Nếu lát 6.2 buộc phải sửa code plugin thì chủ nhân chọn số phiên bản.
- Cách đăng 1.0.1 khi code không đổi: xem `phase-04/slice-07-sua-loi-dang-cho.md` (workflow `market-publish.yml` với `--ref v1.0.1`). Đăng chợ là việc công khai: chỉ làm khi chủ nhân xác nhận.
- Ghi chú R2 để đưa vào tài liệu: link và kết luận ở lát 6.1 ("Bucket policy trên R2"); presigned của R2 không dùng được với tên miền tuỳ chỉnh.

## Done means
- [ ] README, `docs/`, `marketplace/` nêu R2 (region `auto`, path-style, endpoint theo account, bước mở public cần tên miền tuỳ chỉnh), khớp kết quả lát 6.2.
- [ ] `flowboard check flow` sạch; PR merge.
- [ ] 1.0.1 đã đăng và công khai (hoặc chủ nhân chọn số phiên bản khác nếu có sửa code).

## Đã làm
- Chưa.

## Còn thiếu / rủi ro
- Chờ kết quả lát 6.2 và xác nhận của chủ nhân.

## Bằng chứng
- commit, link PR, trang chợ.
