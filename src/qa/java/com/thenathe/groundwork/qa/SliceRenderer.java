package com.thenathe.groundwork.qa;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.material.MapColor;

/**
 * Draws one PNG per surveyed structure: a shaded top-down map, and two vertical cross-sections through the
 * structure's centre (west-east and north-south). Air is sky blue, water dark blue, everything else its map colour.
 * Floating floors, cliffs at footprint edges and buried walls are easy to spot in the sections.
 */
final class SliceRenderer {
    private static final int SKY = 0xBFD9F2;
    private static final int SCALE = 3;

    private SliceRenderer() {
    }

    static void render(ServerLevel level, BoundingBox structureBox, Path file) {
        BoundingBox area = structureBox.inflatedBy(20, 0, 20);
        int width = area.getXSpan();
        int depth = area.getZSpan();
        int minY = Math.max(level.getMinY(), structureBox.minY() - 24);
        int maxY = Math.min(level.getMaxY(), structureBox.maxY() + 12);
        int height = maxY - minY + 1;
        int gap = 6;
        int imageWidth = Math.max(width, depth) * SCALE;
        int imageHeight = (depth + gap + height + gap + height) * SCALE;
        BufferedImage image = new BufferedImage(imageWidth, imageHeight, BufferedImage.TYPE_INT_RGB);
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

        int[] previousRow = new int[width];
        for (int z = 0; z < depth; z++) {
            for (int x = 0; x < width; x++) {
                int worldX = area.minX() + x;
                int worldZ = area.minZ() + z;
                int top = level.getHeight(Heightmap.Types.WORLD_SURFACE, worldX, worldZ) - 1;
                BlockState state = level.getBlockState(cursor.set(worldX, top, worldZ));
                int north = z == 0 ? top : previousRow[x];
                MapColor.Brightness brightness = top > north ? MapColor.Brightness.HIGH : top < north ? MapColor.Brightness.LOW : MapColor.Brightness.NORMAL;
                int color = state.getMapColor(level, cursor).calculateARGBColor(brightness) & 0xFFFFFF;
                fill(image, x, z, color);
                previousRow[x] = top;
            }
        }

        int centreX = (structureBox.minX() + structureBox.maxX()) >> 1;
        int centreZ = (structureBox.minZ() + structureBox.maxZ()) >> 1;
        int sectionTop = depth + gap;
        for (int x = 0; x < width; x++) {
            for (int y = 0; y < height; y++) {
                fill(image, x, sectionTop + (height - 1 - y), colorAt(level, cursor.set(area.minX() + x, minY + y, centreZ)));
            }
        }
        int secondTop = sectionTop + height + gap;
        for (int z = 0; z < depth; z++) {
            for (int y = 0; y < height; y++) {
                fill(image, z, secondTop + (height - 1 - y), colorAt(level, cursor.set(centreX, minY + y, area.minZ() + z)));
            }
        }
        // Mark the structure box edges on both sections so its footprint is easy to find.
        for (int y = 0; y < height; y++) {
            mark(image, structureBox.minX() - area.minX(), sectionTop + y);
            mark(image, structureBox.maxX() - area.minX(), sectionTop + y);
            mark(image, structureBox.minZ() - area.minZ(), secondTop + y);
            mark(image, structureBox.maxZ() - area.minZ(), secondTop + y);
        }
        try {
            Files.createDirectories(file.getParent());
            ImageIO.write(image, "png", file.toFile());
        } catch (IOException e) {
            throw new IllegalStateException("could not write " + file, e);
        }
    }

    /**
     * A close cutaway around one block: a west-east and a north-south section through it, side by side, each 37
     * blocks wide and 25 tall, drawn large. The block itself is outlined so the eye finds it at once.
     */
    static void renderWindow(ServerLevel level, int centreX, int centreY, int centreZ, Path file) {
        renderWindow(level, centreX, centreY, centreZ, file, 18, 14, 10, 10);
    }

    /** The same cutaway at any size, for close-ups of one- and two-block changes. */
    static void renderWindow(ServerLevel level, int centreX, int centreY, int centreZ, Path file, int half, int below, int above, int scale) {
        int width = 2 * half + 1;
        int height = below + above + 1;
        int gap = 2;
        BufferedImage image = new BufferedImage((2 * width + gap) * scale, height * scale, BufferedImage.TYPE_INT_RGB);
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int section = 0; section < 2; section++) {
            int originX = section * (width + gap);
            for (int h = 0; h < width; h++) {
                for (int v = 0; v < height; v++) {
                    int worldY = centreY + above - v;
                    if (section == 0) {
                        cursor.set(centreX - half + h, worldY, centreZ);
                    } else {
                        cursor.set(centreX, worldY, centreZ - half + h);
                    }
                    int rgb = shade(colorAt(level, cursor), (h + v) % 2 == 0 ? 1.0 : 0.94);
                    for (int dy = 0; dy < scale; dy++) {
                        for (int dx = 0; dx < scale; dx++) {
                            image.setRGB((originX + h) * scale + dx, v * scale + dy, rgb);
                        }
                    }
                }
            }
            int markX = (originX + half) * scale;
            int markY = above * scale;
            for (int i = 0; i < scale; i++) {
                image.setRGB(markX + i, markY, 0xFF00FF);
                image.setRGB(markX + i, markY + scale - 1, 0xFF00FF);
                image.setRGB(markX, markY + i, 0xFF00FF);
                image.setRGB(markX + scale - 1, markY + i, 0xFF00FF);
            }
        }
        try {
            Files.createDirectories(file.getParent());
            ImageIO.write(image, "png", file.toFile());
        } catch (IOException e) {
            throw new IllegalStateException("could not write " + file, e);
        }
    }

    /** A faint checkerboard so single blocks can be counted. */
    private static int shade(int rgb, double factor) {
        int r = (int) (((rgb >> 16) & 0xFF) * factor);
        int g = (int) (((rgb >> 8) & 0xFF) * factor);
        int b = (int) ((rgb & 0xFF) * factor);
        return (r << 16) | (g << 8) | b;
    }

    private static int colorAt(ServerLevel level, BlockPos.MutableBlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.isAir()) {
            return SKY;
        }
        if (!state.getFluidState().isEmpty() && state.getMapColor(level, pos) == MapColor.WATER) {
            return 0x2F4FB0;
        }
        return state.getMapColor(level, pos).calculateARGBColor(MapColor.Brightness.NORMAL) & 0xFFFFFF;
    }

    private static void fill(BufferedImage image, int x, int y, int rgb) {
        for (int dy = 0; dy < SCALE; dy++) {
            for (int dx = 0; dx < SCALE; dx++) {
                int px = x * SCALE + dx;
                int py = y * SCALE + dy;
                if (px < image.getWidth() && py < image.getHeight()) {
                    image.setRGB(px, py, rgb);
                }
            }
        }
    }

    private static void mark(BufferedImage image, int x, int y) {
        if (x >= 0 && x * SCALE < image.getWidth() && y % 2 == 0) {
            image.setRGB(x * SCALE + 1, y * SCALE + 1, 0xFF00FF);
        }
    }
}
