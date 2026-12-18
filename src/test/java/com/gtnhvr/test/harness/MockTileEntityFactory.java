package com.gtnhvr.test.harness;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidTankInfo;
import net.minecraftforge.fluids.IFluidHandler;

import java.util.*;

/**
 * Synthetic test doubles and fixtures for vanilla containers, GregTech machines,
 * Thaumcraft Aura Nodes, and Applied Energistics 2 cable networks.
 */
public final class MockTileEntityFactory {

    private MockTileEntityFactory() {}

    // ==========================================
    // 1. Vanilla Container Test Double
    // ==========================================

    public static class MockInventoryTile extends TileEntity implements IInventory {
        private final ItemStack[] items;
        private String name = "Container";

        public MockInventoryTile(int size) {
            this.items = new ItemStack[size];
        }

        public void setName(String name) {
            this.name = name;
        }

        @Override
        public int getSizeInventory() {
            return items.length;
        }

        @Override
        public ItemStack getStackInSlot(int slot) {
            if (slot >= 0 && slot < items.length) {
                return items[slot];
            }
            return null;
        }

        @Override
        public ItemStack decrStackSize(int slot, int amount) {
            if (slot < 0 || slot >= items.length || items[slot] == null) return null;
            if (items[slot].stackSize <= amount) {
                ItemStack stack = items[slot];
                items[slot] = null;
                return stack;
            }
            ItemStack split = items[slot].splitStack(amount);
            if (items[slot].stackSize == 0) items[slot] = null;
            return split;
        }

        @Override
        public ItemStack getStackInSlotOnClosing(int slot) {
            return getStackInSlot(slot);
        }

        @Override
        public void setInventorySlotContents(int slot, ItemStack stack) {
            if (slot >= 0 && slot < items.length) {
                items[slot] = stack;
            }
        }

        @Override
        public String getInventoryName() {
            return name;
        }

        @Override
        public boolean hasCustomInventoryName() {
            return true;
        }

        @Override
        public int getInventoryStackLimit() {
            return 64;
        }

        @Override
        public boolean isUseableByPlayer(EntityPlayer player) {
            return true;
        }

        @Override
        public void openInventory() {}

        @Override
        public void closeInventory() {}

        @Override
        public boolean isItemValidForSlot(int slot, ItemStack stack) {
            return true;
        }
    }

    // ==========================================
    // 2. Fluid Handler Test Double
    // ==========================================

    public static class MockFluidHandlerTile extends TileEntity implements IFluidHandler {
        private final List<FluidTankInfo> tanks = new ArrayList<>();

        public void addTank(Fluid fluid, int amount, int capacity) {
            FluidStack stack = (fluid != null && amount > 0) ? new FluidStack(fluid, amount) : null;
            tanks.add(new FluidTankInfo(stack, capacity));
        }

        public void addTank(FluidTankInfo info) {
            tanks.add(info);
        }

        @Override
        public int fill(ForgeDirection from, FluidStack resource, boolean doFill) {
            if (resource == null) return 0;
            return resource.amount;
        }

        @Override
        public FluidStack drain(ForgeDirection from, FluidStack resource, boolean doDrain) {
            return resource;
        }

        @Override
        public FluidStack drain(ForgeDirection from, int maxDrain, boolean doDrain) {
            return null;
        }

        @Override
        public boolean canFill(ForgeDirection from, Fluid fluid) {
            return true;
        }

        @Override
        public boolean canDrain(ForgeDirection from, Fluid fluid) {
            return true;
        }

        @Override
        public FluidTankInfo[] getTankInfo(ForgeDirection from) {
            return tanks.toArray(new FluidTankInfo[0]);
        }
    }

    // ==========================================
    // 3. GregTech Machine Test Double
    // ==========================================

    public static class MockGregTechMachineTile extends MockInventoryTile implements IFluidHandler {
        private final List<FluidTankInfo> fluidTanks = new ArrayList<>();
        private String machineName = "GregTech Machine";
        private String tierName = "HV";
        private long storedEU = 128000;
        private long maxEU = 512000;
        private boolean active = true;

        public MockGregTechMachineTile(int itemSlots, String machineName, String tierName) {
            super(itemSlots);
            this.machineName = machineName;
            this.tierName = tierName;
        }

        public void addFluidTank(Fluid fluid, int amount, int capacity) {
            FluidStack stack = (fluid != null && amount > 0) ? new FluidStack(fluid, amount) : null;
            fluidTanks.add(new FluidTankInfo(stack, capacity));
        }

        public String getMachineName() {
            return machineName;
        }

        public String getTierName() {
            return tierName;
        }

        public long getStoredEU() {
            return storedEU;
        }

        public long getMaxEU() {
            return maxEU;
        }

        public boolean isActive() {
            return active;
        }

        @Override
        public int fill(ForgeDirection from, FluidStack resource, boolean doFill) {
            return resource != null ? resource.amount : 0;
        }

        @Override
        public FluidStack drain(ForgeDirection from, FluidStack resource, boolean doDrain) {
            return resource;
        }

        @Override
        public FluidStack drain(ForgeDirection from, int maxDrain, boolean doDrain) {
            return null;
        }

        @Override
        public boolean canFill(ForgeDirection from, Fluid fluid) {
            return true;
        }

