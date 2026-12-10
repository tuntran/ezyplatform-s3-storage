package com.tuntran.ezyplatform.s3storage.web.service;

import com.tvd12.ezyfox.bean.annotation.EzySingleton;
import com.tvd12.ezyfox.util.EzyLoggable;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@EzySingleton
public class WebS3StorageSubscriptionService extends EzyLoggable {

    private final Map<String, String> sourceByEmail = new ConcurrentHashMap<>();

    public void subscribe(String email, String source) {
        String normalizedEmail = email.trim().toLowerCase();
        sourceByEmail.put(normalizedEmail, source == null ? "unknown" : source);
        logger.info(
            "new subscription: {} from: {}, total: {}",
            normalizedEmail,
            source,
            sourceByEmail.size()
        );
    }
}
