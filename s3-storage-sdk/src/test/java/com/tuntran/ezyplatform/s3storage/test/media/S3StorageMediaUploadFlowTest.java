package com.tuntran.ezyplatform.s3storage.test.media;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tuntran.ezyplatform.s3storage.client.S3StorageClient;
import com.tuntran.ezyplatform.s3storage.client.S3StorageException;
import com.tuntran.ezyplatform.s3storage.media.S3StorageMediaUpDownloader;
import com.tuntran.ezyplatform.s3storage.model.S3StorageMediaObject;
import com.tuntran.ezyplatform.s3storage.service.S3StorageMediaAccess;
import com.tuntran.ezyplatform.s3storage.service.S3StorageMediaObjectService;
import com.tuntran.ezyplatform.s3storage.service.S3StorageMediaVisibilityService;
import com.tuntran.ezyplatform.s3storage.service.S3StorageSettingService;
import com.tvd12.ezyfox.stream.EzyInputStreamLoader;
import com.tvd12.ezyhttp.core.exception.HttpNotAcceptableException;
import com.tvd12.ezyhttp.core.exception.MaxUploadSizeException;
import com.tvd12.ezyhttp.core.resources.ResourceDownloadManager;
import com.tvd12.ezyhttp.server.core.resources.FileUploadCallback;
import com.tvd12.ezyhttp.server.core.resources.FileUploader;
import org.mockito.ArgumentCaptor;
import org.mockito.Matchers;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;
import org.youngmonkeys.ezyplatform.controller.service.MediaControllerService;
import org.youngmonkeys.ezyplatform.data.FileMetadata;
import org.youngmonkeys.ezyplatform.data.MediaFileSizeReductionResult;
import org.youngmonkeys.ezyplatform.entity.MediaType;
import org.youngmonkeys.ezyplatform.entity.UploadAction;
import org.youngmonkeys.ezyplatform.event.EventHandlerManager;
import org.youngmonkeys.ezyplatform.event.MediaReplacedEvent;
import org.youngmonkeys.ezyplatform.event.MediaUploadedEvent;
import org.youngmonkeys.ezyplatform.exception.MediaNotFoundException;
import org.youngmonkeys.ezyplatform.manager.FileSystemManager;
import org.youngmonkeys.ezyplatform.media.MediaUploadArguments;
import org.youngmonkeys.ezyplatform.model.AddMediaModel;
import org.youngmonkeys.ezyplatform.model.MediaModel;
import org.youngmonkeys.ezyplatform.model.ReplaceMediaModel;
import org.youngmonkeys.ezyplatform.service.MediaService;
import org.youngmonkeys.ezyplatform.service.SettingService;

import javax.servlet.AsyncContext;
import javax.servlet.ServletOutputStream;
import javax.servlet.WriteListener;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.Part;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collection;
import java.util.Collections;
import java.util.function.Supplier;

import static org.mockito.Matchers.any;
import static org.mockito.Matchers.anyCollection;
import static org.mockito.Matchers.anyLong;
import static org.mockito.Matchers.anyString;
import static org.mockito.Matchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertSame;
import static org.testng.Assert.assertThrows;
import static org.testng.Assert.assertTrue;

public class S3StorageMediaUploadFlowTest {

    private static final long MAX_UPLOAD_SIZE = 2048L;
    private static final byte[] CONTENT = "data".getBytes(StandardCharsets.UTF_8);
    private static final String SUBMITTED_NAME = "report.pdf";
    private static final String NEW_ORIGINAL_NAME = "20261210-1-report.pdf";
    private static final String GENERATED_NAME = "abc.pdf";
    private static final String OLD_KEY = "site/public/files/v1/old.pdf";
    private static final String PUBLIC_CACHE = "public, max-age=31536000, immutable";
    private static final String PRIVATE_CACHE = "private, max-age=0, no-store";
    private static final String KEY_VERSION = "\\d{17}-[0-9a-f]{8}";
    private static final MediaFileSizeReductionResult NO_REDUCTION =
        MediaFileSizeReductionResult.NO;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private S3StorageClient client;
    private S3StorageMediaObjectService mediaObjectService;
    private S3StorageMediaVisibilityService mediaVisibilityService;
    private S3StorageMediaAccess mediaAccess;
    private SettingService settingService;
    private MediaService mediaService;
    private EventHandlerManager eventHandlerManager;
    private MediaControllerService mediaControllerService;
    private FileUploader fileUploader;
    private HttpServletRequest request;
    private HttpServletResponse response;
    private AsyncContext asyncContext;
    private Part part;
    private ByteArrayOutputStream responseBody;
    private File tempFile;
    private S3StorageMediaUpDownloader instance;

