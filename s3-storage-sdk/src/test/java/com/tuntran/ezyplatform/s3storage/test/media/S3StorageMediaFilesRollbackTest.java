package com.tuntran.ezyplatform.s3storage.test.media;

import com.tuntran.ezyplatform.s3storage.client.S3StorageClient;
import com.tuntran.ezyplatform.s3storage.client.S3StorageException;
import com.tuntran.ezyplatform.s3storage.media.S3StorageMediaFiles;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;
import org.youngmonkeys.ezyplatform.entity.MediaType;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.mockito.Matchers.any;
import static org.mockito.Matchers.anyString;
import static org.mockito.Matchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertThrows;
import static org.testng.Assert.assertTrue;

public class S3StorageMediaFilesRollbackTest {

    private S3StorageClient client;
    private List<String> trackedKeys;
    private S3StorageMediaFiles instance;
    private File mediaFile;
    private File extraFile;

    @BeforeMethod
    public void setUp() throws Exception {
        client = mock(S3StorageClient.class);
        when(client.getPrefix()).thenReturn("site");
        trackedKeys = new ArrayList<>();
        instance = new S3StorageMediaFiles(
            () -> client,
            (Collection<String> keys) -> trackedKeys.addAll(keys)
        );
        mediaFile = File.createTempFile("s3-storage-rollback-", ".png");
        extraFile = File.createTempFile("s3-storage-rollback-extra-", ".png");
        Files.write(mediaFile.toPath(), "a".getBytes(StandardCharsets.UTF_8));
        Files.write(extraFile.toPath(), "b".getBytes(StandardCharsets.UTF_8));
    }

    @AfterMethod(alwaysRun = true)
    public void tearDown() {
        mediaFile.delete();
        extraFile.delete();
    }

    @Test
    public void partialUploadTracksKeysThatCanNotBeRemovedTest() {
        doThrow(new S3StorageException("response lost"))
            .when(client).putObject(eq(extraFile), anyString(), any(), anyString());
        doThrow(new S3StorageException("s3 down")).when(client).removeObject(anyString());
        Map<File, String> extras = new LinkedHashMap<>();
        extras.put(extraFile, "image/png");

        assertThrows(
            S3StorageException.class,
            () -> instance.storeLocalFiles(
                MediaType.IMAGE,
                "images",
                true,
                mediaFile,
                "image/png",
                extras
            )
        );

        assertEquals(trackedKeys.size(), 2);
        assertTrue(trackedKeys.get(0).contains("/public/"));
        verify(client).removeObject(trackedKeys.get(1));
    }

    @Test
    public void partialUploadRemovedCleanlyIsNotTrackedTest() {
        doThrow(new S3StorageException("response lost"))
            .when(client).putObject(eq(extraFile), anyString(), any(), anyString());
        Map<File, String> extras = new LinkedHashMap<>();
        extras.put(extraFile, "image/png");

        assertThrows(
            S3StorageException.class,
            () -> instance.storeLocalFiles(
                MediaType.IMAGE,
                "images",
                false,
                mediaFile,
                "image/png",
                extras
            )
        );

        assertTrue(trackedKeys.isEmpty());
    }
}
