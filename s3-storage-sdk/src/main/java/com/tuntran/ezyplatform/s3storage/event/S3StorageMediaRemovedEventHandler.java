package com.tuntran.ezyplatform.s3storage.event;

import com.tuntran.ezyplatform.s3storage.service.S3StorageMediaVisibilityService;
import org.youngmonkeys.ezyplatform.event.MediaRemovedEvent;
import org.youngmonkeys.ezyplatform.event.MediaRemovedEventHandler;
import org.youngmonkeys.ezyplatform.model.MediaModel;

public abstract class S3StorageMediaRemovedEventHandler extends MediaRemovedEventHandler {

    private final S3StorageMediaVisibilityService mediaVisibilityService;

    protected S3StorageMediaRemovedEventHandler(
        S3StorageMediaVisibilityService mediaVisibilityService
    ) {
        this.mediaVisibilityService = mediaVisibilityService;
    }

    @Override
    protected void processEventData(MediaRemovedEvent event) {
        MediaModel media = event.getMedia();
        if (media != null) {
            mediaVisibilityService.syncVisibilityQuietly(media.getId());
        }
    }
}
