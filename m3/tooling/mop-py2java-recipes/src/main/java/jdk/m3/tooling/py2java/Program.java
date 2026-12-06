// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java;

import java.util.LinkedHashMap;
import java.util.Map;

/** A set of Python modules transpiled together: imports between them resolve to the generated classes. */
final class Program {
    final Map<String, Model> modules = new LinkedHashMap<>();
}
