/* SPDX-License-Identifier: Apache-2.0 */

/*
 * @test
 * @summary Verify system identifier classification, escaping and DOM serializer output
 * @modules java.xml/com.sun.org.apache.xml.internal.utils
 *          java.xml/com.sun.org.apache.xml.internal.serializer.utils
 * @run main/othervm transform.SerializerSystemIdTest
 */
package transform;

import com.sun.org.apache.xml.internal.serializer.utils.SystemIDResolver;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.OutputStream;
import java.net.URL;
import java.net.URLConnection;
import java.net.URLStreamHandler;
import java.util.Objects;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.TransformerException;
import org.w3c.dom.ls.DOMImplementationLS;

public class SerializerSystemIdTest {
    private static void equal(Object expected, Object actual) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError("Expected " + expected + ", received " + actual);
        }
    }

    private static String escape(String text) {
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == ' ') {
                result.append("%20");
            } else {
                result.append(c == '\\' ? '/' : c);
            }
        }
        return result.toString();
    }

    private static void fileUri(String tail) {
        String input = "file://server/share/" + tail;
        String expected = escape(input);
        String shared = com.sun.org.apache.xml.internal.utils.SystemIDResolver.getAbsoluteURI(input);
        String serializer = SystemIDResolver.getAbsoluteURI(input);
        equal(expected, shared);
        equal(expected, serializer);
        if (shared == input || serializer == input) {
            throw new AssertionError("File URI returned caller's nonempty String");
        }
    }

    private static void classificationAndEscaping() {
        equal("", SystemIDResolver.getAbsoluteURIFromRelative(null));
        equal(false, SystemIDResolver.isAbsolutePath(null));
        for (String relative : new String[] {"one two", "./a b", "left\\right", "%20", "𐐀.xml"}) {
            String absolute = new File(relative).getAbsolutePath();
            String prefix = absolute.startsWith(File.separator) ? "file://" : "file:///";
            equal(prefix + escape(absolute), SystemIDResolver.getAbsoluteURIFromRelative(relative));
            equal(new File(relative).isAbsolute(), SystemIDResolver.isAbsolutePath(relative));
        }
        for (String id : new String[] {"", "a", "a?x:y", "a/b:c", "a#b:c"}) {
            equal(false, SystemIDResolver.isAbsoluteURI(id));
        }
        for (String id : new String[] {"urn:a", "https://example.invalid/a%20b", "scheme:x y"}) {
            equal(true, SystemIDResolver.isAbsoluteURI(id));
            if (SystemIDResolver.getAbsoluteURI(id) != id) {
                throw new AssertionError("Absolute non-file URI identity changed");
            }
        }
        for (String drive : new String[] {"C:/dir/a.xml", "Z:\\dir\\a.xml"}) {
            equal(!new File(drive).isAbsolute(), SystemIDResolver.isAbsoluteURI(drive));
        }
        equal(new File("\\\\server\\share").isAbsolute(), SystemIDResolver.isAbsolutePath("\\\\server\\share"));
        for (String s : new String[] {"", "simple", " a b ", "\\ ", "already%20escaped", "π", "𐐀", "\0"}) {
            fileUri(s);
        }
        StringBuilder units = new StringBuilder(65536);
        for (int i = Character.MIN_VALUE; i <= Character.MAX_VALUE; i++) {
            units.append((char) i);
        }
        fileUri(units.toString());
        fileUri(" \\ ".repeat(1024));
    }

    private static void relativeUris() throws TransformerException {
        equal("https://example.invalid/a/c%20d.xml",
                SystemIDResolver.getAbsoluteURI("../c d.xml", "https://example.invalid/a/b/base.xml"));
        try {
            SystemIDResolver.getAbsoluteURI("%zz", "https://example.invalid/");
            throw new AssertionError("Invalid percent escape accepted");
        } catch (TransformerException ex) {
            equal("com.sun.org.apache.xml.internal.serializer.utils.URI$MalformedURIException",
                    ex.getCause().getClass().getName());
        }
    }

    private static void serialize() throws Exception {
        var builder = DocumentBuilderFactory.newInstance().newDocumentBuilder();
        var doc = builder.newDocument();
        doc.appendChild(doc.createElement("probe")).appendChild(doc.createTextNode("π & value"));
        var dom = (DOMImplementationLS) doc.getImplementation().getFeature("LS", "3.0");
        var bytes = new ByteArrayOutputStream();
        URL.setURLStreamHandlerFactory(protocol -> {
            if (!protocol.equals("systemidtest")) {
                return null;
            }
            return new URLStreamHandler() {
                @Override
                protected URLConnection openConnection(URL url) {
                    return new URLConnection(url) {
                        @Override
                        public void connect() { }

                        @Override
                        public OutputStream getOutputStream() {
                            return bytes;
                        }
                    };
                }
            };
        });
        if (!dom.createLSSerializer().writeToURI(doc, "systemidtest://local/roundtrip.xml")) {
            throw new AssertionError("DOM serialization failed");
        }
        var parsed = builder.parse(new ByteArrayInputStream(bytes.toByteArray()));
        equal("π & value", parsed.getDocumentElement().getTextContent());
    }

    public static void main(String[] args) throws Exception {
        classificationAndEscaping();
        relativeUris();
        serialize();
    }
}
