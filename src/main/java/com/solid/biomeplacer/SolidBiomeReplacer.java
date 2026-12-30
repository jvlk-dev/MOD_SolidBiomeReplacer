package com.solid.biomeplacer;

import com.mojang.logging.LogUtils;
import com.solid.biomeplacer.config.ConfigData;
import com.solid.biomeplacer.config.ConfigManager;
import com.solid.biomeplacer.engine.BiomeReplacerEngine;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.slf4j.Logger;

@Mod(SolidBiomeReplacer.MODID)
public class SolidBiomeReplacer {
    public static final String MODID = "solid_biome_replacer";
    public static final Logger LOGGER = LogUtils.getLogger();

    public SolidBiomeReplacer() {
        FMLJavaModLoadingContext.get().getModEventBus().addListener(this::onCommonSetup);
        MinecraftForge.EVENT_BUS.register(this);
    }

    private void onCommonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            ConfigManager.ensureDefaultConfig();
            LOGGER.info("Solid Biome Replacer initialized");
        });
    }

    @SubscribeEvent
    public void onServerAboutToStart(ServerAboutToStartEvent event) {
        ConfigData config = ConfigManager.reload();
        long seed = event.getServer().getWorldData().worldGenOptions().seed();
        BiomeReplacerEngine.bake(config, event.getServer().registryAccess(), seed);
    }

    @SubscribeEvent
    public void onLevelLoad(LevelEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel level && level.dimension() == Level.OVERWORLD) {
            // Tags are guaranteed to be bound once the level loads; re-bake to resolve tag rules
            // against the final datapack contents and the actual world seed.
            BiomeReplacerEngine.bake(ConfigManager.get(), level.registryAccess(), level.getSeed());
        }
    }

    @SubscribeEvent
    public void onServerStopped(ServerStoppedEvent event) {
        BiomeReplacerEngine.clear();
    }
}
