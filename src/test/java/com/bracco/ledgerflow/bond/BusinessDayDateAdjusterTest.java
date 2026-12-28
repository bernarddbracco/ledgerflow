package com.bracco.ledgerflow.bond;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class BusinessDayDateAdjusterTest {
    @Test
    void followingMovesWeekendForward() {
        assertEquals(LocalDate.of(2026, 2, 2),
                BusinessDayDateAdjuster.adjust(LocalDate.of(2026, 1, 31), "BR", "FOLLOWING"));
    }

    @Test
    void precedingMovesWeekendBackward() {
        assertEquals(LocalDate.of(2026, 1, 30),
                BusinessDayDateAdjuster.adjust(LocalDate.of(2026, 1, 31), "BR", "PRECEDING"));
    }

    @Test
    void modifiedFollowingMovesBackWhenFollowingCrossesMonth() {
        assertEquals(LocalDate.of(2026, 1, 30),
                BusinessDayDateAdjuster.adjust(LocalDate.of(2026, 1, 31), "BR", "MODIFIED_FOLLOWING"));
    }
}
