package com.tuntran.ezyplatform.s3storage.admin.service;

import com.tuntran.ezyplatform.s3storage.admin.model.S3StorageMigrationResult;
import com.tuntran.ezyplatform.s3storage.client.S3StorageException;
import com.tuntran.ezyplatform.s3storage.media.S3StorageMediaFiles;
import com.tuntran.ezyplatform.s3storage.model.S3StorageMediaObject;
import com.tvd12.ezyfox.bean.annotation.EzySingleton;
import com.tvd12.ezyfox.util.EzyLoggable;
import com.tvd12.ezyhttp.core.constant.ContentType;
import org.youngmonkeys.ezyplatform.admin.manager.AdminFileSystemManager;
import org.youngmonkeys.ezyplatform.admin.service.AdminDataMetaService;
import org.youngmonkeys.ezyplatform.admin.service.AdminMediaService;
import org.youngmonkeys.ezyplatform.model.MediaModel;

import java.io.File;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static com.tvd12.ezyfox.io.EzyStrings.isBlank;
import static com.tvd12.ezyfox.io.EzyStrings.isNotBlank;
import static org.youngmonkeys.ezyplatform.constant.CommonConstants.META_KEY_REPLACED_FILE_NAME;
import static org.youngmonkeys.ezyplatform.constant.CommonTableNames.TABLE_NAME_MEDIA;
import static org.youngmonkeys.ezyplatform.util.MediaTypes.getMediaFolder;

@EzySingleton
public class AdminS3StorageMediaMigrator extends EzyLoggable {

    public static final int MAX_REPLACED_FILES = 1000;
    public static final long LOCK_TIMEOUT_MILLIS = 10000L;

    private final AdminS3StorageMediaObjectService mediaObjectService;
    private final AdminS3StorageMediaVisibilityService mediaVisibilityService;
    private final AdminS3StorageMediaAccess mediaAccess;
    private final AdminMediaService mediaService;
    private final AdminDataMetaService dataMetaService;
    private final AdminFileSystemManager fileSystemManager;
    private final S3StorageMediaFiles mediaFiles;

    public AdminS3StorageMediaMigrator(
        AdminS3StorageSettingService s3StorageSettingService,
        AdminS3StorageMediaObjectService mediaObjectService,
        AdminS3StorageMediaVisibilityService mediaVisibilityService,
        AdminS3StorageMediaAccess mediaAccess,
        AdminMediaService mediaService,
        AdminDataMetaService dataMetaService,
        AdminFileSystemManager fileSystemManager
    ) {
        this.mediaObjectService = mediaObjectService;
        this.mediaVisibilityService = mediaVisibilityService;
        this.mediaAccess = mediaAccess;
        this.mediaService = mediaService;
        this.dataMetaService = dataMetaService;
        this.fileSystemManager = fileSystemManager;
        this.mediaFiles = new S3StorageMediaFiles(
            s3StorageSettingService::getClient,
            keys -> mediaVisibilityService.trackStaleObjects(0L, keys)
        );
    }

    public S3StorageMigrationResult migrate(MediaModel media) {
        long mediaId = media.getId();
        if (isNotBlank(media.getUrl())) {
            return S3StorageMigrationResult.SKIPPED;
        }
        if (mediaObjectService.getMediaObject(mediaId) != null) {
            return S3StorageMigrationResult.SKIPPED;
        }
        String mediaName = media.getName();
        if (!isValidFileName(mediaName)) {
            throw new S3StorageException("invalid media file name");
        }
        String mediaFolder = getMediaFolder(media.getTypeText());
        File mediaFile = fileSystemManager.getMediaFilePath(mediaFolder, mediaName);
        if (!mediaFile.isFile()) {
            return S3StorageMigrationResult.MISSING;
        }
        String mimeType = getMimeType(media);
        S3StorageMediaObject mediaObject = mediaFiles.storeLocalFiles(
            media.getType(),
            mediaFolder,
            mediaAccess.isAnonymouslyReadable(media),
            mediaFile,
            mimeType,
            getExtraFileMimeTypes(media, mediaFolder, mimeType)
        );
        try {
            return mediaVisibilityService.tryWithMediaLock(
                mediaId,
                LOCK_TIMEOUT_MILLIS,
                () -> saveMigratedObject(mediaId, mediaObject)
            );
        } catch (RuntimeException e) {
            mediaVisibilityService.removeUnreferencedObjectsOrTrack(
                mediaId,
                mediaObject.getAllKeys()
            );
            throw e;
        }
    }

    private S3StorageMigrationResult saveMigratedObject(
        long mediaId,
        S3StorageMediaObject mediaObject
    ) {
        if (mediaObjectService.getMediaObject(mediaId) != null
            || mediaService.getMediaById(mediaId) == null
        ) {
            mediaVisibilityService.removeObjectsOrTrack(mediaId, mediaObject.getAllKeys());
            return S3StorageMigrationResult.SKIPPED;
        }
        mediaObjectService.saveMediaObject(mediaId, mediaObject);
        mediaVisibilityService.syncVisibilityQuietly(mediaId);
        return S3StorageMigrationResult.MIGRATED;
    }

    private Map<File, String> getExtraFileMimeTypes(
        MediaModel media,
        String mediaFolder,
        String mimeType
    ) {
        long mediaId = media.getId();
        Set<String> fileNames = new LinkedHashSet<>();
        String originalSizeFileName = mediaService.getOriginalSizeFileNameByMediaId(mediaId);
        if (isNotBlank(originalSizeFileName)) {
            fileNames.add(originalSizeFileName);
        }
        fileNames.addAll(
            dataMetaService.getMetaValuesByDataIdAndMetaKey(
                TABLE_NAME_MEDIA,
                mediaId,
                META_KEY_REPLACED_FILE_NAME,
                MAX_REPLACED_FILES
            )
        );
        fileNames.remove(media.getName());
        String mediaExtension = getExtension(media.getName());
        Map<File, String> answer = new LinkedHashMap<>();
        for (String fileName : fileNames) {
            if (!isValidFileName(fileName)) {
                continue;
            }
            File file = fileSystemManager.getMediaFilePath(mediaFolder, fileName);
            if (!file.isFile()) {
                continue;
            }
            String extension = getExtension(fileName);
            answer.put(
                file,
                extension.equals(mediaExtension)
                    ? mimeType
                    : ContentType.ofExtension(extension).getValue()
            );
        }
        return answer;
    }

    private static String getMimeType(MediaModel media) {
        String mimeType = media.getMimeType();
        return isBlank(mimeType)
            ? ContentType.ofExtension(getExtension(media.getName())).getValue()
            : mimeType;
    }

    public static String getExtension(String fileName) {
        int index = fileName.lastIndexOf('.');
        return index < 0
            ? ""
            : fileName.substring(index + 1).toLowerCase(Locale.ROOT);
    }

    public static boolean isValidFileName(String fileName) {
        return isNotBlank(fileName)
            && !fileName.contains("/")
            && !fileName.contains("\\")
            && !".".equals(fileName.trim())
            && !"..".equals(fileName.trim());
    }
}
