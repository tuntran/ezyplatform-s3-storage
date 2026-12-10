package com.tuntran.ezyplatform.s3storage.model;

import lombok.EqualsAndHashCode;
import lombok.Getter;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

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
}
