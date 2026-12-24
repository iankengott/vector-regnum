package vectorregnum.neoforge.progression;

import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.MapDecoder;
import com.mojang.serialization.MapLike;
import java.lang.ref.WeakReference;
import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.stream.Stream;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.ByteTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.GameType;
import vectorregnum.neoforge.progression.CarriedManaStockCodec.Provision;
import vectorregnum.neoforge.progression.CarriedManaStockCodec.Row;
import vectorregnum.neoforge.progression.CarriedManaWorldFixture.LinkedRole;

/**
 * Uncalled private witness preflight. An item marker is an opaque reference,
 * not stock, a credential, or proof of a real fixture carrier role. Never
 * writes an item, inventory, backing row, world, packet, or event subscription.
 */
final class CarriedManaFixtureStackLease {
    static final String TOKEN_KEY="vector_regnum:carried_mana_trial";
    static final String VERSION_KEY="version";
    static final String ID_KEY="token";
    static final byte VERSION=1;
    private static final int INVENTORY_SLOTS=41; // 36 main, four armor, one offhand in the pinned server.
    private static final int OFFHAND_SLOT=INVENTORY_SLOTS-1;
    private static final int MAX_ISSUES=8;
    private static final UUID ZERO=new UUID(0,0);

    // Server lifetime, bounded tombstones only; never keeps a lease, inventory or player alive.
    private static final Map<MinecraftServer,Set<UUID>> ISSUED=Collections.synchronizedMap(new WeakHashMap<>());

    /** Read exactly the dedicated key with the safe decoder; no root copies or traversal of other custom data. */
    private static final MapDecoder<Optional<UUID>> TOKEN=new MapDecoder.Implementation<>() {
        @Override public <T> DataResult<Optional<UUID>> decode(DynamicOps<T> ops,MapLike<T> root) {
            var raw=root.get(TOKEN_KEY);
            if (raw==null) return DataResult.success(Optional.empty());
            if (!(raw instanceof CompoundTag tag) || tag.size()!=2
                    || !(tag.get(VERSION_KEY) instanceof ByteTag version) || version.getAsByte()!=VERSION
                    || !(tag.get(ID_KEY) instanceof IntArrayTag id) || id.size()!=4)
                return DataResult.error(()->"Invalid private carrier marker");
            var token=tag.getUUID(ID_KEY);
            return token.equals(ZERO) ? DataResult.error(()->"Invalid private carrier marker")
                    : DataResult.success(Optional.of(token));
        }

        @Override public <T> Stream<T> keys(DynamicOps<T> ops) {
            return Stream.of(ops.createString(TOKEN_KEY));
        }
    };

    private final WeakReference<ServerPlayer> owner;
    private final WeakReference<ServerLevel> level;
    private final WeakReference<ServerGamePacketListenerImpl> connection;
    private final WeakReference<Inventory> inventory;
    private final WeakReference<ItemStack> stack;
    private final WeakReference<CustomData> markerComponent;
    private final Provision provision;
    private final Row row;
    private final CarriedManaTrialSavedData backing;
    private final int slot, inventoryRevision;
    private LinkedRole linked;
    private boolean retired;

    private CarriedManaFixtureStackLease(ServerPlayer actor,Provision expected,CarriedManaTrialSavedData backing,
            Row exactRow,ItemStack exactStack,CustomData markerComponent,int slot) {
        owner=new WeakReference<>(actor);
        level=new WeakReference<>(actor.serverLevel());
        connection=new WeakReference<>(actor.connection);
        inventory=new WeakReference<>(actor.getInventory());
        stack=new WeakReference<>(exactStack);
        this.markerComponent=new WeakReference<>(markerComponent);
        provision=expected;
        row=exactRow;
        this.backing=backing;
        this.slot=slot;
        inventoryRevision=actor.getInventory().getTimesChanged();
    }

