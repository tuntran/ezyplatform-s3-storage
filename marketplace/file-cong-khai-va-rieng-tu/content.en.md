S3 Storage decides for each media file whether it lives in the public or the private folder of the bucket, based on the media's own settings in EzyPlatform. This guide explains that rule, how to prepare the public folder, and what happens when you change a media's visibility, replace it or delete it.

# Two folders in the bucket

Each file is stored under `<prefix>/<public|private>/<folder>/<version>/<name>`. `<version>` is a new value on every upload, replace and visibility change, so browsers and CDNs never show a stale cached copy.

- The **`public/`** folder holds media that the website shows to an anonymous visitor: media that is public (the "not public" box is not ticked), has a status the website shows publicly (`ADDED`, plus any status you add in the setting `web_additional_public_media_statuses`), is not limited to its owner and does not require payment. Anyone who knows the address can read it.
- The **`private/`** folder holds every other media: private, removed, archived, protected, limited to their owner or paid.

Media URLs on your site stay the same: `/api/v1/media/<name>`. That address redirects (302) to the file:

| Media | Result |
|---|---|
| Public media stored under `public/`, and `public/` is readable without credentials | Redirect to the public or CDN address of the file. |
| Public media stored under `public/`, but `public/` is not readable without credentials (from version 1.0.2) | Redirect to a signed link. It is sent as `private, no-store`, so a CDN does not cache it. |
| Any other media, viewer has permission | Redirect to a signed link valid for the **Signed link expiry** you set. |
| Viewer has no permission | 404 (the platform checks permission first). |

Opening a private file without the signature is refused by the storage service.

# Prepare the public/ folder

When `<prefix>/public/` is readable without signing in, public files are served by direct links that browsers and CDNs can cache. From version 1.0.2, when it is not readable (for example on Cloudflare R2), public files are still shown through signed links that expire and are not cached by a CDN; versions before 1.0.2 could not show them. So you only need to open `public/` if you want direct, cacheable links. The **Public access** card shows this folder and the **Anonymous read** status. The website runs the check on a background thread and remembers a definite result for 5 minutes (if a check cannot reach a conclusion it retries after 1 minute and keeps the old result meanwhile); until there is a result, it uses direct links when a Public base URL is set and signed links otherwise. After you change access in your provider's console the website can take up to 5 minutes to switch.

![Public access card (Vietnamese interface)](media/s3-storage-public-readable.png)

- **Readable**: the plugin wrote a probe object under `public/`, downloaded it without credentials and got the same content back, then deleted the probe.
- **Private media exposed** (red): the `private/` folder can also be read without credentials, usually because of a bucket-wide public policy or ACL, or a CDN origin that signs every request. Then private, restricted and paid media can be read by anyone who knows a path. Remove that rule in your provider's console and click **Check again**. While this status shows, you cannot turn the plugin on, and you cannot save settings changes that would expose `private/`.
- **Not readable**: the anonymous download failed or returned other content. Public media still work through signed links.
- **Unknown**: the check could not run, for example because the settings are incomplete or the endpoint is unreachable.

The status uses the saved settings, so click **Check again** after changing them.

If the status is **Not readable** and you want direct links, click **Make public/ readable** and confirm. The plugin adds a single statement with `Sid` `S3StoragePublicRead` to the bucket policy, allowing everyone to read (`s3:GetObject`) exactly `<bucket>/<prefix>/public/*`. Every other statement of the policy is kept, running it again replaces only this statement, and `private/` and the rest of the bucket stay protected.

![Confirmation dialog (Vietnamese interface)](media/s3-storage-make-public-confirm.png)

If your provider has no bucket policies or blocks public policies (for example Block Public Access on Amazon S3), you can make `<prefix>/public/` readable in the provider's console instead, or serve it through a CDN; otherwise nothing is needed, public media use signed links.

# Changing visibility

When a media changes between anonymously readable and not, the plugin moves its files to the other folder under a new version and then deletes the old files. This happens when you:

- switch a media between public and not public (the "not public" box in the media details, or the public/unpublic actions in the admin and web);
- save the media details, which includes "access to owner only" and "payment required";
- delete it the first time (marks it removed) or restore it;
- replace its file.

When a media stops being anonymously readable and the move succeeds, its old public address stops working as soon as the old file is deleted.

If a move fails (for example the storage is down), the platform still saves your change and the files stay where they were. The plugin records the work and the admin server retries every minute, waiting longer between attempts for work that keeps failing. Meanwhile the file is still readable at its old public address, while viewers with permission get a 404 instead of a link, because the file is still under `public/`. The **Background retries** card on the settings page shows how many media and old objects are waiting; click **Refresh** to update it. The admin server must be running for retries to happen.

# Replace and delete

- **Replace**: the media keeps its name but the new file is stored under a new path, and the old file is deleted unless you turned on the platform setting to keep replaced media.
- **First delete**: the media is only marked as removed and its files are kept. Files of a public media move to `private/`, so the public address stops working. Restoring moves them back.
- **Permanent delete** (when the platform allows it): removes the media and all its files from S3. If S3 refuses to delete a file, the plugin keeps the paths and retries every minute until every file is gone.
- Media deleted while S3 Storage is turned off are handled by the storage active at that time, so their files stay in the bucket.
