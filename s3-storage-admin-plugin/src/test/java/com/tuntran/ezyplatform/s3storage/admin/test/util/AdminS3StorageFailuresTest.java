package com.tuntran.ezyplatform.s3storage.admin.test.util;

import com.tuntran.ezyplatform.s3storage.admin.model.S3StorageFailure;
import com.tuntran.ezyplatform.s3storage.admin.util.AdminS3StorageFailures;
import com.tuntran.ezyplatform.s3storage.client.S3ErrorResponseException;
import com.tuntran.ezyplatform.s3storage.client.S3StorageException;
import org.testng.annotations.Test;

import java.net.ConnectException;
import java.net.UnknownHostException;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNull;

public class AdminS3StorageFailuresTest {

    @Test
    public void s3ErrorResponseCodesTest() {
        assertFailure(wrap(s3Error("SignatureDoesNotMatch")), "invalidCredentials",
            "SignatureDoesNotMatch");
        assertFailure(wrap(s3Error("AccessDenied")), "accessDenied", "AccessDenied");
        assertFailure(wrap(s3Error("NoSuchBucket")), "bucketNotFound", "NoSuchBucket");
        assertFailure(wrap(s3Error("NotImplemented")), "notSupported", "NotImplemented");
        assertFailure(wrap(s3Error("SlowDown")), "s3Error", "SlowDown");
    }

    @Test
    public void invalidAccessKeyIdTest() {
        assertFailure(wrap(s3Error("InvalidAccessKeyId")), "invalidCredentials",
            "InvalidAccessKeyId");
    }

    @Test
    public void errorCodeIsSanitizedTest() {
        S3StorageFailure failure = AdminS3StorageFailures.ofErrorCode("Bad <code> secret=1");
        assertEquals(failure.getReason(), "s3Error");
        assertEquals(failure.getDetail(), "Badcodesecret1");
        assertNull(AdminS3StorageFailures.ofErrorCode("<>").getDetail());
        assertNull(AdminS3StorageFailures.ofErrorCode(null).getDetail());
    }

    @Test
    public void bucketNotFoundMessageTest() {
        assertFailure(
            new S3StorageException("bucket not found: ezy-media"),
            "bucketNotFound",
            null
        );
    }

    @Test
    public void networkErrorsTest() {
        assertFailure(
            new S3StorageException("can not connect", new UnknownHostException("host")),
            "unreachable",
            "UnknownHostException"
        );
        assertFailure(
            new S3StorageException("can not connect", new ConnectException("refused")),
            "unreachable",
            "ConnectException"
        );
    }

    @Test
    public void invalidSettingsTest() {
        assertFailure(
            new S3StorageException("invalid endpoint", new IllegalArgumentException("bad")),
            "invalidSettings",
            null
        );
    }

    @Test
    public void unknownErrorDoesNotExposeMessageTest() {
        S3StorageFailure failure = AdminS3StorageFailures.of(
            new IllegalStateException("secret-value")
        );
        assertEquals(failure.getReason(), "failed");
        assertEquals(failure.getDetail(), "IllegalStateException");
        assertEquals(AdminS3StorageFailures.of(null).getReason(), "failed");
    }

    private static S3StorageException wrap(Exception e) {
        return new S3StorageException("can not connect to bucket", e);
    }

    private static void assertFailure(Throwable error, String reason, String detail) {
        S3StorageFailure failure = AdminS3StorageFailures.of(error);
        assertEquals(failure.getReason(), reason);
        assertEquals(failure.getDetail(), detail);
    }

    private static S3ErrorResponseException s3Error(String code) {
        return new S3ErrorResponseException(403, code, "message", null, null, null);
    }
}
