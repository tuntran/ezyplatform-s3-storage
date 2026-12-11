package com.tuntran.ezyplatform.s3storage.media;

import com.tuntran.ezyplatform.s3storage.client.S3StorageClient;
import com.tuntran.ezyplatform.s3storage.client.S3StorageException;
import com.tuntran.ezyplatform.s3storage.model.S3StorageMediaObject;
import com.tuntran.ezyplatform.s3storage.service.S3StorageMediaObjectService;
import com.tuntran.ezyplatform.s3storage.util.S3StorageObjectKeys;
import com.tvd12.ezyfox.util.EzyLoggable;
import org.youngmonkeys.ezyplatform.data.FileMetadata;
import org.youngmonkeys.ezyplatform.data.ImageSize;
import org.youngmonkeys.ezyplatform.data.MediaFileSizeReductionResult;
import org.youngmonkeys.ezyplatform.entity.MediaType;
import org.youngmonkeys.ezyplatform.io.ImageProxy;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;

import static com.tuntran.ezyplatform.s3storage.constant.S3StorageConstants.TEMP_FOLDER_NAME;
import static com.tuntran.ezyplatform.s3storage.util.S3StorageCacheControls.objectCacheControl;
import static com.tvd12.ezyfox.io.EzyStrings.isBlank;

public class S3StorageMediaFiles extends EzyLoggable {

    public static final String TEMP_UPLOAD_FOLDER_PREFIX = "upload-";

    private final Supplier<S3StorageClient> clientSupplier;
    private final File tempRoot;
    private final Consumer<Collection<String>> failedRemovalHandler;

    public S3StorageMediaFiles(Supplier<S3StorageClient> clientSupplier) {
        this(
            clientSupplier,
            new File(System.getProperty("java.io.tmpdir"), TEMP_FOLDER_NAME)
        );
    }

    public S3StorageMediaFiles(
        Supplier<S3StorageClient> clientSupplier,
        File tempRoot
    ) {
        this(clientSupplier, tempRoot, keys -> { });
    }

    public S3StorageMediaFiles(
        Supplier<S3StorageClient> clientSupplier,
        Consumer<Collection<String>> failedRemovalHandler
    ) {
        this(
            clientSupplier,
            new File(System.getProperty("java.io.tmpdir"), TEMP_FOLDER_NAME),
            failedRemovalHandler
        );
    }

    public S3StorageMediaFiles(
        Supplier<S3StorageClient> clientSupplier,
        File tempRoot,
        Consumer<Collection<String>> failedRemovalHandler
    ) {
        this.clientSupplier = clientSupplier;
        this.tempRoot = tempRoot;
        this.failedRemovalHandler = failedRemovalHandler;
    }

    public File newTempFile(String fileName) {
        if (isBlank(fileName)
            || fileName.contains("/")
            || fileName.contains("\\")
            || ".".equals(fileName)
            || "..".equals(fileName)
        ) {
            throw new S3StorageException("invalid media file name: " + fileName);
        }
        try {
            Path root = Files.createDirectories(tempRoot.toPath());
            Path folder = Files.createTempDirectory(root, TEMP_UPLOAD_FOLDER_PREFIX);
            return folder.resolve(fileName).toFile();
        } catch (IOException e) {
            throw new S3StorageException("can not create temp upload folder", e);
        }
    }

    public void deleteTempFolder(File tempFile) {
        File folder = tempFile.getAbsoluteFile().getParentFile();
        if (folder == null
            || !tempRoot.getAbsoluteFile().equals(folder.getParentFile())
        ) {
            return;
        }
        File[] files = folder.listFiles();
        if (files != null) {
            for (File file : files) {
                deleteQuietly(file);
            }
        }
        deleteQuietly(folder);
    }

    public S3StorageStoredMediaFile store(
        File tempFile,
        String fileName,
        FileMetadata fileMetadata,
        MediaFileSizeReductionResult reduceResult,
        boolean publicMedia
    ) {
        File folder = tempFile.getParentFile();
        String storedFileName = reduceResult.getNewFileNameOrDefault(fileName);
        File storedFile = isBlank(reduceResult.getNewFileName())
            ? tempFile
            : new File(folder, storedFileName);
        String mimeType = reduceResult.getNewFileMimeTypeOrDefault(
            fileMetadata.getMimeType()
        );
        S3StorageClient client = clientSupplier.get();
        String version = S3StorageObjectKeys.newVersion();
        String mediaFolder = fileMetadata.getMediaFolder();
        String key = S3StorageObjectKeys.buildObjectKey(
            client.getPrefix(),
            publicMedia,
            mediaFolder,
            version,
            storedFileName
        );
        S3StorageMediaObjectService.validateKeyLength(key);
        String cacheControl = objectCacheControl(publicMedia);
        Map<String, String> extraKeys = new LinkedHashMap<>();
        File originalSizeFile = getOriginalSizeFile(folder, reduceResult);
        List<String> attemptedKeys = new ArrayList<>();
        try {
            attemptedKeys.add(key);
            client.putObject(storedFile, key, mimeType, cacheControl);
            if (originalSizeFile != null) {
                String originalSizeKey = S3StorageObjectKeys.buildObjectKey(
                    client.getPrefix(),
                    publicMedia,
                    mediaFolder,
                    version,
                    originalSizeFile.getName()
                );
                attemptedKeys.add(originalSizeKey);
                client.putObject(
                    originalSizeFile,
                    originalSizeKey,
                    fileMetadata.getMimeType(),
                    cacheControl
                );
                extraKeys.put(originalSizeFile.getName(), originalSizeKey);
            }
        } catch (RuntimeException e) {
            rollback(client, attemptedKeys);
            throw e;
        }
        ImageSize imageSize = readImageSize(fileMetadata.getMediaType(), storedFile);
        return new S3StorageStoredMediaFile(
            storedFile,
            storedFileName,
            mimeType,
            reduceResult.getNewFileSizeOrDefault(storedFile.length()),
            key,
            extraKeys,
            imageSize.getWidth(),
            imageSize.getHeight()
        );
    }

