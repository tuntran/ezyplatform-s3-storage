---
kind: slice
id: s3-storage.p06.s05
title: Chạy 1.0.2 trong EzyPlatform với R2 thật
status: todo                # todo | doing | review | done | blocked | dropped
depends_on: [s3-storage.p06.s04]   # phải xong trước
related: []      # liên quan, không chặn
tags: []
model: sonnet             # sonnet | opus | haiku (model cuối cùng của lát)
kind_of_work: qa  # code | research | design | debug | data | docs | review | qa
rework: 0                   # số lần bị review/QA trả về phải sửa
rework_cause: []            # mỗi lần rework một giá trị: context | spec | gate | model | other
escalations: []             # các lần nâng model, vd [sonnet>opus]
tasks: []                   # task id Orca của các worker đã làm lát này
owner: chủ nhân
updated: 2026-12-16
---

## Tóm tắt
Cài bản 1.0.2 vào EzyPlatform thật và chạy với bucket R2 của chủ nhân: upload media công khai và riêng tư, xem ảnh trên trang web, kiểm trang cài đặt (nút "Kiểm tra lại", "Mở quyền đọc public/"). Cần key R2 do chủ nhân cấp; không ghi key, account ID hay đường dẫn file key vào repo, PR hay log.

## Done means
- [ ] Media công khai trên R2 xem được trong trình duyệt qua link có ký, `Cache-Control: private, no-store`.
- [ ] Media riêng tư vẫn bị từ chối khi chưa đăng nhập đúng quyền.
- [ ] Trang cài đặt hiện đúng trạng thái "Không đọc được" và chữ hướng dẫn mới trên R2.
- [ ] Bằng chứng đã che, ghi vào `bang-chung/`.

## Đã làm
- (chưa bắt đầu)

## Còn thiếu / rủi ro
- Phụ thuộc lát 04 xong và chủ nhân cấp key.

## Bằng chứng
- chờ chạy
