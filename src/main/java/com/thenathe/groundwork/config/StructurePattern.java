package com.thenathe.groundwork.config;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.jspecify.annotations.Nullable;

/**
 * One entry of a structure list in the config. Accepted forms:
 * <ul>
 *     <li>{@code *} matches every structure;</li>
 *     <li>{@code mymod:*} or {@code mymod.*} matches a whole namespace;</li>
 *     <li>{@code #mymod:some_tag} matches a structure tag;</li>
 *     <li>{@code mymod:house} matches one structure (a bare {@code house} means {@code minecraft:house}).</li>
 * </ul>
 */
public final class StructurePattern {
    private enum Kind { EVERYTHING, NAMESPACE, TAG, EXACT }

    private final String source;
    private final Kind kind;
    private final @Nullable String namespace;
    private final @Nullable Identifier id;
    private final @Nullable TagKey<Structure> tag;

    private StructurePattern(String source, Kind kind, @Nullable String namespace, @Nullable Identifier id, @Nullable TagKey<Structure> tag) {
        this.source = source;
        this.kind = kind;
        this.namespace = namespace;
        this.id = id;
        this.tag = tag;
    }

    /** Returns null when the entry cannot be understood; the caller reports it. */
    public static @Nullable StructurePattern parse(String raw) {
        String text = raw.trim();
        if (text.isEmpty()) {
            return null;
        }
        if (text.equals("*")) {
            return new StructurePattern(text, Kind.EVERYTHING, null, null, null);
        }
        if (text.endsWith(":*") || text.endsWith(".*")) {
            String namespace = text.substring(0, text.length() - 2);
            return Identifier.isValidNamespace(namespace) && !namespace.isEmpty()
                    ? new StructurePattern(text, Kind.NAMESPACE, namespace, null, null)
                    : null;
        }
        if (text.startsWith("#")) {
            Identifier tagId = Identifier.tryParse(text.substring(1));
            return tagId == null ? null
                    : new StructurePattern(text, Kind.TAG, null, null, TagKey.create(Registries.STRUCTURE, tagId));
        }
        Identifier exact = Identifier.tryParse(text);
        return exact == null ? null : new StructurePattern(text, Kind.EXACT, null, exact, null);
    }

    public boolean matches(@Nullable Identifier structureId, @Nullable Holder<Structure> holder) {
        return switch (this.kind) {
            case EVERYTHING -> true;
            case NAMESPACE -> structureId != null && structureId.getNamespace().equals(this.namespace);
            case EXACT -> structureId != null && structureId.equals(this.id);
            case TAG -> holder != null && holder.is(this.tag);
        };
    }

    /** Exact ids beat tags and namespaces, which beat the catch-all, when overrides compete. */
    public int specificity() {
        return switch (this.kind) {
            case EXACT -> 3;
            case TAG -> 2;
            case NAMESPACE -> 1;
            case EVERYTHING -> 0;
        };
    }

    @Override
    public String toString() {
        return this.source;
    }
}