    public S3StorageMediaObject storeLocalFiles(
        MediaType mediaType,
        String mediaFolder,
        boolean publicMedia,
        File mediaFile,
        String mimeType,
        Map<File, String> extraFileMimeTypes
    ) {
        S3StorageClient client = clientSupplier.get();
        String version = S3StorageObjectKeys.newVersion();
        String cacheControl = objectCacheControl(publicMedia);
        String key = buildLocalFileKey(client, publicMedia, mediaFolder, version, mediaFile);
        Map<String, String> extraKeys = new LinkedHashMap<>();
        for (File extraFile : extraFileMimeTypes.keySet()) {
            extraKeys.put(
                extraFile.getName(),
                buildLocalFileKey(client, publicMedia, mediaFolder, version, extraFile)
            );
        }
        List<String> attemptedKeys = new ArrayList<>();
        try {
            attemptedKeys.add(key);
            client.putObject(mediaFile, key, mimeType, cacheControl);
            for (Map.Entry<File, String> entry : extraFileMimeTypes.entrySet()) {
                String extraKey = extraKeys.get(entry.getKey().getName());
                attemptedKeys.add(extraKey);
                client.putObject(entry.getKey(), extraKey, entry.getValue(), cacheControl);
            }
        } catch (RuntimeException e) {
            rollback(client, attemptedKeys);
            throw e;
        }
        ImageSize imageSize = readImageSizeOrZero(mediaType, mediaFile);
        return new S3StorageMediaObject(
            key,
            extraKeys,
            imageSize.getWidth(),
            imageSize.getHeight()
        );
    }

    private static String buildLocalFileKey(
        S3StorageClient client,
        boolean publicMedia,
        String mediaFolder,
        String version,
        File file
    ) {
        String key = S3StorageObjectKeys.buildObjectKey(
            client.getPrefix(),
            publicMedia,
            mediaFolder,
            version,
            file.getName()
        );
        S3StorageMediaObjectService.validateKeyLength(key);
        return key;
    }

    private ImageSize readImageSizeOrZero(MediaType mediaType, File file) {
        try {
            ImageSize imageSize = readImageSize(mediaType, file);
            return imageSize == null ? ImageSize.ZERO : imageSize;
        } catch (RuntimeException e) {
            logger.info("can not read image size of: {}", file.getName(), e);
            return ImageSize.ZERO;
        }
    }

    public boolean removeObjects(Collection<String> keys) {
        return removeObjectsAndGetFailedKeys(keys).isEmpty();
    }

    public Set<String> removeObjectsAndGetFailedKeys(Collection<String> keys) {
        Set<String> failedKeys = new LinkedHashSet<>();
        if (keys.isEmpty()) {
            return failedKeys;
        }
        S3StorageClient client;
        try {
            client = clientSupplier.get();
        } catch (RuntimeException e) {
            logger.warn("can not remove s3 objects: {}", keys, e);
            failedKeys.addAll(keys);
            return failedKeys;
        }
        for (String key : keys) {
            if (!removeObjectQuietly(client, key)) {
                failedKeys.add(key);
            }
        }
        return failedKeys;
    }

    private void rollback(S3StorageClient client, Collection<String> keys) {
        Set<String> failedKeys = new LinkedHashSet<>();
        for (String key : keys) {
            if (!removeObjectQuietly(client, key)) {
                failedKeys.add(key);
            }
        }
        if (!failedKeys.isEmpty()) {
            failedRemovalHandler.accept(failedKeys);
        }
    }

    private boolean removeObjectQuietly(S3StorageClient client, String key) {
        try {
            client.removeObject(key);
            return true;
        } catch (RuntimeException e) {
            logger.warn("can not remove s3 object: {}", key, e);
            return false;
        }
    }

    public static ImageSize readImageSize(MediaType mediaType, File file) {
        if (mediaType != MediaType.IMAGE && mediaType != MediaType.AVATAR) {
            return ImageSize.ZERO;
        }
        return ImageProxy.getImageSize(file);
    }

    private static File getOriginalSizeFile(
        File folder,
        MediaFileSizeReductionResult reduceResult
    ) {
        String originalSizeFileName = reduceResult.getOriginalSizeFileName();
        if (!reduceResult.isReduced() || isBlank(originalSizeFileName)) {
            return null;
        }
        File file = new File(folder, originalSizeFileName);
        return file.isFile() ? file : null;
    }

    private void deleteQuietly(File file) {
        try {
            Files.deleteIfExists(file.toPath());
        } catch (IOException e) {
            logger.info("can not delete temp file: {}", file, e);
        }
    }
}
