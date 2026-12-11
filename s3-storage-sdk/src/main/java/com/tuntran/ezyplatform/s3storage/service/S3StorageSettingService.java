package com.tuntran.ezyplatform.s3storage.service;

import com.tuntran.ezyplatform.s3storage.client.S3StorageClient;
import com.tuntran.ezyplatform.s3storage.client.S3StorageClientFactory;
import com.tuntran.ezyplatform.s3storage.model.S3StorageSettings;
import com.tuntran.ezyplatform.s3storage.util.S3StorageObjectKeys;
import com.tvd12.ezyfox.util.EzyLoggable;
import org.youngmonkeys.ezyplatform.service.MutableSettingService;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.function.LongSupplier;

import static com.tuntran.ezyplatform.s3storage.constant.S3StorageConstants.RETIRED_CLIENT_CLOSE_DELAY_MILLIS;
import static com.tuntran.ezyplatform.s3storage.constant.S3StorageConstants.SETTINGS_REFRESH_PERIOD_MILLIS;
import static com.tuntran.ezyplatform.s3storage.constant.S3StorageConstants.SETTING_NAME_SECRET_KEY;
import static com.tuntran.ezyplatform.s3storage.constant.S3StorageConstants.SETTING_NAME_SETTINGS;
import static com.tvd12.ezyfox.io.EzyStrings.isBlank;
import static com.tvd12.ezyfox.io.EzyStrings.isNotBlank;
import static org.youngmonkeys.ezyplatform.service.DefaultSettingService.LAST_UPDATE_TIME_SUFFIX;

public abstract class S3StorageSettingService extends EzyLoggable {

    protected final MutableSettingService settingService;
    private final S3StorageClientFactory clientFactory;
    private final LongSupplier clock;
    private final Object stateLock = new Object();
    private final List<RetiredClient> retiredClients = new ArrayList<>();
    private volatile State state;

    protected S3StorageSettingService(MutableSettingService settingService) {
        this(settingService, new S3StorageClientFactory());
    }

    protected S3StorageSettingService(
        MutableSettingService settingService,
        S3StorageClientFactory clientFactory
    ) {
        this(settingService, clientFactory, System::currentTimeMillis);
    }

    protected S3StorageSettingService(
        MutableSettingService settingService,
        S3StorageClientFactory clientFactory,
        LongSupplier clock
    ) {
        this.settingService = settingService;
        this.clientFactory = clientFactory;
        this.clock = clock;
    }

    public S3StorageSettings getSettings() {
        return getState().settings.copy();
    }

    public boolean hasSecretKey() {
        return isNotBlank(getState().settings.getSecretKey());
    }

    public S3StorageClient getClient() {
        State current = getState();
        S3StorageClient client = current.client;
        if (client == null) {
            synchronized (current) {
                client = current.client;
                if (client == null) {
                    client = clientFactory.create(current.settings);
                    current.client = client;
                }
            }
            retireIfReplaced(current, client);
        }
        return client;
    }

    private void retireIfReplaced(State current, S3StorageClient client) {
        synchronized (stateLock) {
            if (state == current) {
                return;
            }
            for (RetiredClient retired : retiredClients) {
                if (retired.client == client) {
                    return;
                }
            }
            retiredClients.add(new RetiredClient(client, clock.getAsLong()));
        }
    }

    public S3StorageClient newClient(S3StorageSettings settings) {
        S3StorageSettings actual = settings.copy();
        if (isBlank(actual.getSecretKey())) {
            actual.setSecretKey(getState().settings.getSecretKey());
        }
        return clientFactory.create(normalize(actual));
    }

    public void saveSettings(S3StorageSettings settings) {
        S3StorageSettings normalized = normalize(settings.copy());
        settingService.setObjectValue(SETTING_NAME_SETTINGS, normalized);
        if (isNotBlank(settings.getSecretKey())) {
            settingService.setPasswordValue(
                SETTING_NAME_SECRET_KEY,
                settings.getSecretKey()
            );
        }
        settingService.setLastUpdateTime(SETTING_NAME_SETTINGS);
        invalidate();
    }

    public void invalidate() {
        synchronized (stateLock) {
            retire(state, clock.getAsLong());
            state = null;
        }
    }

    public static S3StorageSettings normalize(S3StorageSettings settings) {
        settings.setEndpoint(trimToEmpty(settings.getEndpoint()));
        settings.setRegion(trimToEmpty(settings.getRegion()));
        settings.setBucket(trimToEmpty(settings.getBucket()));
        settings.setAccessKey(trimToEmpty(settings.getAccessKey()));
        settings.setPrefix(S3StorageObjectKeys.normalizePath(settings.getPrefix()));
        settings.setPublicBaseUrl(trimToEmpty(settings.getPublicBaseUrl()));
        settings.setPresignExpirySeconds(
            S3StorageClient.normalizeExpirySeconds(settings.getPresignExpirySeconds())
        );
        return settings;
    }

    private State getState() {
        long now = clock.getAsLong();
        State current = state;
        if (current != null && now - current.checkedAt < SETTINGS_REFRESH_PERIOD_MILLIS) {
            return current;
        }
        synchronized (stateLock) {
            current = state;
            if (current != null && now - current.checkedAt < SETTINGS_REFRESH_PERIOD_MILLIS) {
                return current;
            }
            closeRetiredClients(now);
            long lastUpdatedTime = settingService.getLongValue(
                SETTING_NAME_SETTINGS + LAST_UPDATE_TIME_SUFFIX
            );
            if (current != null && current.lastUpdatedTime == lastUpdatedTime) {
                current.checkedAt = now;
                return current;
            }
            State newState = new State(loadSettings(), lastUpdatedTime, now);
            retire(current, now);
            state = newState;
            return newState;
        }
    }

    private void retire(State old, long now) {
        if (old != null && old.client != null) {
            retiredClients.add(new RetiredClient(old.client, now));
        }
    }

    private void closeRetiredClients(long now) {
        Iterator<RetiredClient> iterator = retiredClients.iterator();
        while (iterator.hasNext()) {
            RetiredClient retired = iterator.next();
            if (now - retired.retiredAt >= RETIRED_CLIENT_CLOSE_DELAY_MILLIS) {
                retired.client.close();
                iterator.remove();
            }
        }
    }

    public int getRetiredClientCount() {
        synchronized (stateLock) {
            return retiredClients.size();
        }
    }

    private S3StorageSettings loadSettings() {
        S3StorageSettings settings = settingService.getObjectValue(
            SETTING_NAME_SETTINGS,
            S3StorageSettings.class
        );
        if (settings == null) {
            settings = new S3StorageSettings();
        }
        settings.setSecretKey(
            settingService.getDecryptionValue(SETTING_NAME_SECRET_KEY)
        );
        return settings;
    }

    private static String trimToEmpty(String value) {
        return value == null ? "" : value.trim();
    }

    private static final class RetiredClient {
        private final S3StorageClient client;
        private final long retiredAt;

        private RetiredClient(S3StorageClient client, long retiredAt) {
            this.client = client;
            this.retiredAt = retiredAt;
        }
    }

    private static final class State {
        private final S3StorageSettings settings;
        private final long lastUpdatedTime;
        private volatile long checkedAt;
        private volatile S3StorageClient client;

        private State(
            S3StorageSettings settings,
            long lastUpdatedTime,
            long checkedAt
        ) {
            this.settings = settings;
            this.lastUpdatedTime = lastUpdatedTime;
            this.checkedAt = checkedAt;
        }
    }
}
