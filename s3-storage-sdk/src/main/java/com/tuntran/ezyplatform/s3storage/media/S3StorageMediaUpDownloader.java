package com.tuntran.ezyplatform.s3storage.media;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tuntran.ezyplatform.s3storage.client.S3StorageClient;
import com.tuntran.ezyplatform.s3storage.client.S3StorageException;
import com.tuntran.ezyplatform.s3storage.model.S3StorageMediaObject;
import com.tuntran.ezyplatform.s3storage.model.S3StorageObjectInfo;
import com.tuntran.ezyplatform.s3storage.service.S3StorageMediaAccess;
import com.tuntran.ezyplatform.s3storage.service.S3StorageMediaObjectService;
import com.tuntran.ezyplatform.s3storage.service.S3StorageMediaVisibilityService;
import com.tuntran.ezyplatform.s3storage.service.S3StorageSettingService;
import com.tuntran.ezyplatform.s3storage.util.S3StorageObjectKeys;
import com.tvd12.ezyfox.concurrent.EzyLazyInitializer;
import com.tvd12.ezyfox.stream.EzyInputStreamLoader;
import com.tvd12.ezyfox.util.EzyLoggable;
import com.tvd12.ezyhttp.core.exception.HttpNotAcceptableException;
import com.tvd12.ezyhttp.core.exception.MaxUploadSizeException;
import com.tvd12.ezyhttp.core.resources.ResourceDownloadManager;
import com.tvd12.ezyhttp.server.core.handler.ResourceRequestHandler;
import com.tvd12.ezyhttp.server.core.request.RequestArguments;
import com.tvd12.ezyhttp.server.core.resources.FileUploadCallback;
import com.tvd12.ezyhttp.server.core.resources.FileUploader;
import org.youngmonkeys.ezyplatform.controller.service.MediaControllerService;
import org.youngmonkeys.ezyplatform.data.FileMetadata;
import org.youngmonkeys.ezyplatform.data.MediaFileSizeReductionResult;
import org.youngmonkeys.ezyplatform.entity.UploadAction;
import org.youngmonkeys.ezyplatform.event.EventHandlerManager;
import org.youngmonkeys.ezyplatform.event.MediaDownloadEvent;
import org.youngmonkeys.ezyplatform.event.MediaReplacedEvent;
import org.youngmonkeys.ezyplatform.event.MediaUploadedEvent;
import org.youngmonkeys.ezyplatform.exception.MediaNotFoundException;
import org.youngmonkeys.ezyplatform.io.FolderProxy;
import org.youngmonkeys.ezyplatform.manager.FileSystemManager;
import org.youngmonkeys.ezyplatform.media.MediaDeleteArguments;
import org.youngmonkeys.ezyplatform.media.MediaDownloadArguments;
import org.youngmonkeys.ezyplatform.media.MediaUpDownloader;
import org.youngmonkeys.ezyplatform.media.MediaUploadArguments;
import org.youngmonkeys.ezyplatform.model.AddMediaModel;
import org.youngmonkeys.ezyplatform.model.MediaDetailsModel;
import org.youngmonkeys.ezyplatform.model.MediaModel;
import org.youngmonkeys.ezyplatform.model.ReplaceMediaModel;
import org.youngmonkeys.ezyplatform.service.MediaService;
import org.youngmonkeys.ezyplatform.service.SettingService;

import javax.servlet.AsyncContext;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.Part;
import java.io.File;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.function.Supplier;

import static com.tuntran.ezyplatform.s3storage.constant.S3StorageConstants.UP_DOWN_LOADER_NAME;
import static com.tuntran.ezyplatform.s3storage.util.S3StorageCacheControls.redirectCacheControl;
import static com.tvd12.ezyfox.io.EzyStrings.isBlank;
import static java.util.Collections.singletonMap;
import static org.youngmonkeys.ezyplatform.constant.CommonConstants.MEDIA_FILE_TIME_FORMATTER;
import static org.youngmonkeys.ezyplatform.constant.CommonConstants.NULL_STRING;
import static org.youngmonkeys.ezyplatform.constant.CommonConstants.PREFIX_REPLACED_MEDIA_FILE;
import static org.youngmonkeys.ezyplatform.constant.CommonConstants.ZERO_LONG;
import static org.youngmonkeys.ezyplatform.util.MediaTypes.getMediaFolder;

