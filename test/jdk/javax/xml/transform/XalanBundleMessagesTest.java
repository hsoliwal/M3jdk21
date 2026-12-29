/*
 * Copyright (c) 2026, the M3JDK contributors.
 * SPDX-License-Identifier: Apache-2.0
 */
/*
 * @test
 * @summary Verify localized Xalan runTimeError message parity across installed bundles
 * @modules java.xml/com.sun.org.apache.xalan.internal.xsltc.runtime java.xml/jdk.xml.internal
 * @run main/othervm -Duser.language=en -Duser.country=US XalanBundleMessagesTest
 * @run main/othervm -Duser.language=fr -Duser.country=FR XalanBundleMessagesTest
 * @run main/othervm -Duser.language=ja -Duser.country=JP XalanBundleMessagesTest
 * @run main/othervm -Duser.language=zh -Duser.country=CN XalanBundleMessagesTest
 */
import com.sun.org.apache.xalan.internal.xsltc.runtime.BasisLibrary;
import java.text.MessageFormat;
import java.util.Locale;
import java.util.ResourceBundle;
import jdk.xml.internal.SecuritySupport;

public class XalanBundleMessagesTest {
    public static void main(String[] args) {
        String base = "com.sun.org.apache.xalan.internal.xsltc.runtime.ErrorMessages";
        ResourceBundle expected = SecuritySupport.getResourceBundle(base);
        if (expected.keySet().size() != 24) {
            throw new AssertionError("Unexpected message keys: " + expected.keySet().size());
        }
        for (String key : expected.keySet()) {
            String message = expected.getString(key);
            try {
                BasisLibrary.runTimeError(key);
                throw new AssertionError("Did not throw for " + key);
            } catch (RuntimeException thrown) {
                if (!message.equals(thrown.getMessage())) {
                    throw new AssertionError("Unformatted message mismatch for " + key
                            + " in " + Locale.getDefault(), thrown);
                }
            }
            try {
                BasisLibrary.runTimeError(key, new Object[] {"first", "second"});
                throw new AssertionError("Did not throw for " + key);
            } catch (RuntimeException thrown) {
                String formatted = MessageFormat.format(message, "first", "second");
                if (!formatted.equals(thrown.getMessage())) {
                    throw new AssertionError("Formatted message mismatch for " + key
                            + " in " + Locale.getDefault(), thrown);
                }
            }
        }
    }
}
