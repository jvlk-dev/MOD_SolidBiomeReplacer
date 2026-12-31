package com.solid.biomeplacer.mixin;

import com.solid.biomeplacer.engine.SurfaceContext;
import net.minecraft.Util;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.concurrent.Executor;
import java.util.function.Supplier;

/**
 * {@link NoiseBasedChunkGenerator} overrides {@code createBiomes}, so its asynchronous biome
 * fill task needs the same surface-height context wrapping as the base {@code ChunkGenerator}.
 */
@Mixin(NoiseBasedChunkGenerator.class)
public abstract class NoiseBasedChunkGeneratorMixin {
    @Redirect(
            method = "createBiomes(Ljava/util/concurrent/Executor;Lnet/minecraft/world/level/levelgen/RandomState;Lnet/minecraft/world/level/levelgen/blending/Blender;Lnet/minecraft/world/level/StructureManager;Lnet/minecraft/world/level/chunk/ChunkAccess;)Ljava/util/concurrent/CompletableFuture;",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/Util;wrapThreadWithTaskName(Ljava/lang/String;Ljava/util/function/Supplier;)Ljava/util/function/Supplier;"
            )
    )
    private <V> Supplier<V> solidbiome$wrapBiomeTask(String name, Supplier<V> supplier,
                                                      Executor executor, RandomState randomState, Blender blender,
                                                      StructureManager structureManager, ChunkAccess chunk) {
        ChunkGenerator generator = (ChunkGenerator) (Object) this;
        return Util.wrapThreadWithTaskName(name,
                SurfaceContext.wrapSupplier(supplier, generator, randomState, chunk));
    }
}
