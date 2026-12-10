# S3 Storage for EzyPlatform

[English](#english) | [Tiếng Việt](#tiếng-việt)

![S3 Storage settings](docs/screenshots/e2e/27-admin-settings-en.png)

## English

S3 Storage is an EzyPlatform plugin (admin plugin and web plugin) that stores
media files on Amazon S3 or any S3-compatible service (MinIO, Cloudflare R2,
Wasabi...) instead of the local `upload/` folder. Public media are served
through a redirect to a public or CDN URL. Private media are served through a
short-lived signed link, and only to people allowed to see them.

### Requirements

- EzyPlatform 1.6.x built on EzyPlatform SDK 0.0.2 (tested on 1.6.3).
- Java 8.
- An S3-compatible bucket, plus an access key and secret key that can read,
  write and delete objects in it. Only MinIO has been tested.

### Install

1. Install both S3 Storage modules (admin plugin and web plugin) in EzyPlatform,
   then restart admin and web.
2. In the admin, open **S3 Storage > Settings**, fill in the connection, click
   **Save**, then **Test connection**.
3. Check **Public access**, then turn on **Use S3 Storage for media**.
4. Optional: click **Migrate local files to S3** to copy existing media.

Step-by-step guide: [docs/user-guide.en.md](docs/user-guide.en.md).

### Documentation

| Document | Audience |
|---|---|
| [User guide (English)](docs/user-guide.en.md) | Site administrators |
| [Hướng dẫn sử dụng (Tiếng Việt)](docs/user-guide.vi.md) | Quản trị viên |
| [Architecture](docs/architecture.md) | Maintainers |

### Development

Modules: `s3-storage-sdk` (shared engine), `s3-storage-admin-plugin`,
`s3-storage-web-plugin`. Coding rules for this SDK project are in
[AGENTS.md](AGENTS.md) and [SKILL.md](SKILL.md).

- Build tools: JDK 8, Maven, and the EzyPlatform SDK `ezy.sh` on `PATH`.
  `EZYPLATFORM_HOME` must point to a local EzyPlatform install, because the
  platform jars are `system` dependencies.
- Local S3: `docker compose up -d` starts MinIO with the API on
  `127.0.0.1:9100` and the console on `127.0.0.1:9101`. Default credentials come
  from [docker-compose.yml](docker-compose.yml) and can be overridden in a
  git-ignored `.env` (`MINIO_ROOT_USER`, `MINIO_ROOT_PASSWORD`).
- Tests: `mvn test` (or `mvn -B verify` for checkstyle as well). The MinIO
  integration tests need the MinIO above and create their own buckets.
- Package: `./export.sh` builds every module and runs `ezy.sh package` and
  `ezy.sh export`. The module zip is written to `target/project/`.
- End to end: [scripts/e2e-verify.sh](scripts/e2e-verify.sh) checks a running
  EzyPlatform test copy and MinIO with real HTTP requests. Its configuration
  variables are documented at the top of the script. Use a separate test copy,
  never a production install.

See [docs/architecture.md](docs/architecture.md#testing) for what each test
layer covers.

### Author

tuntran. Package `com.tuntran.ezyplatform.s3storage`, version in
[pom.xml](pom.xml).

## Tiếng Việt

S3 Storage là plugin EzyPlatform (gồm admin plugin và web plugin) lưu tệp media
lên Amazon S3 hoặc dịch vụ tương thích S3 (MinIO, Cloudflare R2, Wasabi...) thay
cho thư mục `upload/` trên máy chủ. Media công khai được trả về bằng lệnh
chuyển hướng tới URL công khai hoặc CDN. Media riêng tư được trả về bằng link ký
có thời hạn, và chỉ cho người có quyền xem.

### Yêu cầu

- EzyPlatform 1.6.x dựng trên EzyPlatform SDK 0.0.2 (đã thử trên 1.6.3).
- Java 8.
- Một bucket tương thích S3, cùng access key và secret key có quyền đọc, ghi và
  xoá object trong bucket đó. Mới chỉ thử với MinIO.

### Cài đặt

1. Cài cả hai module của S3 Storage (admin plugin và web plugin) vào
   EzyPlatform, rồi khởi động lại admin và web.
2. Trong trang admin, mở **S3 Storage > Cài đặt**, điền thông tin kết nối, bấm
   **Lưu**, rồi **Kiểm tra kết nối**.
3. Kiểm tra mục **Truy cập công khai**, rồi bật **Dùng S3 Storage cho media**.
4. Tuỳ chọn: bấm **Chuyển tệp local lên S3** để chép media cũ lên S3.

Hướng dẫn chi tiết: [docs/user-guide.vi.md](docs/user-guide.vi.md). Tài liệu
kiến trúc cho người bảo trì: [docs/architecture.md](docs/architecture.md) (có
phần tóm tắt tiếng Việt ở đầu).

### Phát triển

Xem mục [Development](#development) ở trên: MinIO chạy bằng
`docker compose up -d` (API cổng 9100, console cổng 9101), chạy test bằng
`mvn test`, đóng gói bằng `./export.sh`, kiểm chứng end-to-end bằng
`scripts/e2e-verify.sh` trên một bản EzyPlatform thử nghiệm riêng.

Tác giả: tuntran.
