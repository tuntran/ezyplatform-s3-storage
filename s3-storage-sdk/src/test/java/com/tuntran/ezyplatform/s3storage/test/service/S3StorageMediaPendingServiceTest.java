package com.tuntran.ezyplatform.s3storage.test.service;

import com.tuntran.ezyplatform.s3storage.model.S3StoragePendingCount;
import com.tuntran.ezyplatform.s3storage.model.S3StoragePendingItem;
import com.tuntran.ezyplatform.s3storage.service.S3StorageMediaPendingService;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatcher;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;
import org.youngmonkeys.ezyplatform.entity.UniqueData;
import org.youngmonkeys.ezyplatform.model.UniqueDataModel;
import org.youngmonkeys.ezyplatform.repo.UniqueDataRepository;
import org.youngmonkeys.ezyplatform.service.UniqueDataService;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.mockito.Matchers.any;
import static org.mockito.Matchers.anyInt;
import static org.mockito.Matchers.argThat;
import static org.mockito.Matchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotEquals;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertTrue;

public class S3StorageMediaPendingServiceTest {

    private static final String MEDIA_TYPE = "s3_storage_pending_media";
    private static final String OBJECT_TYPE = "s3_storage_stale_object";
    private static final String UNIQUE_KEY = "s3_storage_pending";
    private static final long NOW = 1_000_000L;
    private static final String LOCATION = "http://127.0.0.1:9100/ezy-media";

    private UniqueDataService uniqueDataService;
    private UniqueDataRepository uniqueDataRepository;
    private S3StorageMediaPendingService instance;

    @BeforeMethod
    public void setUp() {
        uniqueDataService = mock(UniqueDataService.class);
        uniqueDataRepository = mock(UniqueDataRepository.class);
        instance = new S3StorageMediaPendingService(
            uniqueDataService,
            uniqueDataRepository,
            () -> NOW
        );
    }

    @Test
    public void markPendingSavesDueRowTest() {
        assertTrue(instance.markPending(7L));

        UniqueDataModel model = captureSaved();
        assertEquals(model.getDataType(), MEDIA_TYPE);
        assertEquals(model.getDataId(), 7L);
        assertEquals(model.getUniqueKey(), UNIQUE_KEY);
        assertEquals(model.getNumberValue(), BigInteger.valueOf(NOW));
        assertEquals(model.getDecimalValue(), BigDecimal.ZERO);
    }

    @Test
    public void markPendingKeepsExistingBackoffTest() {
        when(uniqueDataRepository.findByDataTypeAndDataIdAndUniqueKey(MEDIA_TYPE, 7L, UNIQUE_KEY))
            .thenReturn(newEntity(1L, MEDIA_TYPE, 7L, NOW + 5000L, 3, null));

        assertTrue(instance.markPending(7L));
        verify(uniqueDataService, never()).saveDataMeta(any(UniqueDataModel.class));
    }

    @Test
    public void markPendingPullsLongBackoffInToTheCapTest() {
        when(uniqueDataRepository.findByDataTypeAndDataIdAndUniqueKey(MEDIA_TYPE, 7L, UNIQUE_KEY))
            .thenReturn(newEntity(1L, MEDIA_TYPE, 7L, NOW + 3_600_000L, 7, null));

        assertTrue(instance.markPending(7L));

        UniqueDataModel model = captureSaved();
        assertEquals(model.getNumberValue(), BigInteger.valueOf(NOW + 300_000L));
        assertEquals(model.getDecimalValue(), BigDecimal.valueOf(7));
    }

    @Test
    public void markPendingFailureWithRowWrittenMeanwhileIsPendingTest() {
        doThrow(new IllegalStateException("duplicate"))
            .when(uniqueDataService).saveDataMeta(any(UniqueDataModel.class));
        when(uniqueDataRepository.findByDataTypeAndDataIdAndUniqueKey(MEDIA_TYPE, 7L, UNIQUE_KEY))
            .thenReturn(null, newEntity(1L, MEDIA_TYPE, 7L, NOW, 0, null));

        assertTrue(instance.markPending(7L));
    }

    @Test
    public void markPendingFailureWithoutRowTest() {
        doThrow(new IllegalStateException("db down"))
            .when(uniqueDataService).saveDataMeta(any(UniqueDataModel.class));

        assertFalse(instance.markPending(7L));
    }

