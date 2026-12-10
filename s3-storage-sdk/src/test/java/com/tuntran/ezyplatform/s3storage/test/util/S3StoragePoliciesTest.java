package com.tuntran.ezyplatform.s3storage.test.util;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tuntran.ezyplatform.s3storage.util.S3StoragePolicies;
import org.testng.annotations.Test;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertThrows;

public class S3StoragePoliciesTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    public void mergeIntoEmptyPolicyTest() throws Exception {
        JsonNode policy = objectMapper.readTree(
            S3StoragePolicies.mergePublicReadStatement(
                objectMapper,
                "",
                "media",
                "site/public/"
            )
        );
        assertEquals(policy.get("Version").asText(), "2012-10-17");
        assertEquals(policy.get("Statement").size(), 1);
        JsonNode statement = policy.get("Statement").get(0);
        assertEquals(statement.get("Sid").asText(), "S3StoragePublicRead");
        assertEquals(statement.get("Effect").asText(), "Allow");
        assertEquals(statement.get("Principal").get("AWS").get(0).asText(), "*");
        assertEquals(statement.get("Action").get(0).asText(), "s3:GetObject");
        assertEquals(
            statement.get("Resource").get(0).asText(),
            "arn:aws:s3:::media/site/public/*"
        );
    }

    @Test
    public void mergeKeepsOtherStatementsAndReplacesOwnTest() throws Exception {
        String current = "{\"Version\":\"2008-10-17\",\"Statement\":["
            + "{\"Sid\":\"Other\",\"Effect\":\"Allow\",\"Principal\":\"*\","
            + "\"Action\":\"s3:ListBucket\",\"Resource\":\"arn:aws:s3:::media\"},"
            + "{\"Sid\":\"S3StoragePublicRead\",\"Effect\":\"Allow\",\"Principal\":\"*\","
            + "\"Action\":\"s3:GetObject\",\"Resource\":\"arn:aws:s3:::media/old/public/*\"}"
            + "]}";
        JsonNode policy = objectMapper.readTree(
            S3StoragePolicies.mergePublicReadStatement(
                objectMapper,
                current,
                "media",
                "public/"
            )
        );
        assertEquals(policy.get("Version").asText(), "2008-10-17");
        assertEquals(policy.get("Statement").size(), 2);
        assertEquals(policy.get("Statement").get(0).get("Sid").asText(), "Other");
        assertEquals(
            policy.get("Statement").get(1).get("Resource").get(0).asText(),
            "arn:aws:s3:::media/public/*"
        );
    }

    @Test
    public void mergeSingleStatementObjectTest() throws Exception {
        String current = "{\"Statement\":{\"Sid\":\"Other\",\"Effect\":\"Deny\"}}";
        JsonNode policy = objectMapper.readTree(
            S3StoragePolicies.mergePublicReadStatement(
                objectMapper,
                current,
                "media",
                "public/"
            )
        );
        assertEquals(policy.get("Statement").size(), 2);
        assertEquals(policy.get("Statement").get(0).get("Sid").asText(), "Other");
    }

    @Test
    public void invalidPolicyTest() {
        assertThrows(
            IllegalArgumentException.class,
            () -> S3StoragePolicies.mergePublicReadStatement(
                objectMapper,
                "not json",
                "media",
                "public/"
            )
        );
    }
}
