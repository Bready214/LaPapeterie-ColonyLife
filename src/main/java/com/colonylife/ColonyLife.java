package com.colonylife;

import com.mojang.logging.LogUtils;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import org.slf4j.Logger;

@Mod(ColonyLife.MODID)
public class ColonyLife {
    public static final String MODID = "colonylife";
    public static final Logger LOG = LogUtils.getLogger();
    public static final boolean PHONE = net.minecraftforge.fml.ModList.get().isLoaded("minephone");

    @SuppressWarnings("removal")
    public ColonyLife() {
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, Config.SPEC);
        Net.init();
        MinecraftForge.EVENT_BUS.register(new Brain());
        MinecraftForge.EVENT_BUS.register(new Social());
        MinecraftForge.EVENT_BUS.register(new Events());
        MinecraftForge.EVENT_BUS.register(new Moves());
        MinecraftForge.EVENT_BUS.addListener(LifeCommand::register);
        if (PHONE) PhoneLink.init();
    }
}
