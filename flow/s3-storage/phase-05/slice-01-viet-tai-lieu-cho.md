---
kind: slice
id: s3-storage.p05.s01
title: Viết tài liệu plugin trên chợ
status: todo                # todo | doing | review | done | blocked | dropped
depends_on: [s3-storage.p04.s06]   # phải xong trước
related: []      # liên quan, không chặn
tags: []
model: sonnet             # sonnet | opus | haiku (model cuối cùng của lát)
kind_of_work: docs  # code | research | design | debug | data | docs | review
rework: 0                   # số lần bị review/QA trả về phải sửa
rework_cause: []            # mỗi lần rework một giá trị: context | spec | gate | model | other
escalations: []             # các lần nâng model, vd [sonnet>opus]
tasks: []                   # task id Orca của các worker đã làm lát này
owner: worker             # worker | bot:<tên> | chủ nhân
updated: 2026-12-11
---

## Tóm tắt
Viết tài liệu người dùng (vi và en), tài liệu kỹ thuật nếu cần, mô tả, mô tả ngắn, tag và video cho plugin S3 Storage trên chợ, đăng dạng nháp.

## Bối cảnh
- Điều kiện bắt đầu: code phase-04 xong (sau lát 4.6) và plugin bản 1.0.1 đã gửi lên chợ (tag v1.0.1 do chủ nhân duyệt).
- Dùng skill EzyPlatform "Viết Tài Liệu Dự Án Trên Chợ" (slug `viet-tai-lieu-du-an-tren-cho`). Đọc bản mới lúc làm qua `GET https://ezyplatform.com/api/v1/skill-library/skills?limit=100&lang=vi` (field `content`); gói script ở `https://ezyplatform.com/api/v1/skill-library/skills/viet-tai-lieu-du-an-tren-cho/download`. Không lưu bản sao skill vào repo.
- Skill làm việc với thư mục `marketplace/` trong repo plugin: mỗi tài liệu một thư mục gồm `content.md`, `content.vi.md`, `meta.json`, `media/`. Chạy `node ezydocs.js`, đăng nhập bằng EzyLogin CLI. Cập nhật cả mô tả, mô tả ngắn, tag, video trên trang Edit của dự án.
- Nội dung: tài liệu hướng dẫn dùng (vi mặc định + en), tài liệu kỹ thuật nếu cần, mô tả và tag.

## Done means
- [ ] Tài liệu hướng dẫn dùng vi + en, tài liệu kỹ thuật (nếu cần), mô tả, mô tả ngắn, tag, video đã cập nhật.
- [ ] Mọi thứ đăng dạng NHÁP; chỉ xuất bản khi chủ nhân duyệt (đăng lên chợ là việc công khai).
- [ ] Cần đăng nhập tài khoản thì dừng hỏi chủ nhân.
- [ ] `flowboard check flow/s3-storage` sạch; commit.

## Đã làm
- Chưa.

## Còn thiếu / rủi ro
- Chờ lát 4.6 xong và tag v1.0.1 được chủ nhân duyệt.

## Bằng chứng
- commit, link tài liệu nháp
