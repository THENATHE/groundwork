package com.thenathe.groundwork.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.thenathe.groundwork.terrain.ColumnShape;
import com.thenathe.groundwork.terrain.GroundworkBeardifier;
import net.minecraft.world.level.levelgen.material.MaterialRuleContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(MaterialRuleContext.class)
public abstract class MaterialRuleContextMixin {
    /** The game lays a biome's surface down to this far below where it expects the ground. */
    private static final int LAID_BELOW_THE_SURFACE = 8;

    @Shadow
    private int blockX;
    @Shadow
    private int blockZ;

    /**
     * The game lays grass, sand or snow only near the height it expects the ground at, worked out before any
     * structure shaping. Where Groundwork cuts a hill further down than that, the new ground would be left as bare
     * stone. In those columns the surface is laid from the cut's own top, by the biome's own rules.
     */
    @ModifyReturnValue(method = "getMinSurfaceLevel", at = @At("RETURN"))
    private int groundwork$layTheSurfaceOnCutGround(int expected) {
        GroundworkBeardifier groundwork = GroundworkBeardifier.filling();
        if (groundwork == null) {
            return expected;
        }
        int cutTop = groundwork.cutTop(this.blockX, this.blockZ);
        return cutTop == ColumnShape.NOTHING ? expected : Math.min(expected, cutTop - LAID_BELOW_THE_SURFACE);
    }
}
