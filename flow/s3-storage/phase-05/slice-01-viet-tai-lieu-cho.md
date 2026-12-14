---
kind: slice
id: s3-storage.p05.s01
title: Viết tài liệu plugin trên chợ
status: doing               # todo | doing | review | done | blocked | dropped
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
- Đọc bản mới của skill `viet-tai-lieu-du-an-tren-cho`, tải gói script vào thư mục tạm ngoài repo (không commit).
- Viết 4 tài liệu hướng dẫn dùng trong `marketplace/`, mỗi tài liệu một thư mục gồm `content.md` (tiếng Việt, bản mặc định), `content.en.md`, `meta.json` (DRAFT, priority 10 đến 13), `media/`: `bat-dau-nhanh` (cài đặt, điền kết nối, kiểm tra, bật), `ket-noi-minio-aws-wasabi` (giá trị gợi ý, path-style và virtual-host, region, CDN), `file-cong-khai-va-rieng-tu` (public/private, mở quyền đọc public/, thử lại nền, thay thế, xoá), `gioi-han-va-xu-ly-su-co` (giới hạn 5 GiB không multipart, bảng lỗi).
- Nội dung đối chiếu với code 1.0.1 (`S3Endpoint`: path-style bị ép khi https và tên bucket có dấu chấm, endpoint s3.amazonaws.com đổi theo region; `setMultipart(false)`) và nhãn giao diện trong `messages*.properties`. Ảnh dùng lại ảnh thật đã chụp ở `docs/screenshots` (dưới 800 KB).
- Không viết tài liệu kỹ thuật mới: bài kiến trúc `s3-storage-architecture` đã có trên chợ do CI đồng bộ.

- Chủ nhân chốt gộp: `market-sync.py` nay đồng bộ 4 bài mới từ `marketplace/<thư mục>/` (khớp theo tiêu đề, vì slug do chợ sinh), đặt priority 1 đến 4 (bài kiến trúc 5), trỏ link tới `docs/user-guide.*.md` trong bài kiến trúc sang bài đầu tiên, và chuyển hai bài cũ `huong-dan-su-dung-s3-storage`, `s3-storage-user-guide` sang `ARCHIVED` bằng PUT (không xoá). Chưa kiểm bài ARCHIVED có thật sự ẩn khỏi tab Tài liệu công khai vì chưa chạy thật. Phần còn giá trị của hai bài cũ (chuyển tệp local chi tiết, object cũ khi đổi bucket, đổi tiền tố, đọc dự phòng) đã đưa vào 4 bài mới. Hai file `docs/user-guide.*.md` vẫn ở repo cho GitHub và README.
- `--dry-run` với token thật chỉ đọc: báo tạo 4 bài, cập nhật bài kiến trúc (link và priority), lưu trữ 2 bài cũ.

## Còn thiếu / rủi ro
- Khi PR này merge vào main, market-sync chạy thật và sẽ TẠO 4 bài ở trạng thái PUBLISHED (không phải nháp) và LƯU TRỮ 2 bài cũ. Nếu chủ nhân muốn bài mới ở dạng nháp trước, đừng merge cho tới khi 1.0.1 lên chợ và chủ nhân sẵn sàng, hoặc đổi `DOC_STATUS`. Không cần bước tay nào khác để gỡ hai bài cũ; chỉ cần kiểm lại trên chợ sau lần chạy đầu rằng bài ARCHIVED không còn hiện ở tab Tài liệu.
- CHƯA đăng nháp lên chợ: run đăng chợ 1.0.1 (49197312933) fail ở bước upload (HTTP 400 fileName invalid), điều phối dặn không đăng cho tới khi 1.0.1 upload thành công. Sau đó: `node ezydocs.js push <thư mục> --dry-run` rồi `push --draft` cho 4 thư mục.
- `ezydocs init` sẽ ghi đè `marketplace/project.json` (CI market-sync cũng đọc file này với định dạng khác): khi đăng, chạy ezydocs từ một thư mục tạm có `marketplace/project.json` riêng (baseUrl, projectId, projectName) và liên kết các thư mục tài liệu vào, không đụng file của repo.
- Mô tả, mô tả ngắn, tag của dự án đã do CI market-sync quản lý (`description*.html`, `project.json`); `project-push` của skill không có chế độ nháp (đổi ngay) nên không dùng. Video chưa có sẵn nên không thêm.
- Ảnh trong bài tiếng Anh cho thẻ Truy cập công khai, hộp thoại và kiểm tra kết nối là giao diện tiếng Việt (chưa có ảnh en), đã ghi chú dưới ảnh.

## Bằng chứng
- commit và PR của nhánh `tuntran/s3-market-docs`; chưa có link trang nháp.