    @Test
    public void markStaleObjectsSavesOneRowPerKeyTest() {
        assertTrue(instance.markStaleObjects(7L, Arrays.asList("p/public/a", "p/public/b"), LOCATION));

        ArgumentCaptor<UniqueDataModel> captor = ArgumentCaptor.forClass(UniqueDataModel.class);
        verify(uniqueDataService, times(2)).saveDataMeta(captor.capture());
        UniqueDataModel first = captor.getAllValues().get(0);
        UniqueDataModel second = captor.getAllValues().get(1);
        assertEquals(first.getDataType(), OBJECT_TYPE);
        assertEquals(first.getDataId(), 7L);
        assertEquals(first.getTextValue(), "p/public/a");
        assertEquals(
            first.getUniqueKey(),
            S3StorageMediaPendingService.staleObjectUniqueKey(LOCATION, "p/public/a")
        );
        assertEquals(first.getMetadata(), LOCATION);
        assertEquals(first.getNumberValue(), BigInteger.valueOf(NOW));
        assertEquals(second.getTextValue(), "p/public/b");
        assertNotEquals(first.getUniqueKey(), second.getUniqueKey());
    }

    @Test
    public void markStaleObjectsReportsFailedSaveTest() {
        doThrow(new IllegalStateException("db down"))
            .when(uniqueDataService)
            .saveDataMeta(argThat(new ModelWithText("p/public/a")));

        assertFalse(instance.markStaleObjects(7L, Arrays.asList("p/public/a", "p/public/b"), LOCATION));
        verify(uniqueDataService).saveDataMeta(argThat(new ModelWithText("p/public/b")));
    }

    @Test
    public void staleObjectUniqueKeyDiffersByLocationTest() {
        assertNotEquals(
            S3StorageMediaPendingService.staleObjectUniqueKey("http://a/one", "k"),
            S3StorageMediaPendingService.staleObjectUniqueKey("http://a/two", "k")
        );
        assertEquals(
            S3StorageMediaPendingService.staleObjectUniqueKey(null, "k"),
            S3StorageMediaPendingService.staleObjectUniqueKey("", "k")
        );
    }

    @Test
    public void staleObjectUniqueKeyFitsColumnTest() {
        String key = S3StorageMediaPendingService.staleObjectUniqueKey(LOCATION, "a/b/c");
        assertTrue(key.startsWith("o"));
        assertEquals(key.length(), 41);
    }

    @Test
    public void getItemsMapsRowsTest() {
        when(uniqueDataRepository.findListByField("dataType", OBJECT_TYPE, 10, 5))
            .thenReturn(Collections.singletonList(
                newEntity(3L, OBJECT_TYPE, 9L, NOW + 1L, 2, "p/public/x")
            ));
        when(uniqueDataRepository.findListByField("dataType", MEDIA_TYPE, 0, 5))
            .thenReturn(Collections.singletonList(newEntity(4L, MEDIA_TYPE, 8L, 0L, 0, "x")));

        S3StoragePendingItem stale = instance
            .getItems(S3StoragePendingItem.Kind.STALE_OBJECT, 10, 5)
            .get(0);
        assertEquals(stale.getId(), 3L);
        assertEquals(stale.getKind(), S3StoragePendingItem.Kind.STALE_OBJECT);
        assertEquals(stale.getMediaId(), 9L);
        assertEquals(stale.getObjectKey(), "p/public/x");
        assertEquals(stale.getAttempts(), 2);
        assertEquals(stale.getNextAttemptAt(), NOW + 1L);

        S3StoragePendingItem media = instance
            .getItems(S3StoragePendingItem.Kind.MEDIA, 0, 5)
            .get(0);
        assertNull(media.getObjectKey());
        assertEquals(media.getMediaId(), 8L);
    }

    @Test
    public void removeDeletesRowByIdTest() {
        instance.remove(newItem(S3StoragePendingItem.Kind.MEDIA, 0));
        verify(uniqueDataRepository).delete(11L);
    }

    @Test
    public void recordFailureBacksOffTest() {
        long delay = instance.recordFailure(newItem(S3StoragePendingItem.Kind.MEDIA, 2));

        assertEquals(delay, 4 * 60_000L);
        UniqueDataModel model = captureSaved();
        assertEquals(model.getDataType(), MEDIA_TYPE);
        assertEquals(model.getUniqueKey(), UNIQUE_KEY);
        assertEquals(model.getDecimalValue(), BigDecimal.valueOf(3));
        assertEquals(model.getNumberValue(), BigInteger.valueOf(NOW + delay));
    }

    @Test
    public void recordFailureOfStaleObjectKeepsKeyTest() {
        S3StoragePendingItem item = new S3StoragePendingItem(
            12L,
            S3StoragePendingItem.Kind.STALE_OBJECT,
            7L,
            "p/public/a",
            LOCATION,
            0,
            0L
        );

        assertEquals(instance.recordFailure(item), 60_000L);
        UniqueDataModel model = captureSaved();
        assertEquals(model.getDataType(), OBJECT_TYPE);
        assertEquals(model.getTextValue(), "p/public/a");
        assertEquals(model.getMetadata(), LOCATION);
        assertEquals(
            model.getUniqueKey(),
            S3StorageMediaPendingService.staleObjectUniqueKey(LOCATION, "p/public/a")
        );
    }

