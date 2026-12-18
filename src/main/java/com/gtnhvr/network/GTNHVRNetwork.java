package com.gtnhvr.network;

import com.gtnhvr.server.BowTensionManager;
import com.gtnhvr.server.GTNHVRServerConfig;
import cpw.mods.fml.common.network.NetworkRegistry;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import cpw.mods.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import cpw.mods.fml.relauncher.Side;
import io.netty.buffer.ByteBuf;
import net.minecraft.entity.player.EntityPlayerMP;

import java.util.UUID;

/**
 * SimpleNetworkWrapper channel ported from VisorEssentials (EssentialsChannel).
 * Degrades gracefully when connected to servers that do not have GTNHVR installed.
 */
public final class GTNHVRNetwork {

    public static final String CHANNEL_NAME = "gtnhvr";
    private static SimpleNetworkWrapper wrapper;
    private static boolean initialized = false;

    private GTNHVRNetwork() {}

    public static void init() {
        if (initialized) return;
        initialized = true;
        wrapper = NetworkRegistry.INSTANCE.newSimpleChannel(CHANNEL_NAME);
        wrapper.registerMessage(PacketBowTension.Handler.class, PacketBowTension.class, 0, Side.SERVER);
        wrapper.registerMessage(PacketBowDrawCancel.Handler.class, PacketBowDrawCancel.class, 1, Side.SERVER);
        wrapper.registerMessage(PacketOverlayFocus.ServerHandler.class, PacketOverlayFocus.class, 2, Side.SERVER);
        wrapper.registerMessage(PacketOverlayFocus.ClientHandler.class, PacketOverlayFocus.class, 3, Side.CLIENT);
        wrapper.registerMessage(PacketServerSettingsSync.Handler.class, PacketServerSettingsSync.class, 4, Side.CLIENT);
    }

    public static void sendBowTension(float tension) {
        if (wrapper == null) return;
        try {
            wrapper.sendToServer(new PacketBowTension(tension));
        } catch (Throwable ignored) {}
    }

    public static void sendBowDrawCancel() {
        if (wrapper == null) return;
        try {
            wrapper.sendToServer(new PacketBowDrawCancel());
        } catch (Throwable ignored) {}
    }

    public static void sendOverlayFocus(boolean focused) {
        if (wrapper == null) return;
        try {
            wrapper.sendToServer(new PacketOverlayFocus(new UUID(0L, 0L), focused));
        } catch (Throwable ignored) {}
    }

    public static void sendServerSettingsTo(EntityPlayerMP player) {
        if (wrapper == null || player == null) return;
        try {
            wrapper.sendTo(new PacketServerSettingsSync(
                    GTNHVRServerConfig.betterBowEnabled,
                    GTNHVRServerConfig.betterInventoryEnabled,
                    GTNHVRServerConfig.overlayFocusEnabled), player);
        } catch (Throwable ignored) {}
    }

    // ---- Packet 0: Bow Tension (Client -> Server) ----
    public static class PacketBowTension implements IMessage {
        public float tension;

        public PacketBowTension() {}

        public PacketBowTension(float tension) {
            this.tension = tension;
        }

        @Override
        public void fromBytes(ByteBuf buf) {
            tension = buf.readFloat();
        }

        @Override
        public void toBytes(ByteBuf buf) {
            buf.writeFloat(tension);
        }

        public static class Handler implements IMessageHandler<PacketBowTension, IMessage> {
            @Override
            public IMessage onMessage(PacketBowTension msg, MessageContext ctx) {
                EntityPlayerMP player = ctx.getServerHandler().playerEntity;
                if (player != null && GTNHVRServerConfig.betterBowEnabled) {
                    BowTensionManager.getInstance().setTension(player.getUniqueID(), msg.tension);
                }
                return null;
            }
        }
    }

    // ---- Packet 1: Bow Draw Cancel (Client -> Server) ----
    public static class PacketBowDrawCancel implements IMessage {
        public PacketBowDrawCancel() {}

