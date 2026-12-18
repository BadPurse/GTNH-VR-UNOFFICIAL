package com.gtnhvr.server;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraftforge.event.entity.player.ArrowLooseEvent;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Server-side tracker for VR bow draw tension (VisorEssentials BowReleaseTension)
 * and multiplayer VR overlay focus indicators.
 */
public final class BowTensionManager {

    private static final BowTensionManager INSTANCE = new BowTensionManager();
    private static final float FULL_CHARGE_TICKS = 20.0F;
    private static final long MAX_AGE_MS = 2000L;

    private static final class PendingTension {
        final float tension;
        final long timestampMs;

        PendingTension(float tension, long timestampMs) {
            this.tension = tension;
            this.timestampMs = timestampMs;
        }
    }

    private final Map<UUID, PendingTension> pendingTensions = new ConcurrentHashMap<>();
    private final Set<UUID> overlayFocusedPlayers = ConcurrentHashMap.newKeySet();

    private BowTensionManager() {}

    public static BowTensionManager getInstance() {
        return INSTANCE;
    }

    public void setTension(UUID playerId, float tension) {
        if (playerId == null) return;
        float clamped = Math.max(0.0F, Math.min(1.0F, tension));
        pendingTensions.put(playerId, new PendingTension(clamped, System.currentTimeMillis()));
    }

    public void clearTension(UUID playerId) {
        if (playerId != null) {
            pendingTensions.remove(playerId);
        }
    }

    public float consumeTension(UUID playerId) {
        if (playerId == null) return -1.0F;
        PendingTension pending = pendingTensions.remove(playerId);
        if (pending == null) return -1.0F;
        if (System.currentTimeMillis() - pending.timestampMs > MAX_AGE_MS) {
            return -1.0F;
        }
        return pending.tension;
    }

    public void setOverlayFocused(UUID playerId, boolean focused) {
        if (playerId == null) return;
        if (focused) {
            overlayFocusedPlayers.add(playerId);
        } else {
            overlayFocusedPlayers.remove(playerId);
        }
    }

    public boolean isOverlayFocused(UUID playerId) {
        return playerId != null && overlayFocusedPlayers.contains(playerId);
    }

    @SubscribeEvent
    public void onArrowLoose(ArrowLooseEvent event) {
        if (!GTNHVRServerConfig.betterBowEnabled) return;
        EntityPlayer player = event.entityPlayer;
        if (player == null || player.worldObj == null || player.worldObj.isRemote) return;
        float tension = consumeTension(player.getUniqueID());
        if (tension >= 0.0F) {
            // Mirror VisorEssentials AbstractArrowMixin: crit only at near-full draw (>= 0.99)
            event.charge = (tension >= 0.99F) ? Math.round(FULL_CHARGE_TICKS) : Math.min(19, Math.round(tension * FULL_CHARGE_TICKS));
        }
    }
}
