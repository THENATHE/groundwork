package com.thenathe.groundwork.api;

import com.thenathe.groundwork.layout.PathElement;
import com.thenathe.groundwork.layout.PathEnds;
import com.thenathe.groundwork.layout.PathEnds.Cells;
import com.thenathe.groundwork.terrain.Dimensions;
import com.thenathe.groundwork.terrain.NaturalHeights;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;

/**
 * A village the way Groundwork laid it out: where its buildings stand, where its paths run and where one of them can
 * be reached from outside. Since version 2.
 *
 * @param buildings the box of every piece that is not a path
 * @param paths     flat strips that together cover exactly the columns of the paths. Their y is the range the paths
 *                  lie in
 * @param pathEnds  places at the village's edge where a road from outside can join a path; may be empty
 */
public record VillageGround(List<BoundingBox> buildings, List<BoundingBox> paths, List<PathEnd> pathEnds) {
    /**
     * A path that lies open to the outside: straight ahead of it, five blocks wide, there is nothing of the village.
     *
     * @param pos where someone standing on the path has their feet
     * @param out the horizontal direction that leads out of the village
     */
    public record PathEnd(BlockPos pos, Direction out) {
    }

    /**
     * Reads a village from its structure start: the one a chunk holds, or one made with
     * {@code StructureSet.tryGenerateStartInChunk}, which Groundwork lays out just the same. Empty when Groundwork laid
     * no paths there: not a village, one it left as the game made it, or the layout is switched off.
     *
     * <p>It loads no chunk, changes nothing, always answers the same for the same start, and may be called from any thread.
     */
    public static Optional<VillageGround> of(ServerLevel level, StructureStart start) {
        List<BoundingBox> buildings = new ArrayList<>();
        Cells cells = new Cells();
        int minY = Integer.MAX_VALUE;
        int maxY = Integer.MIN_VALUE;
        for (StructurePiece piece : start.getPieces()) {
            if (piece instanceof PoolElementStructurePiece pooled && pooled.getElement() instanceof PathElement path) {
                path.addTo(cells);
                minY = Math.min(minY, path.box().minY());
                maxY = Math.max(maxY, path.box().maxY());
            } else {
                buildings.add(piece.getBoundingBox());
            }
        }
        if (cells.isEmpty() || !Dimensions.isShaped(level.getChunkSource().randomState())) {
            return Optional.empty();
        }
        ShapedGround ground = ShapedGround.around(level, List.of(start));
        NaturalHeights natural = NaturalHeights.of(level.getChunkSource().getGenerator(), level.getChunkSource().randomState(), level);
        List<PathEnd> ends = new ArrayList<>();
        PathEnds.Land land = new PathEnds.Land() {
            @Override
            public boolean isDry(int x, int z) {
                return !natural.at(x, z).isWet();
            }

            @Override
            public int top(int x, int z) {
                return ground.top(x, z);
            }
        };
        for (PathEnds.End end : PathEnds.of(cells, buildings, land)) {
            ends.add(new PathEnd(new BlockPos(end.x(), ground.top(end.x(), end.z()) + 1, end.z()), end.out()));
        }
        return Optional.of(new VillageGround(List.copyOf(buildings), cells.strips(minY, maxY), List.copyOf(ends)));
    }
}
