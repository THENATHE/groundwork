package com.thenathe.groundwork.grounding;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The ground blocks of one place and how much of the ground each makes up. At most four are kept, the commonest
 * first; a roll from 0 to 255 picks one in proportion to its share. The 256 rolls are dealt out among the blocks
 * once, when the blend is made, so picking is a look in a table.
 */
public final class GroundBlend {
    /** More kinds than this in one chunk read as noise, not as ground. */
    static final int MOST_KINDS = 4;
    static final int ROLLS = 256;
    static final GroundBlend UNKNOWN = new GroundBlend(new BlockState[0], new byte[0]);

    private final BlockState[] states;
    /** For every roll, which of the states it picks. */
    private final byte[] stateOfRoll;

    private GroundBlend(BlockState[] states, byte[] stateOfRoll) {
        this.states = states;
        this.stateOfRoll = stateOfRoll;
    }

    public boolean isKnown() {
        return this.states.length > 0;
    }

    /** The commonest block. Only for a known blend. */
    public BlockState commonest() {
        return this.states[0];
    }

    public int kinds() {
        return this.states.length;
    }

    public BlockState kind(int index) {
        return this.states[index];
    }

    /** @param roll 0 to 255 */
    public BlockState pick(int roll) {
        return this.states[this.stateOfRoll[roll]];
    }

    /** How many of the 256 rolls pick a kind: its share of the blend. */
    public int rolls(int index) {
        int rolls = 0;
        for (byte state : this.stateOfRoll) {
            if (state == index) {
                rolls++;
            }
        }
        return rolls;
    }

    /** Counts blocks one kind at a time: what the probes found in the ground, or what a village's streets are made of. */
    public static final class Weights {
        private BlockState[] states = new BlockState[8];
        private int[] weights = new int[8];
        private int kinds;
        private int total;

        public void add(BlockState state, int weight) {
            this.total += weight;
            for (int index = 0; index < this.kinds; index++) {
                if (this.states[index] == state) {
                    this.weights[index] += weight;
                    return;
                }
            }
            if (this.kinds == this.states.length) {
                this.states = java.util.Arrays.copyOf(this.states, this.kinds * 2);
                this.weights = java.util.Arrays.copyOf(this.weights, this.kinds * 2);
            }
            this.states[this.kinds] = state;
            this.weights[this.kinds++] = weight;
        }

        public int total() {
            return this.total;
        }

        /**
         * @param rareCutoff a kind that makes up less than this share of the whole is left out, the commonest excepted
         * @param single     keep the commonest kind only
         */
        public GroundBlend blend(double rareCutoff, boolean single) {
            if (this.kinds == 0) {
                return UNKNOWN;
            }
            this.sort();
            int kept = 1;
            while (!single && kept < Math.min(this.kinds, MOST_KINDS) && this.weights[kept] >= rareCutoff * this.total) {
                kept++;
            }
            int keptWeight = 0;
            for (int index = 0; index < kept; index++) {
                keptWeight += this.weights[index];
            }
            // The rolls are dealt out in order: a kind takes rolls for as long as the share of the rolls dealt so
            // far is still below the share of the weight that it and the commoner kinds make up.
            byte[] stateOfRoll = new byte[ROLLS];
            int state = 0;
            long weightSoFar = this.weights[0];
            for (int roll = 0; roll < ROLLS; roll++) {
                while (state < kept - 1 && (long) roll * keptWeight >= ROLLS * weightSoFar) {
                    weightSoFar += this.weights[++state];
                }
                stateOfRoll[roll] = (byte) state;
            }
            return new GroundBlend(java.util.Arrays.copyOf(this.states, kept), stateOfRoll);
        }

        /** Commonest first. Equal weights are ordered by block state id, so the order never depends on who was counted first. */
        private void sort() {
            for (int index = 1; index < this.kinds; index++) {
                BlockState state = this.states[index];
                int weight = this.weights[index];
                int slot = index;
                while (slot > 0 && comesBefore(state, weight, this.states[slot - 1], this.weights[slot - 1])) {
                    this.states[slot] = this.states[slot - 1];
                    this.weights[slot] = this.weights[slot - 1];
                    slot--;
                }
                this.states[slot] = state;
                this.weights[slot] = weight;
            }
        }

        private static boolean comesBefore(BlockState state, int weight, BlockState other, int otherWeight) {
            return weight != otherWeight ? weight > otherWeight : Block.getId(state) < Block.getId(other);
        }
    }
}
