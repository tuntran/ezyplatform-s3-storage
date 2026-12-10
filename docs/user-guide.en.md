# S3 Storage user guide

[Tiếng Việt](user-guide.vi.md) | [Architecture](architecture.md)

S3 Storage stores EzyPlatform media files on Amazon S3 or any S3-compatible
service instead of the local `upload/` folder. This guide is for site
administrators.

## Contents

- [Before you start](#before-you-start)
- [Settings](#settings)
- [Test connection](#test-connection)
- [Public access](#public-access)
- [Enable and disable](#enable-and-disable)
- [How media behave](#how-media-behave)
- [Migrate local files](#migrate-local-files)
- [CDN](#cdn)
- [Example endpoints](#example-endpoints)
- [Troubleshooting](#troubleshooting)
- [Limitations](#limitations)

## Before you start

- Install both modules, the admin plugin and the web plugin, then restart admin
  and web. The web plugin is what serves media and handles uploads on the
  public site.
- Create the bucket in your storage service. The plugin never creates buckets.
- Create an access key for the plugin. It uses these S3 operations: check the
  bucket exists, put, copy, read the metadata of, and delete objects, and sign
  download links. The **Make public/ readable** button also reads and writes the
  bucket policy; skip that permission if you manage the policy yourself.
- The settings page is under **S3 Storage > Settings** in the admin menu. It
  needs the `settings_management` admin permission.

![Settings page](screenshots/e2e/27-admin-settings-en.png)

## Settings

Fill in the **Connection** card, then click **Save**. Nothing is used until you
save. Saved changes reach admin and web within a few seconds without a restart.

| Field | What to enter |
|---|---|
| Endpoint | URL of the S3 service with no path, for example `https://s3.us-east-1.amazonaws.com` or `http://127.0.0.1:9100`. Required. |
| Region | Optional, for example `us-east-1`. Leave blank when the service does not use regions. Letters, digits, `_` and `-`, up to 64 characters. |
| Bucket | Bucket name, 3 to 63 characters: lowercase letters, digits, dots and hyphens, starting and ending with a letter or digit. Required. |
| Access key | Required, no spaces. |
| Secret key | Stored encrypted with the platform setting encryption and never shown again, not even to the browser. The field is always empty; a **Saved** badge shows that one is stored. Leave it blank to keep the saved secret. |
| Path-style access | On: `endpoint/bucket/key` (MinIO and most self-hosted services). Off: `bucket.endpoint/key` (virtual-hosted style). On by default. |
| Prefix | Optional folder inside the bucket, for example `media` or `site/media`. Letters, digits, `.`, `_`, `-` and `/`, no `..`, up to 200 characters. Leading and trailing slashes are removed. |
| Signed link expiry (seconds) | How long a signed link to a private file stays valid, from 1 to 604800 (7 days). Default 3600. |
| Public or CDN base URL | Optional. Public files are linked as this URL followed by the full object key, for example `https://cdn.example.com`. Leave blank to link to the endpoint and bucket directly. See [CDN](#cdn). |

Choose the bucket, endpoint and prefix before you upload media. Each media file
remembers its full object key, but the plugin always reads from the bucket in
the current settings. Moving to another bucket or endpoint later makes existing
S3 media unreachable until you copy the objects yourself. Media stored under an
old prefix keep working, but they are served through signed links only and are
no longer moved when their visibility changes.

## Test connection

**Test connection** uses the values currently in the form, including unsaved
changes. A blank secret uses the saved one. The test checks that the bucket
exists, then writes and deletes a small probe object under the prefix.

![Test connection](screenshots/e2e/02-test-connection-success.png)

Failure messages name the cause: invalid keys, access denied, bucket not found,
endpoint unreachable, invalid settings, not supported by the service, or another
storage error. See [Troubleshooting](#troubleshooting).

## Public access

Public media are served by direct links to `<prefix>/public/` in the bucket, so
that folder must be readable without credentials. The **Public access** card
shows the public folder (`<bucket>/<prefix>/public/`) and its **Anonymous read**
status:

- **Readable**: the plugin wrote a probe object under `public/`, downloaded it
  without credentials through the public URL (the CDN URL when one is set), and
  got the same bytes back. The probe is then deleted.
- **Not readable**: the anonymous download failed or returned other content.
- **Unknown**: the check could not run, for example because the settings are
  incomplete or the endpoint is unreachable.

The status uses the saved settings. Click **Check again** after changing them.

**Make public/ readable** asks for confirmation, then changes the bucket policy:

- It adds one statement with `Sid` `S3StoragePublicRead` that allows anonymous
  `s3:GetObject` on `arn:aws:s3:::<bucket>/<prefix>/public/*` only.
- Every other statement in the existing policy is kept. Running it again
  replaces only the `S3StoragePublicRead` statement.
- `private/` and the rest of the bucket stay protected.

![Confirm dialog](screenshots/e2e/05-make-public-confirm-dialog.png)

If your provider has no bucket policies, or blocks public policies (for example
AWS S3 Block Public Access), make `<prefix>/public/` readable in the provider's
console instead, or serve it through a CDN.

## Enable and disable

The **Use S3 Storage for media** switch decides where new media go.

- **Enable** needs complete saved settings (endpoint, bucket, access key, secret
  key) and a passing connection test. It remembers the media storage that was
  active before, then makes S3 Storage the platform media uploader and
  downloader (platform setting `ezyplatform_media_up_down_loader_name`).
- **Disable** restores the storage that was active before enabling, or the
  built-in local storage when there was none. New uploads go to the local disk
  again. Media that exist only on S3 are not served (404) until you enable it
  again. Disabling has no confirmation step.
- The platform picks up the change within about 15 seconds. During that window
  some requests may still use the previous storage.

![Enabled](screenshots/e2e/08-switch-on.png)

## How media behave

### Object keys

Each stored file gets the key `<prefix>/<public|private>/<folder>/<version>/<name>`:

- `<folder>` is the platform media folder for the media type, for example
  `images` or `files`.
- `<version>` is a new UTC timestamp plus a random suffix, created on every
  upload, replace and visibility change.
- `<name>` is the media name the platform generated.

When the platform reduces an image on upload, the original is kept as
`original_<name>` in the same version folder.

### Upload

Uploads from the admin media library and from the web site go straight to S3;
no file is left in `upload/`. Media are public unless the uploader ticks the
platform's "not public" option. The platform's upload size limit, storage limit
and automatic image reduction still apply.

Web uploads need two things outside this plugin:

- a theme or plugin that exposes the web upload API (for example the account
  plugin's media upload), and
- `resources.upload.enable=true` in the web server settings
  (`web/settings/config.properties` of the EzyPlatform install).

Without the second one, uploads are rejected with `{"fileUpload":"disabled"}`.

### Download

Media URLs stay the same: `/api/v1/media/<name>` on admin and web.

| Media | Response |
|---|---|
| Public, stored under `public/` | `302` to the public or CDN URL of the object |
| Private, viewer has permission | `302` to a signed link valid for the configured expiry |
| Private, viewer has no permission | `404` (the platform checks permission before the plugin runs) |
| Not on S3 yet | Served from `upload/` like before, see [Local fallback](#local-fallback) |

Opening a private object's URL without the signature is refused by the storage
service.

### Public and private

Switching a media between public and private (the "not public" box in the media
details, or the public/unpublic actions in admin and web) moves its objects to
the other folder under a new version and deletes the old objects. A media made
private stops being readable at its old public URL. If the move fails (for
example the storage is down), the platform still saves the new flag, the
objects stay where they were, and the media is served only through signed
links. Until the next update of that media retries the move, an object that
should have become private is still readable at its old public URL.

### Replace

Replacing a file keeps the media name but stores the new file under a new key,
so browsers and CDNs never show the old cached file. The old object is deleted,
unless the platform setting to keep replaced media is on; then it is kept and
still reachable by its `replaced_...` name.

### Delete

The platform deletes media in two steps. The first delete marks the media as
removed and keeps its files. The second delete, allowed when permanent deletion
of media is enabled in the platform settings, removes the media and its objects
(including `original_*` and kept `replaced_*` objects) from S3.

Media deleted while S3 Storage is disabled are handled by the storage active at
that time, so their S3 objects stay in the bucket.

### Local fallback

Media uploaded before S3 Storage was enabled have no S3 key. They are still
served from `upload/` exactly as before, including their `original_*` and
`replaced_*` files. Nothing breaks when you enable the plugin; migrate them when
convenient.

![Local media still served](screenshots/e2e/22-legacy-local-media-served-locally.png)

## Migrate local files

**Migrate local files to S3** copies existing local media to S3 in the
background.

1. Enable S3 Storage first, so files uploaded during the migration also go to
   S3. The page warns you when it is not enabled.
2. Click **Migrate local files to S3** and confirm.
3. Watch the progress: processed / total, migrated, skipped, missing local
   file, failed, and recent errors. You can leave the page; the migration keeps
   running in the admin server.

![Migration finished](screenshots/e2e/28-admin-settings-en-public-migration.png)

What it does:

- Goes through every media (all statuses) and uploads the main file plus its
  local `original_*` and kept `replaced_*` files, with the same key layout and
  visibility as new uploads.
- Skips media already on S3 and link media added from a URL. Reports
  **Missing local file** when the file is not in `upload/`.
- Never deletes or changes local files. Media that were migrated keep their
  local copy as it was at migration time.
- Can be stopped with **Stop** and run again at any time. Each run skips what is
  already on S3.
- If the admin server restarts during a run, the page shows that the previous
  run was interrupted. Start it again to continue.
- Starting needs complete settings and a passing connection test. Only one
  migration runs at a time.

## CDN

To serve public media through a CDN:

1. Create a CDN distribution whose origin is the bucket root, for example
   `http://<endpoint>/<bucket>` (path-style) or `https://<bucket>.<endpoint>`.
   The plugin appends the full object key, including `<prefix>/public/`, to the
   base URL.
2. Set **Public or CDN base URL** to the CDN URL, for example
   `https://cdn.example.com`, then **Check again** in Public access.

Notes:

- Objects under `public/` are stored with
  `Cache-Control: public, max-age=31536000, immutable`. Long caching is safe
  because the key changes on every replace and visibility change, so a cached
  object is never updated in place.
- The `302` from `/api/v1/media/<name>` to the public URL is sent with
  `Cache-Control: public, no-cache`, so browsers revalidate it and follow the
  newest key. Signed redirects use `private, no-store`.
- Let the CDN fetch the origin anonymously. Do not give it credentials for the
  whole bucket, otherwise `private/` objects become reachable through the CDN.
- The plugin does not purge the CDN. After a media becomes private or is
  replaced, a copy already cached by the CDN under the old key can stay
  reachable until the CDN evicts it.

## Example endpoints

Only MinIO was tested. The other rows are starting points; check your
provider's documentation.

| Service | Endpoint | Region | Path-style | Notes |
|---|---|---|---|---|
| MinIO (this repository's `docker-compose.yml`) | `http://127.0.0.1:9100` | blank or `us-east-1` | On | Tested. Console at `http://127.0.0.1:9101`. |
| AWS S3 (not tested) | `https://s3.<region>.amazonaws.com` | the bucket region, for example `ap-southeast-1` | Off | Block Public Access must allow a public bucket policy for the public-read action. |
| Cloudflare R2 (not tested) | `https://<account-id>.r2.cloudflarestorage.com` | `auto` | On | R2 may not support bucket policies. If you make the bucket public instead, every object becomes public, including `private/`. |
| Wasabi (not tested) | `https://s3.<region>.wasabisys.com` | the bucket region | On | Public access may need to be enabled on the account. |

## Troubleshooting

| Symptom | Likely cause and fix |
|---|---|
| "Access denied" in Test connection | Wrong secret key or missing permissions. MinIO reports a wrong secret as access denied. Re-enter the secret and check the key's policy. |
| "Invalid access key or secret key" | The service rejected the keys. Re-enter both. |
| "Bucket not found" | Bucket name or region is wrong, or the bucket does not exist. The plugin does not create buckets. |
| "Cannot reach the endpoint" | Wrong host or port, firewall, or `http`/`https` mismatch. The endpoint must be reachable from the EzyPlatform server. |
| Anonymous read is "Not readable" | `public/` is not public. Use **Make public/ readable**, or change the policy in the provider console. With a CDN URL, also check the CDN origin. |
| "Could not change the bucket policy" | The key lacks policy permissions, or the provider blocks public policies. Change the policy in the provider console. |
| Cannot enable | Save complete settings first, then fix the connection test. |
| Web upload rejected with `fileUpload: disabled` | Set `resources.upload.enable=true` in `web/settings/config.properties` and restart web. |
| Media return 404 right after enabling or disabling | Wait about 15 seconds for the platform to pick up the change. While disabled, media stored only on S3 return 404. |
| Migration shows "Missing local file" | The media row exists but its file is not in `upload/`. Nothing to copy; the media cannot be served either way. |

Development only: on macOS, start a local EzyPlatform with
`JAVA_TOOL_OPTIONS=-Djava.awt.headless=true`, otherwise the platform's image
reduction can hang during upload. This is platform and environment behaviour,
not specific to S3 Storage.

## Limitations

Not supported:

- Direct uploads from the browser to S3 (presigned PUT). Files go through the
  EzyPlatform server.
- Managing bucket lifecycle rules or CORS.
- Storage quotas on S3.
- CDN purge.
- Server-side "save media from URL": when a plugin asks the platform to download
  a file from a URL into the media library, the platform stores it in `upload/`.
  It is served through the local fallback and can be moved later by running the
  migration again.
- Manual "reduce file size" on a media already on S3: the platform only reduces
  the local file in `upload/`, so the S3 object is not changed. Automatic
  reduction during upload works.
