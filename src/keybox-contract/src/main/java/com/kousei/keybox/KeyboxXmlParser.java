package com.kousei.keybox;

import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;
import org.xmlpull.v1.XmlPullParserFactory;

/** Bounded structural contract shared by the app and both framework keybox consumers. */
public final class KeyboxXmlParser {
    public static final long MAX_BYTES = 16L * 1024 * 1024;
    public enum Code {
        PARSER_CONFIGURATION, MALFORMED_XML, UNSAFE_XML, INVALID_ROOT,
        NO_KEYBOX_ENTRIES, NO_USABLE_KEYS, INCOMPLETE_KEY_ENTRY,
        INVALID_KEYBOX_COUNT, INVALID_CERTIFICATE_COUNT, RESPONSE_TOO_LARGE, EMPTY_RESPONSE
    }
    public static final class Failure extends IOException {
        public final Code code;
        private Failure(Code code) { super(code.name()); this.code = code; }
    }
    public static final class Entry {
        public final String algorithm;
        public final String privateKey;
        public final List<String> certificates;
        private Entry(String algorithm, String privateKey, List<String> certificates) {
            this.algorithm = algorithm;
            this.privateKey = privateKey;
            this.certificates = Collections.unmodifiableList(certificates);
        }
    }
    public static final class Document {
        public final String deviceId;
        public final List<Entry> entries;
        private Document(String deviceId, List<Entry> entries) {
            this.deviceId = deviceId;
            this.entries = Collections.unmodifiableList(entries);
        }
    }
    private KeyboxXmlParser() {}

