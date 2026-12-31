package com.thenathe.groundwork.structure;

import com.thenathe.groundwork.mixin.StructureTemplateAccess;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

/** Reads the anatomy of real templates, once each. */
public final class PieceAnatomies {
    /** A template larger than this is not read: nothing that size is one building, and the grid would be huge. */
    private static final long LARGEST_GRID = 1L << 22;
    private static final Map<StructureTemplate, PieceAnatomy> READ = Collections.synchronizedMap(new WeakHashMap<>());

    private PieceAnatomies() {
    }

    /** Templates and tags can change with a data pack reload. */
    public static void forget() {
        READ.clear();
    }

    public static PieceAnatomy of(StructureTemplate template) {
        PieceAnatomy known = READ.get(template);
        if (known == null) {
            // Two threads may read the same template at once; both reach the same answer.
            known = read(template);
            READ.put(template, known);
        }
        return known;
    }

    private static PieceAnatomy read(StructureTemplate template) {
        Vec3i size = template.getSize();
        List<StructureTemplate.Palette> palettes = ((StructureTemplateAccess) template).groundwork$palettes();
        if (palettes.isEmpty() || (long) size.getX() * size.getY() * size.getZ() > LARGEST_GRID) {
            return PieceAnatomy.EMPTY;
        }
        PieceAnatomy.Builder builder = new PieceAnatomy.Builder(size.getX(), size.getY(), size.getZ());
        // A template with several palettes (a shipwreck's wood types) has the same shape in each.
        for (StructureTemplate.StructureBlockInfo info : palettes.getFirst().blocks()) {
            BlockPos pos = info.pos();
            builder.block(pos.getX(), pos.getY(), pos.getZ(), BlockTraits.of(info.state()));
        }
        for (StructureTemplate.StructureEntityInfo entity : ((StructureTemplateAccess) template).groundwork$entities()) {
            Identifier id = Identifier.tryParse(entity.nbt.getStringOr("id", ""));
            if (id != null && BuiltInRegistries.ENTITY_TYPE.getOptional(id).filter(type -> type.builtInRegistryHolder().is(EntityTypeTags.BOAT)).isPresent()) {
                builder.boat();
            }
        }
        return builder.build();
    }
}
