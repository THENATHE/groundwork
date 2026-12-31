package com.thenathe.groundwork.entrance;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Optional;
import net.minecraft.core.Holder;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;

/**
 * The surface entrance of an underground structure: a building drawn from a template pool, and the blocks its way
 * down is built from.
 *
 * <p>It never generates on its own. {@link EntrancePlanner} creates its start beside the start of the underground
 * structure it belongs to, so it needs no structure set.
 */
public final class EntranceStructure extends Structure {
    public static final MapCodec<EntranceStructure> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            settingsCodec(instance),
            StructureTemplatePool.CODEC.fieldOf("pool").forGetter(EntranceStructure::pool),
            ShaftStyle.CODEC.fieldOf("shaft").forGetter(EntranceStructure::shaft),
            Codec.BOOL.optionalFieldOf("carries_on", false).forGetter(EntranceStructure::carriesOn)
    ).apply(instance, EntranceStructure::new));

    public static final StructureType<EntranceStructure> TYPE = () -> CODEC;

    private final Holder<StructureTemplatePool> pool;
    private final ShaftStyle shaft;
    private final boolean carriesOn;

    public EntranceStructure(StructureSettings settings, Holder<StructureTemplatePool> pool, ShaftStyle shaft, boolean carriesOn) {
        super(settings);
        this.pool = pool;
        this.shaft = shaft;
        this.carriesOn = carriesOn;
    }

    /** The surface buildings to choose from. */
    public Holder<StructureTemplatePool> pool() {
        return this.pool;
    }

    public ShaftStyle shaft() {
        return this.shaft;
    }

    /**
     * Whether the passage carries on through the structure's first piece to the pieces beside it (see {@link Onward}).
     * For structures whose first room the game may leave out, as it does with a mineshaft's.
     */
    public boolean carriesOn() {
        return this.carriesOn;
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
        return Optional.empty();
    }

    @Override
    public StructureType<?> type() {
        return TYPE;
    }
}
