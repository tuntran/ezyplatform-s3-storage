package com.tuntran.ezyplatform.s3storage.test.client.remote;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

public class S3ExternalE2EReport {

    private static final Pattern URL_PATTERN = Pattern.compile("https?://[^\\s\"'<>]+");
    private static final Pattern SIGNATURE_PATTERN = Pattern.compile(
        "(X-Amz-(Signature|Credential|Security-Token)=)[^&\\s]+",
        Pattern.CASE_INSENSITIVE
    );
    private static final Pattern R2_HOST_PATTERN = Pattern.compile(
        "[A-Za-z0-9-]+\\.r2\\.cloudflarestorage\\.com"
    );

    private final List<String> sensitiveValues;
    private final Path file;
    private final List<String> lines = new ArrayList<>();
    private int passCount;
    private int failCount;
    private int skipCount;

    public S3ExternalE2EReport(List<String> sensitiveValues, Path file) {
        this.sensitiveValues = sensitiveValues;
        this.file = file;
    }

    public synchronized void pass(String name, String detail) {
        ++passCount;
        add("PASS", name, detail);
    }

    public synchronized void fail(String name, String detail) {
        ++failCount;
        add("FAIL", name, detail);
    }

    public synchronized void skip(String name, String reason) {
        ++skipCount;
        add("SKIP", name, reason);
    }

    public synchronized void info(String name, String detail) {
        add("INFO", name, detail);
    }

    public synchronized int getPassCount() {
        return passCount;
    }

    public synchronized int getFailCount() {
        return failCount;
    }

    public synchronized int getSkipCount() {
        return skipCount;
    }

    public synchronized String summary() {
        return "SUMMARY pass=" + passCount + " fail=" + failCount + " skip=" + skipCount;
    }

    public synchronized void flush() {
        List<String> all = new ArrayList<>(lines);
        all.add(summary());
        try {
            Files.createDirectories(file.getParent());
            Files.write(
                file,
                all,
                StandardCharsets.UTF_8,
                StandardOpenOption.CREATE,
                StandardOpenOption.TRUNCATE_EXISTING
            );
        } catch (IOException e) {
            throw new IllegalStateException("can not write the report", e);
        }
    }

    public String redact(String text) {
        if (text == null) {
            return "";
        }
        String answer = text;
        for (String value : sensitiveValues) {
            if (!value.isEmpty()) {
                answer = answer.replace(value, "[redacted]");
            }
        }
        answer = SIGNATURE_PATTERN.matcher(answer).replaceAll("$1[redacted]");
        answer = URL_PATTERN.matcher(answer).replaceAll("<url>");
        return R2_HOST_PATTERN.matcher(answer).replaceAll("<account>.r2.cloudflarestorage.com");
    }

    private void add(String status, String name, String detail) {
        String line = status + " " + name
            + (detail == null || detail.isEmpty() ? "" : " - " + redact(detail));
        lines.add(line);
        System.out.println("[e2e-external] " + line);
    }
}
