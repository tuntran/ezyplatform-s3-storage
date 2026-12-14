# Phase 4, lát 4.5: gỡ MinIO khỏi build, bản 1.0.1 (2026-12-14)

- `mvn -B verify` (qua `ak host gate`, MinIO bật), log `/tmp/s3-slice45-verify.log`: sdk 249 test, admin-plugin 110, web-plugin 1, 0 lỗi, 0 vi phạm checkstyle, BUILD SUCCESS (4 module, 1.0.1).
- `grep -n minio pom.xml s3-storage-*/pom.xml`: rỗng. `mvn dependency:tree -pl s3-storage-sdk`: có `ezyhttp-client:1.6.7:provided`; không okhttp, okio, kotlin, guava, minio.
- Bundle `marketplace/s3-storage-1.0.1.zip`: 283 609 byte (1.0.0: 19 518 102 byte, giảm 98,5%), sha256 `5cc0437dc76e11206cfad938c0f6b85c9945be65e9035c55a99e8f3875e06d86`, 31 mục (15 file). Jar: s3-storage-admin-plugin, s3-storage-web-plugin, s3-storage-sdk (mỗi plugin một bản). Không jar nền tảng, không `ezyhttp-*`, không class test, quét bí mật rỗng; class major 52.
- Export lên bản test: `lib/` admin và web chỉ còn jar 1.0.1, không còn `minio-*.jar` hay jar phụ thuộc cũ.
- E2E MinIO: `scripts/e2e-verify.sh`, "64 passed, 0 failed, 0 skipped"; log `261214-phase4-slice45-e2e-minio-64.txt`.
- Virtual-host với MinIO (container tạm `MINIO_DOMAIN=localhost`, endpoint `http://localhost:9110`, `pathStyle=false`, host `vhbucket.localhost`): testConnection, put, exists, get, list, delete đều thành công.
- curl presigned trên virtual-host: GET URL ký sẵn trả 200 đúng nội dung; PUT URL ký sẵn trả 200 và đọc lại đúng nội dung; sửa chữ ký trả 403.