    @BeforeMethod
    @SuppressWarnings("unchecked")
    public void setUp() throws Exception {
        client = mock(S3StorageClient.class);
        when(client.getPrefix()).thenReturn("site");
        S3StorageSettingService s3StorageSettingService = mock(S3StorageSettingService.class);
        when(s3StorageSettingService.getClient()).thenReturn(client);
        mediaObjectService = mock(S3StorageMediaObjectService.class);
        mediaVisibilityService = mock(S3StorageMediaVisibilityService.class);
        when(mediaVisibilityService.withMediaLock(anyLong(), Matchers.<Supplier<Object>>any()))
            .thenAnswer(invocation -> ((Supplier<Object>) invocation.getArguments()[1]).get());
        when(mediaVisibilityService.syncVisibilityQuietly(anyLong())).thenReturn(true);
        doAnswer(invocation -> {
            for (Object key : (Collection<Object>) invocation.getArguments()[1]) {
                client.removeObject((String) key);
            }
            return null;
        }).when(mediaVisibilityService).removeObjectsOrTrack(anyLong(), anyCollection());
        mediaAccess = mock(S3StorageMediaAccess.class);
        settingService = mock(SettingService.class);
        when(settingService.getMaxUploadFileSize()).thenReturn(MAX_UPLOAD_SIZE);
        mediaService = mock(MediaService.class);
        when(mediaService.generateMediaFileName(SUBMITTED_NAME, "pdf")).thenReturn(GENERATED_NAME);
        eventHandlerManager = mock(EventHandlerManager.class);
        mediaControllerService = mock(MediaControllerService.class);
        when(mediaControllerService.reduceMediaFileSize(
            anyLong(), anyLong(), any(MediaType.class), any(File.class)
        )).thenReturn(NO_REDUCTION);
        when(mediaControllerService.reduceMediaFileSize(
            anyLong(), anyLong(), any(MediaModel.class), any(MediaType.class),
            any(File.class), anyLong()
        )).thenReturn(NO_REDUCTION);
        when(mediaControllerService.generateNewMediaOriginalNameIfNeed(SUBMITTED_NAME))
            .thenReturn(NEW_ORIGINAL_NAME);
        fileUploader = mock(FileUploader.class);
        asyncContext = mock(AsyncContext.class);
        part = mock(Part.class);
        request = mock(HttpServletRequest.class);
        when(request.getPart("file")).thenReturn(part);
        when(request.getRequestURI()).thenReturn("/api/v1/media/add");
        when(request.getAsyncContext()).thenReturn(asyncContext);
        responseBody = new ByteArrayOutputStream();
        response = mock(HttpServletResponse.class);
        when(response.getOutputStream()).thenReturn(new CapturingOutputStream(responseBody));
        instance = new S3StorageMediaUpDownloader(
            new S3StorageMediaUpDownloader.Dependencies(
                s3StorageSettingService,
                mediaObjectService,
                mediaVisibilityService,
                mediaAccess,
                settingService,
                mediaService,
                mock(FileSystemManager.class),
                eventHandlerManager,
                objectMapper,
                mock(EzyInputStreamLoader.class),
                mock(ResourceDownloadManager.class),
                () -> mediaControllerService
            )
        ) {};
    }

    @Test
    public void uploadWithoutFileUploaderTest() {
        MediaUploadArguments arguments = MediaUploadArguments.builder()
            .action(UploadAction.ADD)
            .fileMetadata(newFileMetadata())
            .build();

        HttpNotAcceptableException e = expectThrows(
            HttpNotAcceptableException.class,
            () -> instance.upload(arguments)
        );

        assertEquals(e.getData(), Collections.singletonMap("fileUpload", "disabled"));
        verify(mediaControllerService, never()).validateMaxDiskUsage(anyLong());
    }

