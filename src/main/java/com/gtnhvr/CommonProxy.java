package com.gtnhvr;

import cpw.mods.fml.common.event.FMLInitializationEvent;
import cpw.mods.fml.common.event.FMLPostInitializationEvent;
import cpw.mods.fml.common.event.FMLPreInitializationEvent;
import cpw.mods.fml.common.event.FMLServerStartingEvent;

public class CommonProxy {

    public void preInit(FMLPreInitializationEvent event) {
        com.gtnhvr.server.GTNHVRServerConfig.init(
                new java.io.File(event.getModConfigurationDirectory(), "gtnhvr_server.cfg"));
        com.gtnhvr.network.GTNHVRNetwork.init();
    }

    public void init(FMLInitializationEvent event) {
        cpw.mods.fml.common.FMLCommonHandler.instance().bus().register(com.gtnhvr.server.GTNHVRServerConfig.INSTANCE);
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(com.gtnhvr.server.BowTensionManager.getInstance());
    }

    public void postInit(FMLPostInitializationEvent event) {}

    public void serverStarting(FMLServerStartingEvent event) {}
}
