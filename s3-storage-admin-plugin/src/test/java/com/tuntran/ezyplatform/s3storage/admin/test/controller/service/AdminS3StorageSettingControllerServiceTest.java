package com.tuntran.ezyplatform.s3storage.admin.test.controller.service;

import com.tuntran.ezyplatform.s3storage.admin.controller.service.AdminS3StorageSettingControllerService;
import com.tuntran.ezyplatform.s3storage.admin.converter.AdminS3StorageModelToResponseConverter;
import com.tuntran.ezyplatform.s3storage.admin.converter.AdminS3StorageRequestToModelConverter;
import com.tuntran.ezyplatform.s3storage.admin.request.AdminSaveS3StorageSettingsRequest;
import com.tuntran.ezyplatform.s3storage.admin.response.AdminS3StorageConnectionResponse;
import com.tuntran.ezyplatform.s3storage.admin.response.AdminS3StoragePendingResponse;
import com.tuntran.ezyplatform.s3storage.admin.response.AdminS3StoragePublicReadResponse;
import com.tuntran.ezyplatform.s3storage.admin.response.AdminS3StorageSettingsResponse;
import com.tuntran.ezyplatform.s3storage.admin.service.AdminS3StorageMediaPendingService;
import com.tuntran.ezyplatform.s3storage.admin.service.AdminS3StorageSettingService;
import com.tuntran.ezyplatform.s3storage.admin.validator.AdminS3StorageSettingsValidator;
import com.tuntran.ezyplatform.s3storage.client.S3StorageClient;
import com.tuntran.ezyplatform.s3storage.client.S3StorageException;
import com.tuntran.ezyplatform.s3storage.model.S3StoragePendingCount;
import com.tuntran.ezyplatform.s3storage.model.S3StorageSettings;
import com.tvd12.ezyhttp.core.exception.HttpBadRequestException;
import org.mockito.ArgumentCaptor;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.net.ConnectException;
import java.util.Map;

import static com.tuntran.ezyplatform.s3storage.admin.test.validator.AdminS3StorageSettingsValidatorTest.newRequest;
import static org.mockito.Matchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.fail;

public class AdminS3StorageSettingControllerServiceTest {

    private AdminS3StorageSettingService settingService;
    private AdminS3StorageMediaPendingService pendingService;
    private S3StorageClient client;
    private AdminS3StorageSettingControllerService service;

    @BeforeMethod
    public void setUp() {
        settingService = mock(AdminS3StorageSettingService.class);
        pendingService = mock(AdminS3StorageMediaPendingService.class);
        client = mock(S3StorageClient.class);
        when(settingService.getClient()).thenReturn(client);
        when(settingService.getSettings()).thenReturn(completeSettings(true));
        when(settingService.hasSecretKey()).thenReturn(true);
        service = new AdminS3StorageSettingControllerService(
            settingService,
            pendingService,
            new AdminS3StorageSettingsValidator(),
            new AdminS3StorageRequestToModelConverter(),
            new AdminS3StorageModelToResponseConverter()
        );
    }

    @Test
    public void getSettingsTest() {
        when(settingService.isUpDownLoaderActive()).thenReturn(true);

        AdminS3StorageSettingsResponse response = service.getSettings();

        assertTrue(response.isSecretKeySet());
        assertTrue(response.isComplete());
        assertTrue(response.isActive());
        assertEquals(response.getBucket(), "ezy-media");
    }

    @Test
    public void saveKeepsEnabledAndBlankSecretTest() {
        when(settingService.newClient(any(S3StorageSettings.class))).thenReturn(client);
        AdminSaveS3StorageSettingsRequest request = newRequest();
        request.setSecretKey("");
        request.setPrefix("/new/prefix/");
        request.setPresignExpirySeconds(" 900 ");

        service.saveSettings(request);

        ArgumentCaptor<S3StorageSettings> captor =
            ArgumentCaptor.forClass(S3StorageSettings.class);
        verify(settingService).saveSettings(captor.capture());
        S3StorageSettings saved = captor.getValue();
        assertTrue(saved.isEnabled());
        assertNull(saved.getSecretKey());
        assertEquals(saved.getPrefix(), "new/prefix");
        assertEquals(saved.getPresignExpirySeconds(), 900);
    }

    @Test
    public void saveWhileEnabledIsBlockedWhenNewBucketExposesPrivatePrefixTest() {
        when(settingService.newClient(any(S3StorageSettings.class))).thenReturn(client);
        when(client.isPrivatePrefixReadable()).thenReturn(true);
        AdminSaveS3StorageSettingsRequest request = newRequest();
        request.setBucket("exposed-bucket");

        Map<String, Object> data = badRequestData(() -> service.saveSettings(request));

        assertEquals(data.get("privateExposed"), "failed");
        assertEquals(data.get("reason"), "privateExposed");
        verify(client).close();
        verify(settingService, never()).saveSettings(any(S3StorageSettings.class));
    }

