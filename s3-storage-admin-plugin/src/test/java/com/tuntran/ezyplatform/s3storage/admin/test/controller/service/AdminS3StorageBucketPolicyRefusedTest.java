package com.tuntran.ezyplatform.s3storage.admin.test.controller.service;

import com.tuntran.ezyplatform.s3storage.admin.controller.service.AdminS3StorageSettingControllerService;
import com.tuntran.ezyplatform.s3storage.admin.converter.AdminS3StorageModelToResponseConverter;
import com.tuntran.ezyplatform.s3storage.admin.converter.AdminS3StorageRequestToModelConverter;
import com.tuntran.ezyplatform.s3storage.admin.response.AdminS3StoragePublicReadResponse;
import com.tuntran.ezyplatform.s3storage.admin.service.AdminS3StorageMediaPendingService;
import com.tuntran.ezyplatform.s3storage.admin.service.AdminS3StorageSettingService;
import com.tuntran.ezyplatform.s3storage.admin.test.support.FakeS3Server;
import com.tuntran.ezyplatform.s3storage.admin.test.support.FakeS3Server.AnonymousMode;
import com.tuntran.ezyplatform.s3storage.admin.test.support.FakeS3Server.PolicyMode;
import com.tuntran.ezyplatform.s3storage.admin.validator.AdminS3StorageSettingsValidator;
import com.tuntran.ezyplatform.s3storage.client.S3StorageClient;
import com.tuntran.ezyplatform.s3storage.client.S3StorageClientFactory;
import com.tuntran.ezyplatform.s3storage.model.S3StorageSettings;
import com.tvd12.ezyhttp.core.exception.HttpBadRequestException;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.util.Map;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.fail;

public class AdminS3StorageBucketPolicyRefusedTest {

    private static final String BUCKET = "s3-storage-plugin-e2e";

    private FakeS3Server server;
    private S3StorageClient client;
    private AdminS3StorageSettingService settingService;
    private AdminS3StorageSettingControllerService service;

    @BeforeMethod
    public void setUp() throws Exception {
        server = new FakeS3Server(BUCKET);
        S3StorageSettings settings = new S3StorageSettings();
        settings.setEndpoint(server.endpoint());
        settings.setRegion("auto");
        settings.setBucket(BUCKET);
        settings.setAccessKey("access-key");
        settings.setSecretKey("secret-key");
        settings.setPathStyle(true);
        settings.setPrefix("site");
        client = new S3StorageClientFactory().create(settings);
        settingService = mock(AdminS3StorageSettingService.class);
        when(settingService.getClient()).thenReturn(client);
        when(settingService.getSettings()).thenReturn(settings);
        service = new AdminS3StorageSettingControllerService(
            settingService,
            mock(AdminS3StorageMediaPendingService.class),
            new AdminS3StorageSettingsValidator(),
            new AdminS3StorageRequestToModelConverter(),
            new AdminS3StorageModelToResponseConverter()
        );
    }

    @AfterMethod(alwaysRun = true)
    public void tearDown() {
        client.close();
        server.close();
    }

    @Test
    public void notImplementedPolicyIsReportedAsNotSupportedAndNeverLooksReadableTest() {
        server.setPolicyMode(PolicyMode.NOT_IMPLEMENTED);

        Map<String, Object> data = badRequestData(() -> service.makePublicReadable());

        assertEquals(data.get("publicRead"), "failed");
        assertEquals(data.get("reason"), "notSupported");
        assertEquals(data.get("detail"), "NotImplemented");
        assertNull(server.getPolicy());
        assertEquals(service.checkPublicRead().getStatus(), "NOT_READABLE");
        assertNoProbeLeftBehind();
    }

    @Test
    public void deniedPolicyIsReportedAsAccessDeniedAndNeverLooksReadableTest() {
        server.setPolicyMode(PolicyMode.DENIED);

        Map<String, Object> data = badRequestData(() -> service.makePublicReadable());

        assertEquals(data.get("publicRead"), "failed");
        assertEquals(data.get("reason"), "accessDenied");
        assertEquals(data.get("detail"), "AccessDenied");
        assertEquals(service.checkPublicRead().getStatus(), "NOT_READABLE");
        assertNoProbeLeftBehind();
    }

    @Test
    public void policyAcceptedButIgnoredDoesNotReportReadableTest() {
        server.setPolicyMode(PolicyMode.ACCEPT_AND_IGNORE);

        AdminS3StoragePublicReadResponse response = service.makePublicReadable();

        assertEquals(response.getStatus(), "NOT_READABLE");
        assertNull(response.getReason());
        assertNoProbeLeftBehind();
    }

    @Test
    public void policyAcceptedAndHonouredReportsReadableTest() {
        server.setAnonymousMode(AnonymousMode.PUBLIC_ONLY);

        AdminS3StoragePublicReadResponse response = service.makePublicReadable();

        assertEquals(response.getStatus(), "READABLE");
        assertTrue(server.getPolicy().contains("site/public/*"));
        assertNoProbeLeftBehind();
    }

    @Test
    public void refusedPolicyWhileBucketIsOpenByOtherMeansReportsPrivateExposedTest() {
        server.setPolicyMode(PolicyMode.NOT_IMPLEMENTED);
        server.setAnonymousMode(AnonymousMode.ALL);

        Map<String, Object> data = badRequestData(() -> service.makePublicReadable());

        assertEquals(data.get("reason"), "notSupported");
        assertEquals(service.checkPublicRead().getStatus(), "PRIVATE_EXPOSED");
        assertNoProbeLeftBehind();
    }

    @Test
    public void refusedPolicyWithOnlyPublicPrefixOpenByOtherMeansReportsReadableTest() {
        server.setPolicyMode(PolicyMode.NOT_IMPLEMENTED);
        server.setAnonymousMode(AnonymousMode.PUBLIC_ONLY);

        assertEquals(service.checkPublicRead().getStatus(), "READABLE");
        assertNoProbeLeftBehind();
    }

    @Test
    public void enableIsRefusedWhenPrivatePrefixIsAnonymouslyReadableTest() {
        server.setPolicyMode(PolicyMode.NOT_IMPLEMENTED);
        server.setAnonymousMode(AnonymousMode.ALL);

        Map<String, Object> data = badRequestData(() -> service.enable());

        assertEquals(data.get("privateExposed"), "failed");
        assertEquals(data.get("reason"), "privateExposed");
        verify(settingService, never()).enable();
    }

    private void assertNoProbeLeftBehind() {
        assertTrue(server.objects().isEmpty(), "probe objects remain: " + server.objects().size());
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
}
