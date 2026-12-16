/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Verify dynamic XSLT attribute names, prefix error order and UTF-16 range boundaries
 * @library /javax/xml/jaxp/unittest
 * @modules java.xml/com.sun.org.apache.xalan.internal.xsltc.runtime
 *          java.xml/com.sun.org.apache.xerces.internal.util
 * @run main transform.DynamicAttributeQNameTest
 */
package transform;

import com.sun.org.apache.xalan.internal.xsltc.runtime.BasisLibrary;
import com.sun.org.apache.xerces.internal.util.XML11Char;
import java.io.StringReader;
import javax.xml.transform.Templates;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerException;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMResult;
import javax.xml.transform.stream.StreamSource;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

public class DynamicAttributeQNameTest {
    private static final String STYLESHEET = """
            <xsl:stylesheet version="1.0" xmlns:xsl="http://www.w3.org/1999/XSL/Transform">
              <xsl:param name="name"/>
              <xsl:template match="/">
                <out><xsl:attribute name="{$name}" namespace="urn:test">value</xsl:attribute></out>
              </xsl:template>
            </xsl:stylesheet>
            """;

    private static String invalidFragment(String name) {
        String[] parts = name.split(":", -1);
        String local = parts[parts.length - 1];
        // A leading colon suppresses both prefix checks in the existing XSLTC contract.
        if (parts.length > 1 && !parts[0].isEmpty()) {
            if (parts.length > 2) {
                String original = name.substring(name.indexOf(':') + 1, name.lastIndexOf(':'));
                if (!XML11Char.isXML11ValidNCName(original)) {
                    return original + ":" + local;
                }
            }
            if (!XML11Char.isXML11ValidNCName(parts[0])) {
                return parts[0] + ":" + local;
            }
        }
        return local.equals("xmlns") || !XML11Char.isXML11ValidNCName(local) ? local : null;
    }

    private static String diagnostic(String fragment) {
        try {
            BasisLibrary.runTimeError(BasisLibrary.INVALID_QNAME_ERR, fragment);
            throw new AssertionError("Missing QName diagnostic");
        } catch (RuntimeException expected) {
            return expected.getMessage();
        }
    }

    private static void check(String name) {
        String fragment = invalidFragment(name);
        try {
            BasisLibrary.checkAttribQName(name);
            if (fragment != null) {
                throw new AssertionError("Accepted " + name);
            }
        } catch (RuntimeException failure) {
            if (fragment == null || failure.getClass() != RuntimeException.class
                    || !diagnostic(fragment).equals(failure.getMessage())) {
                throw new AssertionError("Unexpected error for " + name, failure);
            }
        }
    }

    private static DOMResult transform(Templates templates, String name) throws TransformerException {
        Transformer transform = templates.newTransformer();
        transform.setParameter("name", name);
        DOMResult result = new DOMResult();
        transform.transform(new StreamSource(new StringReader("<in/>")), result);
        return result;
    }

    private static void checkTransforms() throws TransformerException {
        Templates templates = TransformerFactory.newDefaultInstance()
                .newTemplates(new StreamSource(new StringReader(STYLESHEET)));
        for (String name : new String[]{"local", "prefix:alpha", "prefix:état", "xmlns2"}) {
            DOMResult result = transform(templates, name);
            Element out = ((Document) result.getNode()).getDocumentElement();
            String local = name.substring(name.lastIndexOf(':') + 1);
            if (!"value".equals(out.getAttributeNS("urn:test", local))) {
                throw new AssertionError("Wrong namespaced attribute for " + name);
            }
        }
        for (String name : new String[]{"bad space", "xmlns", "p:9start", "p:"}) {
            try {
                transform(templates, name);
                throw new AssertionError("Transformer accepted " + name);
            } catch (TransformerException expected) {
                // Expected from the runtime call emitted for xsl:attribute.
            }
        }
    }

    public static void main(String[] args) throws Exception {
        String[] parts = {"", "a", "A2", "9", "x-y", "xmlns", "xmlnsA", "XMLNS", "a b",
                "\u0300", "a\u0300", "\ud800", "\udc00", "\ud800\udc00", "\udb7f\udfff",
                "\udb80\udc00", "\udbff\udfff", "\ud800x", "x\udc00"};
        for (String first : parts) {
            check(first);
            for (String middle : parts) {
                check(first + ":" + middle);
                for (String last : parts) {
                    check(first + ":" + middle + ":" + last);
                }
            }
        }
        for (int c = Character.MIN_VALUE; c <= Character.MAX_VALUE; c++) {
            char unit = (char) c;
            check("p:" + unit + "a");
            check("p:a" + unit);
        }
        check("a:b:c:d");
        check(":::valid");
        check("new:" + "a".repeat(2048) + ":local");
        try {
            BasisLibrary.checkAttribQName(null);
            throw new AssertionError("Accepted null");
        } catch (NullPointerException expected) {
            // The original contract rejects null at the first access to name.
        }
        checkTransforms();
    }
}
