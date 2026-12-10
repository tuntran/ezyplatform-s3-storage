package com.tuntran.ezyplatform.s3storage.service;

import com.tuntran.ezyplatform.s3storage.model.S3StoragePendingCount;
import com.tuntran.ezyplatform.s3storage.model.S3StoragePendingItem;
import com.tvd12.ezyfox.util.EzyLoggable;
import org.youngmonkeys.ezyplatform.entity.UniqueData;
import org.youngmonkeys.ezyplatform.model.UniqueDataModel;
import org.youngmonkeys.ezyplatform.repo.UniqueDataRepository;
import org.youngmonkeys.ezyplatform.service.UniqueDataService;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.LongSupplier;

import static com.tuntran.ezyplatform.s3storage.constant.S3StorageConstants.DATA_TYPE_PENDING_MEDIA;
import static com.tuntran.ezyplatform.s3storage.constant.S3StorageConstants.DATA_TYPE_STALE_OBJECT;
import static com.tuntran.ezyplatform.s3storage.constant.S3StorageConstants.MAX_RETRY_DELAY_MILLIS;
import static com.tuntran.ezyplatform.s3storage.constant.S3StorageConstants.MIN_RETRY_DELAY_MILLIS;
import static com.tuntran.ezyplatform.s3storage.constant.S3StorageConstants.UNIQUE_KEY_PENDING;
import static com.tuntran.ezyplatform.s3storage.constant.S3StorageConstants.UNIQUE_KEY_STALE_OBJECT_PREFIX;

public class S3StorageMediaPendingService extends EzyLoggable {

