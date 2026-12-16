package com.tuntran.ezyplatform.s3storage.test.media;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tuntran.ezyplatform.s3storage.client.S3StorageClient;
import com.tuntran.ezyplatform.s3storage.client.S3StorageException;
import com.tuntran.ezyplatform.s3storage.media.S3StorageMediaUpDownloader;
import com.tuntran.ezyplatform.s3storage.model.S3StorageMediaObject;
import com.tuntran.ezyplatform.s3storage.model.S3StorageObjectInfo;
import com.tuntran.ezyplatform.s3storage.service.S3StorageMediaAccess;
import com.tuntran.ezyplatform.s3storage.service.S3StorageMediaObjectService;
import com.tuntran.ezyplatform.s3storage.service.S3StorageMediaVisibilityService;
import com.tuntran.ezyplatform.s3storage.service.S3StorageSettingService;
import com.tvd12.ezyfox.stream.EzyInputStreamLoader;
import com.tvd12.ezyhttp.core.resources.ResourceDownloadManager;
import com.tvd12.ezyhttp.server.core.request.RequestArguments;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;
import org.youngmonkeys.ezyplatform.controller.service.MediaControllerService;
import org.youngmonkeys.ezyplatform.entity.MediaType;
import org.youngmonkeys.ezyplatform.event.EventHandlerManager;
import org.youngmonkeys.ezyplatform.event.MediaDownloadEvent;
import org.youngmonkeys.ezyplatform.exception.MediaNotFoundException;
import org.youngmonkeys.ezyplatform.manager.FileSystemManager;
import org.youngmonkeys.ezyplatform.media.MediaDeleteArguments;
import org.youngmonkeys.ezyplatform.media.MediaDownloadArguments;
import org.youngmonkeys.ezyplatform.model.MediaDetailsModel;
import org.youngmonkeys.ezyplatform.model.MediaModel;
import org.youngmonkeys.ezyplatform.service.MediaService;
import org.youngmonkeys.ezyplatform.service.SettingService;

import javax.servlet.AsyncContext;
import javax.servlet.http.HttpServletResponse;
import java.io.File;
import java.nio.file.Files;
import java.util.Collections;

import static org.mockito.Matchers.any;
import static org.mockito.Matchers.anyLong;
import static org.mockito.Matchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertThrows;
import static org.testng.Assert.assertTrue;

public class S3StorageMediaUpDownloaderTest {

    private static final String PUBLIC_KEY = "site/public/images/v2/a.png";
    private static final String PRIVATE_KEY = "site/private/images/v2/a.png";
    private static final String PUBLIC_URL = "http://127.0.0.1:9100/media/" + PUBLIC_KEY;
    private static final String PRESIGNED_URL = "http://127.0.0.1:9100/media/x?X-Amz-Signature=s";

    private S3StorageClient client;
    private S3StorageMediaObjectService mediaObjectService;
    private S3StorageMediaVisibilityService mediaVisibilityService;
    private S3StorageMediaAccess mediaAccess;
    private SettingService settingService;
    private MediaService mediaService;
    private FileSystemManager fileSystemManager;
    private EventHandlerManager eventHandlerManager;
    private MediaControllerService mediaControllerService;
    private HttpServletResponse response;
    private AsyncContext asyncContext;
    private RequestArguments requestArguments;
    private S3StorageMediaUpDownloader instance;

    @BeforeMethod
    public void setUp() {
        client = mock(S3StorageClient.class);
        when(client.getPrefix()).thenReturn("site");
        when(client.publicUrl(anyString())).thenReturn(PUBLIC_URL);
        when(client.presignedGetUrl(anyString())).thenReturn(PRESIGNED_URL);
        when(client.canServePublicUrl()).thenReturn(true);
        S3StorageSettingService s3StorageSettingService = mock(S3StorageSettingService.class);
        when(s3StorageSettingService.getClient()).thenReturn(client);
        mediaObjectService = mock(S3StorageMediaObjectService.class);
        mediaVisibilityService = mock(S3StorageMediaVisibilityService.class);
        when(mediaVisibilityService.syncVisibilityForRequest(anyLong())).thenReturn(true);
        mediaAccess = mock(S3StorageMediaAccess.class);
        settingService = mock(SettingService.class);
        mediaService = mock(MediaService.class);
        fileSystemManager = mock(FileSystemManager.class);
        eventHandlerManager = mock(EventHandlerManager.class);
        mediaControllerService = mock(MediaControllerService.class);
        response = mock(HttpServletResponse.class);
        asyncContext = mock(AsyncContext.class);
        requestArguments = mock(RequestArguments.class);
        when(requestArguments.getResponse()).thenReturn(response);
        when(requestArguments.isAsyncStarted()).thenReturn(true);
        when(requestArguments.getAsyncContext()).thenReturn(asyncContext);
        when(fileSystemManager.getMediaFilePath(anyString(), anyString()))
            .thenReturn(new File("/not-existing-s3-storage-dir/a.png"));
        instance = new S3StorageMediaUpDownloader(
            new S3StorageMediaUpDownloader.Dependencies(
                s3StorageSettingService,
                mediaObjectService,
                mediaVisibilityService,
                mediaAccess,
                settingService,
                mediaService,
                fileSystemManager,
                eventHandlerManager,
                new ObjectMapper(),
                mock(EzyInputStreamLoader.class),
                mock(ResourceDownloadManager.class),
                () -> mediaControllerService
            )
        ) {};
    }