    @Test
    public void uploadOverDiskUsageTest() {
        doThrow(new IllegalStateException("disk is full"))
            .when(mediaControllerService).validateMaxDiskUsage(CONTENT.length);

        assertThrows(IllegalStateException.class, () -> instance.upload(newAddArguments(false)));

        verifyNoAccept();
    }

    @Test
    public void addMediaTest() throws Exception {
        MediaModel model = mockAddedMedia();
        FileUploadCallback callback = acceptUpload(newAddArguments(false));

        callback.onSuccess();

        String key = verifyStoredKey("application/pdf", PUBLIC_CACHE);
        assertTrue(key.matches("site/public/files/" + KEY_VERSION + "/abc\\.pdf"), key);
        ArgumentCaptor<AddMediaModel> addModel = ArgumentCaptor.forClass(AddMediaModel.class);
        verify(mediaService).addMedia(eq("ADMIN"), addModel.capture());
        assertEquals(addModel.getValue().getOwnerAdminId(), 1L);
        assertEquals(addModel.getValue().getOwnerUserId(), 0L);
        assertEquals(addModel.getValue().getFileName(), GENERATED_NAME);
        assertEquals(addModel.getValue().getOriginalFileName(), NEW_ORIGINAL_NAME);
        assertEquals(addModel.getValue().getMediaType(), "FILE");
        assertEquals(addModel.getValue().getMimeType(), "application/pdf");
        assertEquals(addModel.getValue().getFileSize(), CONTENT.length);
        assertFalse(addModel.getValue().isNotPublic());
        verify(mediaControllerService).saveMediaFileSizeReductionResult(10L, NO_REDUCTION, null);
        verify(mediaControllerService)
            .saveMediaOriginalNameIfNeed(10L, SUBMITTED_NAME, NEW_ORIGINAL_NAME);
        verify(mediaObjectService).saveMediaObject(10L, new S3StorageMediaObject(key));
        verify(mediaVisibilityService).withMediaLock(eq(10L), Matchers.<Supplier<Object>>any());
        verify(mediaVisibilityService).syncVisibilityQuietly(10L);
        MediaUploadedEvent event = captureEvent(MediaUploadedEvent.class);
        assertEquals(event.getByAdminId(), 1L);
        assertEquals(event.getByUserId(), 0L);
        assertSame(event.getMedia(), model);
        assertEquals(event.getMediaFilePath(), tempFile);
        verify(response).setStatus(200);
        assertEquals(responseText(), objectMapper.writeValueAsString(model));
        assertTempFolderRemoved();
    }

    @Test
    public void addNotPublicMediaStoresUnderPrivateTest() {
        mockAddedMedia();
        FileUploadCallback callback = acceptUpload(newAddArguments(true));

        callback.onSuccess();

        String key = verifyStoredKey("application/pdf", PRIVATE_CACHE);
        assertTrue(key.startsWith("site/private/files/"), key);
        ArgumentCaptor<AddMediaModel> addModel = ArgumentCaptor.forClass(AddMediaModel.class);
        verify(mediaService).addMedia(eq("ADMIN"), addModel.capture());
        assertTrue(addModel.getValue().isNotPublic());
        verify(response).setStatus(200);
    }

    @Test
    public void addMediaWithS3FailureTest() {
        doThrow(new S3StorageException("s3 is down"))
            .when(client).putObject(any(File.class), anyString(), anyString(), anyString());
        FileUploadCallback callback = acceptUpload(newAddArguments(false));

        callback.onSuccess();

        verify(response).setStatus(500);
        verify(mediaService, never()).addMedia(anyString(), any(AddMediaModel.class));
        verify(eventHandlerManager, never()).handleEvent(any());
        assertTempFolderRemoved();
    }

    @Test
    public void addMediaWithDatabaseFailureRollsBackTest() {
        mockAddedMedia();
        doThrow(new IllegalStateException("db is down"))
            .when(mediaObjectService).saveMediaObject(anyLong(), any(S3StorageMediaObject.class));
        FileUploadCallback callback = acceptUpload(newAddArguments(false));

        callback.onSuccess();

        String key = verifyStoredKey("application/pdf", PUBLIC_CACHE);
        verify(client).removeObject(key);
        verify(mediaVisibilityService)
            .removeObjectsOrTrack(10L, Collections.singleton(key));
        verify(mediaService).removeMediaPermanently(10L);
        verify(mediaVisibilityService, never()).syncVisibilityQuietly(anyLong());
        verify(eventHandlerManager, never()).handleEvent(any());
        verify(response).setStatus(500);
        assertTempFolderRemoved();
    }