    public static final String FIELD_DATA_TYPE = "dataType";
    public static final int COUNT_PAGE_SIZE = 500;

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
            UniqueData entity = findMediaEntity(mediaId);
            long now = clock.getAsLong();
            if (entity == null) {
                save(DATA_TYPE_PENDING_MEDIA, mediaId, UNIQUE_KEY_PENDING, null, 0, now, null);
            } else if (toItem(S3StoragePendingItem.Kind.MEDIA, entity).getNextAttemptAt()
                > now + MAX_RETRY_DELAY_MILLIS
            ) {
                save(
                    DATA_TYPE_PENDING_MEDIA,
                    mediaId,
                    UNIQUE_KEY_PENDING,
                    null,
                    attemptsOf(entity),
                    now + MAX_RETRY_DELAY_MILLIS,
                    null
                );
            }
            return true;
        } catch (RuntimeException e) {
            if (isPending(mediaId)) {
                return true;
            }
            logger.error("can not record pending s3 work of media: {}", mediaId, e);
            return false;
        }
    }

    public boolean markStaleObjects(
        long mediaId,
        Collection<String> objectKeys,
        String location
    ) {
        boolean answer = true;
        for (String objectKey : objectKeys) {
            try {
                save(
                    DATA_TYPE_STALE_OBJECT,
                    mediaId,
                    staleObjectUniqueKey(location, objectKey),
                    objectKey,
                    0,
                    clock.getAsLong(),
                    location
                );
            } catch (RuntimeException e) {
                logger.error(
                    "can not record stale s3 object: {} of media: {}",
                    objectKey,
                    mediaId,
                    e
                );
                answer = false;
            }
        }
        return answer;
    }

    public boolean isPending(long mediaId) {
        return findMediaEntity(mediaId) != null;
    }

    public List<S3StoragePendingItem> getItems(
        S3StoragePendingItem.Kind kind,
        int offset,
        int limit
    ) {
        List<S3StoragePendingItem> answer = new ArrayList<>();
        for (UniqueData entity : uniqueDataRepository.findListByField(
            FIELD_DATA_TYPE,
            dataTypeOf(kind),
            offset,
            limit
        )) {
            answer.add(toItem(kind, entity));
        }
        return answer;
    }

    public void remove(S3StoragePendingItem item) {
        uniqueDataRepository.delete(item.getId());
    }

    public long recordFailure(S3StoragePendingItem item) {
        int attempts = item.getAttempts() + 1;
        long delay = retryDelayMillis(attempts);
        save(
            dataTypeOf(item.getKind()),
            item.getMediaId(),
            item.getKind() == S3StoragePendingItem.Kind.MEDIA
                ? UNIQUE_KEY_PENDING
                : staleObjectUniqueKey(item.getLocation(), item.getObjectKey()),
            item.getObjectKey(),
            attempts,
            clock.getAsLong() + delay,
            item.getLocation()
        );
        return delay;
    }

    public S3StoragePendingCount count(int max) {
        int[] media = countRows(S3StoragePendingItem.Kind.MEDIA, max);
        int[] staleObjects = countRows(S3StoragePendingItem.Kind.STALE_OBJECT, max);
        return new S3StoragePendingCount(
            media[0],
            staleObjects[0],
            media[1] + staleObjects[1],
            media[0] >= max,
            staleObjects[0] >= max
        );
    }

    public long now() {
        return clock.getAsLong();
    }

    public static long retryDelayMillis(int attempts) {
        long delay = MIN_RETRY_DELAY_MILLIS;
        for (int i = 1; i < attempts && delay < MAX_RETRY_DELAY_MILLIS; ++i) {
            delay *= 2;
        }
        return Math.min(delay, MAX_RETRY_DELAY_MILLIS);
    }

    public static String staleObjectUniqueKey(String location, String objectKey) {
        try {
            String source = location == null || location.isEmpty()
                ? objectKey
                : location + "\n" + objectKey;
            byte[] digest = MessageDigest.getInstance("SHA-1")
                .digest(source.getBytes(StandardCharsets.UTF_8));
            StringBuilder builder = new StringBuilder(UNIQUE_KEY_STALE_OBJECT_PREFIX);
            for (byte b : digest) {
                builder.append(String.format("%02x", b));
            }
            return builder.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-1 is not available", e);
        }
    }

    private int[] countRows(S3StoragePendingItem.Kind kind, int max) {
        int total = 0;
        int failing = 0;
        while (total < max) {
            List<S3StoragePendingItem> items = getItems(kind, total, COUNT_PAGE_SIZE);
            for (S3StoragePendingItem item : items) {
                if (item.getAttempts() > 0) {
                    ++failing;
                }
            }
            total += items.size();
            if (items.size() < COUNT_PAGE_SIZE) {
                break;
            }
        }
        return new int[] {Math.min(total, max), failing};
    }

    private void save(
        String dataType,
        long mediaId,
        String uniqueKey,
        String textValue,
        int attempts,
        long nextAttemptAt,
        String location
    ) {
        uniqueDataService.saveDataMeta(
            UniqueDataModel.builder()
                .dataType(dataType)
                .dataId(mediaId)
                .uniqueKey(uniqueKey)
                .textValue(textValue)
                .numberValue(BigInteger.valueOf(nextAttemptAt))
                .decimalValue(BigDecimal.valueOf(attempts))
                .metadata(location)
                .build()
        );
    }

    private UniqueData findMediaEntity(long mediaId) {
        return uniqueDataRepository.findByDataTypeAndDataIdAndUniqueKey(
            DATA_TYPE_PENDING_MEDIA,
            mediaId,
            UNIQUE_KEY_PENDING
        );
    }

    private static S3StoragePendingItem toItem(
        S3StoragePendingItem.Kind kind,
        UniqueData entity
    ) {
        BigInteger nextAttemptAt = entity.getNumberValue();
        return new S3StoragePendingItem(
            entity.getId(),
            kind,
            entity.getDataId(),
            kind == S3StoragePendingItem.Kind.MEDIA ? null : entity.getTextValue(),
            kind == S3StoragePendingItem.Kind.MEDIA ? null : entity.getMetadata(),
            attemptsOf(entity),
            nextAttemptAt == null ? 0L : nextAttemptAt.longValue()
        );
    }

    private static int attemptsOf(UniqueData entity) {
        BigDecimal attempts = entity.getDecimalValue();
        return attempts == null ? 0 : attempts.intValue();
    }

    private static String dataTypeOf(S3StoragePendingItem.Kind kind) {
        return kind == S3StoragePendingItem.Kind.MEDIA
            ? DATA_TYPE_PENDING_MEDIA
            : DATA_TYPE_STALE_OBJECT;
    }
}