    @Test
    public void capabilitiesTest() {
        assertEquals(instance.getName(), "s3-storage");
        assertTrue(instance.isUploadSupported());
        assertTrue(instance.isDownloadSupported());
        assertTrue(instance.isDeleteSupported());
        assertFalse(instance.isUploadFromUrlSupported());
        assertFalse(instance.isReduceMediaSupported());
    }

    @Test
    public void downloadPublicMediaRedirectsToPublicUrlTest() {
        mockMediaObject(1L, new S3StorageMediaObject(PUBLIC_KEY));

        instance.download(newDownloadArguments(newReadableMedia(1L), "a.png"));

        verify(eventHandlerManager).handleEvent(any(MediaDownloadEvent.class));
        verify(client).publicUrl(PUBLIC_KEY);
        verify(response).setStatus(302);
        verify(response).setHeader("Location", PUBLIC_URL);
        verify(response).setHeader("Cache-Control", "public, no-cache");
        verify(asyncContext).complete();
    }

    @Test
    public void downloadPublicMediaRedirectsToPresignedUrlWhenPublicPrefixIsNotReadableTest() {
        when(client.canServePublicUrl()).thenReturn(false);
        mockMediaObject(1L, new S3StorageMediaObject(PUBLIC_KEY));

        instance.download(newDownloadArguments(newReadableMedia(1L), "a.png"));

        verify(client).presignedGetUrl(PUBLIC_KEY);
        verify(client, never()).publicUrl(anyString());
        verify(response).setStatus(302);
        verify(response).setHeader("Location", PRESIGNED_URL);
        verify(response).setHeader("Cache-Control", "private, no-store");
        verify(asyncContext).complete();
    }

    @Test
    public void downloadPrivateMediaNeverChecksPublicReadTest() {
        mockMediaObject(2L, new S3StorageMediaObject(PRIVATE_KEY));

        instance.download(newDownloadArguments(newMedia(2L, false), "a.png"));

        verify(client, never()).canServePublicUrl();
        verify(client, never()).publicUrl(anyString());
    }

    @Test
    public void downloadRestrictedMediaNeverUsesPublicUrlEvenWhenPublicPrefixIsReadableTest() {
        mockMediaObject(2L, new S3StorageMediaObject(PRIVATE_KEY));
        when(client.canServePublicUrl()).thenReturn(true);

        instance.download(newDownloadArguments(newMedia(2L, true), "a.png"));

        verify(client, never()).publicUrl(anyString());
        verify(client).presignedGetUrl(PRIVATE_KEY);
        verify(response).setHeader("Cache-Control", "private, no-store");
    }

    @Test
    public void downloadPrivateMediaRedirectsToPresignedUrlTest() {
        mockMediaObject(2L, new S3StorageMediaObject(PRIVATE_KEY));

        instance.download(newDownloadArguments(newMedia(2L, false), "a.png"));

        verify(client).presignedGetUrl(PRIVATE_KEY);
        verify(client, never()).publicUrl(anyString());
        verify(mediaVisibilityService, never()).syncVisibilityQuietly(anyLong());
        verify(response).setStatus(302);
        verify(response).setHeader("Location", PRESIGNED_URL);
        verify(response).setHeader("Cache-Control", "private, no-store");
        verify(asyncContext).complete();
    }

    @Test
    public void downloadPublicMediaStoredUnderPrivatePrefixIsPresignedTest() {
        mockMediaObject(3L, new S3StorageMediaObject(PRIVATE_KEY));

        instance.download(newDownloadArguments(newReadableMedia(3L), "a.png"));

        verify(client).presignedGetUrl(PRIVATE_KEY);
        verify(response).setHeader("Cache-Control", "private, no-store");
    }

    @Test
    public void downloadRestrictedMediaUnderPublicKeyIsMovedFirstTest() {
        when(mediaObjectService.getMediaObject(13L)).thenReturn(
            new S3StorageMediaObject(PUBLIC_KEY),
            new S3StorageMediaObject(PRIVATE_KEY)
        );

        instance.download(newDownloadArguments(newMedia(13L, true), "a.png"));

        verify(mediaVisibilityService).syncVisibilityForRequest(13L);
        verify(client).presignedGetUrl(PRIVATE_KEY);
        verify(client, never()).presignedGetUrl(PUBLIC_KEY);
        verify(client, never()).publicUrl(anyString());
        verify(response).setHeader("Cache-Control", "private, no-store");
    }

