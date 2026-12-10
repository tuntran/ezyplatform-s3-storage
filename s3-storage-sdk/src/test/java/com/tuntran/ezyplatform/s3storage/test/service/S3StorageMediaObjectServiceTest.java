package com.tuntran.ezyplatform.s3storage.test.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tuntran.ezyplatform.s3storage.client.S3StorageException;
import com.tuntran.ezyplatform.s3storage.model.S3StorageMediaObject;
import com.tuntran.ezyplatform.s3storage.service.S3StorageMediaObjectService;
import org.mockito.ArgumentCaptor;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;
import org.youngmonkeys.ezyplatform.entity.UniqueData;
import org.youngmonkeys.ezyplatform.model.UniqueDataModel;
import org.youngmonkeys.ezyplatform.repo.UniqueDataRepository;
import org.youngmonkeys.ezyplatform.service.UniqueDataService;

import java.util.Collections;

import static org.mockito.Matchers.any;
import static org.mockito.Matchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertThrows;

public class S3StorageMediaObjectServiceTest {

    private static final String MEDIA_TABLE = "ezy_medias";
    private static final String META_KEY = "s3_storage_object_key";

    private UniqueDataService uniqueDataService;
    private UniqueDataRepository uniqueDataRepository;
    private S3StorageMediaObjectService service;

    @BeforeMethod
    public void setUp() {
        uniqueDataService = mock(UniqueDataService.class);
        uniqueDataRepository = mock(UniqueDataRepository.class);
        service = new S3StorageMediaObjectService(
            uniqueDataService,
            uniqueDataRepository,
            new ObjectMapper()
        );
    }

    @Test
    public void getMediaObjectWhenMissingTest() {
        assertNull(service.getMediaObject(1L));
        when(
            uniqueDataService.getUniqueDataByDataTypeAndDataIdAndUniqueKey(
                MEDIA_TABLE,
                2L,
                META_KEY
            )
        ).thenReturn(UniqueDataModel.builder().textValue(" ").build());
        assertNull(service.getMediaObject(2L));
    }

    @Test
    public void saveAndReadMediaObjectTest() {
        S3StorageMediaObject object = new S3StorageMediaObject(
            "p/public/images/v1/a.png",
            Collections.singletonMap("replaced_1_a.png", "p/public/images/v0/a.png")
        );
        service.saveMediaObject(3L, object);
        ArgumentCaptor<UniqueDataModel> captor = ArgumentCaptor.forClass(UniqueDataModel.class);
        verify(uniqueDataService).saveDataMeta(captor.capture());
        UniqueDataModel saved = captor.getValue();
        assertEquals(saved.getDataType(), MEDIA_TABLE);
        assertEquals(saved.getDataId(), 3L);
        assertEquals(saved.getUniqueKey(), META_KEY);
        assertEquals(saved.getTextValue(), "p/public/images/v1/a.png");
        assertEquals(
            saved.getMetadata(),
            "{\"extraKeys\":{\"replaced_1_a.png\":\"p/public/images/v0/a.png\"}}"
        );
        when(
            uniqueDataService.getUniqueDataByDataTypeAndDataIdAndUniqueKey(
                MEDIA_TABLE,
                3L,
                META_KEY
            )
        ).thenReturn(saved);
        assertEquals(service.getMediaObject(3L), object);
    }

    @Test
    public void saveAndReadImageSizeTest() {
        S3StorageMediaObject object = new S3StorageMediaObject(
            "p/public/images/v1/a.png",
            Collections.emptyMap(),
            640,
            480
        );
        service.saveMediaObject(9L, object);
        ArgumentCaptor<UniqueDataModel> captor = ArgumentCaptor.forClass(UniqueDataModel.class);
        verify(uniqueDataService).saveDataMeta(captor.capture());
        UniqueDataModel saved = captor.getValue();
        assertEquals(saved.getMetadata(), "{\"width\":640,\"height\":480}");
        when(
            uniqueDataService.getUniqueDataByDataTypeAndDataIdAndUniqueKey(
                MEDIA_TABLE,
                9L,
                META_KEY
            )
        ).thenReturn(saved);
        S3StorageMediaObject read = service.getMediaObject(9L);
        assertEquals(read, object);
        assertEquals(read.getWidth(), 640);
        assertEquals(read.getHeight(), 480);
    }

    @Test
    public void saveMediaObjectWithoutExtraKeysTest() {
        service.saveMediaObject(4L, new S3StorageMediaObject("k"));
        ArgumentCaptor<UniqueDataModel> captor = ArgumentCaptor.forClass(UniqueDataModel.class);
        verify(uniqueDataService).saveDataMeta(captor.capture());
        assertNull(captor.getValue().getMetadata());
    }

    @Test
    public void invalidMetadataIsIgnoredTest() {
        when(
            uniqueDataService.getUniqueDataByDataTypeAndDataIdAndUniqueKey(
                MEDIA_TABLE,
                5L,
                META_KEY
            )
        ).thenReturn(UniqueDataModel.builder().textValue("k").metadata("{oops").build());
        assertEquals(service.getMediaObject(5L), new S3StorageMediaObject("k"));
    }

    @Test
    public void rejectTooLongKeyTest() {
        StringBuilder key = new StringBuilder();
        for (int i = 0; i < 301; ++i) {
            key.append('a');
        }
        assertThrows(
            S3StorageException.class,
            () -> service.saveMediaObject(6L, new S3StorageMediaObject(key.toString()))
        );
        verify(uniqueDataService, never()).saveDataMeta(any(UniqueDataModel.class));
    }

    @Test
    public void deleteMediaObjectTest() {
        UniqueData entity = new UniqueData();
        entity.setId(99L);
        when(
            uniqueDataRepository.findByDataTypeAndDataIdAndUniqueKey(
                MEDIA_TABLE,
                7L,
                META_KEY
            )
        ).thenReturn(entity);
        service.deleteMediaObject(7L);
        verify(uniqueDataRepository).delete(99L);
    }

    @Test
    public void deleteMissingMediaObjectTest() {
        service.deleteMediaObject(8L);
        verify(uniqueDataRepository, never()).delete(anyLong());
    }
}
