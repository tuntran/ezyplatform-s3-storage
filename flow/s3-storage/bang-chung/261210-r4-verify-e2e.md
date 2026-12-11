# Bằng chứng R4: verify và e2e (2026-12-10)

## mvn -B verify (ak host gate)
[INFO] You have 0 Checkstyle violations.
[INFO] Tests run: 178, Failures: 0, Errors: 0, Skipped: 0
[INFO] You have 0 Checkstyle violations.
[INFO] Tests run: 109, Failures: 0, Errors: 0, Skipped: 0
[INFO] You have 0 Checkstyle violations.
[INFO] Tests run: 1, Failures: 0, Errors: 0, Skipped: 0
[INFO] You have 0 Checkstyle violations.
[INFO] Reactor Summary for s3-storage 1.0.0:
[INFO] s3-storage ......................................... SUCCESS [  7.983 s]
[INFO] s3-storage-sdk ..................................... SUCCESS [ 41.306 s]
[INFO] s3-storage-admin-plugin ............................ SUCCESS [ 48.789 s]
[INFO] s3-storage-web-plugin .............................. SUCCESS [ 11.293 s]
[INFO] BUILD SUCCESS

## e2e-verify.sh (MinIO thật)
PASS  DM1.admin-upload                   status=200 keysMatchCore=true uploadFrom=ADMIN publicMedia=true fileSize=27782 id=3101
PASS  DM1.admin-object-in-s3             keyUnderPublic=true objectSize=27782
PASS  DM1.web-upload                     status=200 keysMatchCore=true uploadFrom=USER publicMedia=true fileSize=27782 id=3102
PASS  DM1.web-object-in-s3               keyUnderPublic=true objectSize=27782
PASS  DM1.no-new-local-files             newFilesUnderUpload=0
PASS  DM1.media-row-and-key-meta         ezy_medias row (upload_from|public|mime|size|status) and s3_storage_object_key equal the expected values for admin and web
PASS  DM2.admin-media.admin-redirect     status=302 location=http://127.0.0.1:9100/ezy-media/site/public/images/20261210161615793-79681698/401dcafd669ab2dad56f23fb546196980c34e2964695197f4bb25374c6ebd474.png cacheControl="public, no-cache"
PASS  DM2.admin-media.anonymous-redirect status=302 sameLocationAsAdmin=true cacheControl="public, no-cache"
PASS  DM2.admin-media.public-object      status=200 contentType=image/png cacheControl="public, max-age=31536000, immutable" bodyMatchesFixture=true
PASS  DM2.web-media.anonymous-redirect   status=302 sameLocationAsAdmin=n/a cacheControl="public, no-cache"
PASS  DM2.web-media.public-object        status=200 contentType=image/png cacheControl="public, max-age=31536000, immutable" bodyMatchesFixture=true
PASS  DM3.private-upload                 status=200 keysMatchCore=true uploadFrom=ADMIN publicMedia=false fileSize=27782 id=3103
PASS  DM3.owner-redirect                 status=302 location=http://127.0.0.1:9100/ezy-media/site/private/images/20261210161619050-c6793f9a/e1645df62aac517b66ae24ee8a3a4e2ab413d7ce0c15996f2dc4963abc8596c1.png?X-Amz-Signature=[redacted]&... cacheControl="private, no-store" keyUnderPrivate=true
PASS  DM3.presign-expiry-matches-setting X-Amz-Expires=600 settingPresignExpirySeconds=600
PASS  DM3.owner-signed-object            status=200 contentType=image/png cacheControl="private, max-age=0, no-store" bodyMatchesFixture=true
PASS  DM3.anonymous-denied               status=404
PASS  DM3.other-user-denied              bob status=404
PASS  DM3.raw-object-denied              unsigned object URL status=403
PASS  DM4.admin-public-to-private        put=204 redirect=302 newKeyUnder=private/ newObjectSize=27782 oldObjectGone=true
PASS  DM4.private-not-served-anonymously anonymous web GET after unpublic status=404
PASS  DM4.admin-private-to-public        put=204 redirect=302 newKeyUnder=public/ newObjectSize=27782 oldObjectGone=true
PASS  DM4.web-public-to-private          put=204 redirect=302 newKeyUnder=private/ newObjectSize=27782 oldObjectGone=true
PASS  DM4.web-private-to-public          put=204 redirect=302 newKeyUnder=public/ newObjectSize=27782 oldObjectGone=true
PASS  DM4.replace-changes-key            replace=200 sameName=true keyChanged=true oldObjectGone=true publicRedirect=302
PASS  DM4.replace-new-object-bytes       status=200 contentType=image/png cacheControl="public, max-age=31536000, immutable" bodyMatchesFixture=true
PASS  DM5.upload                         status=200 keysMatchCore=true uploadFrom=ADMIN publicMedia=true fileSize=27782 id=3104
PASS  DM5.delete-removes-object          delete1=204 statusAfterDelete1=REMOVED delete2=204 objectGone=true
PASS  DM5.delete-removes-row             ezy_medias rows=0, ezy_unique_data rows=0 for the media
PASS  ACC.upload                         status=200 keysMatchCore=true uploadFrom=ADMIN publicMedia=true fileSize=27782 id=3105
PASS  ACC.removed-moves-to-private       delete1=204 keyUnderPrivate=true oldPublicUrl=404 newKeyUnsigned=403
PASS  ACC.removed-served-signed-only     anonymous=404 admin=302 location=http://127.0.0.1:9100/ezy-media/site/private/images/20261210161624045-4cb08ee5/8b9522d30000d8c74a427c905a34712b011426c970bba56eddf18bd6e22d4432.png?X-Amz-Signature=[redacted]&... cacheControl="private, no-store"
PASS  ACC.restored-moves-to-public       restore=204 anonymous=302 keyUnderPublic=true privateObjectGone=true
PASS  ACC.restored-public-object         status=200 contentType=image/png cacheControl="public, max-age=31536000, immutable" bodyMatchesFixture=true
PASS  ACC.owner-only-moves-to-private    update=204 anonymous=404 keyUnderPrivate=true oldPublicObjectGone=true unsigned=403
PASS  ACC.owner-only-owner-signed        owner=302 location=http://127.0.0.1:9100/ezy-media/site/private/images/20261210161625020-eda43b20/8b9522d30000d8c74a427c905a34712b011426c970bba56eddf18bd6e22d4432.png?X-Amz-Signature=[redacted]&...
PASS  ACC.owner-only-cleared-moves-to-public update=204 keyUnderPublic=true
PASS  ACC.flag-without-event-fixed-on-download flag set in the database (no event): anonymous=404 owner=302 redirectKeyUnderPrivate=true storedKeyUnderPrivate=true oldPublicObjectGone=true
PASS  RETRY.upload                       status=200 keysMatchCore=true uploadFrom=ADMIN publicMedia=true fileSize=27782 id=3106
PASS  RETRY.failed-move-not-served       storage stopped: unpublic=204 pendingRows=1 keyStillPublic=true owner=404 anonymous=404 (no link while the object is under public/)
PASS  RETRY.pending-count-shown          GET /settings/pending=200 media objects failing=1 2 0
PASS  RETRY.retried-to-private           after restart: 41s keyUnderPrivate=true pendingRows=0 objectSize=27782 oldPublicUrl=404
PASS  RETRY.pending-count-cleared        GET /settings/pending=200 media objects failing=0 0 0
PASS  DM6.legacy-upload                  status=200 keysMatchCore=true uploadFrom=ADMIN publicMedia=true fileSize=27782 id=3107
PASS  DM6.legacy-stored-locally          localFileFound=true objectKeyMetaRows=0
PASS  DM6.fallback-read-admin            status=200 bodyMatchesLocalFile=true
PASS  DM6.fallback-read-anonymous        status=200 bodyMatchesLocalFile=true
PASS  DM6.migration-completed            start=200 state=COMPLETED total=35 processed=35 migrated=1 skipped=34 missing=0 failed=0
PASS  DM6.migrated-object-in-s3          admin status=302 keyUnderPublic=true objectSize=27782
PASS  DM6.migrated-object-bytes          status=200 contentType=image/png cacheControl="public, max-age=31536000, immutable" bodyMatchesFixture=true
PASS  DM6.local-file-unchanged           local file still present and sha256 unchanged
PASS  DM6.migration-rerun                start=200 state=COMPLETED total=35 processed=35 migrated=0 skipped=35 missing=0 failed=0
PASS  DM7.settings-fields                status=200 missingFields=none secretKeySet=true secretAbsentFromResponse=true
PASS  DM7.secret-encrypted-at-rest       secretRow=PASSWORD|1 (dataType|differsFromPlainAndNotContained) settingsJsonHasSecretField=false
PASS  DM7.test-connection                status=200 success=true reason=null
PASS  DM7.public-read-detected           status=200 publicReadStatus=READABLE
PASS  DM7.enable-blocked-when-private-exposed whole-bucket public policy: enable status=400 reason=privateExposed
PASS  DM7.save-blocked-when-enabled-and-private-exposed plugin active=true, whole-bucket public policy: save with changed prefix status=400 reason=privateExposed prefixUnchanged=yes
PASS  DM7.private-exposed-detected       whole-bucket public policy: publicReadStatus=PRIVATE_EXPOSED; policy restored=true publicReadStatus=READABLE
PASS  DM7.disable-switches-loader        status=200 active=false loaderIsPlugin=false
PASS  DM7.enable-switches-loader         status=200 active=true loaderIsPlugin=true
PASS  DM8.page-vi                        status=200 expectedTextFound=true missingKeyMarkers=0
PASS  DM8.form-fields-vi                 missingFields=none (endpoint, region, bucket, accessKey, secretKey as password input, pathStyle, prefix, presign expiry, public URL)
PASS  DM8.page-en                        status=200 expectedTextFound=true missingKeyMarkers=0
PASS  DM8.form-fields-en                 missingFields=none (endpoint, region, bucket, accessKey, secretKey as password input, pathStyle, prefix, presign expiry, public URL)
Result: 64 passed, 0 failed, 0 skipped
