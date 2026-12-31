package com.thenathe.groundwork.config;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.jspecify.annotations.Nullable;

/** Immutable snapshot of the config. A reload publishes a new snapshot; worldgen threads never see a half-read file. */
public record GroundworkSettings(
        Terrain terrain,
        Foundations foundations,
        Grounding grounding,
        List<StructurePattern> excluded,
        List<StructureOverride> overrides,
        List<String> excludedDimensions
) {
    public record Terrain(
            boolean enabled,
            int slopeRadius,
            int wideSlopeRadius,
            double outlineRoughness,
            boolean cutHills,
            int maxFillHeight,
            int maxUnderfillDepth,
            boolean villages,
            int villageRadius,
            double villageSpacing,
            boolean blendUndersides,
            int villageMaxLift,
            int bigStep,
            WaterFootings waterFootings,
            int waterFootingDepth,
            ShoreJoin shoreJoin,
            int shoreJoinDistance,
            int shoreJoinDepth,
            int cliffHeight
    ) {
        /** True when villages are laid out again with more room between their buildings and new paths. */
        public boolean spreadsVillages() {
            return this.enabled && this.villages && this.villageSpacing > 1.0;
        }

    }

    /**
     * Whether a land building that strayed over natural water gets ground in the water under its pad.
     * {@code waterFootingDepth} used to limit how deep that water could be; it is still loaded and no longer read.
     */
    public enum WaterFootings { FOOTPRINT, NEVER }

    /** Whether a strayed building left standing as an island in shallow water is joined to the shore. */
    public enum ShoreJoin { FALLBACK, NEVER }

    public record Foundations(boolean enabled, int maxDepth, boolean sunkenStructures, List<StructurePattern> excluded) {
    }

    /** What becomes of the path blocks a structure brings: left as built, fitted to ground a dirt path looks wrong on, or always dressed as soil. */
    public enum Walkways { LEAVE, FIT, ALWAYS }

    /** Whether soil takes the local ground blocks mixed in patches or only the commonest of them. */
    public enum Mixing { PATCHES, SINGLE }

    /**
     * @param rareGroundCutoff a ground block that makes up less than this share of the ground nearby stays out of the mix
     * @param depthLimit       soil further than this below the natural ground is left as built; -1 for no limit
     */
    public record Grounding(
            boolean enabled,
            Walkways walkways,
            Mixing mixing,
            double rareGroundCutoff,
            boolean removeStrandedPlants,
            boolean firmFallingBlocks,
            int depthLimit
    ) {
    }

    public static GroundworkSettings defaults() {
        return new GroundworkSettings(
                new Terrain(true, 16, 20, 1.0, true, 24, 48, true, 6, 1.3, false, 6, 8, WaterFootings.FOOTPRINT, 8, ShoreJoin.FALLBACK, 6, 2, 4),
                new Foundations(true, 24, true, List.of(StructurePattern.parse("#minecraft:ruined_portal"))),
                new Grounding(true, Walkways.FIT, Mixing.PATCHES, 0.0625, true, true, -1),
                List.of(),
                List.of(),
                List.of());
    }

    public boolean isExcluded(@Nullable Identifier id, @Nullable Holder<Structure> holder) {
        for (StructurePattern pattern : this.excluded) {
            if (pattern.matches(id, holder)) {
                return true;
            }
        }
        return false;
    }

    public boolean isFoundationExcluded(@Nullable Identifier id, @Nullable Holder<Structure> holder) {
        for (StructurePattern pattern : this.foundations.excluded()) {
            if (pattern.matches(id, holder)) {
                return true;
            }
        }
        return false;
    }

    /**
     * All overrides that match, merged so that more specific patterns win field by field.
     * Returns null when nothing matches, which is the common case.
     */
    public @Nullable StructureOverride overrideFor(@Nullable Identifier id, @Nullable Holder<Structure> holder) {
        List<StructureOverride> matching = new ArrayList<>();
        for (StructureOverride override : this.overrides) {
            if (override.pattern().matches(id, holder)) {
                matching.add(override);
            }
        }
        if (matching.isEmpty()) {
            return null;
        }
        if (matching.size() == 1) {
            return matching.getFirst();
        }
        matching.sort(Comparator.comparingInt(override -> override.pattern().specificity()));
        StructureOverride merged = matching.getFirst();
        for (StructureOverride next : matching.subList(1, matching.size())) {
            merged = new StructureOverride(
                    next.pattern(),
                    pick(next.terrain(), merged.terrain()),
                    pick(next.foundations(), merged.foundations()),
                    pick(next.grounding(), merged.grounding()),
                    pick(next.cutHills(), merged.cutHills()),
                    pick(next.slopeRadius(), merged.slopeRadius()),
                    pick(next.baseOffset(), merged.baseOffset()),
                    pick(next.slopeCurve(), merged.slopeCurve()),
                    pick(next.role(), merged.role()));
        }
        return merged;
    }

    private static <T> @Nullable T pick(@Nullable T preferred, @Nullable T fallback) {
        return preferred != null ? preferred : fallback;
    }
}
