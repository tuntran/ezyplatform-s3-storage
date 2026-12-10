package com.tuntran.ezyplatform.s3storage.test.service;

import com.tuntran.ezyplatform.s3storage.service.S3StorageMediaPendingService;
import org.mockito.ArgumentCaptor;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;
import org.youngmonkeys.ezyplatform.entity.UniqueData;
import org.youngmonkeys.ezyplatform.model.UniqueDataModel;
import org.youngmonkeys.ezyplatform.repo.UniqueDataRepository;
import org.youngmonkeys.ezyplatform.service.UniqueDataService;

import java.math.BigInteger;
import java.util.Arrays;

import static org.mockito.Matchers.any;
import static org.mockito.Matchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

public class S3StorageMediaPendingServiceTest {

    private static final String DATA_TYPE = "s3_storage_pending_media";
    private static final String UNIQUE_KEY = "s3_storage_pending";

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
            () -> 1234L
        );
    }

    @Test
    public void markPendingSavesRowTest() {
        assertTrue(instance.markPending(7L));

        ArgumentCaptor<UniqueDataModel> captor = ArgumentCaptor.forClass(UniqueDataModel.class);
        verify(uniqueDataService).saveDataMeta(captor.capture());
        UniqueDataModel model = captor.getValue();
        assertEquals(model.getDataType(), DATA_TYPE);
        assertEquals(model.getDataId(), 7L);
        assertEquals(model.getUniqueKey(), UNIQUE_KEY);
        assertEquals(model.getNumberValue(), BigInteger.valueOf(1234L));
    }

    @Test
    public void markPendingFailureWithExistingRowIsPendingTest() {
        doThrow(new IllegalStateException("duplicate"))
            .when(uniqueDataService).saveDataMeta(any(UniqueDataModel.class));
        when(uniqueDataRepository.findByDataTypeAndDataIdAndUniqueKey(DATA_TYPE, 7L, UNIQUE_KEY))
            .thenReturn(newEntity(1L, 7L, 1000L));

        assertTrue(instance.markPending(7L));
    }

    @Test
    public void markPendingFailureWithoutRowTest() {
        doThrow(new IllegalStateException("db down"))
            .when(uniqueDataService).saveDataMeta(any(UniqueDataModel.class));

        assertFalse(instance.markPending(7L));
    }

    @Test
    public void removePendingMarkedBeforeTest() {
        when(uniqueDataRepository.findByDataTypeAndDataIdAndUniqueKey(DATA_TYPE, 7L, UNIQUE_KEY))
            .thenReturn(newEntity(11L, 7L, 1000L));

        instance.removePendingMarkedBefore(7L, 1000L);
        verify(uniqueDataRepository, never()).delete(anyLong());

        instance.removePendingMarkedBefore(7L, 1001L);
        verify(uniqueDataRepository).delete(11L);
    }

    @Test
    public void removeMissingPendingIsNoOpTest() {
        instance.removePendingMarkedBefore(7L, 1001L);
        verify(uniqueDataRepository, never()).delete(anyLong());
    }

    @Test
    public void getPendingMediaIdsTest() {
        UniqueData other = newEntity(3L, 9L, 1L);
        other.setUniqueKey("other");
        when(uniqueDataRepository.findListByField("dataType", DATA_TYPE, 0, 100))
            .thenReturn(Arrays.asList(newEntity(1L, 7L, 1L), other, newEntity(2L, 8L, 1L)));

        assertEquals(instance.getPendingMediaIds(100), Arrays.asList(7L, 8L));
        assertTrue(instance.getPendingMediaIds(5).isEmpty());
        assertFalse(instance.isPending(7L));
        assertEquals(instance.now(), 1234L);
    }

    private static UniqueData newEntity(long id, long mediaId, long markedAt) {
        UniqueData entity = new UniqueData();
        entity.setId(id);
        entity.setDataType(DATA_TYPE);
        entity.setDataId(mediaId);
        entity.setUniqueKey(UNIQUE_KEY);
        entity.setNumberValue(BigInteger.valueOf(markedAt));
        return entity;
    }
}