    @Test
    public void retryDelayIsCappedTest() {
        assertEquals(S3StorageMediaPendingService.retryDelayMillis(0), 60_000L);
        assertEquals(S3StorageMediaPendingService.retryDelayMillis(1), 60_000L);
        assertEquals(S3StorageMediaPendingService.retryDelayMillis(2), 120_000L);
        assertEquals(S3StorageMediaPendingService.retryDelayMillis(3), 240_000L);
        assertEquals(S3StorageMediaPendingService.retryDelayMillis(4), 300_000L);
        assertEquals(S3StorageMediaPendingService.retryDelayMillis(1000), 300_000L);
    }

    @Test
    public void getItemsReadsLocationOfStaleObjectTest() {
        stubPage(OBJECT_TYPE, 0, newEntity(5L, OBJECT_TYPE, 1L, NOW, 0, "k"));

        List<S3StoragePendingItem> items = instance.getItems(
            S3StoragePendingItem.Kind.STALE_OBJECT,
            0,
            10
        );

        assertEquals(items.size(), 1);
        assertEquals(items.get(0).getObjectKey(), "k");
        assertEquals(items.get(0).getLocation(), LOCATION);
    }

    @Test
    public void countPagesAndCapsTest() {
        List<UniqueData> fullPage = new ArrayList<>();
        for (int i = 0; i < S3StorageMediaPendingService.COUNT_PAGE_SIZE; ++i) {
            fullPage.add(newEntity(i, MEDIA_TYPE, i, NOW, i % 2, null));
        }
        stubPage(MEDIA_TYPE, 0, fullPage);
        stubPage(MEDIA_TYPE, 500, newEntity(900L, MEDIA_TYPE, 900L, NOW, 1, null));
        stubPage(OBJECT_TYPE, 0, newEntity(5L, OBJECT_TYPE, 1L, NOW, 0, "k"));

        S3StoragePendingCount count = instance.count(10000);
        assertEquals(count.getMedia(), 501);
        assertEquals(count.getStaleObjects(), 1);
        assertEquals(count.getFailing(), 251);
        assertFalse(count.isMediaCapped());
        assertFalse(count.isStaleObjectsCapped());

        S3StoragePendingCount capped = instance.count(500);
        assertEquals(capped.getMedia(), 500);
        assertTrue(capped.isMediaCapped());
        assertFalse(capped.isStaleObjectsCapped());
        assertEquals(instance.now(), NOW);
    }

    private void stubPage(String dataType, int offset, UniqueData entity) {
        stubPage(dataType, offset, Collections.singletonList(entity));
    }

    private void stubPage(String dataType, int offset, List<UniqueData> entities) {
        when(
            uniqueDataRepository.findListByField(
                eq("dataType"),
                eq(dataType),
                eq(offset),
                anyInt()
            )
        ).thenReturn(entities);
    }

    private UniqueDataModel captureSaved() {
        ArgumentCaptor<UniqueDataModel> captor = ArgumentCaptor.forClass(UniqueDataModel.class);
        verify(uniqueDataService).saveDataMeta(captor.capture());
        return captor.getValue();
    }

    private static S3StoragePendingItem newItem(S3StoragePendingItem.Kind kind, int attempts) {
        return new S3StoragePendingItem(11L, kind, 7L, null, null, attempts, NOW);
    }

    private static UniqueData newEntity(
        long id,
        String dataType,
        long mediaId,
        long nextAttemptAt,
        int attempts,
        String text
    ) {
        UniqueData entity = new UniqueData();
        entity.setId(id);
        entity.setDataType(dataType);
        entity.setDataId(mediaId);
        entity.setUniqueKey(UNIQUE_KEY);
        entity.setTextValue(text);
        entity.setNumberValue(BigInteger.valueOf(nextAttemptAt));
        entity.setDecimalValue(BigDecimal.valueOf(attempts));
        entity.setMetadata(text == null ? null : LOCATION);
        return entity;
    }

    private static final class ModelWithText extends ArgumentMatcher<UniqueDataModel> {
        private final String text;

        private ModelWithText(String text) {
            this.text = text;
        }

        @Override
        public boolean matches(Object argument) {
            return argument instanceof UniqueDataModel
                && text.equals(((UniqueDataModel) argument).getTextValue());
        }
    }
}