    public static Document parse(String xml) throws Failure {
        if (xml == null || xml.trim().isEmpty()) throw new Failure(Code.EMPTY_RESPONSE);
        if (xml.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) throw new Failure(Code.RESPONSE_TOO_LARGE);
        String input = xml.trim();
        if (input.startsWith("\uFEFF")) input = input.substring(1).trim();
        XmlPullParser parser;
        try {
            parser = XmlPullParserFactory.newInstance().newPullParser();
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false);
            // KXml/Android does not fetch external resources. DOCDECL is rejected below,
            // before any declared entity can be consumed, including in ignored subtrees.
            if (parser.getFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL)) {
                parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false);
            }
            if (parser.getFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL)) throw new Failure(Code.PARSER_CONFIGURATION);
        } catch (XmlPullParserException error) {
            throw new Failure(Code.PARSER_CONFIGURATION);
        }
        Node root = null;
        List<Node> stack = new ArrayList<>();
        try {
            parser.setInput(new StringReader(input));
            for (int event = parser.nextToken(); event != XmlPullParser.END_DOCUMENT; event = parser.nextToken()) {
                if (event == XmlPullParser.DOCDECL) throw new Failure(Code.UNSAFE_XML);
                if (event == XmlPullParser.START_TAG) {
                    if (stack.size() >= 64) throw new Failure(Code.INCOMPLETE_KEY_ENTRY);
                    Node node = new Node(parser);
                    if (stack.isEmpty()) {
                        if (root != null) throw new Failure(Code.MALFORMED_XML);
                        root = node;
                    } else stack.get(stack.size() - 1).children.add(node);
                    stack.add(node);
                } else if (event == XmlPullParser.END_TAG) {
                    if (stack.isEmpty()) throw new Failure(Code.MALFORMED_XML);
                    stack.remove(stack.size() - 1);
                } else if (event == XmlPullParser.TEXT || event == XmlPullParser.CDSECT
                        || event == XmlPullParser.ENTITY_REF || event == XmlPullParser.IGNORABLE_WHITESPACE) {
                    String text = parser.getText();
                    if (text == null) throw new Failure(Code.MALFORMED_XML);
                    if (!stack.isEmpty()) stack.get(stack.size() - 1).text.append(text);
                    else if (!text.trim().isEmpty()) throw new Failure(Code.MALFORMED_XML);
                }
            }
        } catch (Failure error) {
            throw error;
        } catch (XmlPullParserException error) {
            // Never propagate parser messages: they can contain key material.
            throw new Failure(Code.MALFORMED_XML);
        } catch (IOException error) {
            throw new Failure(Code.MALFORMED_XML); // StringReader has no transport I/O.
        }
        if (!stack.isEmpty()) throw new Failure(Code.MALFORMED_XML);
        if (root == null || !"AndroidAttestation".equals(root.name)) throw new Failure(Code.INVALID_ROOT);
        List<Node> keyboxes = root.children("Keybox");
        if (keyboxes.isEmpty()) throw new Failure(Code.NO_KEYBOX_ENTRIES);
        checkCount(root, "NumberOfKeyboxes", keyboxes.size(), Code.INVALID_KEYBOX_COUNT);
        List<Entry> entries = new ArrayList<>();
        String deviceId = null;
        for (Node keybox : keyboxes) {
            if (deviceId == null) deviceId = keybox.deviceId;
            for (Node key : keybox.children("Key")) {
                String algorithm = key.algorithm == null ? "" : key.algorithm.trim().toUpperCase(Locale.ROOT);
                if ("ECDSA".equals(algorithm)) algorithm = "EC";
                if (!"EC".equals(algorithm) && !"RSA".equals(algorithm)) continue;
                List<Node> privateKeys = key.children("PrivateKey");
                List<Node> chains = key.children("CertificateChain");
                if (privateKeys.size() != 1 || chains.size() != 1) throw new Failure(Code.INCOMPLETE_KEY_ENTRY);
                String privateKey = pemText(privateKeys.get(0));
                List<Node> certificateNodes = chains.get(0).children("Certificate");
                if (certificateNodes.isEmpty()) throw new Failure(Code.INCOMPLETE_KEY_ENTRY);
                checkCount(chains.get(0), "NumberOfCertificates", certificateNodes.size(), Code.INVALID_CERTIFICATE_COUNT);
                List<String> certificates = new ArrayList<>();
                for (Node certificate : certificateNodes) certificates.add(pemText(certificate));
                entries.add(new Entry(algorithm, privateKey, certificates));
            }
        }
        if (entries.isEmpty()) throw new Failure(Code.NO_USABLE_KEYS);
        return new Document(deviceId, entries);
    }

    private static String pemText(Node node) throws Failure {
        if ((node.format != null && !"pem".equalsIgnoreCase(node.format.trim()))
                || !node.children.isEmpty() || node.text.toString().trim().isEmpty()) throw new Failure(Code.INCOMPLETE_KEY_ENTRY);
        // Trim only the complete element, never individual TEXT chunks.
        return node.text.toString().trim();
    }

    private static void checkCount(Node parent, String name, int actual, Code code) throws Failure {
        List<Node> counts = parent.children(name);
        if (counts.isEmpty()) return;
        if (counts.size() != 1 || !counts.get(0).children.isEmpty()) throw new Failure(code);
        String text = counts.get(0).text.toString().trim();
        try {
            if (!text.matches("[0-9]+") || Integer.parseInt(text) < 1 || Integer.parseInt(text) != actual) throw new Failure(code);
        } catch (NumberFormatException error) { throw new Failure(code); }
    }

    private static final class Node {
        final String name, algorithm, format, deviceId;
        final StringBuilder text = new StringBuilder();
        final List<Node> children = new ArrayList<>();
        Node(XmlPullParser parser) {
            name = parser.getName();
            algorithm = parser.getAttributeValue(null, "algorithm");
            format = parser.getAttributeValue(null, "format");
            String id = null;
            for (int i = 0; i < parser.getAttributeCount(); i++) {
                if ("DeviceID".equalsIgnoreCase(parser.getAttributeName(i))) id = parser.getAttributeValue(i).trim();
            }
            deviceId = id == null || id.isEmpty() ? null : id;
        }
        List<Node> children(String name) {
            List<Node> found = new ArrayList<>();
            for (Node node : children) if (name.equals(node.name)) found.add(node);
            return found;
        }
    }
}