    @Test
    public void saveWhileEnabledIsBlockedWhenNewBucketIsUnreachableTest() {
        when(settingService.newClient(any(S3StorageSettings.class))).thenReturn(client);
        doThrow(new S3StorageException("boom")).when(client).testConnection();
        AdminSaveS3StorageSettingsRequest request = newRequest();
        request.setBucket("other-bucket");

        Map<String, Object> data = badRequestData(() -> service.saveSettings(request));

        assertEquals(data.get("connection"), "failed");
        verify(settingService, never()).saveSettings(any(S3StorageSettings.class));
    }

    @Test
    public void saveWhileEnabledWithSafeNewBucketSavesTest() {
        when(settingService.newClient(any(S3StorageSettings.class))).thenReturn(client);
        when(client.isPrivatePrefixReadable()).thenReturn(false);
        AdminSaveS3StorageSettingsRequest request = newRequest();
        request.setBucket("safe-bucket");

        service.saveSettings(request);

        verify(settingService).saveSettings(any(S3StorageSettings.class));
    }

    @Test
    public void saveWhileEnabledWithoutConnectionChangeDoesNotProbeTest() {
        AdminSaveS3StorageSettingsRequest request = newRequest();
        request.setSecretKey("");
        request.setPresignExpirySeconds("900");
        S3StorageSettings current = completeSettings(true);
        request.setEndpoint(current.getEndpoint());
        request.setRegion(current.getRegion());
        request.setBucket(current.getBucket());
        request.setAccessKey(current.getAccessKey());
        request.setPathStyle(current.isPathStyle());
        request.setPrefix(current.getPrefix());
        request.setPublicBaseUrl(current.getPublicBaseUrl());

        service.saveSettings(request);

        verify(settingService, never()).newClient(any(S3StorageSettings.class));
        verify(settingService).saveSettings(any(S3StorageSettings.class));
    }

    @Test
    public void saveWhileDisabledDoesNotProbeTest() {
        when(settingService.getSettings()).thenReturn(completeSettings(false));
        AdminSaveS3StorageSettingsRequest request = newRequest();
        request.setBucket("exposed-bucket");

        service.saveSettings(request);

        verify(settingService, never()).newClient(any(S3StorageSettings.class));
        verify(settingService).saveSettings(any(S3StorageSettings.class));
    }

    @Test
    public void saveInvalidDoesNotSaveTest() {
        when(settingService.hasSecretKey()).thenReturn(false);
        AdminSaveS3StorageSettingsRequest request = newRequest();
        request.setSecretKey("");

        Map<String, Object> errors = badRequestData(() -> service.saveSettings(request));

        assertEquals(errors.get("secretKey"), "required");
        verify(settingService, never()).saveSettings(any(S3StorageSettings.class));
    }

    @Test
    public void testConnectionUsesFormValuesTest() {
        when(settingService.newClient(any(S3StorageSettings.class))).thenReturn(client);
        AdminSaveS3StorageSettingsRequest request = newRequest();
        request.setBucket("other-bucket");

        AdminS3StorageConnectionResponse response = service.testConnection(request);

        assertTrue(response.isSuccess());
        ArgumentCaptor<S3StorageSettings> captor =
            ArgumentCaptor.forClass(S3StorageSettings.class);
        verify(settingService).newClient(captor.capture());
        assertEquals(captor.getValue().getBucket(), "other-bucket");
        verify(client).testConnection();
        verify(client).close();
        verify(settingService, never()).saveSettings(any(S3StorageSettings.class));
    }

    @Test
    public void testConnectionFailureTest() {
        when(settingService.newClient(any(S3StorageSettings.class))).thenReturn(client);
        doThrow(new S3StorageException("can not connect", new ConnectException("refused")))
            .when(client).testConnection();

        AdminS3StorageConnectionResponse response = service.testConnection(
            newRequest()
        );

        assertFalse(response.isSuccess());
        assertEquals(response.getReason(), "unreachable");
        assertEquals(response.getDetail(), "ConnectException");
        verify(client).close();
    }

    @Test
    public void checkPublicReadTest() {
        when(client.isPublicPrefixReadable()).thenReturn(true);
        AdminS3StoragePublicReadResponse readable = service.checkPublicRead();
        assertEquals(readable.getStatus(), "READABLE");
        assertEquals(readable.getPublicPrefix(), "ezy-media/site/public/");

        when(client.isPublicPrefixReadable()).thenReturn(false);
        assertEquals(service.checkPublicRead().getStatus(), "NOT_READABLE");

        when(client.isPublicPrefixReadable()).thenThrow(new S3StorageException("boom"));
        AdminS3StoragePublicReadResponse unknown = service.checkPublicRead();
        assertEquals(unknown.getStatus(), "UNKNOWN");
        assertEquals(unknown.getReason(), "failed");
    }