    @Test
    public void addMediaRowFailureRemovesObjectsOnlyTest() {
        when(mediaService.addMedia(anyString(), any(AddMediaModel.class)))
            .thenThrow(new IllegalStateException("db is down"));
        FileUploadCallback callback = acceptUpload(newAddArguments(false));

        callback.onSuccess();

        String key = verifyStoredKey("application/pdf", PUBLIC_CACHE);
        verify(client).removeObject(key);
        verify(mediaService, never()).removeMediaPermanently(anyLong());
        verify(response).setStatus(500);
        assertTempFolderRemoved();
    }

    @Test
    public void overUploadSizeResponseTest() throws Exception {
        FileUploadCallback callback = acceptUpload(newAddArguments(false));

        callback.onFailure(new MaxUploadSizeException(MAX_UPLOAD_SIZE));

        assertEquals(responseText(), "{\"uploadSize\":\"over\"}");
        verify(response).setStatus(400);
        verify(mediaService, never()).addMedia(anyString(), any(AddMediaModel.class));
        assertTempFolderRemoved();
    }

    @Test
    public void otherUploadFailureResponseTest() throws Exception {
        FileUploadCallback callback = acceptUpload(newAddArguments(false));

        callback.onFailure(new IOException("connection reset"));

        assertEquals(responseText(), "");
        verify(response).setStatus(500);
        assertTempFolderRemoved();
    }

    @Test
    public void acceptFailureRemovesTempFolderTest() {
        doThrow(new IllegalStateException("async is not started")).when(fileUploader).accept(
            any(AsyncContext.class),
            any(Part.class),
            any(File.class),
            anyLong(),
            any(FileUploadCallback.class)
        );

        assertThrows(IllegalStateException.class, () -> instance.upload(newAddArguments(false)));

        ArgumentCaptor<File> file = ArgumentCaptor.forClass(File.class);
        verify(fileUploader).accept(
            eq(asyncContext),
            eq(part),
            file.capture(),
            eq(MAX_UPLOAD_SIZE),
            any(FileUploadCallback.class)
        );
        assertFalse(file.getValue().getParentFile().exists());
    }

    @Test
    public void replaceMediaTest() throws Exception {
        MediaModel media = mockExistingMedia(true);
        when(mediaObjectService.getMediaObject(5L)).thenReturn(new S3StorageMediaObject(OLD_KEY));
        MediaModel replaced = mockReplacedMedia();
        FileUploadCallback callback = acceptUpload(newReplaceArguments());

        callback.onSuccess();

        verify(mediaControllerService).reduceMediaFileSize(
            1L, 0L, media, MediaType.FILE, tempFile, 0L
        );
        String key = verifyStoredKey("application/pdf", PUBLIC_CACHE);
        assertTrue(key.matches("site/public/files/" + KEY_VERSION + "/old\\.pdf"), key);
        ArgumentCaptor<ReplaceMediaModel> replaceModel =
            ArgumentCaptor.forClass(ReplaceMediaModel.class);
        verify(mediaService).replaceMedia(replaceModel.capture());
        assertEquals(replaceModel.getValue().getMediaId(), 5L);
        assertEquals(replaceModel.getValue().getFileName(), "old.pdf");
        assertEquals(replaceModel.getValue().getMediaType(), "FILE");
        assertEquals(replaceModel.getValue().getMimeType(), "application/pdf");
        assertEquals(replaceModel.getValue().getFileSize(), CONTENT.length);
        verify(mediaControllerService).saveMediaFileSizeReductionResult(5L, NO_REDUCTION, "old.pdf");
        verify(mediaObjectService).saveMediaObject(5L, new S3StorageMediaObject(key));
        verify(mediaService, never()).saveMediaReplacedFileNameIfNotExists(anyLong(), anyString());
        verify(client).removeObject(OLD_KEY);
        verify(mediaVisibilityService)
            .removeObjectsOrTrack(5L, Collections.singleton(OLD_KEY));
        verify(mediaVisibilityService).withMediaLock(eq(5L), Matchers.<Supplier<Object>>any());
        verify(mediaVisibilityService).syncVisibilityQuietly(5L);
        MediaReplacedEvent event = captureEvent(MediaReplacedEvent.class);
        assertEquals(event.getByAdminId(), 2L);
        assertEquals(event.getByUserId(), 3L);
        assertSame(event.getMedia(), replaced);
        assertEquals(event.getMediaFilePath(), tempFile);
        verify(response).setStatus(200);
        assertEquals(responseText(), objectMapper.writeValueAsString(replaced));
        assertTempFolderRemoved();
    }

