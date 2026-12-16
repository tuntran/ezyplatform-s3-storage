# S3 Storage for EzyPlatform

[English](#english) | [Tiếng Việt](#tiếng-việt)

![S3 Storage settings](docs/screenshots/e2e/27-admin-settings-en.png)

## English

S3 Storage is an EzyPlatform plugin (admin plugin and web plugin) that stores
media files on Amazon S3 or any S3-compatible service (MinIO, Cloudflare R2,
Wasabi...) instead of the local `upload/` folder. Public media are served
through a redirect to a public or CDN URL (from version 1.0.2, through a signed link
when `public/` cannot be read without credentials, which a CDN does not cache). Private media are served through a
short-lived signed link, and only to people allowed to see them.

### Requirements

- EzyPlatform 1.6.x built on EzyPlatform SDK 0.0.2 (tested on 1.6.3).
- Java 8.
- An S3-compatible bucket, plus an access key and secret key that can read,
  write and delete objects in it. MinIO and Cloudflare R2 have been tested (R2 on
  16 December 2026, version 1.0.2 inside EzyPlatform 1.6.3); AWS S3 and Wasabi
  have not. R2 has no bucket policy and does not need one: from version 1.0.2
  public media are shown through signed links when `public/` cannot be read
  without credentials, see the user guide.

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

### Release

Pushing a version tag builds the bundle and submits it to the
[EzyPlatform market](https://ezyplatform.com/market/items/s3-storage) through
[market-publish.yml](.github/workflows/market-publish.yml). Pull requests and
pushes to `main` only run [ci.yml](.github/workflows/ci.yml) (`mvn verify` on
Java 8).

1. Bump the version in `pom.xml`, the three child poms and both
   `module.properties` files, and add `marketplace/notes-X.Y.Z.txt` (release
   notes, under 3000 characters). Merge to `main`.
2. Tag the merge commit and push the tag: `git tag vX.Y.Z && git push origin vX.Y.Z`.
3. The workflow fails fast if the tag differs from any pom, `module.properties`
   or the notes file. Then it builds `s3-storage-X.Y.Z.zip` with the same
   Maven and `ezy.sh package` commands as the manual build, uploads it with the latest
   `ezymarket.py` (downloaded at run time, not stored in this repo), and
   attaches the zip to the GitHub Release of the tag.
4. The market bundle review is done by marketplace staff, so the version
   normally stays `REVIEWING` and the job still succeeds; the job summary shows
   the state. Once the version is approved (`RELEASABLE`), run the workflow again
   from the Actions tab with `mode = release-only` to publish it. If the
   state is already `RELEASABLE` at the end of a normal run, the job releases it.

Required secret: `EZY_MARKET_CREDENTIALS` (repository secret). It holds the
login token of the marketplace account that owns the `s3-storage` project, as
the JSON entry for `https://ezyplatform.com` from
`~/.ezyplatform/credentials.json`. The token has the rights of that whole
account and lives for about 7 days. `ezymarket.py` has no API key and no refresh
token, so CI cannot renew it: when the workflow reports an expired token, log
in again and replace the secret:

```sh
python3 <skill-dir>/scripts/ezymarket.py login --force
python3 -I -c "import json,os;d=json.load(open(os.path.expanduser('~/.ezyplatform/credentials.json')));print(json.dumps({'https://ezyplatform.com':d['https://ezyplatform.com']}))" \
  | gh secret set EZY_MARKET_CREDENTIALS --repo tuntran/ezyplatform-s3-storage
```

`<skill-dir>` is the folder of the skill `dua-plugin-va-theme-len-cho-ezyplatform`.
A version that was already uploaded cannot be uploaded again while it is
`REVIEWING` or after it is released, so every release needs a new version number.

### Author

tuntran. Package `com.tuntran.ezyplatform.s3storage`, version in
[pom.xml](pom.xml).

#### Market page sync

[market-sync.yml](.github/workflows/market-sync.yml) keeps the market page equal
to the repository. It runs on every push to `main` that changes `docs/**`,
`marketplace/**` or `README.md`, from the Actions tab (`dry-run` input prints the
diff only), and at the end of every publish run. It uses the same secret and
runs [market-sync.py](.github/scripts/market-sync.py), which only changes what
differs, so running it again reports no changes:

- the four user guides in `marketplace/<folder>/` (`content.md` Vietnamese as the
  default, `content.en.md` English, titles in `meta.json`, matched by title) and the
  technical article `docs/architecture.md` (matched by slug); images are uploaded
  once, and other relative links point to GitHub. The two older articles that came
  from `docs/user-guide.*.md` are set to `ARCHIVED` on the market (the files stay
  in `docs/` for GitHub readers but are no longer synced);
- the description (`marketplace/description.html`) and the other fields of
  `marketplace/project.json`;
- the icon and banner (only when the files change) and the gallery (up to 12
  images from `docs/screenshots`; images removed from the repo leave the gallery).

The market has no README page, so `README.md` is not uploaded. Locally, after
logging in with `ezymarket.py`, run
`python3 -I .github/scripts/market-sync.py --dry-run` first, then without the flag.
When the token has expired the job fails with the steps to renew it, the same as
above.

## Tiếng Việt

S3 Storage là plugin EzyPlatform (gồm admin plugin và web plugin) lưu tệp media
lên Amazon S3 hoặc dịch vụ tương thích S3 (MinIO, Cloudflare R2, Wasabi...) thay
cho thư mục `upload/` trên máy chủ. Media công khai được trả về bằng lệnh
chuyển hướng tới URL công khai hoặc CDN (từ bản 1.0.2, tới link ký khi `public/`
không đọc được mà không cần đăng nhập, CDN không cache link này). Media riêng tư được trả về bằng link ký
có thời hạn, và chỉ cho người có quyền xem.

### Yêu cầu

- EzyPlatform 1.6.x dựng trên EzyPlatform SDK 0.0.2 (đã thử trên 1.6.3).
- Java 8.
- Một bucket tương thích S3, cùng access key và secret key có quyền đọc, ghi và
  xoá object trong bucket đó. Đã thử với MinIO và Cloudflare R2 (R2 ngày 16/12/2026, bản 1.0.2 trong EzyPlatform
  1.6.3); AWS S3 và Wasabi chưa thử. R2 không có bucket policy và cũng không cần: từ
  bản 1.0.2 media công khai xem được qua link có ký khi `public/` không đọc được mà
  không cần đăng nhập, xem hướng dẫn sử dụng.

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

### Phát hành

Đẩy tag phiên bản sẽ build bundle và gửi lên
[chợ EzyPlatform](https://ezyplatform.com/market/items/s3-storage) qua
[market-publish.yml](.github/workflows/market-publish.yml). Pull request và push
vào `main` chỉ chạy [ci.yml](.github/workflows/ci.yml) (`mvn verify`, Java 8).

1. Tăng version trong `pom.xml`, ba pom con và hai file `module.properties`,
   thêm `marketplace/notes-X.Y.Z.txt` (ghi chú phát hành, dưới 3000 ký tự), rồi
   merge vào `main`.
2. Gắn tag lên commit đã merge và đẩy: `git tag vX.Y.Z && git push origin vX.Y.Z`.
3. Workflow dừng ngay nếu tag lệch với pom, `module.properties` hoặc file ghi chú.
   Sau đó nó build `s3-storage-X.Y.Z.zip` bằng đúng các lệnh Maven và
   `ezy.sh package` đã dùng khi build tay, upload bằng `ezymarket.py` bản mới nhất (tải lúc chạy, repo
   không lưu bản sao) và gắn file zip vào GitHub Release của tag.
4. Việc duyệt bundle do nhân viên chợ làm, nên bản thường ở trạng thái
   `REVIEWING` và job vẫn thành công; trạng thái được ghi vào job summary. Khi bản
   được duyệt (`RELEASABLE`), vào tab Actions chạy lại workflow với
   `mode = release-only` để công khai. Nếu cuối một lần chạy bình thường trạng
   thái đã là `RELEASABLE` thì job tự release.

Secret cần đặt: `EZY_MARKET_CREDENTIALS` (repository secret), là mục JSON của
`https://ezyplatform.com` trong `~/.ezyplatform/credentials.json` của tài khoản
chủ project `s3-storage`. Token có quyền của cả tài khoản và sống khoảng 7 ngày.
`ezymarket.py` không có API key hay refresh token, nên CI không tự làm mới được:
khi workflow báo token hết hạn, đăng nhập lại và thay secret bằng hai lệnh ở
mục [Release](#release) ở trên.

#### Đồng bộ trang chợ

[market-sync.yml](.github/workflows/market-sync.yml) giữ trang chợ khớp với repo.
Workflow chạy khi push vào `main` có thay đổi `docs/**`, `marketplace/**` hoặc
`README.md`, chạy tay ở tab Actions (tuỳ chọn `dry-run` chỉ in diff) và chạy ở
cuối mỗi lần phát hành. Nó dùng cùng secret và chạy
[market-sync.py](.github/scripts/market-sync.py), chỉ sửa chỗ khác nhau nên chạy
lại sẽ báo không có thay đổi:

- bốn bài hướng dẫn trong `marketplace/<thư mục>/` (`content.md` tiếng Việt là bản
  mặc định, `content.en.md` tiếng Anh, tiêu đề trong `meta.json`, khớp theo tiêu đề)
  và bài kỹ thuật `docs/architecture.md` (khớp theo slug); ảnh chỉ upload một lần,
  link tương đối khác trỏ về GitHub. Hai bài cũ từng đồng bộ từ
  `docs/user-guide.*.md` được chuyển sang `ARCHIVED` trên chợ (hai file vẫn nằm
  trong `docs/` cho người đọc trên GitHub nhưng không còn được đồng bộ);
- mô tả (`marketplace/description.html`) và các trường còn lại của
  `marketplace/project.json`;
- icon và banner (chỉ khi file đổi) và gallery (tối đa 12 ảnh từ
  `docs/screenshots`; ảnh bị xoá khỏi repo sẽ rời gallery).

Chợ không có trang README nên `README.md` không được upload. Chạy ở máy cá nhân
sau khi đăng nhập bằng `ezymarket.py`: `python3 -I .github/scripts/market-sync.py --dry-run`
trước, rồi chạy không cờ. Token hết hạn thì job fail kèm các bước làm mới, như trên.

Mỗi lần phát hành cần số phiên bản mới: không upload lại được một phiên bản đang
`REVIEWING` hoặc đã công khai.

Tác giả: tuntran.
