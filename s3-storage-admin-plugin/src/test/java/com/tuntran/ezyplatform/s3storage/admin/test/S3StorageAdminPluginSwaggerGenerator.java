package com.tuntran.ezyplatform.s3storage.admin.test;

import org.youngmonkeys.devtools.swagger.SwaggerGenerator;

import java.io.File;

public class S3StorageAdminPluginSwaggerGenerator {

    public static void main(String[] args) throws Exception {
        SwaggerGenerator swaggerGenerator = new SwaggerGenerator(
            "com.tuntran.ezyplatform.s3storage.admin.controller"
        );
        String filePath = "src/test/resources/static/files/swagger.yaml";
        File srcFolder = new File("src");
        if (!srcFolder.exists()) {
            filePath = "s3-storage-admin-plugin/" + filePath;
        }
        swaggerGenerator.generateToFile(filePath);
    }
}
