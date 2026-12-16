Each S3-compatible storage service has its own endpoint, region and addressing style. This guide gives you starting values for MinIO, Amazon S3, Wasabi and Cloudflare R2, and explains the **Path-style access** switch so you can choose correctly when your service is not listed.

# Starting values per service

**MinIO** and **Cloudflare R2** have been tested with the plugin. Amazon S3 and Wasabi have not, so those two rows are only starting points: use **Test connection** to confirm them and check your provider's documentation.

| Service | Endpoint | Region | Path-style | Notes |
|---|---|---|---|---|
| MinIO | `http://127.0.0.1:9100` (or your MinIO address) | blank or `us-east-1` | On | Tested. |
| Amazon S3 (not tested) | `https://s3.<region>.amazonaws.com` | the bucket region, for example `ap-southeast-1` | Off | Block Public Access must allow a public bucket policy, otherwise the **Make public/ readable** button cannot work. |
| Wasabi (not tested) | `https://s3.<region>.wasabisys.com` | the bucket region | On | Public access may need to be enabled on the account. |
| Cloudflare R2 (tested) | `https://<ACCOUNT_ID>.r2.cloudflarestorage.com` | `auto` | On | R2 does not support bucket policies, so the **Make public/ readable** button does not work, and you do not need it. See "Cloudflare R2" below. |

For Amazon S3, if you enter the global endpoint `https://s3.amazonaws.com` together with a region other than `us-east-1`, the plugin automatically uses the regional address (`s3.<region>.amazonaws.com`). Entering the regional endpoint as in the table is still the safest choice.

# Cloudflare R2

On 16 December 2026 version 1.0.2 was tested inside EzyPlatform 1.6.3 with real Cloudflare R2 (region `auto`, path-style): saving the settings, enabling the plugin, uploading from the admin and from the website, viewing the image in a browser, private media, switching a media between public and private, replacing a file and deleting it (16 checks passed, 0 failed). The **Make public/ readable** button reported that R2 does not support it. AWS S3 and Wasabi have not been tested.

Configuration:

- **Endpoint**: `https://<ACCOUNT_ID>.r2.cloudflarestorage.com`, replacing `<ACCOUNT_ID>` with your account ID.
- **Region**: `auto`. **Path-style access**: on.
- **Access key**: create an R2 API token scoped to the single bucket the plugin uses, with object read and write permission.

Public media on R2:

- R2 does not support bucket policies: it answers `501 NotImplemented` when the plugin reads the policy, and the plugin stops there without sending any policy write. The **Make public/ readable** button therefore does not work with R2, and the anonymous read status is **Not readable**.
- You do not need to open anything to use R2. From version 1.0.2, public media are still shown through signed links that expire. A CDN does not cache these links. Versions before 1.0.2 could not show public media on a closed bucket such as R2.
- If you want direct, cacheable links, attach a custom domain or enable `r2.dev` on the bucket and enter that address in the **Public or CDN base URL** field. This is optional and has a catch, described next.
- Both options open the whole bucket, not a folder. The plugin writes a probe object under `private/` and downloads it through the public URL; if that works the status is **Private media exposed** and the plugin cannot be enabled (once enabled, saving a connection change is also blocked). So with a custom domain or `r2.dev` that opens the whole bucket the plugin cannot be enabled, because that setup would expose private, restricted and paid media.
- Use direct links on R2 only if Cloudflare lets anonymous visitors read `<prefix>/public/` and blocks `private/`. How to do that is outside the plugin and has not been tested in this project. Click **Check again**: the status must be **Readable**.

# Path-style and virtual-host

The same object can be addressed in two ways, and the **Path-style access** switch chooses between them:

- **On (path-style)**: `endpoint/bucket/key`, for example `http://127.0.0.1:9100/ezy-media/site/public/images/...`. This is the default, used by MinIO and most self-hosted services.
- **Off (virtual-host)**: `bucket.endpoint/key`, for example `https://ezy-media.s3.ap-southeast-1.amazonaws.com/site/public/images/...`. Amazon S3 uses this style.

Two things to remember:

- Virtual-host puts the bucket name into the domain, so your server must be able to resolve `bucket.endpoint`. For MinIO reached by an IP address or `localhost`, keep path-style on.
- When the endpoint uses `https` and the bucket name contains a dot (for example `media.example.com`), the service certificate cannot cover a domain like `media.example.com.s3...`. For that case the plugin always uses path-style, even if you switch it off.

If **Test connection** says the endpoint cannot be reached or the bucket is not found, try flipping this switch first.

# Region

Enter the bucket's region when the service needs it, for example Amazon S3 and Wasabi. For MinIO and services without regions, leave it blank or enter `us-east-1`. A region contains only letters, digits, `_` and `-`, up to 64 characters.

# Serving public files through a CDN

To serve public files through a CDN, create a CDN distribution whose origin is the bucket root, for example `https://<bucket>.<endpoint>` or `http://<endpoint>/<bucket>`. Then enter the CDN address, for example `https://cdn.example.com`, in **Public or CDN base URL**, save, and click **Check again** in the **Public access** card. The plugin appends the full object key, including `<prefix>/public/`, to this address.

- Let the CDN read the origin anonymously. Do not give it credentials for the whole bucket, otherwise objects in `private/` become reachable through the CDN.
- The plugin does not purge the CDN cache. After a media becomes private or is replaced, a copy already cached by the CDN can stay reachable until the CDN evicts it.
- Public objects are stored with `Cache-Control: public, max-age=31536000, immutable`. Long caching is safe because the path changes on every replace and every public/private change.
