package com.tuntran.ezyplatform.s3storage.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tuntran.ezyplatform.s3storage.client.S3StorageException;
import com.tuntran.ezyplatform.s3storage.model.S3StorageMediaObject;
import com.tvd12.ezyfox.util.EzyLoggable;
import org.youngmonkeys.ezyplatform.entity.UniqueData;
import org.youngmonkeys.ezyplatform.model.UniqueDataModel;
import org.youngmonkeys.ezyplatform.repo.UniqueDataRepository;
import org.youngmonkeys.ezyplatform.service.UniqueDataService;

import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

import static com.tuntran.ezyplatform.s3storage.constant.S3StorageConstants.MAX_OBJECT_KEY_LENGTH;
import static com.tuntran.ezyplatform.s3storage.constant.S3StorageConstants.META_KEY_OBJECT_KEY;
import static com.tvd12.ezyfox.io.EzyStrings.isBlank;
import static org.youngmonkeys.ezyplatform.constant.CommonTableNames.TABLE_NAME_MEDIA;

public class S3StorageMediaObjectService extends EzyLoggable {

    public static final String FIELD_EXTRA_KEYS = "extraKeys";

    private final UniqueDataService uniqueDataService;
    private final UniqueDataRepository uniqueDataRepository;
    private final ObjectMapper objectMapper;

    public S3StorageMediaObjectService(
        UniqueDataService uniqueDataService,
        UniqueDataRepository uniqueDataRepository,
        ObjectMapper objectMapper
    ) {
        this.uniqueDataService = uniqueDataService;
        this.uniqueDataRepository = uniqueDataRepository;
        this.objectMapper = objectMapper;
    }

    public S3StorageMediaObject getMediaObject(long mediaId) {
        UniqueDataModel data = uniqueDataService
            .getUniqueDataByDataTypeAndDataIdAndUniqueKey(
                TABLE_NAME_MEDIA,
                mediaId,
                META_KEY_OBJECT_KEY
            );
        if (data == null || isBlank(data.getTextValue())) {
            return null;
        }
        return new S3StorageMediaObject(
            data.getTextValue(),
            readExtraKeys(mediaId, data.getMetadata())
        );
    }

    public void saveMediaObject(long mediaId, S3StorageMediaObject mediaObject) {
        validateKeyLength(mediaObject.getKey());
        uniqueDataService.saveDataMeta(
            UniqueDataModel.builder()
                .dataType(TABLE_NAME_MEDIA)
                .dataId(mediaId)
                .uniqueKey(META_KEY_OBJECT_KEY)
                .textValue(mediaObject.getKey())
                .metadata(writeExtraKeys(mediaObject.getExtraKeys()))
                .build()
        );
    }

    public void deleteMediaObject(long mediaId) {
        UniqueData entity = uniqueDataRepository.findByDataTypeAndDataIdAndUniqueKey(
            TABLE_NAME_MEDIA,
            mediaId,
            META_KEY_OBJECT_KEY
        );
        if (entity != null) {
            uniqueDataRepository.delete(entity.getId());
        }
    }

    public static void validateKeyLength(String key) {
        if (key.length() > MAX_OBJECT_KEY_LENGTH) {
            throw new S3StorageException(
                "object key is longer than " + MAX_OBJECT_KEY_LENGTH + " characters: " + key
            );
        }
    }

    private String writeExtraKeys(Map<String, String> extraKeys) {
        if (extraKeys.isEmpty()) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(
                Collections.singletonMap(FIELD_EXTRA_KEYS, extraKeys)
            );
        } catch (JsonProcessingException e) {
            throw new S3StorageException("can not write media object metadata", e);
        }
    }

    private Map<String, String> readExtraKeys(long mediaId, String metadata) {
        Map<String, String> answer = new LinkedHashMap<>();
        if (isBlank(metadata)) {
            return answer;
        }
        try {
            JsonNode extraKeys = objectMapper.readTree(metadata).path(FIELD_EXTRA_KEYS);
            Iterator<Map.Entry<String, JsonNode>> fields = extraKeys.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> field = fields.next();
                if (field.getValue().isTextual() && !isBlank(field.getValue().asText())) {
                    answer.put(field.getKey(), field.getValue().asText());
                }
            }
        } catch (JsonProcessingException e) {
            logger.warn("invalid s3 storage metadata of media: {}", mediaId, e);
        }
        return answer;
    }
}
