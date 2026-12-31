package com.thenathe.groundwork.terrain;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.thenathe.groundwork.terrain.CarvedBase.Block;
import org.junit.jupiter.api.Test;

class CarvedBaseTest {
    private static final int LEVEL = 62;
    private static final int BED = 53;
    private static final int MIN_Y = -64;

    /** A column written from the level down, one letter per block: # ground, ~ water, L lava, space air. */
    private static int lowestWater(String blocks) {
        CarvedBase.Column column = y -> {
            int index = LEVEL - y;
            if (index >= blocks.length()) {
                return Block.GROUND;
            }
            return switch (blocks.charAt(index)) {
                case '~' -> Block.WATER;
                case 'L' -> Block.LAVA;
                case ' ' -> Block.AIR;
                default -> Block.GROUND;
            };
        };
        return CarvedBase.lowestWater(column, LEVEL, BED, MIN_Y);
    }

    @Test
    void aWholeBaseIsLeftAlone() {
        assertEquals(CarvedBase.NOTHING, lowestWater("#########"));
    }

    @Test
    void aTrenchCarvedUnderTheBaseIsClosedDownToItsFloor() {
        // The base stands from 62 to 55; the carver took the rest and six blocks of the bed with it.
        assertEquals(48, lowestWater("########~~~~~~~"));
        // Cut through the middle of the base, bed untouched.
        assertEquals(57, lowestWater("###~~~###"));
    }

    @Test
    void waterUnderTheUntouchedBedIsNotFollowed() {
        // A flooded cave below the bed is no part of the base.
        assertEquals(CarvedBase.NOTHING, lowestWater("###########~~~~"));
    }

    @Test
    void lavaStopsTheFill() {
        assertEquals(CarvedBase.NOTHING, lowestWater("####LLLL"));
        assertEquals(57, lowestWater("####~~LL~~"));
    }

    @Test
    void anAirPocketIsNoWaterAndIsNotFilled() {
        assertEquals(CarvedBase.NOTHING, lowestWater("###  ####"));
    }
}
