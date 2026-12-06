// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.spp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Anti-unification of a small synthetic int/long family (expected template derived by hand). */
final class AntiUnifierTest {
  static final String INT_BOX = "// blob 1234567abcdef0\nclass IntBox {\n  int[] v;\n}\n";
  static final String LONG_BOX = "// blob 89abcde1234567\nclass LongBox {\n  long[] v;\n  long sum() { return 0; }\n}\n";
  static final FamilySpec BOX = FamilySpec.oneDim("X-Box", "m/share/classes/", "p/{T}Box.java", List.of("int", "long"),
      "TBox", "m", "name family");

  @Test void typeVariablesDataVariableAndKeyBlock() {
    DerivedTemplate d = DerivedTemplate.derive(BOX, List.of("int", "long"), Map.of("int", INT_BOX, "long", LONG_BOX));
    assertEquals("// blob $blob$\nclass $Type$Box {\n  $type$[] v;\n#if[long]\n  long sum() { return 0; }\n"
        + "#end[long]\n}\n", d.text());
    assertEquals(List.of("-DType=Int", "-Dblob=1234567abcdef0", "-Dtype=int"), d.args().get("int"));
    assertEquals(List.of("-Klong", "-DType=Long", "-Dblob=89abcde1234567", "-Dtype=long"), d.args().get("long"));
    assertEquals(1, d.condLines());
    assertEquals(List.of("blob"), List.copyOf(d.dataVars().keySet()));
  }

  @Test void inlineIfForTwoWordsSelectedByAKey() {
    FamilySpec spec = FamilySpec.oneDim("X-F", "m/", "{T}F.java", List.of("byte", "int", "double"), "TF", "m", "l");
    Map<String, String> t = Map.of("byte", "class ByteF { boolean exact = true; }\n",
        "int", "class IntF { boolean exact = true; }\n", "double", "class DoubleF { boolean exact = false; }\n");
    DerivedTemplate d = DerivedTemplate.derive(spec, spec.ids(), t);
    assertEquals("class $Type$F { boolean exact = {#if[integralType]?true:false}; }\n", d.text());
    assertEquals(0, d.condLines());
    assertTrue(d.args().get("double").stream().noneMatch(a -> a.startsWith("-K")));
  }

  @Test void autoKeyWhenNoDeclaredKeySelectsTheGroup() {
    FamilySpec spec = FamilySpec.oneDim("X-G", "m/", "{T}G.java", List.of("byte", "int", "long"), "TG", "m", "l");
    Map<String, String> t = Map.of("byte", "class ByteG {\n  void a() {}\n}\n", "int", "class IntG {\n}\n",
        "long", "class LongG {\n  void a() {}\n}\n");
    DerivedTemplate d = DerivedTemplate.derive(spec, spec.ids(), t);
    assertEquals("class $Type$G {\n#if[!int]\n  void a() {}\n#end[!int]\n}\n", d.text());
  }

  @Test void rejectsCrlfAndMissingFinalNewline() {
    AntiUnifier au = new AntiUnifier(BOX.variants(), AntiUnifier.Options.oneDim());
    assertThrows(IllegalArgumentException.class, () -> au.template(Map.of("int", "a\r\n", "long", "a\n")));
    assertThrows(IllegalArgumentException.class,
        () -> new AntiUnifier(BOX.variants(), AntiUnifier.Options.oneDim()).template(Map.of("int", "a", "long", "a\n")));
  }

  @Test void adoptionPolicyDropsHighConditionalMembers() {
    AdoptionPolicy strict = new AdoptionPolicy(0.10);
    AdoptionPolicy.Selection s = strict.select(BOX, Map.of("int", INT_BOX, "long", LONG_BOX));
    assertEquals(List.of(), s.adopted());
    assertEquals(List.of("int", "long"), s.residue());
    assertEquals(1, new AdoptionPolicy(AdoptionPolicy.LANE5_MAX_COND_SHARE)
        .select(BOX, Map.of("int", INT_BOX, "long", LONG_BOX)).adopted().size());
  }
}
