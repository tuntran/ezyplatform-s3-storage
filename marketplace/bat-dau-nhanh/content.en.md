S3 Storage moves the media files of your EzyPlatform site (images and files uploaded in the admin and on the website) to Amazon S3 or an S3-compatible service such as MinIO or Wasabi. Media URLs on your site stay the same, so you do not have to edit any post or page. This guide takes you from installing the plugin to the first file stored on S3.

# What you need

Before opening the settings page, prepare three things on the storage service side and one on the EzyPlatform side.

- A **bucket** that already exists. The plugin never creates buckets.
- An **access key** and **secret key** for the service. The key needs permission to check the bucket, and to put, copy, read the metadata of and delete objects. To use the **Make public/ readable** button (see "Public and private files"), the key also needs permission to read and write the bucket policy.
- The **endpoint** URL of the service, for example `https://s3.ap-southeast-1.amazonaws.com`. Each service has its own value, see "Connect MinIO, AWS S3 and Wasabi".
- An admin account with the `settings_management` permission.

# Install the plugin

The plugin has two parts: the admin plugin (settings page, file migration) and the web plugin (serves media and receives uploads on the public site). Install both from the marketplace into EzyPlatform and restart admin and web. The **S3 Storage > Settings** menu then appears in the admin.

# Enter the connection details

Open **S3 Storage > Settings**, fill in the **Connection** card and click **Save**. Nothing is used until you save. Saved values reach admin and web within a few seconds, with no restart.

![S3 Storage settings page](media/s3-storage-settings-en.png)

What each field means:

| Field | What to enter |
|---|---|
| **Endpoint** (required) | URL of the S3 service with no path, for example `https://s3.us-east-1.amazonaws.com` or `http://127.0.0.1:9100`. |
| **Region** | Optional, for example `us-east-1`. Leave blank when the service does not use regions. |
| **Bucket** (required) | Bucket name, 3 to 63 characters: lowercase letters, digits, dots and hyphens, starting and ending with a letter or digit. |
| **Access key** (required) | No spaces. |
| **Secret key** (required) | Stored encrypted and never shown again: the field is always empty and a **Saved** badge shows that a key is stored. Leave it blank when editing other fields to keep the saved key. |
| **Path-style access** | On by default. See "Connect MinIO, AWS S3 and Wasabi". |
| **Prefix** | Optional folder inside the bucket, for example `media` or `site/media`. Letters, digits, `.`, `_`, `-` and `/`, up to 200 characters. A leading or trailing `/` is removed. |
| **Signed link expiry (seconds)** | How long a link to a private file stays valid, from 60 to 604800 seconds (7 days). |
| **Public or CDN base URL** | Optional. Leave blank to link public files straight to the endpoint and bucket. |

Choose the bucket, endpoint and prefix before you upload media. The plugin always reads from the bucket in the current settings, so switching to another bucket or endpoint later makes media already on S3 unreachable until you copy the objects to the new location yourself.

# Test the connection

Click **Test connection**. The test uses the values currently in the form, including unsaved changes. It checks that the bucket exists, then writes and deletes a small probe object under your prefix. On success you see **Connection successful**.

![Connection test succeeded (Vietnamese interface)](media/s3-storage-test-connection.png)

On failure the message names the cause: invalid keys, access denied, bucket not found, endpoint unreachable, invalid settings or not supported by the service. See "Limits and troubleshooting".

# Turn S3 Storage on

The **Use S3 Storage for media** switch at the top of the page decides where new media go. You can turn it on only after you saved the endpoint, bucket, access key and secret key and the connection test passes.

- When on, new uploads (from the admin media library and from the website) go straight to S3 and no file is left in the `upload/` folder.
- When off, the plugin restores the storage that was active before, or the local disk when there was none. New uploads go to the disk again, and media that exist only on S3 are not served (404) until you turn it on again.
- The platform picks up the change within about 15 seconds, so right after switching some requests may still use the previous storage.

Media that existed before you turned it on are not on S3 yet but keep being served from the `upload/` folder as before, including their `original_*` and `replaced_*` files. Turning the plugin on breaks nothing, and you can move them to S3 when convenient.

# Migrate local files to S3

The **Migrate local files** card has a **Migrate local files to S3** button that copies existing media to S3 in the background.

1. Turn S3 Storage on first, so files uploaded during the migration also go to S3. The page warns you when it is off.
2. Click **Migrate local files to S3** and confirm.
3. Watch the progress: processed out of total, migrated, skipped, missing local file, failed, and recent errors. You can leave the page, the migration keeps running in the admin server.

The migration:

- Goes through every media (all statuses) and uploads the main file plus its remaining local `original_*` and `replaced_*` files, with the same path layout and public/private choice as new uploads.
- Skips media already on S3 and link media added from a URL. It reports **Missing local file** when the file is not in `upload/`.
- Never deletes or changes local files. Migrated media keep their local copy as it was at migration time.
- Can be stopped with **Stop** and run again at any time; each run skips what is already on S3. If the admin server restarts during a run, the page shows that the previous run was interrupted and you start it again to continue.
- Needs complete settings and a passing connection test to start, and only one migration runs at a time.

Uploading from the public website also needs two things outside this plugin: a theme or plugin that exposes the web upload API (for example the media upload of the account plugin), and the line `resources.upload.enable=true` in `web/settings/config.properties` of your EzyPlatform install. Without it, uploads are rejected with `{"fileUpload":"disabled"}`.
