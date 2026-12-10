package com.tuntran.ezyplatform.s3storage.service;

import com.tvd12.ezyfox.util.EzyLoggable;
import org.youngmonkeys.ezyplatform.entity.UniqueData;
import org.youngmonkeys.ezyplatform.model.UniqueDataModel;
import org.youngmonkeys.ezyplatform.repo.UniqueDataRepository;
import org.youngmonkeys.ezyplatform.service.UniqueDataService;

import java.math.BigInteger;
import java.util.List;
import java.util.function.LongSupplier;
import java.util.stream.Collectors;

import static com.tuntran.ezyplatform.s3storage.constant.S3StorageConstants.DATA_TYPE_PENDING_MEDIA;
import static com.tuntran.ezyplatform.s3storage.constant.S3StorageConstants.UNIQUE_KEY_PENDING;

public class S3StorageMediaPendingService extends EzyLoggable {

    public static final String FIELD_DATA_TYPE = "dataType";

    private final UniqueDataService uniqueDataService;
    private final UniqueDataRepository uniqueDataRepository;
    private final LongSupplier clock;

    public S3StorageMediaPendingService(
        UniqueDataService uniqueDataService,
        UniqueDataRepository uniqueDataRepository
    ) {
        this(uniqueDataService, uniqueDataRepository, System::currentTimeMillis);
    }

    public S3StorageMediaPendingService(
        UniqueDataService uniqueDataService,
        UniqueDataRepository uniqueDataRepository,
        LongSupplier clock
    ) {
        this.uniqueDataService = uniqueDataService;
        this.uniqueDataRepository = uniqueDataRepository;
        this.clock = clock;
    }

    public boolean markPending(long mediaId) {
        try {
            uniqueDataService.saveDataMeta(
                UniqueDataModel.builder()
                    .dataType(DATA_TYPE_PENDING_MEDIA)
                    .dataId(mediaId)
                    .uniqueKey(UNIQUE_KEY_PENDING)
                    .numberValue(BigInteger.valueOf(clock.getAsLong()))
                    .build()
            );
            return true;
        } catch (RuntimeException e) {
            if (isPending(mediaId)) {
                return true;
            }
            logger.error("can not record pending s3 work of media: {}", mediaId, e);
            return false;
        }
    }

    public boolean isPending(long mediaId) {
        return findEntity(mediaId) != null;
    }

    public void removePendingMarkedBefore(long mediaId, long time) {
        UniqueData entity = findEntity(mediaId);
        if (entity == null) {
            return;
        }
        BigInteger markedAt = entity.getNumberValue();
        if (markedAt == null || markedAt.longValue() < time) {
            uniqueDataRepository.delete(entity.getId());
        }
    }

    public long now() {
        return clock.getAsLong();
    }

    public List<Long> getPendingMediaIds(int limit) {
        return uniqueDataRepository
            .findListByField(FIELD_DATA_TYPE, DATA_TYPE_PENDING_MEDIA, 0, limit)
            .stream()
            .filter(it -> UNIQUE_KEY_PENDING.equals(it.getUniqueKey()))
            .map(UniqueData::getDataId)
            .collect(Collectors.toList());
    }

    private UniqueData findEntity(long mediaId) {
        return uniqueDataRepository.findByDataTypeAndDataIdAndUniqueKey(
            DATA_TYPE_PENDING_MEDIA,
            mediaId,
            UNIQUE_KEY_PENDING
        );
    }
}