    @Test
    public void exposedPrivatePrefixIsNotReportedReadableTest() {
        when(client.isPrivatePrefixReadable()).thenReturn(true);
        when(client.isPublicPrefixReadable()).thenReturn(true);

        AdminS3StoragePublicReadResponse response = service.checkPublicRead();

        assertEquals(response.getStatus(), "PRIVATE_EXPOSED");
        assertEquals(response.getPublicPrefix(), "ezy-media/site/public/");
        assertNull(response.getReason());
    }

    @Test
    public void privatePrefixCheckFailureIsUnknownTest() {
        when(client.isPrivatePrefixReadable()).thenThrow(new S3StorageException("boom"));
        when(client.isPublicPrefixReadable()).thenReturn(true);

        assertEquals(service.checkPublicRead().getStatus(), "UNKNOWN");
    }

    @Test
    public void getPendingTest() {
        when(pendingService.count(AdminS3StorageSettingControllerService.MAX_PENDING_COUNT))
            .thenReturn(new S3StoragePendingCount(3, 2, 1, false, true));

        AdminS3StoragePendingResponse response = service.getPending();

        assertEquals(response.getPendingMedia(), 3);
        assertEquals(response.getPendingObjects(), 2);
        assertEquals(response.getFailing(), 1);
        assertFalse(response.isMediaCapped());
        assertTrue(response.isObjectsCapped());
    }

    @Test
    public void checkPublicReadIncompleteTest() {
        S3StorageSettings settings = completeSettings(false);
        settings.setSecretKey(null);
        when(settingService.getSettings()).thenReturn(settings);

        AdminS3StoragePublicReadResponse response = service.checkPublicRead();

        assertEquals(response.getStatus(), "UNKNOWN");
        assertEquals(response.getReason(), "settingsIncomplete");
        verify(settingService, never()).getClient();
    }

    @Test
    public void makePublicReadableTest() {
        when(client.isPublicPrefixReadable()).thenReturn(true);

        AdminS3StoragePublicReadResponse response = service.makePublicReadable();

        verify(client).makePublicPrefixReadable();
        assertEquals(response.getStatus(), "READABLE");
    }

    @Test
    public void makePublicReadableFailureTest() {
        doThrow(new S3StorageException("bucket not found: ezy-media"))
            .when(client).makePublicPrefixReadable();

        Map<String, Object> data = badRequestData(service::makePublicReadable);

        assertEquals(data.get("publicRead"), "failed");
        assertEquals(data.get("reason"), "bucketNotFound");
    }

    @Test
    public void enableRequiresCompleteSettingsTest() {
        S3StorageSettings settings = completeSettings(false);
        settings.setAccessKey("");
        when(settingService.getSettings()).thenReturn(settings);

        Map<String, Object> data = badRequestData(service::enable);

        assertEquals(data.get("settings"), "incomplete");
        verify(settingService, never()).enable();
    }

    @Test
    public void enableRequiresConnectionTest() {
        doThrow(new S3StorageException("can not connect", new ConnectException("refused")))
            .when(client).testConnection();

        Map<String, Object> data = badRequestData(service::enable);

        assertEquals(data.get("connection"), "failed");
        assertEquals(data.get("reason"), "unreachable");
        verify(settingService, never()).enable();
    }

    @Test
    public void enableIsBlockedWhenPrivatePrefixIsExposedTest() {
        when(client.isPrivatePrefixReadable()).thenReturn(true);

        Map<String, Object> data = badRequestData(service::enable);

        assertEquals(data.get("privateExposed"), "failed");
        assertEquals(data.get("reason"), "privateExposed");
        verify(settingService, never()).enable();
    }

    @Test
    public void enableFailsWhenPrivateProbeFailsTest() {
        when(client.isPrivatePrefixReadable()).thenThrow(new S3StorageException("boom"));

        Map<String, Object> data = badRequestData(service::enable);

        assertEquals(data.get("connection"), "failed");
        verify(settingService, never()).enable();
    }

    @Test
    public void enableAndDisableTest() {
        service.enable();
        verify(client).testConnection();
        verify(settingService).enable();

        service.disable();
        verify(settingService).disable();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> badRequestData(Runnable action) {
        try {
            action.run();
        } catch (HttpBadRequestException e) {
            return (Map<String, Object>) e.getData();
        }
        fail("must throw HttpBadRequestException");
        return null;
    }

    private static S3StorageSettings completeSettings(boolean enabled) {
        S3StorageSettings settings = new S3StorageSettings();
        settings.setEndpoint("http://127.0.0.1:9100");
        settings.setBucket("ezy-media");
        settings.setAccessKey("access");
        settings.setSecretKey("secret-value");
        settings.setPrefix("site");
        settings.setEnabled(enabled);
        return settings;
    }
}
