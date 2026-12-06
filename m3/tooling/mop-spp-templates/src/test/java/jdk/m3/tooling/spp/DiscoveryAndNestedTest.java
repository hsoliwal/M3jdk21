// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.spp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Name-family discovery, spec files, comment masking and nested member-set analysis. */
final class DiscoveryAndNestedTest {
  @TempDir Path temp;

  @Test void discoversNameFamiliesAndSkipsCovered() throws Exception {
    Path cls = Files.createDirectories(temp.resolve("src/m/share/classes/p"));
    Files.writeString(cls.resolve("IntBox.java"), AntiUnifierTest.INT_BOX);
    Files.writeString(cls.resolve("LongBox.java"), AntiUnifierTest.LONG_BOX);
    Files.writeString(cls.resolve("CharacterBox.java"), "class CharacterBox {}\n");
    Files.writeString(cls.resolve("IntOnly.java"), "class IntOnly {}\n");
    List<FamilyDiscovery.NameFamily> f = FamilyDiscovery.discover(temp.resolve("src"), List.of("m"), Set.of());
    assertEquals(List.of(new FamilyDiscovery.NameFamily("m", "p", "{T}Box", List.of("int", "long"))), f);
    assertEquals("X-Box", f.get(0).templateName());
    assertEquals(List.of(), FamilyDiscovery.discover(temp.resolve("src"), List.of("m"), Set.of("p/IntBox.java")));
    List<List<String>> rows = FamilyDiscovery.sweep(temp.resolve("src"), f, new AdoptionPolicy(0.20));
    assertEquals(List.of("m", "p", "{T}Box", "int,long", "2", "int+long", "0.143", rows.get(0).get(7), "yes"),
        rows.get(0));
    Path specs = temp.resolve("specs.tsv");
    FamilyDiscovery.writeSpecs(specs, f, "name family");
    FamilySpec s = FamilyDiscovery.readSpecs(specs).get(0);
    assertEquals("p/LongBox.java", s.variant("long").path());
    assertEquals("m/share/classes/", s.srcRoot());
  }

  @Test void masksCommentsAndLiterals() {
    String src = "int a; // c\nString s = \"x\\\"y\"; /* q\nr */ char c = 'z';\n";
    String m = JavaSourceMask.mask(src);
    assertEquals(src.length(), m.length());
    assertEquals("int a;     \nString s = \"    \";     \n     char c = ' ';\n", m);
  }

  @Test void normalisesParameters() {
    assertEquals("(P[],P,java.util.List)", MethodScanner.normParams("final int[] a, long b, java.util.List<String> c"));
    assertEquals("()", MethodScanner.normParams(" "));
  }

  @Test void overloadsDiffAfterTypeNormalisation() throws Exception {
    Path f = Files.createDirectories(temp.resolve("src/m/p")).resolve("Ops.java");
    Files.writeString(f, "class Ops {\n  static int sum(int[] a) {\n    return a[0];\n  }\n"
        + "  static long sum(long[] a) {\n    return a[0];\n  }\n  static double sum(double[] a) {\n"
        + "    return a[0] + 0.0;\n  }\n}\n");
    Path tsv = temp.resolve("fam.tsv");
    Files.writeString(tsv, "10\t3\t5\tOpsSum\tsrc/m/p/Ops.java#Ops.sum(int[])\n");
    List<NestedFamilyAnalyzer.MemberSet> sets = new NestedFamilyAnalyzer(temp, Set.of())
        .analyse(NestedFamilyAnalyzer.readRows(tsv));
    NestedFamilyAnalyzer.MemberSet s = sets.get(0);
    assertEquals("METHOD_OVERLOADS", s.kind());
    assertEquals("sum(P[])", s.memberSet());
    assertEquals(List.of("sum(P[])#1", "sum(P[])#2", "sum(P[])#3"), s.members());
    assertEquals(List.of(0, 2), s.residual());
    assertTrue(s.diff().startsWith("--- sum(P[])#1\n+++ sum(P[])#2\n@@ -1 +1 @@\n-  static int sum(int[] a) {\n"));
    assertEquals("DIVERGENT", NestedFamilyAnalyzer.row("N01", s, "d").get(11));
    assertEquals("OpsSum/Ops.sum_P___.diff", NestedFamilyAnalyzer.diffName(s));
  }
}
