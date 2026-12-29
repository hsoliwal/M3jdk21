// SPDX-License-Identifier: Apache-2.0
package com.m3.tooling.category;

import org.junit.jupiter.api.Test;

final class M3CategoryDecisionRecipeTest {
    @Test void receiverIsSourceSealedIdempotentAndFailClosed() throws Exception {
        M3CategoryDecisionSelfTest.main(new String[0]);
    }
}
