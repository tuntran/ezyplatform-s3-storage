package com.tuntran.ezyplatform.s3storage.util;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import static com.tuntran.ezyplatform.s3storage.constant.S3StorageConstants.PUBLIC_READ_POLICY_SID;
import static com.tvd12.ezyfox.io.EzyStrings.isBlank;

public final class S3StoragePolicies {

    public static final String POLICY_VERSION = "2012-10-17";

    private S3StoragePolicies() {}

    public static String mergePublicReadStatement(
        ObjectMapper objectMapper,
        String currentPolicy,
        String bucket,
        String publicKeyPrefix
    ) {
        ObjectNode policy = parsePolicy(objectMapper, currentPolicy);
        ArrayNode statements = objectMapper.createArrayNode();
        JsonNode currentStatements = policy.get("Statement");
        if (currentStatements != null && currentStatements.isArray()) {
            for (JsonNode statement : currentStatements) {
                if (!PUBLIC_READ_POLICY_SID.equals(statement.path("Sid").asText())) {
                    statements.add(statement);
                }
            }
        } else if (currentStatements != null && currentStatements.isObject()) {
            if (!PUBLIC_READ_POLICY_SID.equals(currentStatements.path("Sid").asText())) {
                statements.add(currentStatements);
            }
        }
        statements.add(newPublicReadStatement(objectMapper, bucket, publicKeyPrefix));
        if (!policy.has("Version")) {
            policy.put("Version", POLICY_VERSION);
        }
        policy.set("Statement", statements);
        try {
            return objectMapper.writeValueAsString(policy);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("can not write bucket policy", e);
        }
    }

    public static ObjectNode newPublicReadStatement(
        ObjectMapper objectMapper,
        String bucket,
        String publicKeyPrefix
    ) {
        ObjectNode statement = objectMapper.createObjectNode();
        statement.put("Sid", PUBLIC_READ_POLICY_SID);
        statement.put("Effect", "Allow");
        statement.putObject("Principal").putArray("AWS").add("*");
        statement.putArray("Action").add("s3:GetObject");
        statement.putArray("Resource").add(
            "arn:aws:s3:::" + bucket + "/" + publicKeyPrefix + "*"
        );
        return statement;
    }

    private static ObjectNode parsePolicy(
        ObjectMapper objectMapper,
        String currentPolicy
    ) {
        if (isBlank(currentPolicy)) {
            return objectMapper.createObjectNode();
        }
        try {
            JsonNode node = objectMapper.readTree(currentPolicy);
            if (node instanceof ObjectNode) {
                return (ObjectNode) node;
            }
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("current bucket policy is not valid json", e);
        }
        throw new IllegalArgumentException("current bucket policy is not a json object");
    }
}
