package com.tuntran.ezyplatform.s3storage.test.client;

import com.tuntran.ezyplatform.s3storage.client.S3ListPage;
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

    @Test
    public void parseListObjectsTest() {
        S3ListPage page = S3Xml.parseListObjects(
            "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                + "<ListBucketResult xmlns=\"http://s3.amazonaws.com/doc/2006-03-01/\">"
                + "<Name>media</Name><IsTruncated>true</IsTruncated>"
                + "<NextContinuationToken>tok/1+2</NextContinuationToken>"
                + "<Contents><Key>a/b c.png</Key><Size>12</Size></Contents>"
                + "<Contents><Key>a/d.png</Key><Size>0</Size></Contents>"
                + "</ListBucketResult>"
        );
        assertTrue(page.isTruncated());
        assertEquals(page.getNextContinuationToken(), "tok/1+2");
        assertEquals(page.getObjects().size(), 2);
        assertEquals(page.getObjects().get(0).getKey(), "a/b c.png");
        assertEquals(page.getObjects().get(0).getSize(), 12L);
        S3ListPage last = S3Xml.parseListObjects(
            "<ListBucketResult><IsTruncated>false</IsTruncated></ListBucketResult>"
        );
        assertFalse(last.isTruncated());
        assertNull(last.getNextContinuationToken());
        assertTrue(last.getObjects().isEmpty());
    }
}
