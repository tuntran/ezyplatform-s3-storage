package com.tuntran.ezyplatform.s3storage.admin.controller.service;

import com.tuntran.ezyplatform.s3storage.admin.converter.AdminS3StorageModelToResponseConverter;
import com.tuntran.ezyplatform.s3storage.admin.converter.AdminS3StorageRequestToModelConverter;
import com.tuntran.ezyplatform.s3storage.admin.model.S3StorageFailure;
import com.tuntran.ezyplatform.s3storage.admin.model.S3StoragePublicReadStatus;
import com.tuntran.ezyplatform.s3storage.admin.request.AdminSaveS3StorageSettingsRequest;
import com.tuntran.ezyplatform.s3storage.admin.response.AdminS3StorageConnectionResponse;
import com.tuntran.ezyplatform.s3storage.admin.response.AdminS3StoragePendingResponse;
import com.tuntran.ezyplatform.s3storage.admin.response.AdminS3StoragePublicReadResponse;
import com.tuntran.ezyplatform.s3storage.admin.response.AdminS3StorageSettingsResponse;
import com.tuntran.ezyplatform.s3storage.admin.service.AdminS3StorageMediaPendingService;
import com.tuntran.ezyplatform.s3storage.admin.service.AdminS3StorageSettingService;
import com.tuntran.ezyplatform.s3storage.admin.util.AdminS3StorageFailures;
import com.tuntran.ezyplatform.s3storage.admin.validator.AdminS3StorageSettingsValidator;
import com.tuntran.ezyplatform.s3storage.client.S3StorageClient;
import com.tuntran.ezyplatform.s3storage.client.S3StorageException;
import com.tuntran.ezyplatform.s3storage.model.S3StorageSettings;
import com.tuntran.ezyplatform.s3storage.util.S3StorageObjectKeys;
import com.tvd12.ezyfox.bean.annotation.EzySingleton;
import com.tvd12.ezyfox.util.EzyLoggable;
import com.tvd12.ezyhttp.core.exception.HttpBadRequestException;

import java.util.HashMap;
import java.util.Map;

import static com.tuntran.ezyplatform.s3storage.admin.model.S3StorageFailure.REASON_PRIVATE_EXPOSED;
import static com.tuntran.ezyplatform.s3storage.admin.model.S3StorageFailure.REASON_SETTINGS_INCOMPLETE;
import static com.tvd12.ezyfox.io.EzyStrings.isBlank;
import static java.util.Collections.singletonMap;

@EzySingleton
public class AdminS3StorageSettingControllerService extends EzyLoggable {

    public static final int MAX_PENDING_COUNT = 10000;

    private final AdminS3StorageSettingService settingService;
    private final AdminS3StorageMediaPendingService pendingService;
    private final AdminS3StorageSettingsValidator settingsValidator;
    private final AdminS3StorageRequestToModelConverter requestToModelConverter;
    private final AdminS3StorageModelToResponseConverter modelToResponseConverter;

    public AdminS3StorageSettingControllerService(
        AdminS3StorageSettingService settingService,
        AdminS3StorageMediaPendingService pendingService,
        AdminS3StorageSettingsValidator settingsValidator,
        AdminS3StorageRequestToModelConverter requestToModelConverter,
        AdminS3StorageModelToResponseConverter modelToResponseConverter
    ) {
        this.settingService = settingService;
        this.pendingService = pendingService;
        this.settingsValidator = settingsValidator;
        this.requestToModelConverter = requestToModelConverter;
        this.modelToResponseConverter = modelToResponseConverter;
    }

    public AdminS3StorageSettingsResponse getSettings() {
        return modelToResponseConverter.toResponse(
            settingService.getSettings(),
            settingService.isUpDownLoaderActive()
        );
    }

    public AdminS3StorageSettingsResponse saveSettings(
        AdminSaveS3StorageSettingsRequest request
    ) {
        settingsValidator.validate(request, settingService.hasSecretKey());
        S3StorageSettings settings = requestToModelConverter.toSettings(request);
        S3StorageSettings current = settingService.getSettings();
        settings.setEnabled(current.isEnabled());
        if (current.isEnabled() && changesConnection(current, settings)) {
            requirePrivatePrefixNotExposed(settings);
        }
        settingService.saveSettings(settings);
        return getSettings();
    }

    private void requirePrivatePrefixNotExposed(S3StorageSettings settings) {
        boolean privateExposed;
        try (S3StorageClient client = settingService.newClient(settings)) {
            client.testConnection();
            privateExposed = client.isPrivatePrefixReadable();
        } catch (RuntimeException e) {
            S3StorageFailure failure = AdminS3StorageFailures.of(e);
            logger.info(
                "s3 storage settings are not saved, connection failed, reason: {}, detail: {}",
                failure.getReason(),
                failure.getDetail()
            );
            throw newFailureException("connection", failure);
        }
        if (privateExposed) {
            logger.warn("s3 storage settings are not saved, private prefix is readable");
            throw newFailureException(
                "privateExposed",
                new S3StorageFailure(REASON_PRIVATE_EXPOSED, null)
            );
        }
    }

