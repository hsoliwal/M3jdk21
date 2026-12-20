/*
 * Copyright (c) 2026, Hitesh Soliwal and contributors. All rights reserved.
 * DO NOT ALTER OR REMOVE COPYRIGHT NOTICES OR THIS FILE HEADER.
 *
 * This code is free software; you can redistribute it and/or modify it
 * under the terms of the GNU General Public License version 2 only, as
 * published by the Free Software Foundation.
 *
 * This code is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or
 * FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License
 * version 2 for more details (a copy is included in the LICENSE file that
 * accompanied this code).
 *
 * You should have received a copy of the GNU General Public License version
 * 2 along with this work; if not, write to the Free Software Foundation,
 * Inc., 51 Franklin St, Fifth Floor, Boston, MA 02110-1301 USA.
 */

/*
 * @test
 * @summary Swing classes with added members keep the stream identity of JDK 21
 * @run main/othervm -Djava.awt.headless=true SerialVersionTest
 */

import java.io.ByteArrayInputStream;
import java.io.ObjectInputStream;
import java.io.ObjectStreamClass;
import java.util.Base64;
import java.util.Map;
import java.util.TreeMap;

import javax.swing.table.DefaultTableModel;

public class SerialVersionTest {

    /** The values that "serialver" of JDK 21 prints for these classes. */
    private static final Map<String, Long> EXPECTED = new TreeMap<>(Map.ofEntries(
            Map.entry("javax.swing.JComponent", 4588530037560142483L),
            Map.entry("javax.swing.table.AbstractTableModel", -8746064863428703333L),
            Map.entry("javax.swing.plaf.synth.SynthLookAndFeel", -7745434970393330172L),
            Map.entry("javax.swing.text.html.CSS$StringValue", 2072354445377763055L),
            Map.entry("javax.swing.text.html.CSS$FontSize", -2683850789564552706L),
            Map.entry("javax.swing.text.html.CSS$FontFamily", -1116482308471530210L),
            Map.entry("javax.swing.text.html.CSS$FontWeight", -4444108258275689107L),
            Map.entry("javax.swing.text.html.CSS$ColorValue", 899267750496224222L),
            Map.entry("javax.swing.text.html.CSS$BorderStyle", -1683767148692224917L),
            Map.entry("javax.swing.text.html.CSS$LengthValue", -639515692499824695L),
            Map.entry("javax.swing.text.html.CSS$BackgroundPosition", 8424167753978913978L),
            Map.entry("javax.swing.text.html.CSS$BackgroundImage", -4149553373251535825L),
            Map.entry("javax.swing.text.html.CSS$LengthUnit", -1231324745024917039L)));

    /** A DefaultTableModel with the columns x, y and the row "a", 1, written by JDK 21. */
    private static final String JDK21_TABLE_MODEL =
            "rO0ABXNyACNqYXZheC5zd2luZy50YWJsZS5EZWZhdWx0VGFibGVNb2RlbFy0R1KEvf2xAgACTAAR"
            + "Y29sdW1uSWRlbnRpZmllcnN0ABJMamF2YS91dGlsL1ZlY3RvcjtMAApkYXRhVmVjdG9ycQB+AAF4"
            + "cgAkamF2YXguc3dpbmcudGFibGUuQWJzdHJhY3RUYWJsZU1vZGVshp+8WGjOi5sCAAFMAAxsaXN0"
            + "ZW5lckxpc3R0ACVMamF2YXgvc3dpbmcvZXZlbnQvRXZlbnRMaXN0ZW5lckxpc3Q7eHBzcgAjamF2"
            + "YXguc3dpbmcuZXZlbnQuRXZlbnRMaXN0ZW5lckxpc3SRSMwtc98O3gMAAHhwcHhzcgAQamF2YS51"
            + "dGlsLlZlY3RvctmXfVuAO68BAwADSQARY2FwYWNpdHlJbmNyZW1lbnRJAAxlbGVtZW50Q291bnRb"
            + "AAtlbGVtZW50RGF0YXQAE1tMamF2YS9sYW5nL09iamVjdDt4cAAAAAAAAAACdXIAE1tMamF2YS5s"
            + "YW5nLk9iamVjdDuQzlifEHMpbAIAAHhwAAAAAnQAAXh0AAF5eHNxAH4ABwAAAAAAAAABdXEAfgAK"
            + "AAAAAXNxAH4ABwAAAAAAAAACdXEAfgAKAAAAAnQAAWFzcgARamF2YS5sYW5nLkludGVnZXIS4qCk"
            + "94GHOAIAAUkABXZhbHVleHIAEGphdmEubGFuZy5OdW1iZXKGrJUdC5TgiwIAAHhwAAAAAXh4";

    public static void main(String[] args) throws Exception {
        int wrong = 0;
        for (Map.Entry<String, Long> entry : EXPECTED.entrySet()) {
            long actual = ObjectStreamClass.lookup(Class.forName(entry.getKey()))
                    .getSerialVersionUID();
            if (actual != entry.getValue()) {
                System.out.println(entry.getKey() + ": " + actual
                        + ", expected " + entry.getValue());
                wrong++;
            }
        }
        if (wrong > 0) {
            throw new RuntimeException(wrong + " classes changed their serialVersionUID");
        }
        readModelOfJdk21();
    }

    private static void readModelOfJdk21() throws Exception {
        byte[] stream = Base64.getDecoder().decode(JDK21_TABLE_MODEL);
        try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(stream))) {
            DefaultTableModel model = (DefaultTableModel) in.readObject();
            if (model.getRowCount() != 1 || !model.getColumnName(1).equals("y")
                    || !model.getValueAt(0, 0).equals("a")
                    || !model.getValueAt(0, 1).equals(1)) {
                throw new RuntimeException("wrong model: " + model.getDataVector());
            }
        }
    }
}
