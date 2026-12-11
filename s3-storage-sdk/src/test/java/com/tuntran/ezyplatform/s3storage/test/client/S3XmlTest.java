package com.tuntran.ezyplatform.s3storage.test.client;

import com.tuntran.ezyplatform.s3storage.client.S3Xml;
import org.testng.annotations.Test;

import java.util.Map;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertTrue;

public class S3XmlTest {

    @Test
    public void parseErrorTest() {
        Map<String, String> fields = S3Xml.parseError(
            "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                + "<Error><Code>NoSuchKey</Code><Message>The key does not exist</Message>"
                + "<Resource>/media/a</Resource><RequestId>r1</RequestId></Error>"
        );
        assertEquals(fields.get("Code"), "NoSuchKey");
        assertEquals(fields.get("Message"), "The key does not exist");
        assertEquals(fields.get("Resource"), "/media/a");
        assertEquals(fields.get("RequestId"), "r1");
    }

    @Test
    public void parseErrorRejectsOtherDocumentsTest() {
        assertNull(S3Xml.parseError(null));
        assertNull(S3Xml.parseError(""));
        assertNull(S3Xml.parseError("not xml"));
        assertNull(S3Xml.parseError("<CopyObjectResult><ETag>x</ETag></CopyObjectResult>"));
        assertFalse(S3Xml.isError("<CopyObjectResult/>"));
        assertTrue(S3Xml.isError("<Error><Code>X</Code></Error>"));
    }

    @Test
    public void doctypeIsRejectedTest() {
        String xml = "<?xml version=\"1.0\"?><!DOCTYPE Error [<!ENTITY x SYSTEM "
            + "\"file:///etc/passwd\">]><Error><Code>&x;</Code></Error>";
        assertNull(S3Xml.parseError(xml));
    }

    @Test
    public void parseLocationConstraintTest() {
        assertEquals(
            S3Xml.parseLocationConstraint(
                "<LocationConstraint xmlns=\"http://s3.amazonaws.com/doc/2006-03-01/\">"
                    + "ap-southeast-1</LocationConstraint>"
            ),
            "ap-southeast-1"
        );
        assertEquals(S3Xml.parseLocationConstraint("<LocationConstraint/>"), "");
        assertEquals(S3Xml.parseLocationConstraint(null), "");
    }
}