    @Test
    public void downloadRestrictedMediaStillUnderPublicKeyIsNotFoundTest() {
        mockMediaObject(14L, new S3StorageMediaObject(PUBLIC_KEY));

        assertThrows(
            MediaNotFoundException.class,
            () -> instance.download(newDownloadArguments(newMedia(14L, true), "a.png"))
        );

        verify(mediaVisibilityService).syncVisibilityForRequest(14L);
        verify(client, never()).presignedGetUrl(anyString());
        verify(client, never()).publicUrl(anyString());
        verify(response, never()).setStatus(302);
        verify(eventHandlerManager, never()).handleEvent(any(MediaDownloadEvent.class));
    }

    @Test
    public void downloadRestrictedMediaIsNotFoundWhenSyncCanNotFinishTest() {
        mockMediaObject(17L, new S3StorageMediaObject(PUBLIC_KEY));
        when(mediaVisibilityService.syncVisibilityForRequest(17L)).thenReturn(false);

        assertThrows(
            MediaNotFoundException.class,
            () -> instance.download(newDownloadArguments(newMedia(17L, true), "a.png"))
        );

        verify(mediaObjectService).getMediaObject(17L);
        verify(client, never()).presignedGetUrl(anyString());
        verify(client, never()).publicUrl(anyString());
        verify(response, never()).setStatus(302);
    }

    @Test
    public void downloadRestrictedMediaUnderOldPrefixIsNotFoundWhenNotMovedTest() {
        mockMediaObject(15L, new S3StorageMediaObject("old/private/images/v1/a.png"));

        assertThrows(
            MediaNotFoundException.class,
            () -> instance.download(newDownloadArguments(newMedia(15L, false), "a.png"))
        );

        verify(mediaVisibilityService).syncVisibilityForRequest(15L);
        verify(client, never()).presignedGetUrl(anyString());
    }

    @Test
    public void downloadRestrictedMediaDeletedDuringSyncIsNotFoundTest() {
        when(mediaObjectService.getMediaObject(16L))
            .thenReturn(new S3StorageMediaObject(PUBLIC_KEY), (S3StorageMediaObject) null);

        assertThrows(
            MediaNotFoundException.class,
            () -> instance.download(newDownloadArguments(newMedia(16L, false), "a.png"))
        );
    }

    @Test
    public void downloadReadableMediaUnderOldPrefixIsPresignedTest() {
        mockMediaObject(17L, new S3StorageMediaObject("old/public/images/v1/a.png"));

        instance.download(newDownloadArguments(newReadableMedia(17L), "a.png"));

        verify(client).presignedGetUrl("old/public/images/v1/a.png");
        verify(mediaVisibilityService, never()).syncVisibilityQuietly(anyLong());
    }

    @Test
    public void downloadReplacedFileNameUsesKeptObjectTest() {
        String keptKey = "site/public/images/v1/a.png";
        mockMediaObject(
            4L,
            new S3StorageMediaObject(
                PUBLIC_KEY,
                Collections.singletonMap("replaced_1_a.png", keptKey)
            )
        );

        instance.download(newDownloadArguments(newReadableMedia(4L), "replaced_1_a.png"));

        verify(client).publicUrl(keptKey);
    }

    @Test
    public void downloadWithoutAsyncDoesNotCompleteTest() {
        when(requestArguments.isAsyncStarted()).thenReturn(false);
        mockMediaObject(5L, new S3StorageMediaObject(PUBLIC_KEY));

        instance.download(newDownloadArguments(newReadableMedia(5L), "a.png"));

        verify(asyncContext, never()).complete();
    }

    @Test
    public void downloadMissingLocalFileTest() {
        when(fileSystemManager.getMediaFilePath(anyString(), anyString()))
            .thenReturn(new File("/not-existing-s3-storage-dir/a.png"));

        assertThrows(
            MediaNotFoundException.class,
            () -> instance.download(newDownloadArguments(newMedia(6L, true), "a.png"))
        );
        verify(eventHandlerManager).handleEvent(any(MediaDownloadEvent.class));
        verify(response, never()).setStatus(302);
    }

    @Test
    public void deleteRemovesObjectsThroughVisibilityServiceTest() {
        mockMediaObject(7L, new S3StorageMediaObject(PUBLIC_KEY));

        instance.delete(MediaDeleteArguments.builder().media(newMedia(7L, true)).build());

        verify(mediaVisibilityService).deleteMediaObjectsQuietly(7L);
        verify(client, never()).removeObject(anyString());
        verify(mediaObjectService, never()).deleteMediaObject(anyLong());
    }

