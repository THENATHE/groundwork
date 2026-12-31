package com.thenathe.groundwork.structure;

import com.thenathe.groundwork.mixin.PoolElementStructurePieceAccess;
import com.thenathe.groundwork.mixin.SinglePoolElementAccess;
import com.thenathe.groundwork.terrain.Box;
import com.thenathe.groundwork.terrain.PieceShape;
import com.thenathe.groundwork.terrain.Rect;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.TemplateStructurePiece;
import net.minecraft.world.level.levelgen.structure.pools.ListPoolElement;
import net.minecraft.world.level.levelgen.structure.pools.SinglePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.jspecify.annotations.Nullable;

/**
 * A structure piece that is backed by a template, together with how the template is placed in the world.
 *
 * @param groundLevelDelta jigsaw ground level offset; the template's ground line is this many blocks above the piece
 *                         origin. Zero for pieces that are not jigsaw pieces.
 * @param fixedAtStart     true when the piece's position is final once the structure start exists (jigsaw pieces);
 *                         false for pieces that pick their height while being placed, such as igloos and shipwrecks.
 */
public record PieceTemplate(
        StructurePiece piece,
        StructureTemplate template,
        PieceAnatomy anatomy,
        BlockPos origin,
        Mirror mirror,
        Rotation rotation,
        BlockPos pivot,
        int groundLevelDelta,
        boolean rigid,
        boolean fixedAtStart
) {
    private static final int MAX_UNWRAP_DEPTH = 4;
    private static final ConcurrentHashMap<Class<?>, Function<Object, StructurePoolElement>> DELEGATE_GETTERS = new ConcurrentHashMap<>();
    private static final Function<Object, StructurePoolElement> NO_DELEGATE = element -> null;

    public static @Nullable PieceTemplate of(StructurePiece piece) {
        if (piece instanceof PoolElementStructurePiece poolPiece) {
            return ofPoolPiece(poolPiece);
        }
        if (piece instanceof TemplateStructurePiece templatePiece) {
            StructurePlaceSettings settings = templatePiece.placeSettings();
            StructureTemplate template = templatePiece.template();
            return new PieceTemplate(piece, template, PieceAnatomies.of(template), templatePiece.templatePosition(),
                    settings.getMirror(), settings.getRotation(), settings.getRotationPivot(), 0, true, false);
        }
        return null;
    }

    private static @Nullable PieceTemplate ofPoolPiece(PoolElementStructurePiece piece) {
        StructurePoolElement element = unwrap(piece.getElement());
        if (!(element instanceof SinglePoolElement single)) {
            return null;
        }
        StructureTemplate template;
        try {
            template = ((SinglePoolElementAccess) single).groundwork$template(((PoolElementStructurePieceAccess) piece).groundwork$templateManager());
        } catch (RuntimeException e) {
            return null;
        }
        boolean rigid = piece.getElement().getProjection() == StructureTemplatePool.Projection.RIGID;
        return new PieceTemplate(piece, template, PieceAnatomies.of(template), piece.getPosition(), Mirror.NONE,
                piece.getRotation(), BlockPos.ZERO, piece.getGroundLevelDelta(), rigid, true);
    }

    /**
     * Some mods (Lithostitched, for one) wrap pool elements in their own element types that hold the real element in
     * a field. The wrapper's field is found once per class by type, so no particular mod has to be present.
     */
    private static StructurePoolElement unwrap(StructurePoolElement element) {
        StructurePoolElement current = element;
        for (int depth = 0; depth < MAX_UNWRAP_DEPTH && !(current instanceof SinglePoolElement); depth++) {
            if (current instanceof ListPoolElement list) {
                // A list places its templates over each other at one spot; the first is the one the rest dress up
                // (the pillager watchtower and its overgrown copy), so it speaks for the piece.
                if (list.getElements().isEmpty()) {
                    break;
                }
                current = list.getElements().getFirst();
                continue;
            }
            StructurePoolElement inner = DELEGATE_GETTERS.computeIfAbsent(current.getClass(), PieceTemplate::delegateGetter).apply(current);
            if (inner == null || inner == current) {
                break;
            }
            current = inner;
        }
        return current;
    }

    private static Function<Object, StructurePoolElement> delegateGetter(Class<?> type) {
        if (type.getName().startsWith("net.minecraft.")) {
            return NO_DELEGATE;
        }
        for (Class<?> current = type; current != null && current != StructurePoolElement.class; current = current.getSuperclass()) {
            for (Field field : current.getDeclaredFields()) {
                if (!Modifier.isStatic(field.getModifiers()) && StructurePoolElement.class.isAssignableFrom(field.getType())) {
                    try {
                        field.setAccessible(true);
                    } catch (RuntimeException e) {
                        return NO_DELEGATE;
                    }
                    return element -> {
                        try {
                            return (StructurePoolElement) field.get(element);
                        } catch (IllegalAccessException e) {
                            return null;
                        }
                    };
                }
            }
        }
        return NO_DELEGATE;
    }

    /** World position of a template-space block. */
    public BlockPos toWorld(int x, int y, int z) {
        return StructureTemplate.transform(new BlockPos(x, y, z), this.mirror, this.rotation, this.pivot).offset(this.origin);
    }

    /** World y of the row the template rests on. */
    public int restY() {
        return this.origin.getY() + this.anatomy.restRow();
    }

    /**
     * The y of the top terrain block the piece expects under the row it rests on. Jigsaw templates that declare a
     * ground level above that row (a village house whose floor is set into the ground) keep that
     * ground level, as vanilla does.
     */
    public int groundTopY() {
        int restRow = this.anatomy.restRow();
        return this.groundLevelDelta > restRow ? this.origin.getY() + this.groundLevelDelta - 1 : this.origin.getY() + restRow - 1;
    }

    /** The template row that the terrain's top block shares; -1 when the template stands on top of the ground. */
    public int groundRow() {
        return this.groundTopY() - this.origin.getY();
    }

    /**
     * The piece as the terrain shaping sees it, where the village layout moves it to.
     *
     * @param index      the piece's place in its structure's piece list
     * @param baseOffset the structure's {@code baseOffset} from the config, added to the level
     */
    public PieceShape shape(int index, int dx, int dy, int dz, int baseOffset) {
        BoundingBox box = this.piece.getBoundingBox();
        List<Rect> floor = new ArrayList<>();
        for (int[] rectangle : this.groundFloorRectangles()) {
            floor.add(new Rect(rectangle[0] + dx, rectangle[1] + dz, rectangle[2] + dx, rectangle[3] + dz));
        }
        return new PieceShape(index, new Box(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ()).moved(dx, dy, dz),
                floor, this.anatomy.groundFloor().occupiedColumns(), this.groundTopY() + dy + baseOffset,
                this.rigid && this.anatomy.wantsLevelGround(), this.anatomy.isWatercraft(), this.anatomy.hasWideBase());
    }

    /** The piece's ground floor as world-space rectangles, each {minX, minZ, maxX, maxZ}. */
    public List<int[]> groundFloorRectangles() {
        return this.worldRectangles(this.anatomy.groundFloor());
    }

    /** How many columns reach the ground row with any block, fittings included. */
    public int footprintCount() {
        return this.anatomy.groundFloor().withFittings().count(this.groundRow());
    }

    /** Everything of the piece that reaches the ground row, fittings included, as world-space rectangles. */
    public List<int[]> footprintRectangles() {
        return this.worldRectangles(this.anatomy.groundFloor().withFittings());
    }

    /**
     * The floor's rectangles of the ground row as they lie in the world. A rotated or mirrored rectangle is still a
     * rectangle, so two opposite corners are carried over and the game's box puts them back in order.
     */
    private List<int[]> worldRectangles(GroundFloor floor) {
        List<int[]> placed = new ArrayList<>();
        for (GroundFloor.Rectangle cells : floor.rectangles(this.groundRow())) {
            BoundingBox inWorld = BoundingBox.fromCorners(this.toWorld(cells.minX(), 0, cells.minZ()), this.toWorld(cells.maxX(), 0, cells.maxZ()));
            placed.add(new int[] {inWorld.minX(), inWorld.minZ(), inWorld.maxX(), inWorld.maxZ()});
        }
        return placed;
    }
}
