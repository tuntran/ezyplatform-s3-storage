package com.tuntran.ezyplatform.s3storage.test.service;

import com.tuntran.ezyplatform.s3storage.client.S3StorageClient;
import com.tuntran.ezyplatform.s3storage.client.S3StorageClientFactory;
import com.tuntran.ezyplatform.s3storage.model.S3StorageSettings;
import com.tuntran.ezyplatform.s3storage.service.S3StorageSettingService;
import org.mockito.ArgumentCaptor;
import org.testng.annotations.Test;
import org.youngmonkeys.ezyplatform.service.MutableSettingService;

import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;

import static org.mockito.Matchers.any;
import static org.mockito.Matchers.anyString;
import static org.mockito.Matchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertSame;
import static org.testng.Assert.assertTrue;

public class S3StorageSettingServiceTest {

    private static final String SETTINGS = "s3_storage_settings";
    private static final String SECRET = "s3_storage_secret_key";
    private static final String LAST_UPDATED = "s3_storage_settings_last_updated_time";

    @Test
    public void saveSettingsEncryptsSecretSeparatelyTest() {
        MutableSettingService settingService = mock(MutableSettingService.class);
        TestService service = new TestService(settingService);
        S3StorageSettings settings = new S3StorageSettings();
        settings.setEndpoint(" http://127.0.0.1:9100 ");
        settings.setBucket(" media ");
        settings.setAccessKey(" access ");
        settings.setSecretKey("top-secret");
        settings.setPrefix("/site//media/");
        settings.setPresignExpirySeconds(0);

        service.saveSettings(settings);

        ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
        verify(settingService).setObjectValue(eq(SETTINGS), captor.capture());
        S3StorageSettings saved = (S3StorageSettings) captor.getValue();
        assertEquals(saved.getEndpoint(), "http://127.0.0.1:9100");
        assertEquals(saved.getBucket(), "media");
        assertEquals(saved.getAccessKey(), "access");
        assertEquals(saved.getPrefix(), "site/media");
        assertEquals(saved.getPresignExpirySeconds(), 3600);
        verify(settingService).setPasswordValue(SECRET, "top-secret");
        verify(settingService).setLastUpdateTime(SETTINGS);
    }

    @Test
    public void saveSettingsKeepsSecretWhenBlankTest() {
        MutableSettingService settingService = mock(MutableSettingService.class);
        TestService service = new TestService(settingService);
        S3StorageSettings settings = new S3StorageSettings();
        settings.setSecretKey("");

        service.saveSettings(settings);

        verify(settingService, never()).setPasswordValue(anyString(), anyString());
        verify(settingService).setObjectValue(eq(SETTINGS), any());
    }

    @Test
    public void getSettingsLoadsDecryptedSecretAndCachesTest() {
        MutableSettingService settingService = mock(MutableSettingService.class);
        S3StorageSettings stored = new S3StorageSettings();
        stored.setBucket("media");
        when(settingService.getLongValue(LAST_UPDATED)).thenReturn(1L);
        when(settingService.getObjectValue(SETTINGS, S3StorageSettings.class))
            .thenReturn(stored);
        when(settingService.getDecryptionValue(SECRET)).thenReturn("plain-secret");
        TestService service = new TestService(settingService);

        S3StorageSettings first = service.getSettings();
        S3StorageSettings second = service.getSettings();

        assertEquals(first.getBucket(), "media");
        assertEquals(first.getSecretKey(), "plain-secret");
        assertTrue(service.hasSecretKey());
        assertEquals(second, first);
        verify(settingService, times(1)).getObjectValue(SETTINGS, S3StorageSettings.class);
        verify(settingService, times(1)).getDecryptionValue(SECRET);
    }