    /**
     * The trusted fixture must independently provide the exact original
     * physical stack and current backing row; neither can be adopted from
     * the held marker or a caller-created value-equal row.
     */
    static Optional<CarriedManaFixtureStackLease> bind(ServerPlayer actor,Provision expected,
            CarriedManaTrialSavedData backing,Row exactCurrent,ItemStack trustedExactProvisionedStack) {
        if (!live(actor) || expected==null || backing==null || exactCurrent==null
                || exactCurrent.provision()!=expected || trustedExactProvisionedStack==null
                || !expected.owner().equals(actor.getUUID())
                || !expected.dimension().equals(actor.serverLevel().dimension().location().toString()))
            return Optional.empty();
        var server=actor.serverLevel().getServer();
        var issued=ISSUED.get(server);
        if (issued!=null && (issued.size()>=MAX_ISSUES || issued.contains(expected.token()))) return Optional.empty();
        var inv=actor.getInventory();
        int selected=inv.selected;
        if (selected<0 || selected>=Inventory.getSelectionSize() || inv.getContainerSize()!=INVENTORY_SLOTS
                || actor.containerMenu!=actor.inventoryMenu || !actor.inventoryMenu.getCarried().isEmpty()
                || actor.getMainHandItem()!=trustedExactProvisionedStack || inv.getItem(selected)!=trustedExactProvisionedStack
                || trustedExactProvisionedStack.isEmpty() || trustedExactProvisionedStack.getCount()!=1)
            return Optional.empty();
        var marker=trustedExactProvisionedStack.get(DataComponents.CUSTOM_DATA);
        if (marker==null) return Optional.empty();
        synchronized (backing) {
            if (!backing.authorizes(exactCurrent)) return Optional.empty();
            var lease=new CarriedManaFixtureStackLease(actor,expected,backing,exactCurrent,
                    trustedExactProvisionedStack,marker,selected);
            if (!lease.matches(actor)) return Optional.empty();
            ISSUED.computeIfAbsent(server,ignored->new HashSet<>()).add(expected.token());
            return Optional.of(lease);
        }
    }

    /**
     * Single attach to the existing fixture's privately minted role. This
     * does not assign, accept from a caller, or advance any stock row.
     */
    boolean attachRole(ServerPlayer actor,LinkedRole exactRole) {
        if (actor==null || actor!=owner.get() || exactRole==null || retired
                || !actor.serverLevel().getServer().isSameThread()) return false;
        synchronized (backing) {
            if (linked!=null || !exactRole.beginsAt(actor,this,backing,provision,row) || !matches(actor)) return false;
            linked=exactRole;
            return true;
        }
    }

    /** A known owner mismatch closes permanently; a foreign caller cannot revoke or observe this lease. */
    boolean currentFor(ServerPlayer actor) {
        if (actor==null || actor!=owner.get() || retired || !actor.serverLevel().getServer().isSameThread())
            return false;
        synchronized (backing) {
            if (matches(actor)) return true;
            retire();
            return false;
        }
    }

    boolean close(ServerPlayer actor) {
        if (actor==null || actor!=owner.get() || retired || !actor.serverLevel().getServer().isSameThread())
            return false;
        retire();
        return true;
    }

    private void retire() {
        backing.retire();
        retired=true;
    }

    private boolean matches(ServerPlayer actor) {
        var expected=linked==null ? row : linked.expectedRow(this,backing);
        if (!live(actor) || actor.serverLevel()!=level.get() || actor.connection!=connection.get()
                || !actor.getUUID().equals(provision.owner()) || expected==null || !backing.authorizes(expected)
                || actor.containerMenu!=actor.inventoryMenu || !actor.inventoryMenu.getCarried().isEmpty())
            return false;
        var inv=inventory.get();
        var held=stack.get();
        var originalMarker=markerComponent.get();
        if (inv==null || held==null || originalMarker==null || actor.getInventory()!=inv || inv.getTimesChanged()!=inventoryRevision
                || slot<0 || slot>=Inventory.getSelectionSize() || inv.selected!=slot
                || inv.getContainerSize()!=INVENTORY_SLOTS || inv.getItem(OFFHAND_SLOT)!=actor.getOffhandItem()
                || inv.getItem(slot)!=held || actor.getMainHandItem()!=held || held.isEmpty() || held.getCount()!=1
                || held.get(DataComponents.CUSTOM_DATA)!=originalMarker) return false;

        // The numeric stock ledger is never read from this item or any scanned item.
        for (int i=0;i<INVENTORY_SLOTS;i++) {
            var item=inv.getItem(i);
            var marker=item.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY);
            if (!marker.contains(TOKEN_KEY)) {
                if (i==slot) return false;
                continue;
            }
            var decoded=marker.read(TOKEN).result();
            if (decoded.isEmpty() || decoded.orElseThrow().isEmpty()) return false;
            boolean sameToken=provision.token().equals(decoded.orElseThrow().orElseThrow());
            if (sameToken!=(i==slot)) return false;
        }
        return true;
    }

    private static boolean live(ServerPlayer actor) {
        if (actor==null || actor.connection==null) return false;
        var server=actor.serverLevel().getServer();
        return server.isSameThread() && server.getPlayerList().getPlayer(actor.getUUID())==actor
                && actor.connection.getConnection().isConnected() && !actor.hasDisconnected()
                && !actor.isRemoved() && actor.isAlive() && !actor.isSpectator() && !actor.hasPermissions(2)
                && actor.gameMode.getGameModeForPlayer()==GameType.SURVIVAL;
    }
}
