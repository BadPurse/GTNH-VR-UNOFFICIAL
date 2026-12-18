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
        wrapper.registerMessage(PacketPlayerVRPose.ServerHandler.class, PacketPlayerVRPose.class, 5, Side.SERVER);
        wrapper.registerMessage(PacketPlayerVRPose.ClientHandler.class, PacketPlayerVRPose.class, 6, Side.CLIENT);
    }

    public static void sendPlayerVRPose(float hx, float hy, float hz,
                                        float lx, float ly, float lz, float lqx, float lqy, float lqz, float lqw,
                                        float rx, float ry, float rz, float rqx, float rqy, float rqz, float rqw,
                                        boolean leftHanded) {
        if (wrapper == null) return;
        try {
            wrapper.sendToServer(new PacketPlayerVRPose(
                    new UUID(0L, 0L),
                    hx, hy, hz,
                    lx, ly, lz, lqx, lqy, lqz, lqw,
                    rx, ry, rz, rqx, rqy, rqz, rqw,
                    leftHanded));
        } catch (Throwable ignored) {}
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

    // ---- Packet 5/6: Multiplayer VR Head/Hands Pose (Client -> Server -> Clients) ----
    public static class PacketPlayerVRPose implements IMessage {
        public UUID playerId = new UUID(0L, 0L);
        public float hx, hy, hz;
        public float lx, ly, lz, lqx, lqy, lqz, lqw;
        public float rx, ry, rz, rqx, rqy, rqz, rqw;
        public boolean leftHanded;

        public PacketPlayerVRPose() {}

        public PacketPlayerVRPose(UUID playerId,
                                  float hx, float hy, float hz,
                                  float lx, float ly, float lz, float lqx, float lqy, float lqz, float lqw,
                                  float rx, float ry, float rz, float rqx, float rqy, float rqz, float rqw,
                                  boolean leftHanded) {
            this.playerId = (playerId != null) ? playerId : new UUID(0L, 0L);
            this.hx = hx; this.hy = hy; this.hz = hz;
            this.lx = lx; this.ly = ly; this.lz = lz;
            this.lqx = lqx; this.lqy = lqy; this.lqz = lqz; this.lqw = lqw;
            this.rx = rx; this.ry = ry; this.rz = rz;
            this.rqx = rqx; this.rqy = rqy; this.rqz = rqz; this.rqw = rqw;
            this.leftHanded = leftHanded;
        }

        @Override
        public void fromBytes(ByteBuf buf) {
            playerId = new UUID(buf.readLong(), buf.readLong());
            hx = buf.readFloat(); hy = buf.readFloat(); hz = buf.readFloat();
            lx = buf.readFloat(); ly = buf.readFloat(); lz = buf.readFloat();
            lqx = buf.readFloat(); lqy = buf.readFloat(); lqz = buf.readFloat(); lqw = buf.readFloat();
            rx = buf.readFloat(); ry = buf.readFloat(); rz = buf.readFloat();
            rqx = buf.readFloat(); rqy = buf.readFloat(); rqz = buf.readFloat(); rqw = buf.readFloat();
            leftHanded = buf.readBoolean();
        }

        @Override
        public void toBytes(ByteBuf buf) {
            buf.writeLong(playerId.getMostSignificantBits());
            buf.writeLong(playerId.getLeastSignificantBits());
            buf.writeFloat(hx); buf.writeFloat(hy); buf.writeFloat(hz);
            buf.writeFloat(lx); buf.writeFloat(ly); buf.writeFloat(lz);
            buf.writeFloat(lqx); buf.writeFloat(lqy); buf.writeFloat(lqz); buf.writeFloat(lqw);
            buf.writeFloat(rx); buf.writeFloat(ry); buf.writeFloat(rz);
            buf.writeFloat(rqx); buf.writeFloat(rqy); buf.writeFloat(rqz); buf.writeFloat(rqw);
            buf.writeBoolean(leftHanded);
        }

        public static class ServerHandler implements IMessageHandler<PacketPlayerVRPose, IMessage> {
            @Override
            public IMessage onMessage(PacketPlayerVRPose msg, MessageContext ctx) {
                EntityPlayerMP player = ctx.getServerHandler().playerEntity;
                if (player != null) {
                    UUID id = player.getUniqueID();
                    com.gtnhvr.server.VRPlayerPoseTracker.getInstance().updatePose(id,
                            new com.gtnhvr.server.VRPlayerPoseTracker.PoseData(
                                    msg.hx, msg.hy, msg.hz,
                                    msg.lx, msg.ly, msg.lz, msg.lqx, msg.lqy, msg.lqz, msg.lqw,
                                    msg.rx, msg.ry, msg.rz, msg.rqx, msg.rqy, msg.rqz, msg.rqw,
                                    msg.leftHanded, System.currentTimeMillis()));
                    if (wrapper != null) {
                        wrapper.sendToDimension(new PacketPlayerVRPose(
                                id,
                                msg.hx, msg.hy, msg.hz,
                                msg.lx, msg.ly, msg.lz, msg.lqx, msg.lqy, msg.lqz, msg.lqw,
                                msg.rx, msg.ry, msg.rz, msg.rqx, msg.rqy, msg.rqz, msg.rqw,
                                msg.leftHanded), player.dimension);
                    }
                }
                return null;
            }
        }

        public static class ClientHandler implements IMessageHandler<PacketPlayerVRPose, IMessage> {
            @Override
            public IMessage onMessage(PacketPlayerVRPose msg, MessageContext ctx) {
                com.gtnhvr.server.VRPlayerPoseTracker.getInstance().updatePose(msg.playerId,
                        new com.gtnhvr.server.VRPlayerPoseTracker.PoseData(
                                msg.hx, msg.hy, msg.hz,
                                msg.lx, msg.ly, msg.lz, msg.lqx, msg.lqy, msg.lqz, msg.lqw,
                                msg.rx, msg.ry, msg.rz, msg.rqx, msg.rqy, msg.rqz, msg.rqw,
                                msg.leftHanded, System.currentTimeMillis()));
                return null;
            }
        }
    }
}
