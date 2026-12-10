package com.tuntran.ezyplatform.s3storage.model;

import com.tuntran.ezyplatform.s3storage.util.S3StorageObjectKeys;
import lombok.EqualsAndHashCode;
import lombok.Getter;

import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

import static com.tvd12.ezyfox.io.EzyStrings.isBlank;

@Getter
@EqualsAndHashCode
public class S3StorageMediaObject {

    private final String key;
    private final Map<String, String> extraKeys;
    private final int width;
    private final int height;

    public S3StorageMediaObject(String key) {
        this(key, Collections.emptyMap());
    }

    public S3StorageMediaObject(String key, Map<String, String> extraKeys) {
        this(key, extraKeys, 0, 0);
    }

    public S3StorageMediaObject(
        String key,
        Map<String, String> extraKeys,
        int width,
        int height
    ) {
        if (isBlank(key)) {
            throw new IllegalArgumentException("key must not be blank");
        }
        this.key = key;
        this.extraKeys = Collections.unmodifiableMap(
            new LinkedHashMap<>(extraKeys)
        );
        this.width = Math.max(width, 0);
        this.height = Math.max(height, 0);
    }

    public String getKeyByName(String name) {
        String extraKey = name == null ? null : extraKeys.get(name);
        return extraKey != null ? extraKey : key;
    }

    public Set<String> getAllKeys() {
        Set<String> answer = new LinkedHashSet<>();
        answer.add(key);
        answer.addAll(extraKeys.values());
        return answer;
    }

    public S3StorageMediaObject replace(
        S3StorageMediaObject newObject,
        String replacedFileName
    ) {
        Map<String, String> mergedExtraKeys = new LinkedHashMap<>(extraKeys);
        mergedExtraKeys.putAll(newObject.extraKeys);
        if (!isBlank(replacedFileName)) {
            mergedExtraKeys.put(replacedFileName, key);
        }
        return new S3StorageMediaObject(
            newObject.key,
            mergedExtraKeys,
            newObject.width,
            newObject.height
        );
    }

    public Set<String> getObsoleteKeys(S3StorageMediaObject newObject) {
        Set<String> answer = getAllKeys();
        answer.removeAll(newObject.getAllKeys());
        return answer;
    }

    public Map<String, String> getVisibilityMoves(
        String prefix,
        boolean publicMedia,
        Supplier<String> versionSupplier
    ) {
        Map<String, String> newVersionByOldVersion = new HashMap<>();
        Map<String, String> answer = new LinkedHashMap<>();
        for (String oldKey : getAllKeys()) {
            Boolean visibility = S3StorageObjectKeys.getVisibilityOrNull(prefix, oldKey);
            if (visibility == null || visibility == publicMedia) {
                continue;
            }
            String newVersion = newVersionByOldVersion.computeIfAbsent(
                S3StorageObjectKeys.getVersion(oldKey),
                it -> versionSupplier.get()
            );
            answer.put(
                oldKey,
                S3StorageObjectKeys.changeVisibility(prefix, oldKey, publicMedia, newVersion)
            );
        }
        return answer;
    }

    public S3StorageMediaObject renameKeys(Map<String, String> newKeyByOldKey) {
        Map<String, String> newExtraKeys = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : extraKeys.entrySet()) {
            newExtraKeys.put(
                entry.getKey(),
                newKeyByOldKey.getOrDefault(entry.getValue(), entry.getValue())
            );
        }
        return new S3StorageMediaObject(
            newKeyByOldKey.getOrDefault(key, key),
            newExtraKeys,
            width,
            height
        );
    }
}
