package com.thenathe.groundwork.mixin;

import java.util.Map;
import net.minecraft.util.context.ContextKey;
import net.minecraft.util.context.ContextMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Lets the terrain step copy a chunk's sampler fields with one of them replaced. */
@Mixin(ContextMap.class)
public interface ContextMapAccess {
    @Accessor("params")
    Map<ContextKey<?>, Object> groundwork$params();

    @Invoker("<init>")
    static ContextMap groundwork$create(Map<ContextKey<?>, Object> params) {
        throw new AssertionError();
    }
}
