package com.thenathe.groundwork.qa;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;

/**
 * A simple perspective picture of the world, drawn on the server by casting a ray per pixel through the blocks.
 *
 * <p>It needs no game client, so before/after views can be taken while every client slot on the machine is busy.
 * Blocks use their map colour, shaded by which face the ray hit and faded into the sky with distance; water is
 * see-through and tints what lies under it. Small plants are skipped so the ground shape stays readable.
 */
final class ViewRenderer {
    private static final int WIDTH = 960;
    private static final int HEIGHT = 540;
    private static final double FIELD_OF_VIEW = Math.toRadians(70.0);
    private static final int MAX_DISTANCE = 220;
    private static final int SKY = 0xA9C8F0;
    private static final int WATER = 0x3F76E4;

    private ViewRenderer() {
    }

    static void render(ServerLevel level, double eyeX, double eyeY, double eyeZ, float yaw, float pitch, Path file) {
        BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        double yawRadians = Math.toRadians(yaw);
        double pitchRadians = Math.toRadians(pitch);
        // Minecraft's facing: yaw 0 looks south (+z), yaw 90 looks west (-x); pitch above 0 looks down.
        double forwardX = -Math.sin(yawRadians) * Math.cos(pitchRadians);
        double forwardY = -Math.sin(pitchRadians);
        double forwardZ = Math.cos(yawRadians) * Math.cos(pitchRadians);
        double rightX = -Math.cos(yawRadians);
        double rightZ = -Math.sin(yawRadians);
        // up = right x forward (right has no vertical part)
        double upX = -rightZ * forwardY;
        double upY = rightZ * forwardX - rightX * forwardZ;
        double upZ = rightX * forwardY;
        double scale = Math.tan(FIELD_OF_VIEW / 2.0);
        double aspect = WIDTH / (double) HEIGHT;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int py = 0; py < HEIGHT; py++) {
            double v = (1.0 - 2.0 * (py + 0.5) / HEIGHT) * scale;
            for (int px = 0; px < WIDTH; px++) {
                double u = (2.0 * (px + 0.5) / WIDTH - 1.0) * scale * aspect;
                double dx = forwardX + u * rightX + v * upX;
                double dy = forwardY + v * upY;
                double dz = forwardZ + u * rightZ + v * upZ;
                double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
                image.setRGB(px, py, trace(level, cursor, eyeX, eyeY, eyeZ, dx / length, dy / length, dz / length));
            }
        }
        try {
            Files.createDirectories(file.getParent());
            ImageIO.write(image, "png", file.toFile());
        } catch (IOException e) {
            throw new IllegalStateException("Could not write " + file, e);
        }
    }

    /** Walks the ray block by block (Amanatides and Woo) until it hits something solid. */
    private static int trace(ServerLevel level, BlockPos.MutableBlockPos cursor, double ox, double oy, double oz, double dx, double dy, double dz) {
        int x = (int) Math.floor(ox);
        int y = (int) Math.floor(oy);
        int z = (int) Math.floor(oz);
        int stepX = dx > 0 ? 1 : -1;
        int stepY = dy > 0 ? 1 : -1;
        int stepZ = dz > 0 ? 1 : -1;
        double deltaX = dx == 0 ? Double.MAX_VALUE : Math.abs(1.0 / dx);
        double deltaY = dy == 0 ? Double.MAX_VALUE : Math.abs(1.0 / dy);
        double deltaZ = dz == 0 ? Double.MAX_VALUE : Math.abs(1.0 / dz);
        double nextX = dx == 0 ? Double.MAX_VALUE : (dx > 0 ? (x + 1 - ox) : (ox - x)) * deltaX;
        double nextY = dy == 0 ? Double.MAX_VALUE : (dy > 0 ? (y + 1 - oy) : (oy - y)) * deltaY;
        double nextZ = dz == 0 ? Double.MAX_VALUE : (dz > 0 ? (z + 1 - oz) : (oz - z)) * deltaZ;
        double travelled = 0.0;
        int face = 1;
        double waterDepth = 0.0;
        while (travelled < MAX_DISTANCE) {
            if (nextX < nextY && nextX < nextZ) {
                x += stepX;
                travelled = nextX;
                nextX += deltaX;
                face = 0;
            } else if (nextY < nextZ) {
                y += stepY;
                travelled = nextY;
                nextY += deltaY;
                face = dy < 0 ? 1 : 3;
            } else {
                z += stepZ;
                travelled = nextZ;
                nextZ += deltaZ;
                face = 2;
            }
            if (y < level.getMinY() || y > level.getMaxY()) {
                break;
            }
            if (!level.hasChunk(x >> 4, z >> 4)) {
                break;
            }
            BlockState state = level.getBlockState(cursor.set(x, y, z));
            if (state.isAir()) {
                continue;
            }
            if (state.getFluidState().is(FluidTags.WATER) && (state.canBeReplaced() || state.getCollisionShape(level, cursor).isEmpty())) {
                waterDepth += 1.0;
                continue;
            }
            if (state.canBeReplaced() || state.getCollisionShape(level, cursor).isEmpty()) {
                // Grass, flowers, torches: see through them to the ground.
                continue;
            }
            MapColor color = state.getMapColor(level, cursor);
            int rgb = color == MapColor.NONE ? 0x808080 : color.col;
            double shade = switch (face) {
                case 1 -> 1.0;
                case 0 -> 0.78;
                case 2 -> 0.64;
                default -> 0.5;
            };
            int shaded = scale(rgb, shade);
            if (waterDepth > 0) {
                shaded = mix(shaded, WATER, Math.min(0.85, 0.35 + waterDepth * 0.08));
            }
            return mix(shaded, SKY, Math.pow(travelled / MAX_DISTANCE, 2.2));
        }
        return waterDepth > 0 ? mix(WATER, SKY, 0.3) : SKY;
    }

    private static int scale(int rgb, double factor) {
        int r = (int) Math.min(255, ((rgb >> 16) & 0xFF) * factor);
        int g = (int) Math.min(255, ((rgb >> 8) & 0xFF) * factor);
        int b = (int) Math.min(255, (rgb & 0xFF) * factor);
        return r << 16 | g << 8 | b;
    }

    private static int mix(int a, int b, double t) {
        double clamped = Math.clamp(t, 0.0, 1.0);
        int r = (int) Math.round(((a >> 16) & 0xFF) * (1 - clamped) + ((b >> 16) & 0xFF) * clamped);
        int g = (int) Math.round(((a >> 8) & 0xFF) * (1 - clamped) + ((b >> 8) & 0xFF) * clamped);
        int bl = (int) Math.round((a & 0xFF) * (1 - clamped) + (b & 0xFF) * clamped);
        return r << 16 | g << 8 | bl;
    }
}
