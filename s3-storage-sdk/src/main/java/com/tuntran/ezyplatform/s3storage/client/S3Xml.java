package com.tuntran.ezyplatform.s3storage.client;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.xml.sax.InputSource;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.tvd12.ezyfox.io.EzyStrings.isBlank;

public final class S3Xml {

    public static final String ERROR_ROOT = "Error";

    private S3Xml() {}

    public static Map<String, String> parseError(String xml) {
        Element root = root(xml);
        if (root == null || !ERROR_ROOT.equals(localName(root))) {
            return null;
        }
        return children(root);
    }

    public static boolean isError(String xml) {
        return parseError(xml) != null;
    }

    public static String parseLocationConstraint(String xml) {
        Element root = root(xml);
        if (root == null) {
            return "";
        }
        String text = root.getTextContent();
        return text == null ? "" : text.trim();
    }

    public static S3ListPage parseListObjects(String xml) {
        Element root = root(xml);
        List<S3ObjectSummary> objects = new ArrayList<>();
        boolean truncated = false;
        String nextToken = null;
        if (root != null) {
            for (Node node = root.getFirstChild(); node != null; node = node.getNextSibling()) {
                if (!(node instanceof Element)) {
                    continue;
                }
                String name = localName(node);
                if ("Contents".equals(name)) {
                    Map<String, String> fields = children((Element) node);
                    String size = fields.get("Size");
                    objects.add(
                        new S3ObjectSummary(
                            fields.get("Key"),
                            isBlank(size) ? 0 : Long.parseLong(size.trim())
                        )
                    );
                } else if ("IsTruncated".equals(name)) {
                    truncated = "true".equalsIgnoreCase(node.getTextContent().trim());
                } else if ("NextContinuationToken".equals(name)) {
                    nextToken = node.getTextContent();
                }
            }
        }
        return new S3ListPage(objects, truncated, nextToken);
    }

    private static Map<String, String> children(Element root) {
        Map<String, String> answer = new LinkedHashMap<>();
        for (Node node = root.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (node instanceof Element) {
                answer.put(localName(node), node.getTextContent());
            }
        }
        return answer;
    }

    private static String localName(Node node) {
        return node.getLocalName() == null ? node.getNodeName() : node.getLocalName();
    }

    private static Element root(String xml) {
        if (isBlank(xml)) {
            return null;
        }
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            factory.setXIncludeAware(false);
            factory.setExpandEntityReferences(false);
            Document document = factory.newDocumentBuilder()
                .parse(new InputSource(new StringReader(xml.trim())));
            return document.getDocumentElement();
        } catch (Exception e) {
            return null;
        }
    }
}
