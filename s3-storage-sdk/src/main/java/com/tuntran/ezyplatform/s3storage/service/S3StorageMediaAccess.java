package com.tuntran.ezyplatform.s3storage.service;

import org.youngmonkeys.ezyplatform.model.MediaModel;
import org.youngmonkeys.ezyplatform.service.MediaService;

import java.util.function.Predicate;

public class S3StorageMediaAccess {

    private final MediaService mediaService;
    private final Predicate<String> publicStatusPredicate;

    public S3StorageMediaAccess(
        MediaService mediaService,
        Predicate<String> publicStatusPredicate
    ) {
        this.mediaService = mediaService;
        this.publicStatusPredicate = publicStatusPredicate;
    }

    public boolean isAnonymouslyReadable(MediaModel media) {
        return media != null
            && media.isPublicMedia()
            && publicStatusPredicate.test(media.getStatus())
            && !mediaService.isAccessToOwnerOnlyByMediaId(media.getId())
            && !mediaService.isPaymentRequiredByMediaId(media.getId());
    }
}