        @Override
        public boolean canDrain(ForgeDirection from, Fluid fluid) {
            return true;
        }

        @Override
        public FluidTankInfo[] getTankInfo(ForgeDirection from) {
            return fluidTanks.toArray(new FluidTankInfo[0]);
        }
    }

    // ==========================================
    // 4. Thaumcraft Aura Node Test Double
    // ==========================================

    public enum MockNodeType {
        NORMAL, UNSTABLE, DARK, TAINTED, HUNGRY, PURE
    }

    public enum MockNodeModifier {
        NONE, BRIGHT, PALE, FADING
    }

    public static class MockThaumcraftNodeTile extends TileEntity {
        private MockNodeType nodeType = MockNodeType.NORMAL;
        private MockNodeModifier nodeModifier = MockNodeModifier.NONE;
        private final Map<String, Integer> aspects = new LinkedHashMap<>();

        public MockThaumcraftNodeTile(MockNodeType type, MockNodeModifier modifier) {
            this.nodeType = type;
            this.nodeModifier = modifier;
        }

        public MockThaumcraftNodeTile() {
            this(MockNodeType.NORMAL, MockNodeModifier.NONE);
        }

        public MockNodeType getNodeType() {
            return nodeType;
        }

        public void setNodeType(MockNodeType nodeType) {
            this.nodeType = nodeType;
        }

        public MockNodeModifier getNodeModifier() {
            return nodeModifier;
        }

        public void setNodeModifier(MockNodeModifier nodeModifier) {
            this.nodeModifier = nodeModifier;
        }

        public void setAspect(String aspectKey, int amount) {
            aspects.put(aspectKey.toLowerCase(Locale.ROOT), amount);
        }

        public int getAspectAmount(String aspectKey) {
            return aspects.getOrDefault(aspectKey.toLowerCase(Locale.ROOT), 0);
        }

        public Map<String, Integer> getAspects() {
            return Collections.unmodifiableMap(aspects);
        }
    }

    // ==========================================
    // 5. Thaumcraft Container Aspect Tag Double
    // ==========================================

    public static class MockAspectContainerTile extends TileEntity {
        private final Map<String, Integer> storedAspects = new LinkedHashMap<>();

        public void addAspect(String aspectKey, int amount) {
            storedAspects.put(aspectKey.toLowerCase(Locale.ROOT), amount);
        }

        public Map<String, Integer> getStoredAspects() {
            return Collections.unmodifiableMap(storedAspects);
        }
    }

    // ==========================================
    // 6. AE2 Network Visualizer Test Double
    // ==========================================

    public enum MockAE2CableType {
        STANDARD(8),
        SMART(8),
        DENSE(32);

        private final int maxChannels;

        MockAE2CableType(int maxChannels) {
            this.maxChannels = maxChannels;
        }

        public int getMaxChannels() {
            return maxChannels;
        }
    }

    public static class MockVNode {
        public final int x, y, z;
        public final int flags;

        public MockVNode(int x, int y, int z, int flags) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.flags = flags;
        }
    }

    public static class MockVLink {
        public final MockVNode node1;
        public final MockVNode node2;
        public final int channels;

        public MockVLink(MockVNode node1, MockVNode node2, int channels) {
            this.node1 = node1;
            this.node2 = node2;
            this.channels = channels;
        }
    }

    public static class MockAE2CableBusTile extends TileEntity {
        private MockAE2CableType cableType = MockAE2CableType.SMART;
        private int channelsUsed = 5;
        private int connectedDevices = 3;
        private final List<MockVLink> links = new ArrayList<>();

        public MockAE2CableBusTile(MockAE2CableType type, int channelsUsed) {
            this.cableType = type;
            this.channelsUsed = channelsUsed;
        }

        public MockAE2CableBusTile() {
            this(MockAE2CableType.SMART, 5);
        }

        public MockAE2CableType getCableType() {
            return cableType;
        }

        public void setCableType(MockAE2CableType cableType) {
            this.cableType = cableType;
        }

        public int getChannelsUsed() {
            return channelsUsed;
        }

        public void setChannelsUsed(int channelsUsed) {
            this.channelsUsed = channelsUsed;
        }

        public int getMaxChannels() {
            return cableType.getMaxChannels();
        }

        public int getConnectedDevices() {
            return connectedDevices;
        }

        public void setConnectedDevices(int connectedDevices) {
            this.connectedDevices = connectedDevices;
        }

        public void addLink(MockVNode n1, MockVNode n2, int channels) {
            links.add(new MockVLink(n1, n2, channels));
        }

        public List<MockVLink> getLinks() {
            return Collections.unmodifiableList(links);
        }
    }

    // Factory methods
    public static MockInventoryTile createChest(int size, String name) {
        MockInventoryTile tile = new MockInventoryTile(size);
        tile.setName(name);
        return tile;
    }

    public static MockGregTechMachineTile createGregTechMachine(String name, String tier, int itemSlots) {
        return new MockGregTechMachineTile(itemSlots, name, tier);
    }

    public static MockThaumcraftNodeTile createAuraNode(MockNodeType type, MockNodeModifier modifier) {
        return new MockThaumcraftNodeTile(type, modifier);
    }

    public static MockAE2CableBusTile createAE2Cable(MockAE2CableType type, int channelsUsed) {
        return new MockAE2CableBusTile(type, channelsUsed);
    }
}
