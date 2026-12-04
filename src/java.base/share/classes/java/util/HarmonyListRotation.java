/*
 *  Licensed to the Apache Software Foundation (ASF) under one or more
 *  contributor license agreements.  See the NOTICE file distributed with
 *  this work for additional information regarding copyright ownership.
 *  The ASF licenses this file to You under the Apache License, Version 2.0
 *  (the "License"); you may not use this file except in compliance with
 *  the License.  You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing, software
 *  distributed under the License is distributed on an "AS IS" BASIS,
 *  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *  See the License for the specific language governing permissions and
 *  limitations under the License.
 */

// Adapted from Apache Harmony Collections.rotate for sequential lists in M3JDK21.
package java.util;

/** Sequential-list rotation from Apache Harmony's class library. */
final class HarmonyListRotation {
    private HarmonyListRotation() {}

    static void rotateSequential(List<?> list, int distance) {
        int size = list.size();
        if (size == 0) {
            return;
        }

        // Take the remainder first so Integer.MIN_VALUE never needs to be negated.
        int normalized = distance % size;
        if (normalized == 0) {
            return;
        }
        if (normalized < 0) {
            normalized += size;
        }

        int divideIndex = size - normalized;
        Collections.reverse(list.subList(0, divideIndex));
        Collections.reverse(list.subList(divideIndex, size));
        Collections.reverse(list);
    }
}
