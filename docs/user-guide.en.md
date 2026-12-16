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
  Cloudflare R2 does not support bucket policies, so the button does not work
  with R2, and you do not need it: see [Cloudflare R2](#cloudflare-r2).
- The settings page is under **S3 Storage > Settings** in the admin menu. It
  needs the `settings_management` admin permission.

![Settings page](screenshots/01-settings-en.png)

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
| Signed link expiry (seconds) | How long a signed link to a private file stays valid, from 60 to 604800 (7 days). Default 3600. A shorter value saved by an older version is used as 60, so links are not dead on arrival when the server and the storage clocks differ slightly. |
| Public or CDN base URL | Optional. Public files are linked as this URL followed by the full object key, for example `https://cdn.example.com`. Leave blank to link to the endpoint and bucket directly. See [CDN](#cdn). |

Choose the bucket, endpoint and prefix before you upload media. Each media file
remembers its full object key, but the plugin always reads from the bucket in
the current settings. Moving to another bucket or endpoint later makes existing
S3 media unreachable until you copy the objects yourself. Old objects listed
under **Background retries** remember the bucket they were created in; after a
bucket or endpoint change they are not deleted from the new bucket and are
skipped quietly (no retry count, no error log). Delete them from the old bucket
by hand. To clear the rows, delete from `ezy_unique_data` where
`data_type = 's3_storage_stale_object'` (back up the table first). Writing the endpoint
differently (trailing slash, upper case, default port) does not count as another bucket. Media stored under an
old prefix keep working through signed links. The next time such a media is
updated, deleted or retried, its objects are moved into the current prefix. A
restricted media whose object cannot be moved out of the old prefix is not
served at all (404).

## Test connection

**Test connection** uses the values currently in the form, including unsaved
changes. A blank secret uses the saved one. The test checks that the bucket
exists, then writes and deletes a small probe object under the prefix.

![Connection test succeeded](screenshots/02-test-connection-ok.png)

Failure messages name the cause: invalid keys, access denied, bucket not found,
endpoint unreachable, invalid settings, not supported by the service, or another
storage error. See [Troubleshooting](#troubleshooting).

## Public access

From version 1.0.2, public media work whether or not `<prefix>/public/` in the
bucket can be read without credentials:

- If the folder is readable, public media are linked directly to it (or to the
  CDN URL), so browsers and your CDN can cache them.
- If it is not readable (for example on Cloudflare R2), public media are still
  shown, through short-lived signed links. These links are not cached by a CDN.

Versions before 1.0.2 could not show public media on a bucket that does not let
anonymous visitors read `public/`, such as R2.

The **Public access** card shows the public folder (`<bucket>/<prefix>/public/`)
and its **Anonymous read** status:

- **Readable**: the plugin wrote a probe object under `public/`, downloaded it
  without credentials through the public URL (the CDN URL when one is set), and
  got the same bytes back. The probe is then deleted.
- **Private media exposed** (red): the plugin also wrote a probe under
  `private/` and could download it without credentials. When a CDN URL is set,
  the plugin tries both the CDN URL and the bucket endpoint directly. Something other than the
  plugin (a policy statement or ACL for the whole bucket, or a CDN origin that
  signs every request) makes `private/` public, so private, restricted and paid
  media can be read by anyone who knows a key. The page shows a warning. Remove
  that rule in the provider console, then click **Check again**. This state is
  shown instead of **Readable**, even when `public/` is readable. While the
  status is this one, the plugin cannot be enabled: the switch shows an error
  until the rule is removed. Saving settings while the plugin is enabled is
  blocked the same way when you change the endpoint, bucket, prefix, access key,
  secret or CDN URL and the new location exposes `private/` (or cannot be
  reached); the saved settings stay unchanged. If the plugin is already enabled
  and a later check of the saved settings finds `private/` exposed, it stays
  enabled and the page shows the warning.
- **Not readable**: the anonymous download failed or returned other content.
  Public media are still shown through signed links, which a CDN does not cache.
- **Unknown**: the check could not run, for example because the settings are
  incomplete or the endpoint is unreachable.

The status uses the saved settings. Click **Check again** after changing them.

The website runs this check on a background thread, so no download request waits
for it. A definite result (readable or refused) is remembered for 5 minutes and is
still used while the check runs again; if the new check cannot reach a conclusion
(network error, timeout, 5xx), the plugin keeps the old result and tries again after
1 minute. While there is no result yet, direct links are used when a Public base URL
is set and signed links otherwise. If you open or close anonymous read on `public/`
in the provider console, the website can take up to 5 minutes to switch between
direct links and signed links; no media is lost in between.

**Make public/ readable** asks for confirmation, then changes the bucket policy:

- It adds one statement with `Sid` `S3StoragePublicRead` that allows anonymous
  `s3:GetObject` on `arn:aws:s3:::<bucket>/<prefix>/public/*` only.
- Every other statement in the existing policy is kept. Running it again
  replaces only the `S3StoragePublicRead` statement.
- `private/` and the rest of the bucket stay protected.

![Confirm dialog](screenshots/e2e/05-make-public-confirm-dialog.png)

If your provider has no bucket policies (Cloudflare R2 is a tested case: it
answers `501 NotImplemented`), or blocks public policies (for example AWS S3
Block Public Access), you do not have to do anything: from version 1.0.2 public
media are shown through signed links. Make `<prefix>/public/` readable in the
provider's console, or serve it through a CDN, only if you want direct links that
can be cached. For R2 see [Cloudflare R2](#cloudflare-r2).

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

![Enable blocked while private/ is exposed](screenshots/03-enable-blocked-private-exposed.png)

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
platform's "not public" option. A new file is stored under `public/` only when
the media is anonymously readable, see [Who can read a file](#who-can-read-a-file).
The platform's upload size limit, storage limit and automatic image reduction
still apply. The size limit always comes from the platform's upload size
setting: when another plugin calls the platform upload with its own smaller
limit, S3 Storage ignores that limit and uses the platform setting.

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
| Public media stored under `public/`, and `public/` is readable without credentials | `302` to the public or CDN URL of the object |
| Public media stored under `public/`, but `public/` is not readable without credentials or has not been checked yet (from 1.0.2) | `302` to a signed link, sent with `Cache-Control: private, no-store`, so a CDN does not cache it |
| Any other media, viewer has permission | `302` to a signed link valid for the configured expiry |
| Viewer has no permission | `404` (the platform checks permission before the plugin runs) |
| Not anonymously readable, but its object is not under `private/` of the current prefix yet | The plugin tries to move it and waits at most 2 seconds. If the move finished, `302` to a signed link. Otherwise `404` until the move succeeds; a signed link is never issued for such an object, because it would also reveal the public URL |
| Anonymously readable, but its object is still under an old prefix (the prefix setting changed) | `302` to a signed link until the object is moved into the current prefix |
| Not on S3 yet | Served from `upload/` like before, see [Local fallback](#local-fallback) |

Opening a private object's URL without the signature is refused by the storage
service.

### Who can read a file

Objects under `public/` can be read by anyone who knows the URL, so only media
that the web site would show to an anonymous visitor are stored there. A media
is **anonymously readable** when all of these hold:

- it is public (the "not public" box is not ticked);
- its status is one the web site shows publicly: `ADDED`, plus any status listed
  in the platform setting `web_additional_public_media_statuses`;
- it is not limited to its owner ("access to owner only");
- it does not require payment.

The objects of every other media are kept under `private/` and served through
signed links to viewers the platform lets through. This covers private, removed,
archived and protected media, media limited to their owner, and paid media.

### Public and private

The plugin moves a media's objects to the other folder, under a new version,
whenever its readability changes, and then deletes the old objects:

- switching between public and private (the "not public" box in the media
  details, or the public/unpublic actions in admin and web);
- saving the media details, which also saves "access to owner only" and
  "payment required";
- deleting it the first time (removed) and restoring it;
- replacing its file and migrating it.

When a media stops being anonymously readable and the move succeeds, its old
public URL stops working as soon as the old object is deleted. If the storage
refuses that delete, the plugin records the old object and the admin server
deletes it later (see below); until then the old public URL still works, but the
plugin never hands it out again.

If a move fails (for example the storage is down), the platform still saves the
change and the objects stay where they were. The plugin records the media as
pending, and the admin server retries it (see below). Until then:

- the object is still readable at its old public URL;
- viewers with permission get `404` instead of a link, because the object is
  still under `public/`. A request tries the move again at most once every 30
  seconds per media and never waits more than 2 seconds for it.

### Background retries

The admin server retries pending work every minute: media whose objects could
not be moved or deleted, and old objects that could not be deleted after a move,
a replace or a failed upload. Work that keeps failing waits longer between
attempts (1, 2, 4, ... minutes, at most 5 minutes), and the admin log has one ERROR
per failed attempt. Nothing is dropped; it is retried until it succeeds. Each
run works on up to 100 media and 100 old objects and continues where the
previous run stopped, so a few broken items never block the rest.

The **Background retries** card on the settings page shows how many media and
old objects are waiting and how many have failed at least once. Click
**Refresh** to update it. The admin server must be running for retries to
happen.

Flags that another plugin changes without a media update (for example a payment
plugin that marks a media as paid directly) do not trigger a move. The object
moves on the next download by a viewer with permission, or on the next update of
the media. Until then it stays readable at its public URL.

### Replace

Replacing a file keeps the media name but stores the new file under a new key,
so browsers and CDNs never show the old cached file. The old object is deleted,
unless the platform setting to keep replaced media is on; then it is kept and
still reachable by its `replaced_...` name. If the storage refuses the delete,
the old object is retried in the background.

### Delete

The platform deletes media in two steps. The first delete marks the media as
removed and keeps its files; the plugin moves the objects of a public media to
`private/`, so its public URL stops working. Restoring the media moves them back.
The second delete, allowed when permanent deletion of media is enabled in the
platform settings, removes the media and its objects (including `original_*`
and kept `replaced_*` objects) from S3. Like the platform, it also deletes the
media's main file in `upload/` when one is still there, for example a media
that was migrated or a local media that was replaced after S3 Storage was
enabled. Other local files (`original_*`, `replaced_*`) are left in place, as
the platform does.

If S3 refuses to delete an object, the plugin keeps the media's object keys and
the admin server retries the delete every minute until every object is gone.

Media deleted while S3 Storage is disabled are handled by the storage active at
that time, so their S3 objects stay in the bucket.

### Local fallback

Media uploaded before S3 Storage was enabled have no S3 key. They are still
served from `upload/` exactly as before, including their `original_*` and
`replaced_*` files. Nothing breaks when you enable the plugin; migrate them when
convenient.

![Local media still served](screenshots/e2e/22-legacy-local-media-served-locally.png)

![Media library with images stored on S3](screenshots/04-media-library-on-s3.png)

![Public media](screenshots/05-media-public-detail.png)

![Private media after the change](screenshots/06-media-private-detail.png)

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

![Local file migration progress](screenshots/07-migration-progress.png)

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
  newest key. Signed redirects use `private, no-store`. In short, the redirect
  itself is not cached, while the file it points to is cached for a long time.
- A CDN only helps while `public/` can be read without credentials. When it
  cannot, from version 1.0.2 public media are shown through signed links, and the
  CDN does not cache them.
- Let the CDN fetch the origin anonymously. Do not give it credentials for the
  whole bucket, otherwise `private/` objects become reachable through the CDN.
- The plugin does not purge the CDN. After a media becomes private or is
  replaced, a copy already cached by the CDN under the old key can stay
  reachable until the CDN evicts it.

## Size limit

Each file is uploaded to S3 in a single request, so one file can be at most
5 GiB (the S3 limit for a single PUT). Multipart upload is not used.

## Example endpoints

MinIO and Cloudflare R2 were tested. AWS S3 and Wasabi were not, so those two
rows are only starting points; check your provider's documentation.

| Service | Endpoint | Region | Path-style | Notes |
|---|---|---|---|---|
| MinIO (this repository's `docker-compose.yml`) | `http://127.0.0.1:9100` | blank or `us-east-1` | On | Tested. Console at `http://127.0.0.1:9101`. |
| AWS S3 (not tested) | `https://s3.<region>.amazonaws.com` | the bucket region, for example `ap-southeast-1` | Off | Block Public Access must allow a public bucket policy for the public-read action. |
| Cloudflare R2 (tested) | `https://<ACCOUNT_ID>.r2.cloudflarestorage.com` | `auto` | On | R2 does not support bucket policies, so the **Make public/ readable** button does not work, and you do not need it. See [Cloudflare R2](#cloudflare-r2). |
| Wasabi (not tested) | `https://s3.<region>.wasabisys.com` | the bucket region | On | Public access may need to be enabled on the account. |

### Cloudflare R2

On 16 December 2026 version 1.0.2 was tested inside EzyPlatform 1.6.3 with real
Cloudflare R2 (region `auto`, path-style): saving the settings, enabling the
plugin, uploading from the admin and from the website, viewing the image in a
browser, private media, switching a media between public and private, replacing
a file and deleting it (16 checks passed, 0 failed). The **Make public/
readable** button reported that R2 does not support it. The end-to-end script
against MinIO passed 64 of 64 checks. AWS S3 and Wasabi have not been tested.

Configuration:

- **Endpoint**: `https://<ACCOUNT_ID>.r2.cloudflarestorage.com`, replacing
  `<ACCOUNT_ID>` with your account ID.
- **Region**: `auto`. **Path-style access**: on.
- **Access key**: create an R2 API token scoped to the single bucket the plugin
  uses, with object read and write permission.

Public media on R2:

- R2 does not support bucket policies: it answers `501 NotImplemented` when the
  plugin reads the policy, and the plugin stops there without sending any policy
  write. The **Make public/ readable** button therefore does not work with R2.
  The page reports that the service does not support it and the anonymous read
  status is **Not readable**.
- You do not need to open anything to use R2. From version 1.0.2, when `public/`
  cannot be read without credentials, public media are still shown through
  signed links that expire. A CDN does not cache these links. Earlier versions
  could not show public media on a closed bucket such as R2.
- If you want direct, cacheable links, attach a custom domain or enable `r2.dev`
  on the bucket and enter that address in **Public or CDN base URL**. This is
  optional and has a catch, described next.
- A custom domain and `r2.dev` both open the whole bucket, not a folder. The plugin
  writes a probe object under `private/` and downloads it through the public URL;
  if that works the status is **Private media exposed** and the plugin cannot be
  enabled (the switch reports an error; once enabled, saving a connection change is
  also blocked). So with a custom domain or `r2.dev` that opens the whole bucket
  the plugin cannot be enabled. This is by design, because that setup would expose
  private, restricted and paid media.
- Use direct links on R2 only if Cloudflare lets anonymous visitors read
  `<prefix>/public/` and blocks `private/`. How to do that is outside the plugin
  and has not been tested in this project. Click **Check again**: the status must
  be **Readable**.

## Troubleshooting

| Symptom | Likely cause and fix |
|---|---|
| "Access denied" in Test connection | Wrong secret key or missing permissions. MinIO reports a wrong secret as access denied. Re-enter the secret and check the key's policy. |
| "Invalid access key or secret key" | The service rejected the keys. Re-enter both. |
| "Bucket not found" | Bucket name or region is wrong, or the bucket does not exist. The plugin does not create buckets. |
| "Cannot reach the endpoint" | Wrong host or port, firewall, or `http`/`https` mismatch. The endpoint must be reachable from the EzyPlatform server. |
| Anonymous read is "Not readable" | `public/` cannot be read without credentials. Public media still work through signed links (from version 1.0.2), but a CDN does not cache them. For direct, cacheable links use **Make public/ readable**, or change the policy in the provider console; with a CDN URL, also check the CDN origin. After a change, allow up to 5 minutes for the website to notice. |
| "Could not change the bucket policy" | The key lacks policy permissions, or the provider blocks public policies. Change the policy in the provider console. |
| Cannot enable | Save complete settings first, then fix the connection test. |
| Web upload rejected with `fileUpload: disabled` | Set `resources.upload.enable=true` in `web/settings/config.properties` and restart web. |
| Media return 404 right after enabling or disabling | Wait about 15 seconds for the platform to pick up the change. While disabled, media stored only on S3 return 404. |
| Migration shows "Missing local file" | The media row exists but its file is not in `upload/`. Nothing to copy; the media cannot be served either way. |
| A media that is no longer public returns 404 to its owner | Its objects could not be moved out of `public/` yet, usually because the storage is unreachable or slow. The admin log has an ERROR "can not move s3 objects of media" or a WARN that the move did not finish in time. The move is retried in the background (see **Background retries** on the settings page) and on requests at most every 30 seconds; fix the connection and wait. |
| Anonymous read is "Private media exposed" | `private/` is readable without credentials, usually because of a bucket-wide public policy or ACL, or "public bucket" switched on at the provider. Remove it, keep only the `S3StoragePublicRead` statement, and check again. The plugin cannot be enabled while this status shows. |
| **Background retries** stays above zero | The storage refuses moves or deletes. Look for ERROR lines from the `s3-storage-retry` thread in the admin log. Deleting an old object that is already gone counts as done. A media whose object is missing from the bucket keeps failing (with the growing delay) until the object is restored or the media is deleted. |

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
- A maximum upload size passed by a calling plugin: uploads always use the
  platform's upload size setting.

Known gaps:

- Changing `web_additional_public_media_statuses` does not move existing media.
  A media in a status that was removed from the list keeps its objects under
  `public/` until it is updated, downloaded by a viewer with permission, or
  replaced.
- Statuses that web plugins add at runtime are not seen by the admin server,
  and access rules that another plugin enforces without the owner-only or
  payment flags are not seen at all. Such media can be stored under the wrong
  folder.
- The admin and web servers lock a media only inside their own process. If both
  move the same media at the same instant, one set of copies can stay in the
  bucket without being tracked.
- Each view of a media on S3 costs three small database reads (object key,
  owner-only flag, payment flag).