    @Test
    public void replaceKeepsReplacedObjectTest() {
        mockExistingMedia(true);
        when(mediaObjectService.getMediaObject(5L)).thenReturn(new S3StorageMediaObject(OLD_KEY));
        when(settingService.isAllowKeepingReplacedMedia()).thenReturn(true);
        mockReplacedMedia();
        FileUploadCallback callback = acceptUpload(newReplaceArguments());

        callback.onSuccess();

        ArgumentCaptor<String> replacedName = ArgumentCaptor.forClass(String.class);
        verify(mediaService).saveMediaReplacedFileNameIfNotExists(eq(5L), replacedName.capture());
        assertTrue(replacedName.getValue().matches("replaced_\\d{17}Z_old\\.pdf"));
        verify(mediaService).saveMediaSlugIfNotExists(5L, replacedName.getValue());
        ArgumentCaptor<S3StorageMediaObject> saved =
            ArgumentCaptor.forClass(S3StorageMediaObject.class);
        verify(mediaObjectService).saveMediaObject(eq(5L), saved.capture());
        assertEquals(saved.getValue().getKeyByName(replacedName.getValue()), OLD_KEY);
        verify(client, never()).removeObject(OLD_KEY);
        verify(response).setStatus(200);
    }

    @Test
    public void replaceRestrictedMediaStoresUnderPrivateTest() {
        mockExistingMedia(false);
        mockReplacedMedia();
        FileUploadCallback callback = acceptUpload(newReplaceArguments());

        callback.onSuccess();

        String key = verifyStoredKey("application/pdf", PRIVATE_CACHE);
        assertTrue(key.startsWith("site/private/files/"), key);
        verify(mediaObjectService).saveMediaObject(5L, new S3StorageMediaObject(key));
        verify(client, never()).removeObject(anyString());
        verify(response).setStatus(200);
    }

    @Test
    public void replaceWithDatabaseFailureKeepsOldObjectTest() {
        mockExistingMedia(true);
        when(mediaObjectService.getMediaObject(5L)).thenReturn(new S3StorageMediaObject(OLD_KEY));
        when(mediaService.replaceMedia(any(ReplaceMediaModel.class)))
            .thenThrow(new IllegalStateException("db is down"));
        FileUploadCallback callback = acceptUpload(newReplaceArguments());

        callback.onSuccess();

        String key = verifyStoredKey("application/pdf", PUBLIC_CACHE);
        verify(client).removeObject(key);
        verify(client, never()).removeObject(OLD_KEY);
        verify(mediaObjectService, never()).saveMediaObject(anyLong(), any());
        verify(eventHandlerManager, never()).handleEvent(any());
        verify(response).setStatus(500);
        assertTempFolderRemoved();
    }

    @Test
    public void replaceMissingMediaTest() {
        assertThrows(MediaNotFoundException.class, () -> instance.upload(newReplaceArguments()));

        verifyNoAccept();
    }

    private MediaModel mockAddedMedia() {
        MediaModel model = MediaModel.builder()
            .id(10L)
            .name(GENERATED_NAME)
            .originalName(NEW_ORIGINAL_NAME)
            .type(MediaType.FILE)
            .typeText("FILE")
            .mimeType("application/pdf")
            .fileSize(CONTENT.length)
            .publicMedia(true)
            .status("ADDED")
            .build();
        when(mediaService.addMedia(eq("ADMIN"), any(AddMediaModel.class))).thenReturn(model);
        return model;
    }

    private MediaModel mockExistingMedia(boolean readable) {
        MediaModel media = MediaModel.builder()
            .id(5L)
            .name("old.pdf")
            .type(MediaType.FILE)
            .typeText("FILE")
            .publicMedia(true)
            .status("ADDED")
            .build();
        when(mediaService.getMediaById(5L)).thenReturn(media);
        when(mediaAccess.isAnonymouslyReadable(media)).thenReturn(readable);
        return media;
    }

