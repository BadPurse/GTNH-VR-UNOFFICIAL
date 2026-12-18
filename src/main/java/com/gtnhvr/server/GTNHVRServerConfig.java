package com.gtnhvr.server;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraftforge.common.config.Configuration;

import java.io.File;

/**
 * Server-side feature toggles ported from VisorEssentials (EssentialsServerConfig).
 * Synced to connecting clients via {@link com.gtnhvr.network.GTNHVRNetwork}.
 */
public final class GTNHVRServerConfig {

    public static boolean betterBowEnabled = true;
    public static boolean betterInventoryEnabled = true;
    public static boolean overlayFocusEnabled = true;

    // Client-side mirrors of what the connected server allows
    public static volatile boolean serverAllowsBetterBow = true;
    public static volatile boolean serverAllowsBetterInventory = true;
    public static volatile boolean serverAllowsOverlayFocus = true;

    private static Configuration config;

    private GTNHVRServerConfig() {}

    public static void init(File file) {
        config = new Configuration(file);
        load();
    }

    public static void load() {
        if (config == null) return;
        try {
            config.load();
            betterBowEnabled = config.getBoolean("betterBowEnabled", "features", true,
                    "Allow physical room-scale bow drawing and tension syncing");
            betterInventoryEnabled = config.getBoolean("betterInventoryEnabled", "features", true,
                    "Allow VR double-click and enhanced container helpers");
            overlayFocusEnabled = config.getBoolean("overlayFocusEnabled", "features", true,
                    "Allow syncing VR overlay focus indicators to other players");
            if (config.hasChanged()) {
                config.save();
            }
        } catch (Throwable ignored) {}
    }

    public static void resetClientServerAllows() {
        serverAllowsBetterBow = true;
        serverAllowsBetterInventory = true;
        serverAllowsOverlayFocus = true;
    }

    @SubscribeEvent
    public void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.player instanceof EntityPlayerMP mp) {
            com.gtnhvr.network.GTNHVRNetwork.sendServerSettingsTo(mp);
        }
    }

    public static final GTNHVRServerConfig INSTANCE = new GTNHVRServerConfig();
}
