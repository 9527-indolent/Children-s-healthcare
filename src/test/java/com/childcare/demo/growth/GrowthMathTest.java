package com.childcare.demo.growth;

import com.childcare.demo.common.AgeUtil;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class GrowthMathTest {

    @Test
    void lmsFormulaWithPositiveL() {
        assertEquals(1.0, GrowthMath.zScore(110, 1, 100, 0.1), 1e-9);
    }

    @Test
    void lmsFormulaWithZeroL() {
        assertEquals(0.9531, GrowthMath.zScore(110, 0, 100, 0.1), 0.0002);
    }

    @Test
    void percentileAnchors() {
        assertEquals(3.0, GrowthMath.percentileFromZ(-1.881), 0.0001);
        assertEquals(50.0, GrowthMath.percentileFromZ(0), 0.0001);
        assertEquals(97.0, GrowthMath.percentileFromZ(1.881), 0.0001);
        assertEquals(3.0, GrowthMath.percentileFromZ(-3), 0.0001);
        assertEquals(97.0, GrowthMath.percentileFromZ(3), 0.0001);
    }

    @Test
    void percentileLinearInterpolation() {
        assertEquals(26.5, GrowthMath.percentileFromZ(-0.9405), 0.05);
        assertEquals(73.5, GrowthMath.percentileFromZ(0.9405), 0.05);
    }

    @Test
    void bandsMatchMainLines() {
        assertEquals(0, GrowthMath.band(-2.0));
        assertEquals(1, GrowthMath.band(-1.881));
        assertEquals(1, GrowthMath.band(-0.5));
        assertEquals(2, GrowthMath.band(0));
        assertEquals(2, GrowthMath.band(1.881));
        assertEquals(3, GrowthMath.band(1.882));
    }

    @Test
    void levelsAndLabels() {
        assertEquals("LOW", GrowthMath.level(-2.0));
        assertEquals("NORMAL", GrowthMath.level(-1.881));
        assertEquals("NORMAL", GrowthMath.level(0));
        assertEquals("HIGH", GrowthMath.level(1.9));
        assertEquals("偏低", GrowthMath.levelLabel("LOW"));
        assertEquals("偏高", GrowthMath.levelLabel("HIGH"));
        assertEquals("正常", GrowthMath.levelLabel("NORMAL"));
    }

    @Test
    void fullMonthCalculation() {
        assertEquals(42, AgeUtil.monthsBetween(LocalDate.of(2023, 6, 15), LocalDate.of(2026, 12, 20)));
        assertEquals(41, AgeUtil.monthsBetween(LocalDate.of(2023, 6, 20), LocalDate.of(2026, 12, 19)));
        assertEquals(0, AgeUtil.monthsBetween(LocalDate.of(2026, 1, 1), LocalDate.of(2025, 12, 1)));
    }

    @Test
    void correctedAgeForPretermInfant() {
        assertEquals(4, AgeUtil.effectiveAgeMonths(LocalDate.of(2025, 6, 1), 32, LocalDate.of(2025, 12, 1)));
        assertEquals(6, AgeUtil.effectiveAgeMonths(LocalDate.of(2025, 6, 1), 39, LocalDate.of(2025, 12, 1)));
    }

    @Test
    void correctedAgeNotAppliedAfter24Months() {
        assertEquals(24, AgeUtil.effectiveAgeMonths(LocalDate.of(2024, 1, 1), 32, LocalDate.of(2026, 1, 1)));
    }

    @Test
    void correctedAgeFloorsFraction() {
        assertEquals(5, AgeUtil.effectiveAgeMonths(LocalDate.of(2025, 5, 1), 33, LocalDate.of(2025, 12, 15)));
    }

    @Test
    void ageTextAndMasking() {
        assertEquals("3岁6个月", AgeUtil.ageText(LocalDate.of(2023, 6, 15), LocalDate.of(2026, 12, 20)));
        assertEquals("6个月", AgeUtil.ageText(LocalDate.of(2023, 12, 15), LocalDate.of(2024, 6, 15)));
        assertEquals("138****1234", AgeUtil.maskPhone("13800001234"));
        assertEquals("", AgeUtil.maskPhone(null));
    }
}
