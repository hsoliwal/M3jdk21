// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.spp;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The Spp primitive type table.
 *
 * <p>Variable names follow {@code make/modules/java.base/gensrc/GensrcBuffer.gmk} ({@code type, Type,
 * fulltype, Fulltype, x, Streamtype, streamtype}; keys {@code <type>, integralType, floatingPointType})
 * and {@code GensrcVarHandles.gmk} (key {@code ShorterThanInt}). M3 additions: {@code TYPE}
 * ({@code PrimitiveKind} constant spelling) and key {@code ArraysStream}
 * ({@code java.util.Arrays.stream(type[])} exists).
 */
public enum Primitive {
  /** byte. */
  BYTE("Byte", "byte", "Byte", "b", "Int"),
  /** short. */
  SHORT("Short", "short", "Short", "s", "Int"),
  /** char. */
  CHAR("Char", "character", "Character", "c", "Int"),
  /** int. */
  INT("Int", "integer", "Integer", "i", "Int"),
  /** long. */
  LONG("Long", "long", "Long", "l", "Long"),
  /** float. */
  FLOAT("Float", "float", "Float", "f", "Double"),
  /** double. */
  DOUBLE("Double", "double", "Double", "d", "Double");

  /** Semantic (JDK-precedent and M3) keys, in the order the anti-unifier tries them. */
  public static final List<String> SEMANTIC_ORDER =
      List.of("integralType", "floatingPointType", "ShorterThanInt", "ArraysStream");

  private final String type;
  private final String typeCap;
  private final String fulltype;
  private final String fulltypeCap;
  private final String x;
  private final String streamtype;

  Primitive(String typeCap, String fulltype, String fulltypeCap, String x, String streamtype) {
    this.type = name().toLowerCase(Locale.ROOT);
    this.typeCap = typeCap;
    this.fulltype = fulltype;
    this.fulltypeCap = fulltypeCap;
    this.x = x;
    this.streamtype = streamtype;
  }

  /**
   * Looks a primitive up by its Java keyword.
   *
   * @param type {@code byte} .. {@code double}
   * @return the constant
   */
  public static Primitive of(String type) {
    return valueOf(type.toUpperCase(Locale.ROOT));
  }

  /**
   * Looks a primitive up by its capitalised spelling ({@code Byte}, {@code Int}, ...).
   *
   * @param typeCap capitalised name
   * @return the constant
   */
  public static Primitive ofCapitalised(String typeCap) {
    return Arrays.stream(values()).filter(p -> p.typeCap.equals(typeCap)).findFirst().orElseThrow();
  }

  /**
   * Java keyword.
   *
   * @return e.g. {@code int}
   */
  public String type() {
    return type;
  }

  /**
   * Capitalised spelling ({@code $Type$}).
   *
   * @return e.g. {@code Int}
   */
  public String typeCap() {
    return typeCap;
  }

  /**
   * Spp variables for this type, plus {@code __key__} (the per-type key).
   *
   * @return ordered variable map
   */
  public Map<String, String> vars() {
    Map<String, String> v = new LinkedHashMap<>();
    v.put("type", type);
    v.put("Type", typeCap);
    v.put("fulltype", fulltype);
    v.put("Fulltype", fulltypeCap);
    v.put("x", x);
    v.put("TYPE", name());
    v.put("Streamtype", streamtype);
    v.put("streamtype", streamtype.toLowerCase(Locale.ROOT));
    v.put("__key__", type);
    return v;
  }

  /**
   * Spp keys set for this type: the type itself and every semantic key it belongs to.
   *
   * @return keys
   */
  public Set<String> keys() {
    Set<String> k = new LinkedHashSet<>();
    k.add(type);
    SEMANTIC_ORDER.stream().filter(this::hasSemanticKey).forEach(k::add);
    return k;
  }

  /**
   * Semantic key membership.
   *
   * @param key one of {@link #SEMANTIC_ORDER}
   * @return true when the key is set for this type
   */
  public boolean hasSemanticKey(String key) {
    return switch (key) {
      case "integralType" -> ordinal() <= LONG.ordinal();
      case "floatingPointType" -> this == FLOAT || this == DOUBLE;
      case "ShorterThanInt" -> ordinal() <= CHAR.ordinal();
      case "ArraysStream" -> this == INT || this == LONG || this == DOUBLE;
      default -> false;
    };
  }
}
