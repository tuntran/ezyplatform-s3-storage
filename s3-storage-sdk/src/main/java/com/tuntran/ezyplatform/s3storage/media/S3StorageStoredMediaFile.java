package com.tuntran.ezyplatform.s3storage.media;

import com.tuntran.ezyplatform.s3storage.model.S3StorageMediaObject;
import lombok.Getter;

import java.io.File;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

@Getter
public class S3StorageStoredMediaFile {

    private final File file;
    private final String fileName;
    private final String mimeType;
    private final long fileSize;
    private final String key;
    private final Map<String, String> extraKeys;
    private final int width;
    private final int height;

    public S3StorageStoredMediaFile(
        File file,
        String fileName,
        String mimeType,
        long fileSize,
        String key,
        Map<String, String> extraKeys
    ) {
        this(file, fileName, mimeType, fileSize, key, extraKeys, 0, 0);
    }

    public S3StorageStoredMediaFile(
        File file,
        String fileName,
        String mimeType,
        long fileSize,
        String key,
        Map<String, String> extraKeys,
        int width,
        int height
    ) {
        this.file = file;
        this.fileName = fileName;
        this.mimeType = mimeType;
        this.fileSize = fileSize;
        this.key = key;
        this.extraKeys = Collections.unmodifiableMap(new LinkedHashMap<>(extraKeys));
        this.width = width;
        this.height = height;
    }

    public S3StorageMediaObject toMediaObject() {
        return new S3StorageMediaObject(key, extraKeys, width, height);
    }
}
