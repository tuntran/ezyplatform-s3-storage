package com.tuntran.ezyplatform.s3storage.media;

import com.tvd12.ezyfox.bean.annotation.EzySingleton;
import com.tvd12.ezyfox.util.EzyLoggable;
import org.youngmonkeys.ezyplatform.media.MediaDownloadArguments;
import org.youngmonkeys.ezyplatform.media.MediaUpDownloader;
import org.youngmonkeys.ezyplatform.media.MediaUploadArguments;

import javax.servlet.AsyncContext;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.Part;
import java.io.File;
import java.nio.charset.StandardCharsets;

@EzySingleton
public class S3StorageMediaUpDownloader extends EzyLoggable implements MediaUpDownloader {

    @Override
    public void upload(MediaUploadArguments arguments) {
        HttpServletRequest request = arguments.getRequest();
        HttpServletResponse response = arguments.getResponse();
        logger.info(
            "s3-storage poc upload: action={}, from={}, adminId={}, userId={}",
            arguments.getAction(),
            arguments.getUploadFrom(),
            arguments.getByAdminId(),
            arguments.getByUserId()
        );
        try {
            Part part = request.getPart("file");
            File tempFile = File.createTempFile("s3-storage-poc-", ".tmp");
            AsyncContext asyncContext = request.getAsyncContext();
            arguments.getFileUploader().accept(
                asyncContext,
                part,
                tempFile,
                () -> {
                    String body = "{\"s3StoragePoc\":true,\"from\":\""
                        + arguments.getUploadFrom()
                        + "\",\"size\":"
                        + tempFile.length()
                        + "}";
                    response.setContentType("application/json");
                    response.getOutputStream().write(
                        body.getBytes(StandardCharsets.UTF_8)
                    );
                    logger.info("s3-storage poc temp file deleted: {}", tempFile.delete());
                }
            );
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public boolean isUploadSupported() {
        return true;
    }

    @Override
    public void download(MediaDownloadArguments arguments) {
        logger.info(
            "s3-storage poc download: media={}",
            arguments.getMedia().getName()
        );
        try {
            HttpServletResponse response = arguments
                .getRequestArguments()
                .getResponse();
            response.setStatus(302);
            response.setHeader("Location", "https://example.com/s3-storage-poc");
            response.setHeader("X-S3-Storage-Poc", "true");
            AsyncContext asyncContext = arguments
                .getRequestArguments()
                .getAsyncContext();
            if (asyncContext != null) {
                asyncContext.complete();
            }
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public boolean isDownloadSupported() {
        return true;
    }

    @Override
    public String getName() {
        return "s3-storage";
    }
}