    @Test
    public void deleteS3MediaAlsoRemovesLeftoverLocalFileTest() throws Exception {
        mockMediaObject(18L, new S3StorageMediaObject(PUBLIC_KEY));
        File localFile = File.createTempFile("s3-storage-replaced-legacy-", ".png");
        when(fileSystemManager.getMediaFilePath("images", "a.png")).thenReturn(localFile);

        instance.delete(MediaDeleteArguments.builder().media(newMedia(18L, true)).build());

        verify(mediaVisibilityService).deleteMediaObjectsQuietly(18L);
        assertFalse(Files.exists(localFile.toPath()));
    }

    @Test
    public void deleteLegacyMediaRemovesLocalFileTest() throws Exception {
        File localFile = File.createTempFile("s3-storage-legacy-", ".png");
        when(fileSystemManager.getMediaFilePath("images", "a.png")).thenReturn(localFile);

        instance.delete(MediaDeleteArguments.builder().media(newMedia(8L, true)).build());

        assertFalse(Files.exists(localFile.toPath()));
        verify(mediaVisibilityService, never()).deleteMediaObjectsQuietly(anyLong());
    }

    @Test
    public void getMediaDetailsOfLegacyMediaIsNullTest() {
        assertNull(instance.getMediaDetails(1L, 0L, newMedia(9L, true)));
    }

    @Test
    public void getMediaDetailsOfS3MediaTest() {
        mockMediaObject(
            10L,
            new S3StorageMediaObject(PUBLIC_KEY, Collections.emptyMap(), 640, 480)
        );
        when(mediaService.getOriginalSizeFileNameByMediaId(10L)).thenReturn("original_a.png");
        when(mediaService.isPaymentRequiredByMediaId(10L)).thenReturn(true);
        when(mediaService.isAccessToOwnerOnlyByMediaId(10L)).thenReturn(true);
        MediaModel media = MediaModel.builder()
            .id(10L)
            .name("a.png")
            .type(MediaType.IMAGE)
            .typeText("IMAGE")
            .mimeType("image/png")
            .fileSize(27782L)
            .publicMedia(true)
            .build();

        MediaDetailsModel details = instance.getMediaDetails(1L, 0L, media);

        assertEquals(details.getId(), 10L);
        assertEquals(details.getName(), "a.png");
        assertEquals(details.getSize(), 27782L);
        assertEquals(details.getWidth(), 640L);
        assertEquals(details.getHeight(), 480L);
        assertEquals(details.getOriginalSizeFileName(), "original_a.png");
        assertTrue(details.isPaymentRequired());
        assertTrue(details.isAccessToOwnerOnly());
        assertTrue(details.isPublicMedia());
        verify(client, never()).statObject(anyString());
    }

    @Test
    public void getMediaDetailsReadsSizeFromObjectWhenUnknownTest() {
        mockMediaObject(11L, new S3StorageMediaObject(PRIVATE_KEY));
        when(client.statObject(PRIVATE_KEY)).thenReturn(
            S3StorageObjectInfo.builder().key(PRIVATE_KEY).size(123L).build()
        );

        assertEquals(instance.getMediaDetails(1L, 0L, newMedia(11L, false)).getSize(), 123L);
    }

    @Test
    public void getMediaDetailsWhenStatFailsTest() {
        mockMediaObject(12L, new S3StorageMediaObject(PRIVATE_KEY));
        when(client.statObject(PRIVATE_KEY)).thenThrow(new S3StorageException("down"));

        MediaDetailsModel details = instance.getMediaDetails(1L, 0L, newMedia(12L, false));

        assertEquals(details.getSize(), 0L);
        assertEquals(details.getWidth(), 0L);
    }

    @Test
    public void newReplacedFileNameTest() {
        String name = S3StorageMediaUpDownloader.newReplacedFileName("a.png");
        assertTrue(name.matches("replaced_\\d{17}Z_a\\.png"), name);
    }

    private void mockMediaObject(long mediaId, S3StorageMediaObject mediaObject) {
        when(mediaObjectService.getMediaObject(mediaId)).thenReturn(mediaObject);
    }

    private MediaDownloadArguments newDownloadArguments(MediaModel media, String name) {
        return MediaDownloadArguments.builder()
            .requestArguments(requestArguments)
            .media(media)
            .requestedName(name)
            .build();
    }

    private MediaModel newReadableMedia(long id) {
        MediaModel media = newMedia(id, true);
        when(mediaAccess.isAnonymouslyReadable(media)).thenReturn(true);
        return media;
    }

    private static MediaModel newMedia(long id, boolean publicMedia) {
        return MediaModel.builder()
            .id(id)
            .name("a.png")
            .type(MediaType.IMAGE)
            .typeText("IMAGE")
            .publicMedia(publicMedia)
            .build();
    }
}
