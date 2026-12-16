This guide lists the limits of the plugin and how to fix the problems you are most likely to meet when connecting, turning on or using S3 Storage.

# Limits

- **A single file can be at most 5 GiB.** Each file is uploaded to S3 in one request, and 5 GiB is the S3 limit for such a request. The plugin does not use multipart upload. The platform's own upload size limit still applies and is usually much smaller.
- The platform's upload limit, storage limit and automatic image reduction still apply as usual.
- The plugin does not create buckets, manage bucket lifecycle or CORS, or purge CDN caches.
- MinIO and Cloudflare R2 have been tested (on 16 December 2026, version 1.0.2 ran inside EzyPlatform 1.6.3 with real R2: settings, upload, viewing images, private media, visibility changes, replace and delete). Amazon S3 and Wasabi have not been tried with the plugin, so confirm with **Test connection** and upload a file before relying on them.
- Cloudflare R2 does not support bucket policies, so the **Make public/ readable** button does not work with R2, and you do not need it: from version 1.0.2 public media are shown through signed links when `public/` cannot be read without credentials (versions before 1.0.2 could not show them on R2). A CDN does not cache those links. A custom domain or r2.dev opens the whole bucket, including `private/`, so the plugin reports private media as exposed and will not let you enable it. See "Connect MinIO, AWS S3 and Wasabi".
- Old objects waiting for deletion remember the bucket they were created in. After you change the bucket or endpoint they are not deleted from the new bucket and are skipped quietly (no retry count, no error log): delete them from the old bucket by hand. Writing the endpoint differently (trailing slash, upper case, default port) does not count as another bucket.
- A media stored under an old prefix keeps working through signed links. The next time it is updated, deleted or retried, its files move into the current prefix. A restricted media whose files cannot be moved out of the old prefix is not served at all (404).
- Changing the bucket, endpoint or prefix after media is already on S3 makes the old media unreachable until you copy the objects to the new location (for a prefix change only, old media keep working through signed links and move into the new prefix when they are updated, deleted or retried).

# Errors when testing the connection

| Message or symptom | Likely cause and fix |
|---|---|
| Access denied | Wrong secret key or missing permissions. MinIO reports a wrong secret as access denied. Re-enter the secret and check the key's policy. |
| Invalid access key or secret key | The service rejected the keys. Re-enter both. |
| Bucket not found | The bucket name or region is wrong, or the bucket does not exist. The plugin does not create buckets. |
| Cannot reach the endpoint | Wrong host or port, a firewall, or an `http`/`https` mismatch. The endpoint must be reachable from the EzyPlatform server. Try flipping the path-style switch. |
| Not supported by the service | The service does not support an operation the test needs. Check the provider's documentation. |

# Errors when turning on and using the plugin

| Symptom | Likely cause and fix |
|---|---|
| Cannot turn it on | Save complete settings and make the connection test pass. It also cannot be turned on while anonymous read shows **Private media exposed**. |
| **Anonymous read** is **Not readable** | `public/` cannot be read without credentials. From version 1.0.2 public media still work through signed links, but a CDN does not cache them. For direct, cacheable links use **Make public/ readable** or change the policy in your provider's console; with a CDN URL, also check the CDN origin. The website can take up to 5 minutes to notice a change. |
| "Could not change the bucket policy" | The key lacks policy permissions, or the provider blocks public policies. Change the policy in your provider's console. |
| **Anonymous read** is **Private media exposed** | `private/` is readable without credentials. Remove the bucket-wide public policy or ACL, keep only the `S3StoragePublicRead` statement, then **Check again**. |
| Website upload rejected with `fileUpload: disabled` | Add `resources.upload.enable=true` to `web/settings/config.properties` and restart web. |
| Media return 404 right after turning on or off | Wait about 15 seconds for the platform to pick up the change. While the plugin is off, media stored only on S3 return 404. |
| Migration shows "Missing local file" | The media row exists but its file is not in `upload/`. There is nothing to copy, and the media cannot be served from anywhere else either. |
| A media that is no longer public returns 404 to its owner | Its files could not be moved out of `public/` yet, usually because the storage is unreachable or slow. The move is retried in the background (see the **Background retries** card) and on requests at most every 30 seconds. Fix the connection and wait. |
| **Background retries** stays above zero | The storage refuses moves or deletes. Check the admin log for the reason. A media whose file is missing from the bucket keeps failing until you restore the file or delete the media. |

Tip when running a test EzyPlatform on macOS: start it with `JAVA_TOOL_OPTIONS=-Djava.awt.headless=true`, otherwise the platform's image reduction can hang during upload. This is platform behaviour, not specific to S3 Storage.