public abstract class S3StorageMediaUpDownloader
    extends EzyLoggable
    implements MediaUpDownloader {

    public static final String HEADER_LOCATION = "Location";
    public static final String HEADER_CACHE_CONTROL = "Cache-Control";
    private static final byte[] OVER_UPLOAD_SIZE_MESSAGE =
        "{\"uploadSize\":\"over\"}".getBytes();

    private final S3StorageSettingService s3StorageSettingService;
    private final S3StorageMediaObjectService mediaObjectService;
    private final S3StorageMediaVisibilityService mediaVisibilityService;
    private final S3StorageMediaAccess mediaAccess;
    private final S3StorageMediaFiles mediaFiles;
    private final SettingService settingService;
    private final MediaService mediaService;
    private final FileSystemManager fileSystemManager;
    private final EventHandlerManager eventHandlerManager;
    private final ObjectMapper objectMapper;
    private final EzyInputStreamLoader inputStreamLoader;
    private final ResourceDownloadManager resourceDownloadManager;
    private final EzyLazyInitializer<MediaControllerService> mediaControllerService;

    protected S3StorageMediaUpDownloader(Dependencies dependencies) {
        this.s3StorageSettingService = dependencies.s3StorageSettingService;
        this.mediaObjectService = dependencies.mediaObjectService;
        this.mediaVisibilityService = dependencies.mediaVisibilityService;
        this.mediaAccess = dependencies.mediaAccess;
        this.mediaFiles = new S3StorageMediaFiles(
            dependencies.s3StorageSettingService::getClient,
            keys -> dependencies.mediaVisibilityService.trackStaleObjects(0L, keys)
        );
        this.settingService = dependencies.settingService;
        this.mediaService = dependencies.mediaService;
        this.fileSystemManager = dependencies.fileSystemManager;
        this.eventHandlerManager = dependencies.eventHandlerManager;
        this.objectMapper = dependencies.objectMapper;
        this.inputStreamLoader = dependencies.inputStreamLoader;
        this.resourceDownloadManager = dependencies.resourceDownloadManager;
        this.mediaControllerService = new EzyLazyInitializer<>(
            dependencies.mediaControllerServiceSupplier::get
        );
    }

    @Override
    public void upload(MediaUploadArguments arguments) {
        FileUploader fileUploader = arguments.getFileUploader();
        if (fileUploader == null) {
            throw new HttpNotAcceptableException(
                singletonMap("fileUpload", "disabled")
            );
        }
        FileMetadata fileMetadata = arguments.getFileMetadata();
        mediaControllerService.get().validateMaxDiskUsage(fileMetadata.getFileSize());
        HttpServletRequest request = arguments.getRequest();
        Part filePart = getFilePart(request);
        boolean replace = arguments.getAction() == UploadAction.REPLACE;
        MediaModel media = replace ? getMediaOrThrow(arguments.getMediaId()) : null;
        String fileName = replace
            ? media.getName()
            : mediaService.generateMediaFileName(
                fileMetadata.getSubmittedFileName(),
                fileMetadata.getExtension()
            );
        File tempFile = mediaFiles.newTempFile(fileName);
        UploadContext context = new UploadContext(
            arguments,
            media,
            fileName,
            tempFile,
            request.getRequestURI()
        );
        try {
            fileUploader.accept(
                request.getAsyncContext(),
                filePart,
                tempFile,
                settingService.getMaxUploadFileSize(),
                newUploadCallback(context)
            );
        } catch (RuntimeException e) {
            mediaFiles.deleteTempFolder(tempFile);
            throw e;
        }
    }

    private FileUploadCallback newUploadCallback(UploadContext context) {
        return new FileUploadCallback() {
            @Override
            public void onSuccess() {
                try {
                    if (context.media == null) {
                        addMedia(context);
                    } else {
                        replaceMedia(context);
                    }
                    context.getResponse().setStatus(HttpServletResponse.SC_OK);
                } catch (Exception e) {
                    handleUploadFailure(context, e);
                } finally {
                    mediaFiles.deleteTempFolder(context.tempFile);
                }
            }

            @Override
            public void onFailure(Exception e) {
                try {
                    handleUploadFailure(context, e);
                } finally {
                    mediaFiles.deleteTempFolder(context.tempFile);
                }
            }
        };
    }

    private void addMedia(UploadContext context) throws Exception {
        MediaUploadArguments arguments = context.arguments;
        FileMetadata fileMetadata = arguments.getFileMetadata();
        MediaFileSizeReductionResult reduceResult = mediaControllerService.get()
            .reduceMediaFileSize(
                arguments.getOwnerAdminId(),
                arguments.getOwnerUserId(),
                fileMetadata.getMediaType(),
                context.tempFile
            );
        S3StorageStoredMediaFile storedFile = mediaFiles.store(
            context.tempFile,
            context.fileName,
            fileMetadata,
            reduceResult,
            !arguments.isNotPublic()
        );
        MediaModel model = saveAddedMedia(arguments, reduceResult, storedFile);
        eventHandlerManager.handleEvent(
            MediaUploadedEvent.builder()
                .byAdminId(arguments.getOwnerAdminId())
                .byUserId(arguments.getOwnerUserId())
                .media(model)
                .mediaFilePath(storedFile.getFile())
                .build()
        );
        writeResponse(context.getResponse(), model);
    }

    private MediaModel saveAddedMedia(
        MediaUploadArguments arguments,
        MediaFileSizeReductionResult reduceResult,
        S3StorageStoredMediaFile storedFile
    ) {
        FileMetadata fileMetadata = arguments.getFileMetadata();
        MediaControllerService controllerService = mediaControllerService.get();
        MediaModel model = null;
        try {
            String submittedFileName = fileMetadata.getSubmittedFileName();
            String newOriginalFileName = controllerService
                .generateNewMediaOriginalNameIfNeed(submittedFileName);
            MediaModel addedMedia = mediaService.addMedia(
                arguments.getUploadFrom(),
                AddMediaModel.builder()
                    .ownerAdminId(arguments.getOwnerAdminId())
                    .ownerUserId(arguments.getOwnerUserId())
                    .fileName(storedFile.getFileName())
                    .originalFileName(newOriginalFileName)
                    .mediaType(fileMetadata.getMediaTypeText())
                    .mimeType(storedFile.getMimeType())
                    .fileSize(storedFile.getFileSize())
                    .notPublic(arguments.isNotPublic())
                    .build()
            );
            model = addedMedia;
            long mediaId = addedMedia.getId();
            mediaVisibilityService.withMediaLock(mediaId, () -> {
                controllerService.saveMediaFileSizeReductionResult(
                    mediaId,
                    reduceResult,
                    NULL_STRING
                );
                controllerService.saveMediaOriginalNameIfNeed(
                    mediaId,
                    submittedFileName,
                    newOriginalFileName
                );
                mediaObjectService.saveMediaObject(mediaId, storedFile.toMediaObject());
                return mediaVisibilityService.syncVisibilityQuietly(mediaId);
            });
            return addedMedia;
        } catch (RuntimeException e) {
            rollbackAddedMedia(model, storedFile);
            throw e;
        }
    }

    private void replaceMedia(UploadContext context) throws Exception {
        MediaUploadArguments arguments = context.arguments;
        FileMetadata fileMetadata = arguments.getFileMetadata();
        MediaFileSizeReductionResult reduceResult = mediaControllerService.get()
            .reduceMediaFileSize(
                arguments.getOwnerAdminId(),
                arguments.getOwnerUserId(),
                context.media,
                fileMetadata.getMediaType(),
                context.tempFile,
                ZERO_LONG
            );
        long mediaId = context.media.getId();
        S3StorageStoredMediaFile storedFile = mediaFiles.store(
            context.tempFile,
            context.fileName,
            fileMetadata,
            reduceResult,
            mediaAccess.isAnonymouslyReadable(getMediaOrThrow(mediaId))
        );
        MediaModel model = mediaVisibilityService.withMediaLock(
            mediaId,
            () -> saveReplacedMedia(context, reduceResult, storedFile)
        );
        eventHandlerManager.handleEvent(
            MediaReplacedEvent.builder()
                .byAdminId(arguments.getByAdminId())
                .byUserId(arguments.getByUserId())
                .media(model)
                .mediaFilePath(storedFile.getFile())
                .build()
        );
        writeResponse(context.getResponse(), model);
    }

    private MediaModel saveReplacedMedia(
        UploadContext context,
        MediaFileSizeReductionResult reduceResult,
        S3StorageStoredMediaFile storedFile
    ) {
        long mediaId = context.media.getId();
        S3StorageMediaObject oldObject = mediaObjectService.getMediaObject(mediaId);
        String replacedFileName = oldObject != null && settingService.isAllowKeepingReplacedMedia()
            ? newReplacedFileName(context.fileName)
            : NULL_STRING;
        S3StorageMediaObject newObject = oldObject == null
            ? storedFile.toMediaObject()
            : oldObject.replace(storedFile.toMediaObject(), replacedFileName);
        MediaModel model;
        try {
            model = mediaService.replaceMedia(
                ReplaceMediaModel.builder()
                    .mediaId(mediaId)
                    .fileName(storedFile.getFileName())
                    .mediaType(context.arguments.getFileMetadata().getMediaTypeText())
                    .mimeType(storedFile.getMimeType())
                    .fileSize(storedFile.getFileSize())
                    .build()
            );
            mediaControllerService.get().saveMediaFileSizeReductionResult(
                mediaId,
                reduceResult,
                context.fileName
            );
            saveReplacedFileName(mediaId, replacedFileName);
            mediaObjectService.saveMediaObject(mediaId, newObject);
        } catch (RuntimeException e) {
            mediaVisibilityService.removeObjectsOrTrack(
                mediaId,
                storedFile.toMediaObject().getAllKeys()
            );
            throw e;
        }
        if (oldObject != null) {
            mediaVisibilityService.removeObjectsOrTrack(
                mediaId,
                oldObject.getObsoleteKeys(newObject)
            );
        }
        mediaVisibilityService.syncVisibilityQuietly(mediaId);
        return model;
    }

    private void saveReplacedFileName(long mediaId, String replacedFileName) {
        if (isBlank(replacedFileName)) {
            return;
        }
        mediaService.saveMediaReplacedFileNameIfNotExists(mediaId, replacedFileName);
        mediaService.saveMediaSlugIfNotExists(mediaId, replacedFileName);
    }

    private void rollbackAddedMedia(
        MediaModel model,
        S3StorageStoredMediaFile storedFile
    ) {
        mediaVisibilityService.removeObjectsOrTrack(
            model == null ? ZERO_LONG : model.getId(),
            storedFile.toMediaObject().getAllKeys()
        );
        if (model == null) {
            return;
        }
        try {
            mediaService.removeMediaPermanently(model.getId());
        } catch (Exception e) {
            logger.warn("can not rollback media: {}", model.getId(), e);
        }
    }

    private void handleUploadFailure(UploadContext context, Exception e) {
        HttpServletResponse response = context.getResponse();
        if (e instanceof MaxUploadSizeException) {
            try {
                response.getOutputStream().write(OVER_UPLOAD_SIZE_MESSAGE);
            } catch (Exception ex) {
                logger.info("write upload size error response failed", ex);
            }
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        } else {
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
        logger.warn("s3 storage accept request: {} error", context.requestUri, e);
    }

    private void writeResponse(
        HttpServletResponse response,
        MediaModel model
    ) throws Exception {
        byte[] responseBytes = objectMapper
            .writeValueAsString(model)
            .getBytes();
        response.getOutputStream().write(responseBytes);
    }

    @Override
    public void download(MediaDownloadArguments arguments) {
        MediaModel media = arguments.getMedia();
        RequestArguments requestArguments = arguments.getRequestArguments();
        String requestedName = arguments.getRequestedName();
        S3StorageMediaObject mediaObject = mediaObjectService.getMediaObject(media.getId());
        if (mediaObject == null) {
            fireDownloadEvent(arguments);
            downloadLocalFile(requestArguments, media, requestedName);
            return;
        }
        S3StorageClient client = s3StorageSettingService.getClient();
        String prefix = client.getPrefix();
        boolean readable = mediaAccess.isAnonymouslyReadable(media);
        String key = mediaObject.getKeyByName(requestedName);
        if (!readable && !S3StorageObjectKeys.isPrivateKey(prefix, key)) {
            key = getKeyAfterSync(media.getId(), requestedName);
            if (!S3StorageObjectKeys.isPrivateKey(prefix, key)) {
                logger.warn(
                    "s3 object of restricted media: {} is not private yet, refused to serve it",
                    media.getId()
                );
                throw new MediaNotFoundException(media.getName());
            }
        }
        boolean publicUrl = readable
            && S3StorageObjectKeys.isPublicKey(prefix, key)
            && client.canServePublicUrl();
        String location = publicUrl
            ? client.publicUrl(key)
            : client.presignedGetUrl(key);
        fireDownloadEvent(arguments);
        HttpServletResponse response = requestArguments.getResponse();
        response.setStatus(HttpServletResponse.SC_FOUND);
        response.setHeader(HEADER_LOCATION, location);
        response.setHeader(HEADER_CACHE_CONTROL, redirectCacheControl(publicUrl));
        if (requestArguments.isAsyncStarted()) {
            AsyncContext asyncContext = requestArguments.getAsyncContext();
            asyncContext.complete();
        }
    }

    private String getKeyAfterSync(long mediaId, String requestedName) {
        if (!mediaVisibilityService.syncVisibilityForRequest(mediaId)) {
            return null;
        }
        S3StorageMediaObject synced = mediaObjectService.getMediaObject(mediaId);
        return synced == null ? null : synced.getKeyByName(requestedName);
    }

    private void fireDownloadEvent(MediaDownloadArguments arguments) {
        eventHandlerManager.handleEvent(
            MediaDownloadEvent.builder()
                .requestArguments(arguments.getRequestArguments())
                .byAdminId(arguments.getByAdminId())
                .byUserId(arguments.getByUserId())
                .media(arguments.getMedia())
                .build()
        );
    }

    private void downloadLocalFile(
        RequestArguments requestArguments,
        MediaModel media,
        String requestedName
    ) {
        String containerFolder = getMediaFolder(media.getTypeText());
        String mediaName = media.getName();
        File resourcePath = fileSystemManager.getMediaFilePath(
            containerFolder,
            requestedName
        );
        if (!resourcePath.exists()) {
            resourcePath = fileSystemManager.getMediaFilePath(
                containerFolder,
                mediaName
            );
        }
        if (!resourcePath.exists()) {
            throw new MediaNotFoundException(mediaName);
        }
        String extension = FolderProxy.getFileExtension(mediaName);
        ResourceRequestHandler handler = new ResourceRequestHandler(
            resourcePath.toString(),
            resourcePath.toString(),
            extension,
            inputStreamLoader,
            resourceDownloadManager
        );
        try {
            handler.handle(requestArguments);
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new S3StorageException("can not download local media: " + mediaName, e);
        }
    }

    @Override
    public void delete(MediaDeleteArguments arguments) {
        MediaModel media = arguments.getMedia();
        if (mediaObjectService.getMediaObject(media.getId()) != null) {
            mediaVisibilityService.deleteMediaObjectsQuietly(media.getId());
        }
        FolderProxy.deleteFile(
            fileSystemManager.getMediaFilePath(
                getMediaFolder(media.getTypeText()),
                media.getName()
            )
        );
    }

    @Override
    public MediaDetailsModel getMediaDetails(
        long byAdminId,
        long byUserId,
        MediaModel media
    ) {
        long mediaId = media.getId();
        S3StorageMediaObject mediaObject = mediaObjectService.getMediaObject(mediaId);
        if (mediaObject == null) {
            return null;
        }
        return MediaDetailsModel.fromMediaModel(media)
            .width(mediaObject.getWidth())
            .height(mediaObject.getHeight())
            .size(getStoredFileSize(media, mediaObject))
            .originalSizeFileName(mediaService.getOriginalSizeFileNameByMediaId(mediaId))
            .paymentRequired(mediaService.isPaymentRequiredByMediaId(mediaId))
            .accessToOwnerOnly(mediaService.isAccessToOwnerOnlyByMediaId(mediaId))
            .build();
    }

    private long getStoredFileSize(MediaModel media, S3StorageMediaObject mediaObject) {
        if (media.getFileSize() > ZERO_LONG) {
            return media.getFileSize();
        }
        try {
            S3StorageObjectInfo info = s3StorageSettingService
                .getClient()
                .statObject(mediaObject.getKey());
            return info == null ? ZERO_LONG : info.getSize();
        } catch (RuntimeException e) {
            logger.warn("can not stat s3 object of media: {}", media.getId(), e);
            return ZERO_LONG;
        }
    }

    private MediaModel getMediaOrThrow(long mediaId) {
        MediaModel media = mediaService.getMediaById(mediaId);
        if (media == null) {
            throw new MediaNotFoundException(mediaId);
        }
        return media;
    }

    private static Part getFilePart(HttpServletRequest request) {
        try {
            Part filePart = request.getPart("file");
            if (filePart == null) {
                Collection<Part> parts = request.getParts();
                if (!parts.isEmpty()) {
                    filePart = parts.iterator().next();
                }
            }
            return filePart;
        } catch (Exception e) {
            throw new S3StorageException("can not read uploaded file part", e);
        }
    }

    public static String newReplacedFileName(String fileName) {
        return PREFIX_REPLACED_MEDIA_FILE
            + MEDIA_FILE_TIME_FORMATTER.format(LocalDateTime.now(ZoneOffset.UTC))
            + "_"
            + fileName;
    }

    @Override
    public boolean isUploadSupported() {
        return true;
    }

    @Override
    public boolean isDownloadSupported() {
        return true;
    }

    @Override
    public boolean isDeleteSupported() {
        return true;
    }

    @Override
    public String getName() {
        return UP_DOWN_LOADER_NAME;
    }

    private static final class UploadContext {
        private final MediaUploadArguments arguments;
        private final MediaModel media;
        private final String fileName;
        private final File tempFile;
        private final String requestUri;

        private UploadContext(
            MediaUploadArguments arguments,
            MediaModel media,
            String fileName,
            File tempFile,
            String requestUri
        ) {
            this.arguments = arguments;
            this.media = media;
            this.fileName = fileName;
            this.tempFile = tempFile;
            this.requestUri = requestUri;
        }

        private HttpServletResponse getResponse() {
            return arguments.getResponse();
        }
    }

    public static final class Dependencies {
        private final S3StorageSettingService s3StorageSettingService;
        private final S3StorageMediaObjectService mediaObjectService;
        private final S3StorageMediaVisibilityService mediaVisibilityService;
        private final S3StorageMediaAccess mediaAccess;
        private final SettingService settingService;
        private final MediaService mediaService;
        private final FileSystemManager fileSystemManager;
        private final EventHandlerManager eventHandlerManager;
        private final ObjectMapper objectMapper;
        private final EzyInputStreamLoader inputStreamLoader;
        private final ResourceDownloadManager resourceDownloadManager;
        private final Supplier<MediaControllerService> mediaControllerServiceSupplier;

        public Dependencies(
            S3StorageSettingService s3StorageSettingService,
            S3StorageMediaObjectService mediaObjectService,
            S3StorageMediaVisibilityService mediaVisibilityService,
            S3StorageMediaAccess mediaAccess,
            SettingService settingService,
            MediaService mediaService,
            FileSystemManager fileSystemManager,
            EventHandlerManager eventHandlerManager,
            ObjectMapper objectMapper,
            EzyInputStreamLoader inputStreamLoader,
            ResourceDownloadManager resourceDownloadManager,
            Supplier<MediaControllerService> mediaControllerServiceSupplier
        ) {
            this.s3StorageSettingService = s3StorageSettingService;
            this.mediaObjectService = mediaObjectService;
            this.mediaVisibilityService = mediaVisibilityService;
            this.mediaAccess = mediaAccess;
            this.settingService = settingService;
            this.mediaService = mediaService;
            this.fileSystemManager = fileSystemManager;
            this.eventHandlerManager = eventHandlerManager;
            this.objectMapper = objectMapper;
            this.inputStreamLoader = inputStreamLoader;
            this.resourceDownloadManager = resourceDownloadManager;
            this.mediaControllerServiceSupplier = mediaControllerServiceSupplier;
        }
    }
}