        @Override
        public void fromBytes(ByteBuf buf) {}

        @Override
        public void toBytes(ByteBuf buf) {}

        public static class Handler implements IMessageHandler<PacketBowDrawCancel, IMessage> {
            @Override
            public IMessage onMessage(PacketBowDrawCancel msg, MessageContext ctx) {
                EntityPlayerMP player = ctx.getServerHandler().playerEntity;
                if (player != null) {
                    BowTensionManager.getInstance().clearTension(player.getUniqueID());
                    player.clearItemInUse();
                }
                return null;
            }
        }
    }

    // ---- Packet 2/3: Overlay Focus Indicator (Client -> Server -> Clients) ----
    public static class PacketOverlayFocus implements IMessage {
        public UUID playerId = new UUID(0L, 0L);
        public boolean focused;

        public PacketOverlayFocus() {}

        public PacketOverlayFocus(UUID playerId, boolean focused) {
            this.playerId = (playerId != null) ? playerId : new UUID(0L, 0L);
            this.focused = focused;
        }

        @Override
        public void fromBytes(ByteBuf buf) {
            long msb = buf.readLong();
            long lsb = buf.readLong();
            playerId = new UUID(msb, lsb);
            focused = buf.readBoolean();
        }

        @Override
        public void toBytes(ByteBuf buf) {
            buf.writeLong(playerId.getMostSignificantBits());
            buf.writeLong(playerId.getLeastSignificantBits());
            buf.writeBoolean(focused);
        }

        public static class ServerHandler implements IMessageHandler<PacketOverlayFocus, IMessage> {
            @Override
            public IMessage onMessage(PacketOverlayFocus msg, MessageContext ctx) {
                EntityPlayerMP player = ctx.getServerHandler().playerEntity;
                if (player != null && GTNHVRServerConfig.overlayFocusEnabled) {
                    UUID id = player.getUniqueID();
                    BowTensionManager.getInstance().setOverlayFocused(id, msg.focused);
                    if (wrapper != null) {
                        wrapper.sendToDimension(new PacketOverlayFocus(id, msg.focused), player.dimension);
                    }
                }
                return null;
            }
        }

        public static class ClientHandler implements IMessageHandler<PacketOverlayFocus, IMessage> {
            @Override
            public IMessage onMessage(PacketOverlayFocus msg, MessageContext ctx) {
                BowTensionManager.getInstance().setOverlayFocused(msg.playerId, msg.focused);
                return null;
            }
        }
    }

    // ---- Packet 4: Server Settings Sync (Server -> Client) ----
    public static class PacketServerSettingsSync implements IMessage {
        public boolean betterBow;
        public boolean betterInventory;
        public boolean overlayFocus;

        public PacketServerSettingsSync() {}

        public PacketServerSettingsSync(boolean betterBow, boolean betterInventory, boolean overlayFocus) {
            this.betterBow = betterBow;
            this.betterInventory = betterInventory;
            this.overlayFocus = overlayFocus;
        }

        @Override
        public void fromBytes(ByteBuf buf) {
            betterBow = buf.readBoolean();
            betterInventory = buf.readBoolean();
            overlayFocus = buf.readBoolean();
        }

        @Override
        public void toBytes(ByteBuf buf) {
            buf.writeBoolean(betterBow);
            buf.writeBoolean(betterInventory);
            buf.writeBoolean(overlayFocus);
        }

        public static class Handler implements IMessageHandler<PacketServerSettingsSync, IMessage> {
            @Override
            public IMessage onMessage(PacketServerSettingsSync msg, MessageContext ctx) {
                GTNHVRServerConfig.serverAllowsBetterBow = msg.betterBow;
                GTNHVRServerConfig.serverAllowsBetterInventory = msg.betterInventory;
                GTNHVRServerConfig.serverAllowsOverlayFocus = msg.overlayFocus;
                return null;
            }
        }
    }
}