    private static boolean changesConnection(
        S3StorageSettings current,
        S3StorageSettings next
    ) {
        S3StorageSettings left = AdminS3StorageSettingService.normalize(current.copy());
        S3StorageSettings right = AdminS3StorageSettingService.normalize(next.copy());
        left.setSecretKey(null);
        right.setSecretKey(isBlank(next.getSecretKey()) ? null : next.getSecretKey());
        left.setPresignExpirySeconds(0);
        right.setPresignExpirySeconds(0);
        left.setEnabled(false);
        right.setEnabled(false);
        return !left.equals(right);
    }

    public AdminS3StorageConnectionResponse testConnection(
        AdminSaveS3StorageSettingsRequest request
    ) {
        settingsValidator.validate(request, settingService.hasSecretKey());
        S3StorageSettings settings = requestToModelConverter.toSettings(request);
        try (S3StorageClient client = settingService.newClient(settings)) {
            client.testConnection();
            return modelToResponseConverter.toConnectionSuccessResponse();
        } catch (RuntimeException e) {
            S3StorageFailure failure = AdminS3StorageFailures.of(e);
            logger.info(
                "s3 storage connection test failed, reason: {}, detail: {}",
                failure.getReason(),
                failure.getDetail()
            );
            return modelToResponseConverter.toConnectionFailureResponse(failure);
        }
    }

    public AdminS3StoragePublicReadResponse checkPublicRead() {
        S3StorageSettings settings = settingService.getSettings();
        String publicPrefix = publicPrefixOf(settings);
        if (!settings.hasConnectionInfo()) {
            return modelToResponseConverter.toPublicReadResponse(
                S3StoragePublicReadStatus.UNKNOWN,
                publicPrefix,
                new S3StorageFailure(REASON_SETTINGS_INCOMPLETE, null)
            );
        }
        try {
            S3StorageClient client = settingService.getClient();
            S3StoragePublicReadStatus status = client.isPrivatePrefixReadable()
                ? S3StoragePublicReadStatus.PRIVATE_EXPOSED
                : client.isPublicPrefixReadable()
                    ? S3StoragePublicReadStatus.READABLE
                    : S3StoragePublicReadStatus.NOT_READABLE;
            if (status == S3StoragePublicReadStatus.PRIVATE_EXPOSED) {
                logger.warn("s3 storage private prefix is anonymously readable");
            }
            return modelToResponseConverter.toPublicReadResponse(status, publicPrefix, null);
        } catch (RuntimeException e) {
            S3StorageFailure failure = AdminS3StorageFailures.of(e);
            logger.info(
                "s3 storage public read check failed, reason: {}, detail: {}",
                failure.getReason(),
                failure.getDetail()
            );
            return modelToResponseConverter.toPublicReadResponse(
                S3StoragePublicReadStatus.UNKNOWN,
                publicPrefix,
                failure
            );
        }
    }

    public AdminS3StoragePendingResponse getPending() {
        return modelToResponseConverter.toResponse(pendingService.count(MAX_PENDING_COUNT));
    }

    public AdminS3StoragePublicReadResponse makePublicReadable() {
        requireCompleteSettings();
        try {
            settingService.getClient().makePublicPrefixReadable();
        } catch (RuntimeException e) {
            S3StorageFailure failure = AdminS3StorageFailures.of(e);
            logger.warn(
                "can not make s3 storage public prefix readable, reason: {}, detail: {}",
                failure.getReason(),
                failure.getDetail()
            );
            throw newFailureException("publicRead", failure);
        }
        return checkPublicRead();
    }

    public AdminS3StorageSettingsResponse enable() {
        requireCompleteSettings();
        boolean privateExposed;
        try {
            S3StorageClient client = settingService.getClient();
            client.testConnection();
            privateExposed = client.isPrivatePrefixReadable();
        } catch (RuntimeException e) {
            S3StorageFailure failure = AdminS3StorageFailures.of(e);
            logger.info(
                "s3 storage is not enabled, connection failed, reason: {}, detail: {}",
                failure.getReason(),
                failure.getDetail()
            );
            throw newFailureException("connection", failure);
        }
        if (privateExposed) {
            logger.warn("s3 storage is not enabled, private prefix is anonymously readable");
            throw newFailureException(
                "privateExposed",
                new S3StorageFailure(REASON_PRIVATE_EXPOSED, null)
            );
        }
        try {
            settingService.enable();
        } catch (S3StorageException e) {
            throw new HttpBadRequestException(singletonMap("settings", "incomplete"));
        }
        return getSettings();
    }

    public AdminS3StorageSettingsResponse disable() {
        settingService.disable();
        return getSettings();
    }

    private void requireCompleteSettings() {
        if (!settingService.getSettings().hasConnectionInfo()) {
            throw new HttpBadRequestException(singletonMap("settings", "incomplete"));
        }
    }

    private static String publicPrefixOf(S3StorageSettings settings) {
        return S3StorageObjectKeys.join(
            settings.getBucket(),
            S3StorageObjectKeys.publicKeyPrefix(settings.getPrefix())
        );
    }

    private static HttpBadRequestException newFailureException(
        String field,
        S3StorageFailure failure
    ) {
        Map<String, String> data = new HashMap<>();
        data.put(field, "failed");
        data.put("reason", failure.getReason());
        if (failure.getDetail() != null) {
            data.put("detail", failure.getDetail());
        }
        return new HttpBadRequestException(data);
    }
}
