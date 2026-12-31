package com.thenathe.groundwork.terrain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class FadeCurveTest {
    @Test
    void theFadeIsFlatAtBothEndsAndNeverRises() {
        assertEquals(1.0, FadeCurve.fade(0.0));
        assertEquals(0.5, FadeCurve.fade(0.5), 1.0e-12);
        assertEquals(0.0, FadeCurve.fade(1.0));
        assertEquals(1.0, FadeCurve.fade(-3.0));
        assertEquals(0.0, FadeCurve.fade(7.0));
        double before = 1.0;
        for (double t = 0.0; t <= 1.0; t += 0.01) {
            double now = FadeCurve.fade(t);
            assertTrue(now <= before, "rises at " + t);
            before = now;
        }
    }

    @Test
    void theCurveSettingBendsTheFadeBetweenTheSameEnds() {
        assertEquals(0.25, FadeCurve.weight(0.5, 2.0), 1.0e-12);
        assertEquals(0.75, FadeCurve.weight(0.5, 0.5), 1.0e-12);
        assertEquals(0.5, FadeCurve.weight(0.5, 1.0), 1.0e-12);
        for (double curve = 0.5; curve <= 2.0; curve += 0.1) {
            assertEquals(1.0, FadeCurve.weight(0.0, curve), 1.0e-12);
            assertEquals(0.0, FadeCurve.weight(1.0, curve), 1.0e-12);
        }
    }

    @Test
    void theBankStartsAtTheMarginAndLetsGoWhereTheFadeEnds() {
        assertEquals(0.0, FadeCurve.bank(1.0, 0.0, 10.0));
        for (double grade = 1.0; grade <= 2.0; grade += 1.0) {
            for (double excess = 0.0; excess < 10.0; excess += 0.25) {
                assertTrue(FadeCurve.bank(grade, excess, 10.0) >= grade * excess);
            }
        }
        assertEquals(Double.POSITIVE_INFINITY, FadeCurve.bank(1.0, 10.0, 10.0));
        assertEquals(Double.POSITIVE_INFINITY, FadeCurve.bank(2.0, 25.0, 10.0));
    }

    @Test
    void theOutlineNoiseBelongsToTheColumn() {
        OutlineNoise noise = new OutlineNoise(7L);
        OutlineNoise again = new OutlineNoise(7L);
        OutlineNoise other = new OutlineNoise(8L);
        boolean differs = false;
        double lowest = 1.0;
        double highest = 0.0;
        for (int x = -200; x <= 200; x += 3) {
            for (int z = -200; z <= 200; z += 5) {
                double value = noise.at(x, z);
                assertTrue(value >= 0.0 && value <= 1.0);
                assertEquals(value, again.at(x, z));
                differs |= value != other.at(x, z);
                lowest = Math.min(lowest, value);
                highest = Math.max(highest, value);
            }
        }
        assertTrue(differs);
        assertTrue(highest - lowest > 0.5, "the noise should use most of its range");
        // Smooth: neighbouring columns are close.
        for (int x = 0; x < 100; x++) {
            assertTrue(Math.abs(noise.at(x, 11) - noise.at(x + 1, 11)) < 0.4);
        }
    }
}
