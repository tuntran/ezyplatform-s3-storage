package com.tuntran.ezyplatform.s3storage.test;

import org.youngmonkeys.devtools.repository.RepositoryClassesGenerator;

public class S3StorageRepositoryClassesGenerator {

    public static void main(String[] args) throws Exception {
        new RepositoryClassesGenerator(Object.class)
            .generate();
    }
}
