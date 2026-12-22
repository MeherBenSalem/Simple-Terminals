package com.nightbeam.omnivault.network.block;

import com.nightbeam.omnivault.item.UpgradeItem;
import com.nightbeam.omnivault.network.NetworkContent;
import com.nightbeam.omnivault.network.StorageNetwork;
import com.nightbeam.omnivault.network.api.NetworkNode;
import com.nightbeam.omnivault.network.api.StorageProvider;
import com.nightbeam.omnivault.network.menu.BusMenu;
import com.nightbeam.omnivault.platform.Services;
import com.nightbeam.omnivault.storage.FluidAccessStorage;
import com.nightbeam.omnivault.storage.FluidKey;
import com.nightbeam.omnivault.storage.FluidStorage;
import com.nightbeam.omnivault.storage.ItemKey;
import com.nightbeam.omnivault.storage.ItemStorage;
import com.nightbeam.omnivault.storage.SlotAccessStorage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jetbrains.annotations.Nullable;

import java.util.function.Consumer;
import java.util.function.ObjLongConsumer;

/**
 * Makes the inventory it faces part of the network: chests, barrels, drawers, other mods'
 * storage, even another network's Network Port. Filter, priority and access mode apply.
 */
public class StorageBusBlockEntity extends BusBlockEntity implements StorageProvider, DirectionalDeviceBlock.TargetWatcher {
    public enum Access {
        BOTH, INSERT_ONLY, EXTRACT_ONLY
    }

    /** Nine slots plus nine for each of up to four Filter Upgrades. */
    public static final int MAX_FILTER_SLOTS = FILTER_SLOTS * (1 + UpgradeItem.Kind.FILTER.maxPerDevice);

    private int priority;
    private Access access = Access.BOTH;
    // What the bus faced at the last neighbour update.
    @Nullable
    private BlockState lastTargetState;
    @Nullable
    private BlockEntity lastTarget;

    public StorageBusBlockEntity(BlockPos pos, BlockState state) {
        super(NetworkContent.STORAGE_BUS_BE.get(), pos, state);
    }

    @Override
    public BusMenu.Kind kind() {
        return BusMenu.Kind.STORAGE;
    }

    @Override
    protected boolean acceptsUpgrade(UpgradeItem.Kind kind) {
        return kind == UpgradeItem.Kind.FUZZY || kind == UpgradeItem.Kind.FILTER;
    }

    @Override
    protected int maxFilterSlots() {
        return MAX_FILTER_SLOTS;
    }

    public int priority() {
        return priority;
    }

    public void setPriority(int priority) {
        this.priority = Math.max(-999, Math.min(999, priority));
        onConfigChanged();
    }

    public Access access() {
        return access;
    }

    public void cycleAccess() {
        access = Access.values()[(access.ordinal() + 1) % Access.values().length];
        onConfigChanged();
    }

    @Override
    protected void onConfigChanged() {
        super.onConfigChanged();
        StorageNetwork network = getNetwork();
        if (network != null) {
            network.invalidateStorages();
        }
    }

    @Override
    public void onNeighborChanged() {
        if (level == null) {
            return;
        }
        // Only a different block (or block entity) in front changes what the bus exposes.
        BlockPos target = worldPosition.relative(facing());
        BlockState state = level.getBlockState(target);
        BlockEntity blockEntity = level.getBlockEntity(target);
        if (state != lastTargetState || blockEntity != lastTarget) {
            lastTargetState = state;
            lastTarget = blockEntity;
            StorageNetwork network = getNetwork();
            if (network != null) {
                network.invalidateStorages();
            }
        }
    }

    @Override
    public void collectStorages(Consumer<ItemStorage> out) {
        if (level == null) {
            return;
        }
        // Never loop a network back into itself through its own Network Port.
        if (level.getBlockEntity(worldPosition.relative(facing())) instanceof NetworkNode node && node.getNetwork() == getNetwork()) {
            return;
        }
        target().ifPresent(access -> out.accept(new Filtered(new SlotAccessStorage(access))));
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.putInt("priority", priority);
        output.putInt("access", access.ordinal());
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        priority = input.getIntOr("priority", 0);
        access = Access.values()[Math.floorMod(input.getIntOr("access", 0), Access.values().length)];
    }

    @Override
    public void collectFluidStorages(Consumer<FluidStorage> out) {
        if (level == null) {
            return;
        }
        if (level.getBlockEntity(worldPosition.relative(facing())) instanceof NetworkNode node && node.getNetwork() == getNetwork()) {
            return;
        }
        Direction facing = facing();
        Services.PLATFORM.findFluidAccess(level, worldPosition.relative(facing), facing.getOpposite())
                .ifPresent(access -> out.accept(new FilteredFluids(new FluidAccessStorage(access))));
    }

    /** Tanks behind the bus. Filled buckets in the filter list fluids for the allow/deny list. */
    private final class FilteredFluids implements FluidStorage {
        private final FluidStorage inner;

        FilteredFluids(FluidStorage inner) {
            this.inner = inner;
        }

        @Override
        public boolean joinsTransactions() {
            return inner.joinsTransactions();
        }

        @Override
        public long insert(FluidKey key, long amount, boolean simulate) {
            return access != Access.EXTRACT_ONLY && passesFluid(key) ? inner.insert(key, amount, simulate) : 0;
        }

        @Override
        public long extract(FluidKey key, long amount, boolean simulate) {
            return access != Access.INSERT_ONLY ? inner.extract(key, amount, simulate) : 0;
        }

        @Override
        public void forEach(ObjLongConsumer<FluidKey> consumer) {
            if (access != Access.INSERT_ONLY) {
                inner.forEach(consumer);
            }
        }

        @Override
        public int priority() {
            return priority;
        }
    }

    /** The target inventory with this bus's filter, priority and access mode applied. */
    private final class Filtered implements ItemStorage {
        private final ItemStorage inner;

        Filtered(ItemStorage inner) {
            this.inner = inner;
        }

        @Override
        public boolean joinsTransactions() {
            return inner.joinsTransactions();
        }

        @Override
        public long insert(ItemKey key, long amount, boolean simulate) {
            return access != Access.EXTRACT_ONLY && passes(key) ? inner.insert(key, amount, simulate) : 0;
        }

        @Override
        public long extract(ItemKey key, long amount, boolean simulate) {
            return access != Access.INSERT_ONLY ? inner.extract(key, amount, simulate) : 0;
        }

        @Override
        public void forEach(ObjLongConsumer<ItemKey> consumer) {
            if (access != Access.INSERT_ONLY) {
                inner.forEach(consumer);
            }
        }

        @Override
        public long getCount(ItemKey key) {
            return access != Access.INSERT_ONLY ? inner.getCount(key) : 0;
        }

        @Override
        public boolean isPreferredFor(ItemKey key) {
            // A storage bus with an allow-list is the preferred home for the items it lists.
            return passes(key) && (!filterIsEmpty() && !denyList || inner.isPreferredFor(key));
        }

        @Override
        public int priority() {
            return priority;
        }
    }
}
