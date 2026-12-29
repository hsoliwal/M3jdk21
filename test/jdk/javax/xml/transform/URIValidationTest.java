/* SPDX-License-Identifier: Apache-2.0 */

/*
 * @test
 * @summary Check the Xalan URI scheme and legacy address rules in both parser packages
 * @modules java.xml/com.sun.org.apache.xml.internal.utils
 *          java.xml/com.sun.org.apache.xml.internal.serializer.utils:+open
 * @run main URIValidationTest
 */
import com.sun.org.apache.xml.internal.utils.URI;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

public class URIValidationTest {
    private static final String SERIALIZER = "com.sun.org.apache.xml.internal.serializer.utils.";
    private static final MethodType PREDICATE = MethodType.methodType(boolean.class, String.class);

    private static MethodHandle serializerPredicate(String name) throws ReflectiveOperationException {
        Class<?> owner = Class.forName(SERIALIZER + "URI");
        return MethodHandles.privateLookupIn(owner, MethodHandles.lookup()).findStatic(owner, name, PREDICATE);
    }

    private static void scheme(String text, boolean expected, MethodHandle serializer) throws Throwable {
        if (URI.isConformantSchemeName(text) != expected || (boolean) serializer.invokeExact(text) != expected) {
            throw new AssertionError("Scheme classification for [" + text + "], expected " + expected);
        }
    }

    private static void address(String text, boolean expected, MethodHandle serializer) throws Throwable {
        if (URI.isWellFormedAddress(text) != expected || (boolean) serializer.invokeExact(text) != expected) {
            throw new AssertionError("Address classification for [" + text + "], expected " + expected);
        }
    }

    private static void schemes(MethodHandle serializer) throws Throwable {
        scheme(null, false, serializer);
        scheme("", false, serializer);
        scheme("x+.0-z", true, serializer);
        scheme("α", false, serializer);
        scheme(" x", false, serializer);
        scheme("x ", false, serializer);
        for (int i = 0; i <= Character.MAX_VALUE; i++) {
            char c = (char) i;
            boolean letter = c >= 'A' && c <= 'Z' || c >= 'a' && c <= 'z';
            boolean subsequent = letter || c >= '0' && c <= '9' || c == '+' || c == '-' || c == '.';
            scheme(String.valueOf(c), letter, serializer);
            scheme("a" + c, subsequent, serializer);
        }
    }

    private static void addresses(MethodHandle serializer) throws Throwable {
        for (String host : new String[]{null, "", " ", ".", "-a", "a..b", "a.-b", "a-.b", ".a",
                "1.2.3", "1.2.3.4.", "a.9", "[::1]", "a_b", "a\u00a0", "é", "x".repeat(256)}) {
            address(host, false, serializer);
        }
        for (String host : new String[]{"a", "a-", "a.b", "a.b.", "a-b.c.", "1.2.3.4", "999.999.999.999",
                "1.2.3.", " a.9", "\talpha.example.\n", "\0a\0", "x".repeat(255), "x".repeat(254) + "."}) {
            address(host, true, serializer);
        }
    }

    private static void resolve() throws Throwable {
        String base = "http://example.org./dir/base.xml";
        String expected = "http://example.org./dir/leaf.xml";
        String shared = com.sun.org.apache.xml.internal.utils.SystemIDResolver.getAbsoluteURI("leaf.xml", base);
        Class<?> owner = Class.forName(SERIALIZER + "SystemIDResolver");
        MethodHandle method = MethodHandles.privateLookupIn(owner, MethodHandles.lookup()).findStatic(owner,
                "getAbsoluteURI", MethodType.methodType(String.class, String.class, String.class));
        String serialized = (String) method.invokeExact("leaf.xml", base);
        if (!expected.equals(shared) || !expected.equals(serialized)) {
            throw new AssertionError("Base-URI resolution returned " + shared + " and " + serialized);
        }
    }

    public static void main(String[] args) throws Throwable {
        schemes(serializerPredicate("isConformantSchemeName"));
        addresses(serializerPredicate("isWellFormedAddress"));
        resolve();
    }
}
