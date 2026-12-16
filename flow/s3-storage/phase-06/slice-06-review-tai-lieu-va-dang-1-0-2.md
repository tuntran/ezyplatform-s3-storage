---
kind: slice
id: s3-storage.p06.s06
title: Review, cập nhật tài liệu và đăng 1.0.2
status: todo                # todo | doing | review | done | blocked | dropped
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
- [ ] README, `docs/`, `marketplace/` (kể cả ghi chú phát hành `notes-1.0.2.txt` thay `notes-1.0.1.txt`) khớp hành vi 1.0.2 và kết quả lát 05.
- [ ] Review mã đã xong; `flowboard check flow` sạch; PR #14 merge.
- [ ] Tag `v1.0.2` tạo sau khi chủ nhân duyệt; tag `v1.0.1` giữ nguyên ở `d4ad0e4`.
- [ ] 1.0.2 đã đăng và công khai trên chợ.

## Đã làm
- (chưa bắt đầu)

## Còn thiếu / rủi ro
- Phụ thuộc lát 05. Cách đăng: xem `phase-04/slice-07-sua-loi-dang-cho.md` (workflow `market-publish.yml`).

## Bằng chứng
- chờ
