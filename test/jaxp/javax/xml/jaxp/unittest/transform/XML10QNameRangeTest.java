/*
 * SPDX-License-Identifier: Apache-2.0
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

/*
 * @test
 * @summary Verify Xalan XML 1.0 QName and NCName validation at substring boundaries.
 * @library /javax/xml/jaxp/unittest
 * @modules java.xml/com.sun.org.apache.xerces.internal.util
 *          java.xml/com.sun.org.apache.xml.internal.utils
 * @run main transform.XML10QNameRangeTest
 */

package transform;

import com.sun.org.apache.xml.internal.utils.XMLChar;

public class XML10QNameRangeTest {
    public static void main(String[] args) {
        expectNullPointer(() -> XMLChar.isValidNCName(null));
        expectNullPointer(() -> XMLChar.isValidQName(null));

        for (String value : new String[] {
                "", ":", "::", ":local", "prefix:", "a::b", "a:b:c",
                "_", "a", "_:_", ".name", "x:.local", "a-1:b.2",
                "xml:lang", "xmlns:attr", "x:\u0301", "x:e\u0301",
                "\ud800", "\udc00", "\ud800\udc00", "a:\ud800\udc00",
                "\udc00\ud800:name", "a\ud800:\udc00b"
        }) {
            check(value);
        }

        // Exercise every UTF-16 code unit at the start and end of each range.
        for (int c = Character.MIN_VALUE; c <= Character.MAX_VALUE; c++) {
            String unit = String.valueOf((char) c);
            check(unit);
            check("a" + unit);
            check(unit + "b:x");
            check("a" + unit + ":x");
            check("x:" + unit + "b");
            check("x:a" + unit);
        }

        for (String unit : new String[] { "\u00e9", "\u4e00" }) {
            String part = unit.repeat(8192);
            check(part);
            check(part + ":" + part);
            check(part + "!:" + part);
            check(part + ":" + part + "!");
            check(part + ":" + part + ":x");
        }
    }

    private static void check(String value) {
        boolean ncName = xercesNCName(value);
        if (XMLChar.isValidNCName(value) != ncName) {
            throw new AssertionError("NCName mismatch for " + describe(value));
        }

        int colon = value.indexOf(':');
        boolean qName = ncName;
        if (colon >= 0) {
            qName = colon == value.lastIndexOf(':')
                    && xercesNCName(value.substring(0, colon))
                    && xercesNCName(value.substring(colon + 1));
        }
        if (XMLChar.isValidQName(value) != qName) {
            throw new AssertionError("QName mismatch for " + describe(value));
        }
    }

    private static boolean xercesNCName(String value) {
        return com.sun.org.apache.xerces.internal.util.XMLChar.isValidNCName(value);
    }

    private static String describe(String value) {
        StringBuilder result = new StringBuilder("length=").append(value.length()).append(", units=");
        value.chars().limit(12).forEach(c -> result.append(Integer.toHexString(c)).append(' '));
        return result.toString();
    }

    private static void expectNullPointer(Runnable call) {
        try {
            call.run();
        } catch (NullPointerException expected) {
            return;
        }
        throw new AssertionError("Expected NullPointerException for null input");
    }
}