    @Test
    public void getSettingsDefaultsWhenMissingTest() {
        MutableSettingService settingService = mock(MutableSettingService.class);
        TestService service = new TestService(settingService);

        S3StorageSettings settings = service.getSettings();

        assertEquals(settings.getBucket(), "");
        assertNull(settings.getSecretKey());
        assertFalse(service.hasSecretKey());
        assertFalse(settings.isEnabled());
    }

    @Test
    public void getClientIsCachedUntilInvalidatedTest() {
        MutableSettingService settingService = mock(MutableSettingService.class);
        S3StorageSettings stored = new S3StorageSettings();
        stored.setEndpoint("http://127.0.0.1:9100");
        stored.setBucket("media");
        stored.setAccessKey("access");
        when(settingService.getObjectValue(SETTINGS, S3StorageSettings.class))
            .thenReturn(stored);
        when(settingService.getDecryptionValue(SECRET)).thenReturn("secret");
        TestService service = new TestService(settingService);

        S3StorageClient client = service.getClient();
        assertSame(service.getClient(), client);
        assertEquals(client.getBucket(), "media");

        service.invalidate();
        S3StorageClient newClient = service.getClient();
        assertFalse(newClient == client);
        client.close();
        newClient.close();
    }

    @Test
    public void replacedClientsAreClosedAfterDelayTest() {
        MutableSettingService settingService = mock(MutableSettingService.class);
        S3StorageClientFactory clientFactory = mock(S3StorageClientFactory.class);
        S3StorageClient first = mock(S3StorageClient.class);
        S3StorageClient second = mock(S3StorageClient.class);
        S3StorageClient third = mock(S3StorageClient.class);
        when(clientFactory.create(any(S3StorageSettings.class)))
            .thenReturn(first, second, third);
        when(settingService.getLongValue(LAST_UPDATED)).thenReturn(1L);
        AtomicLong clock = new AtomicLong(1000L);
        TestService service = new TestService(settingService, clientFactory, clock::get);

        assertSame(service.getClient(), first);
        service.invalidate();
        assertSame(service.getClient(), second);
        assertEquals(service.getRetiredClientCount(), 1);
        verify(first, never()).close();

        when(settingService.getLongValue(LAST_UPDATED)).thenReturn(2L);
        clock.addAndGet(6000L);
        assertSame(service.getClient(), third);
        assertEquals(service.getRetiredClientCount(), 2);
        verify(first, never()).close();

        clock.addAndGet(10 * 60 * 1000L);
        service.getSettings();
        verify(first).close();
        verify(second).close();
        verify(third, never()).close();
        assertEquals(service.getRetiredClientCount(), 0);
    }

    @Test
    public void clientCreatedWhileSettingsChangeIsClosedLaterTest() {
        MutableSettingService settingService = mock(MutableSettingService.class);
        S3StorageClientFactory clientFactory = mock(S3StorageClientFactory.class);
        S3StorageClient raced = mock(S3StorageClient.class);
        S3StorageClient current = mock(S3StorageClient.class);
        AtomicLong clock = new AtomicLong(1000L);
        TestService service = new TestService(settingService, clientFactory, clock::get);
        when(clientFactory.create(any(S3StorageSettings.class)))
            .thenAnswer(invocation -> {
                service.invalidate();
                return raced;
            })
            .thenReturn(current);

        assertSame(service.getClient(), raced);
        assertEquals(service.getRetiredClientCount(), 1);
        assertSame(service.getClient(), current);
        assertEquals(service.getRetiredClientCount(), 1);

        clock.addAndGet(10 * 60 * 1000L);
        service.getSettings();
        verify(raced).close();
        verify(current, never()).close();
        assertEquals(service.getRetiredClientCount(), 0);
    }

    private static class TestService extends S3StorageSettingService {
        TestService(MutableSettingService settingService) {
            super(settingService, new S3StorageClientFactory());
        }

        TestService(
            MutableSettingService settingService,
            S3StorageClientFactory clientFactory,
            LongSupplier clock
        ) {
            super(settingService, clientFactory, clock);
        }
    }
}
