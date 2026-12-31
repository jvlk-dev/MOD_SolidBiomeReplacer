package com.solid.biomeplacer.engine;

import com.mojang.logging.LogUtils;
import net.minecraft.core.QuartPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import org.slf4j.Logger;

import java.util.function.Supplier;

/**
 * Per-chunk 4x4 quart-column surface heights made available to biome evaluation on the
 * worldgen thread currently generating chunk biomes. Sky columns above the recorded surface
 * can then be evaluated at the terrain height instead of at their raw Y coordinate.
 */
public final class SurfaceContext {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int NO_SURFACE = Integer.MIN_VALUE;
    private static final int QUARTS_PER_AXIS = 4;
    private static final int COLUMN_COUNT = QUARTS_PER_AXIS * QUARTS_PER_AXIS;
    private static final ThreadLocal<SurfaceContext> CURRENT = new ThreadLocal<>();

    private final int chunkQuartX;
    private final int chunkQuartZ;
    private final int minBuildHeight;
    private final int[] surfaceHeights;

    private SurfaceContext(int chunkQuartX, int chunkQuartZ, int minBuildHeight, int[] surfaceHeights) {
        this.chunkQuartX = chunkQuartX;
        this.chunkQuartZ = chunkQuartZ;
        this.minBuildHeight = minBuildHeight;
        this.surfaceHeights = surfaceHeights;
    }

    public static SurfaceContext current() {
        return CURRENT.get();
    }

    public static SurfaceContext push(ChunkGenerator generator, RandomState randomState, ChunkAccess chunk) {
        SurfaceContext previous = CURRENT.get();
        if (!BiomeReplacerEngine.needsSurfaceContext()) {
            return previous;
        }
        SurfaceContext context = capture(generator, randomState, chunk);
        if (context != null) {
            CURRENT.set(context);
        }
        return previous;
    }

    public static void restore(SurfaceContext previous) {
        if (previous == null) {
            CURRENT.remove();
        } else {
            CURRENT.set(previous);
        }
    }

    public static <V> Supplier<V> wrapSupplier(Supplier<V> supplier, ChunkGenerator generator,
                                               RandomState randomState, ChunkAccess chunk) {
        if (supplier == null || !BiomeReplacerEngine.needsSurfaceContext()) {
            return supplier;
        }
        return () -> {
            SurfaceContext previous = push(generator, randomState, chunk);
            try {
                return supplier.get();
            } finally {
                restore(previous);
            }
        };
    }

    public int surfaceY(int quartX, int quartZ) {
        int localX = quartX - this.chunkQuartX;
        int localZ = quartZ - this.chunkQuartZ;
        if (localX < 0 || localX >= QUARTS_PER_AXIS || localZ < 0 || localZ >= QUARTS_PER_AXIS) {
            return NO_SURFACE;
        }
        return this.surfaceHeights[(localZ << 2) | localX];
    }

    public int minBuildHeight() {
        return this.minBuildHeight;
    }

    private static SurfaceContext capture(ChunkGenerator generator, RandomState randomState, ChunkAccess chunk) {
        if (generator == null || randomState == null || chunk == null) {
            return null;
        }
        try {
            ChunkPos chunkPos = chunk.getPos();
            int chunkQuartX = QuartPos.fromBlock(chunkPos.getMinBlockX());
            int chunkQuartZ = QuartPos.fromBlock(chunkPos.getMinBlockZ());
            int minBuildHeight = chunk.getMinBuildHeight();
            int[] heights = new int[COLUMN_COUNT];
            for (int qz = 0; qz < QUARTS_PER_AXIS; qz++) {
                int blockZ = chunkPos.getMinBlockZ() + (qz << 2) + 2;
                for (int qx = 0; qx < QUARTS_PER_AXIS; qx++) {
                    int blockX = chunkPos.getMinBlockX() + (qx << 2) + 2;
                    heights[(qz << 2) | qx] = generator.getBaseHeight(blockX, blockZ,
                            Heightmap.Types.WORLD_SURFACE_WG, chunk, randomState);
                }
            }
            return new SurfaceContext(chunkQuartX, chunkQuartZ, minBuildHeight, heights);
        } catch (RuntimeException e) {
            LOGGER.warn("Failed to sample surface heights for chunk; sky clamping skipped", e);
            return null;
        }
    }
}