    private MediaModel mockReplacedMedia() {
        MediaModel replaced = MediaModel.builder()
            .id(5L)
            .name("old.pdf")
            .type(MediaType.FILE)
            .typeText("FILE")
            .mimeType("application/pdf")
            .fileSize(CONTENT.length)
            .publicMedia(true)
            .status("ADDED")
            .build();
        when(mediaService.replaceMedia(any(ReplaceMediaModel.class))).thenReturn(replaced);
        return replaced;
    }

    private FileUploadCallback acceptUpload(MediaUploadArguments arguments) {
        instance.upload(arguments);
        ArgumentCaptor<File> file = ArgumentCaptor.forClass(File.class);
        ArgumentCaptor<FileUploadCallback> callback =
            ArgumentCaptor.forClass(FileUploadCallback.class);
        verify(fileUploader).accept(
            eq(asyncContext),
            eq(part),
            file.capture(),
            eq(MAX_UPLOAD_SIZE),
            callback.capture()
        );
        tempFile = file.getValue();
        try {
            Files.write(tempFile.toPath(), CONTENT);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return callback.getValue();
    }

    private String verifyStoredKey(String mimeType, String cacheControl) {
        ArgumentCaptor<String> key = ArgumentCaptor.forClass(String.class);
        verify(client).putObject(eq(tempFile), key.capture(), eq(mimeType), eq(cacheControl));
        return key.getValue();
    }

    private <T> T captureEvent(Class<T> eventType) {
        ArgumentCaptor<Object> event = ArgumentCaptor.forClass(Object.class);
        verify(eventHandlerManager).handleEvent(event.capture());
        assertTrue(eventType.isInstance(event.getValue()), String.valueOf(event.getValue()));
        return eventType.cast(event.getValue());
    }

    private void verifyNoAccept() {
        verify(fileUploader, never()).accept(
            any(AsyncContext.class),
            any(Part.class),
            any(File.class),
            anyLong(),
            any(FileUploadCallback.class)
        );
    }

    private void assertTempFolderRemoved() {
        assertFalse(tempFile.getParentFile().exists(), tempFile.getParent());
    }

    private String responseText() throws IOException {
        return responseBody.toString(StandardCharsets.UTF_8.name());
    }

    private MediaUploadArguments newAddArguments(boolean notPublic) {
        return MediaUploadArguments.builder()
            .fileUploader(fileUploader)
            .request(request)
            .response(response)
            .uploadFrom("ADMIN")
            .action(UploadAction.ADD)
            .fileMetadata(newFileMetadata())
            .ownerAdminId(1L)
            .byAdminId(1L)
            .notPublic(notPublic)
            .build();
    }

    private MediaUploadArguments newReplaceArguments() {
        return MediaUploadArguments.builder()
            .fileUploader(fileUploader)
            .request(request)
            .response(response)
            .uploadFrom("ADMIN")
            .action(UploadAction.REPLACE)
            .mediaId(5L)
            .fileMetadata(newFileMetadata())
            .ownerAdminId(1L)
            .byAdminId(2L)
            .byUserId(3L)
            .build();
    }

    private static FileMetadata newFileMetadata() {
        return FileMetadata.builder()
            .mimeType("application/pdf")
            .extension("pdf")
            .mediaType(MediaType.FILE)
            .fileSize(CONTENT.length)
            .submittedFileName(SUBMITTED_NAME)
            .build();
    }

    private static <T extends Throwable> T expectThrows(Class<T> type, Runnable runnable) {
        try {
            runnable.run();
        } catch (Throwable e) {
            if (type.isInstance(e)) {
                return type.cast(e);
            }
            throw new AssertionError("unexpected exception", e);
        }
        throw new AssertionError("expected " + type.getName());
    }

    private static final class CapturingOutputStream extends ServletOutputStream {

        private final ByteArrayOutputStream target;

        private CapturingOutputStream(ByteArrayOutputStream target) {
            this.target = target;
        }

        @Override
        public boolean isReady() {
            return true;
        }

        @Override
        public void setWriteListener(WriteListener writeListener) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void write(int b) {
            target.write(b);
        }
    }
}
