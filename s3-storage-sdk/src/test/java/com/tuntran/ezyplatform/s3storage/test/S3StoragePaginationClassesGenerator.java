package com.tuntran.ezyplatform.s3storage.test;

import org.youngmonkeys.devtools.pagination.PaginationClassesGenerator;

public class S3StoragePaginationClassesGenerator {

    public static void main(String[] args) throws Exception {
        new PaginationClassesGenerator(Object.class)
            .generate();
    }
}
