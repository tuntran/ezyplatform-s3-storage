package com.tuntran.ezyplatform.s3storage.admin.test.service;

import com.tuntran.ezyplatform.s3storage.admin.service.AdminS3StorageSettingService;
import com.tuntran.ezyplatform.s3storage.client.S3StorageException;
import com.tuntran.ezyplatform.s3storage.model.S3StorageSettings;
import org.mockito.ArgumentCaptor;
import org.testng.annotations.Test;
import org.youngmonkeys.ezyplatform.admin.service.AdminSettingService;

import static org.mockito.Matchers.any;
import static org.mockito.Matchers.anyString;
import static org.mockito.Matchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertThrows;
import static org.testng.Assert.assertTrue;

public class AdminS3StorageSettingServiceTest {

    private static final String LOADER = "ezyplatform_media_up_down_loader_name";
    private static final String PREVIOUS = "s3_storage_previous_media_up_down_loader_name";
    private static final String SETTINGS = "s3_storage_settings";
    private static final String SECRET = "s3_storage_secret_key";

    @Test
    public void enableRemembersPreviousLoaderTest() {
        AdminSettingService settingService = newConfiguredSettingService();
        when(settingService.getTextValue(LOADER)).thenReturn("other-loader");
        AdminS3StorageSettingService service = new AdminS3StorageSettingService(settingService);

        service.enable();

        verify(settingService).setTextValue(PREVIOUS, "other-loader");
        verify(settingService).setTextValue(LOADER, "s3-storage");
        S3StorageSettings saved = captureSavedSettings(settingService);
        assertTrue(saved.isEnabled());
        verify(settingService, never()).setPasswordValue(anyString(), anyString());
    }

    @Test
    public void enableWhenAlreadyActiveKeepsPreviousTest() {
        AdminSettingService settingService = newConfiguredSettingService();
        when(settingService.getTextValue(LOADER)).thenReturn("s3-storage");
        AdminS3StorageSettingService service = new AdminS3StorageSettingService(settingService);

        service.enable();

        verify(settingService, never()).setTextValue(eq(PREVIOUS), anyString());
        verify(settingService, never()).setTextValue(eq(LOADER), anyString());
        assertTrue(captureSavedSettings(settingService).isEnabled());
    }

    @Test
    public void enableRequiresConnectionInfoTest() {
        AdminSettingService settingService = mock(AdminSettingService.class);
        AdminS3StorageSettingService service = new AdminS3StorageSettingService(settingService);

        assertThrows(S3StorageException.class, service::enable);

        verify(settingService, never()).setTextValue(anyString(), anyString());
        verify(settingService, never()).setObjectValue(anyString(), any());
    }

    @Test
    public void disableRestoresPreviousLoaderTest() {
        AdminSettingService settingService = newConfiguredSettingService();
        when(settingService.getTextValue(LOADER)).thenReturn("s3-storage");
        when(settingService.getTextValue(PREVIOUS, "")).thenReturn("other-loader");
        AdminS3StorageSettingService service = new AdminS3StorageSettingService(settingService);
        assertTrue(service.isUpDownLoaderActive());

        service.disable();

        verify(settingService).setTextValue(LOADER, "other-loader");
        assertFalse(captureSavedSettings(settingService).isEnabled());
    }

    @Test
    public void disableRestoresEmptyWhenNoPreviousTest() {
        AdminSettingService settingService = newConfiguredSettingService();
        when(settingService.getTextValue(LOADER)).thenReturn("s3-storage");
        when(settingService.getTextValue(PREVIOUS, "")).thenReturn("");
        AdminS3StorageSettingService service = new AdminS3StorageSettingService(settingService);

        service.disable();

        verify(settingService).setTextValue(LOADER, "");
    }

    @Test
    public void disableDoesNotTouchOtherLoaderTest() {
        AdminSettingService settingService = newConfiguredSettingService();
        when(settingService.getTextValue(LOADER)).thenReturn("other-loader");
        AdminS3StorageSettingService service = new AdminS3StorageSettingService(settingService);
        assertFalse(service.isUpDownLoaderActive());

        service.disable();

        verify(settingService, never()).setTextValue(eq(LOADER), anyString());
        assertFalse(captureSavedSettings(settingService).isEnabled());
    }

    private static AdminSettingService newConfiguredSettingService() {
        AdminSettingService settingService = mock(AdminSettingService.class);
        S3StorageSettings stored = new S3StorageSettings();
        stored.setEndpoint("http://127.0.0.1:9100");
        stored.setBucket("media");
        stored.setAccessKey("access");
        when(settingService.getObjectValue(SETTINGS, S3StorageSettings.class))
            .thenReturn(stored);
        when(settingService.getDecryptionValue(SECRET)).thenReturn("secret");
        return settingService;
    }

    private static S3StorageSettings captureSavedSettings(AdminSettingService settingService) {
        ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
        verify(settingService).setObjectValue(eq(SETTINGS), captor.capture());
        return (S3StorageSettings) captor.getValue();
    }
}
