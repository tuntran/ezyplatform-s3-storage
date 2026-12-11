package com.tuntran.ezyplatform.s3storage.client;

public class S3StorageException extends RuntimeException {
    private static final long serialVersionUID = 6153422095390937181L;

    public S3StorageException(String message) {
        super(message);
    }

    public S3StorageException(String message, Throwable cause) {
        super(message, cause);
    }
}
