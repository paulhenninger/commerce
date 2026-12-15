package com.thirdstone.commerce.platform.data;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class IdsTest {

    @Test
    void idsAreUrlSafeUniqueAndSortByCreationTime() {
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 10_000; i++) {
            String id = Ids.next();
            assertThat(id).matches("^[0-9A-HJKMNP-TV-Z]{26}$");
            assertThat(seen.add(id)).isTrue();
        }
        String earlier = Ids.next();
        nextMillisecond();
        assertThat(Ids.next()).isGreaterThan(earlier);
    }

    /** Waits for the clock to tick over, without a fixed sleep. */
    private static void nextMillisecond() {
        long now = System.currentTimeMillis();
        while (System.currentTimeMillis() <= now) {
            Thread.onSpinWait();
        }
    }
}
