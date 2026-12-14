Each S3-compatible storage service has its own endpoint, region and addressing style. This guide gives you starting values for MinIO, Amazon S3, Wasabi and Cloudflare R2, and explains the **Path-style access** switch so you can choose correctly when your service is not listed.

# Starting values per service

Only **MinIO** has been fully tested with the plugin. The other rows are starting points: use **Test connection** to confirm them and check your provider's documentation.

| Service | Endpoint | Region | Path-style | Notes |
|---|---|---|---|---|
| MinIO | `http://127.0.0.1:9100` (or your MinIO address) | blank or `us-east-1` | On | Tested. |
| Amazon S3 (not tested) | `https://s3.<region>.amazonaws.com` | the bucket region, for example `ap-southeast-1` | Off | Block Public Access must allow a public bucket policy, otherwise the **Make public/ readable** button cannot work. |
| Wasabi (not tested) | `https://s3.<region>.wasabisys.com` | the bucket region | On | Public access may need to be enabled on the account. |
| Cloudflare R2 (not tested) | `https://<account-id>.r2.cloudflarestorage.com` | `auto` | On | R2 may not support bucket policies. If you make the whole bucket public instead, every object becomes public, including `private/`. |

For Amazon S3, if you enter the global endpoint `https://s3.amazonaws.com` together with a region other than `us-east-1`, the plugin automatically uses the regional address (`s3.<region>.amazonaws.com`). Entering the regional endpoint as in the table is still the safest choice.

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
