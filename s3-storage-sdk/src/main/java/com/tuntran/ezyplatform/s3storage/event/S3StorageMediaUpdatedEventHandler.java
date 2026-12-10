package com.tuntran.ezyplatform.s3storage.event;

import com.tuntran.ezyplatform.s3storage.service.S3StorageMediaVisibilityService;
import org.youngmonkeys.ezyplatform.event.MediaUpdatedEvent;
import org.youngmonkeys.ezyplatform.event.MediaUpdatedEventHandler;
import org.youngmonkeys.ezyplatform.model.MediaModel;

public abstract class S3StorageMediaUpdatedEventHandler extends MediaUpdatedEventHandler {

    private final S3StorageMediaVisibilityService mediaVisibilityService;

    protected S3StorageMediaUpdatedEventHandler(
        S3StorageMediaVisibilityService mediaVisibilityService
    ) {
        this.mediaVisibilityService = mediaVisibilityService;
    }

    @Override
    protected void processEventData(MediaUpdatedEvent event) {
        MediaModel media = event.getMedia();
        if (media == null) {
            return;
        }
        try {
            mediaVisibilityService.syncVisibility(media.getId());
        } catch (Exception e) {
            logger.error(
                "can not move s3 objects of media: {} to {} prefix, kept the current keys",
                media.getId(),
                media.isPublicMedia() ? "public" : "private",
                e
            );
        }
    }
}
