// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0
package jdk.m3.precompute;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

//FLLDCIM: RELOCATE - donor https://github.com/hsoliwal/com.synexia/blob/0616288bfa7d91eb0abb754c7a29707f10318752/synexia-index-precompute/src/main/java/com/synexia/precompute/PrecomputeHashes.java blob 98f62383c93e; recipe m3/ports/precompute/recipe/planner-family-20261107/relocate.py v4
final class PrecomputeHashes {
  private PrecomputeHashes() {}

  static long mix64(long value) {
    long z = value;
    z = (z ^ (z >>> 30)) * 0xbf58476d1ce4e5b9L;
    z = (z ^ (z >>> 27)) * 0x94d049bb133111ebL;
    return z ^ (z >>> 31);
  }

  static int slot(long hash, int mask) {
    return (int) hash & mask;
  }

  /**
   * UTF-8 if that keeps the text, else byte 0xff and UTF-16: UTF-8 replaces an unpaired
   * surrogate by a question mark. No UTF-8 text starts with 0xff.
   */
  static byte[] textBytes(String text) {
    byte[] utf8 = text.getBytes(StandardCharsets.UTF_8);
    if (new String(utf8, StandardCharsets.UTF_8).equals(text)) return utf8;
    ByteBuffer units = ByteBuffer.allocate(1 + text.length() * Character.BYTES).put((byte) 0xff);
    units.asCharBuffer().put(text);
    return units.array();
  }

  /** The text whose {@link #textBytes} are given. */
  static String textOf(byte[] bytes) {
    return bytes.length > 0 && bytes[0] == (byte) 0xff
        ? ByteBuffer.wrap(bytes, 1, bytes.length - 1).asCharBuffer().toString()
        : new String(bytes, StandardCharsets.UTF_8);
  }

  static String sha256(String domain, String... values) {
    try {
      MessageDigest digest = MessageDigest.getInstance("SHA-256");
      byte[] domainBytes = textBytes(domain);
      digest.update(ByteBuffer.allocate(Integer.BYTES).putInt(domainBytes.length).array());
      digest.update(domainBytes);
      for (String value : values) {
        byte[] bytes = textBytes(value);
        digest.update(ByteBuffer.allocate(Integer.BYTES).putInt(bytes.length).array());
        digest.update(bytes);
      }
      return HexFormat.of().formatHex(digest.digest());
    } catch (NoSuchAlgorithmException impossible) {
      throw new IllegalStateException("SHA-256 unavailable", impossible);
    }
  }

  static String sha256(String domain, long[] longs, int[] ints) {
    try {
      MessageDigest digest = MessageDigest.getInstance("SHA-256");
      digest.update(textBytes(domain));
      ByteBuffer buffer = ByteBuffer.allocate(Long.BYTES);
      for (long value : longs) {
        buffer.clear();
        buffer.putLong(value);
        digest.update(buffer.array());
      }
      ByteBuffer ib = ByteBuffer.allocate(Integer.BYTES);
      for (int value : ints) {
        ib.clear();
        ib.putInt(value);
        digest.update(ib.array());
      }
      return HexFormat.of().formatHex(digest.digest());
    } catch (NoSuchAlgorithmException impossible) {
      throw new IllegalStateException("SHA-256 unavailable", impossible);
    }
  }
}
