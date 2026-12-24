package vectorregnum.neoforge.progression;

import static vectorregnum.neoforge.progression.CarriedManaFixtureStackLease.ID_KEY;
import static vectorregnum.neoforge.progression.CarriedManaFixtureStackLease.TOKEN_KEY;
import static vectorregnum.neoforge.progression.CarriedManaFixtureStackLease.VERSION;
import static vectorregnum.neoforge.progression.CarriedManaFixtureStackLease.VERSION_KEY;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.neoforge.CastingResourceService;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.NeoForgeVmService;
import vectorregnum.neoforge.VectorRegnumMod;
import vectorregnum.neoforge.progression.CarriedManaStockCodec.Cell;
import vectorregnum.neoforge.progression.CarriedManaStockCodec.Provision;
import vectorregnum.neoforge.progression.CarriedManaStockCodec.Row;

/** Detached identity proof for a private fixture feather, not an actual mana item or transfer. */
@EventBusSubscriber(modid = VectorRegnumMod.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
@PrefixGameTestTemplate(false)
public final class CarriedManaFixtureStackLeaseGameTests {
    private static final String TRIAL_NAMESPACE = "vector_regnum_carrier_token_trial";
    private static final long ISSUED_Q = 640;

    @SubscribeEvent
    public static void registerDedicatedTrial(RegisterGameTestsEvent event) {
        if (TRIAL_NAMESPACE.equals(System.getProperty("neoforge.enabledGameTestNamespaces")))
            event.register(CarriedManaFixtureStackLeaseGameTests.class);
    }

    @GameTest(templateNamespace = TRIAL_NAMESPACE, template = "empty", timeoutTicks = 40,
            batch = "finite_carrier_private_stack_lease_isolated")
    public static void exactFixtureStackLeaseRejectsAliasesAndPhysicalCustodyChanges(GameTestHelper test) {
        try (var scene = new Scene(test)) {
            scene.setup();
            scene.withFixture(proof -> {
                var inv = scene.owner.getInventory();
                inv.setItem(scene.offhand, proof.stack().copy());
                test.assertTrue(!scene.bindAllowed(proof, proof.stack()), "offhand duplicate denies bind");
                inv.setItem(scene.offhand, ItemStack.EMPTY);
                var lease = scene.bind(proof);
                inv.setItem(scene.pack, proof.stack().copy());
                test.assertTrue(!lease.currentFor(scene.owner), "backpack duplicate denies the exact live token");
                inv.setItem(scene.pack, ItemStack.EMPTY);
                scene.assertRetired(proof, lease);
            });
            scene.withFixture(proof -> {
                var inv = scene.owner.getInventory();
                inv.setItem(scene.alternate, new ItemStack(Items.FEATHER));
                var lease = scene.bind(proof);
                inv.selected = scene.alternate;
                test.assertTrue(inv.getItem(scene.original) == proof.stack() && !lease.currentFor(scene.owner),
                        "a real selected-slot change refuses even when original remains in its own old slot");
                inv.selected = scene.original;
                scene.assertRetired(proof, lease);
            });
            scene.withFixture(proof -> {
                var lease = scene.bind(proof);
                var lookalike = proof.stack().copy();
                test.assertTrue(proof.stack() != lookalike && ItemStack.matches(proof.stack(), lookalike),
                        "the replacement is a value-identical replica, not the original physical object");
                scene.owner.getInventory().setItem(scene.original, lookalike);
                test.assertTrue(!lease.currentFor(scene.owner), "same-looking selected replica cannot continue");
                scene.owner.getInventory().setItem(scene.original, proof.stack());
                scene.assertRetired(proof, lease);
            });
            scene.withFixture(proof -> {
                proof.stack().setCount(proof.stack().getMaxStackSize());
                test.assertTrue(proof.stack().getCount() > 1 && !scene.bindAllowed(proof, proof.stack()),
                        "full vanilla stack cannot be bound as a count-one fixture token");
                proof.stack().setCount(1);
                var lease = scene.bind(proof);
                proof.stack().setCount(proof.stack().getMaxStackSize());
                test.assertTrue(!lease.currentFor(scene.owner), "in-place count growth on the actual object denies");
                proof.stack().setCount(1);
                scene.assertRetired(proof, lease);
            });
            scene.withFixture(scene::dropAndTransfer);
            scene.withFixture(proof -> {
                var lease = scene.bind(proof);
                test.assertTrue(lease.close(scene.owner), "explicit close belongs to the current exact connected owner");
                scene.assertRetired(proof, lease);
            });
            scene.assertUnchanged();
            test.succeed();
        }
    }

    private record Connected(ServerPlayer actor, EmbeddedChannel link, int selected, List<ItemStack> before) {}
    private record Proof(Provision expected, CarriedManaTrialSavedData backing, Row opening, ItemStack stack) {}

    private record Purse(double available, double capacity, double held, double ritual, int active, boolean hasSpell) {
        static Purse read(ServerPlayer actor) {
            var id = actor.getUUID();
            return new Purse(ManaData.available(actor), ManaData.capacity(actor), CastingResourceService.reservedMana(id),
                    CastingResourceService.reservedRitualMana(actor), CastingResourceService.activeCount(id),
                    NeoForgeVmService.hasActiveSpell(id));
        }
    }

    private static final class Scene implements AutoCloseable {
        final GameTestHelper test;
        final ServerLevel world;
        final List<Connected> logins = new ArrayList<>();
        final BlockPos a, b;
        ServerPlayer owner, guest;
        Purse ownerPurse, guestPurse;
        int original, alternate, pack, offhand;
        ItemEntity dropped;
        int guestPickupSlot = -1;

        Scene(GameTestHelper test) {
            this.test = test;
            world = test.getLevel();
            var pt = test.absolutePos(new BlockPos(2, 3, 2));
            int x = (pt.getX() & ~15) + 8;
            int z = (pt.getZ() & ~15) + 8;
            BlockPos available = null;
            for (int y = 0; y < 5; y++) {
                var site = new BlockPos(x, pt.getY() + 2 + 6 * y, z);
                if (loadedAir(site)) {
                    available = site;
                    break;
                }
            }
            if (available == null) throw new IllegalStateException("No owned fixture air pad already loaded");
            a = available;
            b = a.south();
        }

        private boolean loadedAir(BlockPos pad) {
            for (int x = -1; x <= 1; x++) for (int y = 0; y <= 2; y++) for (int z = -1; z <= 2; z++) {
                var p = pad.offset(x, y, z);
                if (world.isOutsideBuildHeight(p) || !world.getWorldBorder().isWithinBounds(p)) return false;
                var chunk = world.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4);
                if (chunk == null) return false;
                var s = chunk.getBlockState(p);
                if (!s.isAir() || !s.getFluidState().isEmpty() || chunk.getBlockEntities().containsKey(p)) return false;
            }
            return true;
        }

        void setup() {
            owner = login(a);
            guest = login(b);
            var inv = owner.getInventory();
            original = emptySlot(inv, 0, Inventory.getSelectionSize(), -1);
            alternate = emptySlot(inv, 0, Inventory.getSelectionSize(), original);
            pack = emptySlot(inv, Inventory.getSelectionSize(), Inventory.INVENTORY_SIZE, -1);
            offhand = inv.getContainerSize() - 1;
            test.assertTrue(inv.getItem(offhand).isEmpty() && owner.getOffhandItem().isEmpty(),
                    "all fixture slots start empty, including exact offhand");
            ownerPurse = Purse.read(owner);
            guestPurse = Purse.read(guest);
        }

        private int emptySlot(Inventory inv, int from, int until, int except) {
            for (int i = from; i < until; i++) if (i != except && inv.getItem(i).isEmpty()) return i;
            throw new IllegalStateException("No empty fixture inventory slot in requested section");
        }

        private ServerPlayer login(BlockPos start) {
            UUID id = UUID.randomUUID();
            var cookie = CommonListenerCookie.createInitial(new GameProfile(id, "tok" + id.toString().substring(0, 8)), false);
            var connection = new Connection(PacketFlow.SERVERBOUND);
            var channel = new EmbeddedChannel(connection);
            var actor = new ServerPlayer(world.getServer(), world, cookie.gameProfile(), cookie.clientInformation());
            try {
                world.getServer().getPlayerList().placeNewPlayer(connection, actor, cookie);
                var inventory = actor.getInventory();
                var snapshot = new ArrayList<ItemStack>(inventory.getContainerSize());
                for (int i = 0; i < inventory.getContainerSize(); i++) snapshot.add(inventory.getItem(i).copy());
                logins.add(new Connected(actor, channel, inventory.selected, List.copyOf(snapshot)));
            } catch (RuntimeException | Error failure) {
                if (world.getServer().getPlayerList().getPlayer(id) == actor) world.getServer().getPlayerList().remove(actor);
                channel.finishAndReleaseAll();
                throw failure;
            }
            actor.setGameMode(GameType.SURVIVAL);
            actor.setNoGravity(true);
            Vec3 feet = Vec3.atBottomCenterOf(start);
            actor.setPos(feet);
            actor.connection.teleport(feet.x, feet.y, feet.z, actor.getYRot(), actor.getXRot());
            test.assertTrue(connection.isConnected() && world.getServer().getPlayerList().getPlayer(id) == actor
                            && actor.gameMode.getGameModeForPlayer() == GameType.SURVIVAL && !actor.hasPermissions(2),
                    "two actual connected nonoperators in Survival; no external authentication claim");
            return actor;
        }

        void withFixture(Consumer<Proof> checks) {
            assertUnchanged();
            var inv = owner.getInventory();
            var p = new Provision(owner.getUUID(), UUID.randomUUID(), UUID.randomUUID(),
                    world.dimension().location().toString(), cell(a), cell(b), 1024, 1024, 1024, 0, 0, 0, ISSUED_Q);
            var ledger = CarriedManaTrialSavedData.initialFixture(p).orElseThrow();
            var row = ledger.current().orElseThrow();
            var marker = new CompoundTag();
            marker.putByte(VERSION_KEY, VERSION);
            marker.putUUID(ID_KEY, p.token());
            var outer = new CompoundTag();
            outer.put(TOKEN_KEY, marker);
            var stack = new ItemStack(Items.FEATHER);
            stack.set(DataComponents.CUSTOM_DATA, CustomData.of(outer));
            var proof = new Proof(p, ledger, row, stack);
            inv.setItem(original, stack);
            inv.selected = original;
            try {
                checks.accept(proof);
                test.assertTrue(ledger.current().orElseThrow() == row && !ledger.isDirty()
                                && row.revision() == 0 && row.carrierQ() == 0 && row.firstQ() == ISSUED_Q && row.secondQ() == 0,
                        "a physical marker never adopts or credits any backing row");
            } finally {
                inv.setItem(original, ItemStack.EMPTY);
                inv.setItem(alternate, ItemStack.EMPTY);
                inv.setItem(pack, ItemStack.EMPTY);
                inv.setItem(offhand, ItemStack.EMPTY);
                inv.selected = logins.getFirst().selected();
                if (guestPickupSlot >= 0) {
                    guest.getInventory().setItem(guestPickupSlot, ItemStack.EMPTY);
                    guestPickupSlot = -1;
                }
                guest.getInventory().selected = logins.getLast().selected();
                if (dropped != null && !dropped.isRemoved()) dropped.discard();
                dropped = null;
            }
            assertUnchanged();
        }

        private static Cell cell(BlockPos p) { return new Cell(p.getX(), p.getY(), p.getZ()); }

        boolean bindAllowed(Proof proof, ItemStack physical) {
            var mistake = CarriedManaFixtureStackLease.bind(owner, proof.expected(), proof.backing(), proof.opening(), physical);
            mistake.ifPresent(lease -> lease.close(owner));
            return mistake.isPresent();
        }

        CarriedManaFixtureStackLease bind(Proof proof) {
            var before = proof.stack().copy();
            var lease = CarriedManaFixtureStackLease.bind(owner, proof.expected(), proof.backing(),
                    proof.opening(), proof.stack()).orElseThrow();
            test.assertTrue(owner.getMainHandItem() == proof.stack() && ItemStack.matches(before, proof.stack())
                            && lease.currentFor(owner),
                    "original exact selected physical count-one item binds without inventory or stack changes");
            return lease;
        }

        void assertRetired(Proof p, CarriedManaFixtureStackLease lease) {
            test.assertTrue(!lease.currentFor(owner) && !bindAllowed(p, owner.getMainHandItem())
                            && !p.backing().authorizes(p.opening()),
                    "returning to the original inventory cannot revive or reissue a retired witness token");
        }

        void dropAndTransfer(Proof p) {
            var lease = bind(p);
            test.assertTrue(!lease.currentFor(guest) && !lease.close(guest) && lease.currentFor(owner),
                    "foreign current connection cannot observe or retire the owner's active lease");
            var before = p.stack().copy();
            var removed = owner.getInventory().removeItemNoUpdate(original);
            test.assertTrue(removed == p.stack() && loadedAir(a), "remove only exact chosen token in available scene");
            dropped = owner.drop(removed, false, false);
            test.assertTrue(dropped != null && dropped.isAlive() && world.getEntity(dropped.getUUID()) == dropped
                            && ItemStack.matches(dropped.getItem(), before) && owner.getMainHandItem().isEmpty()
                            && !lease.currentFor(owner),
                    "actual world ItemEntity exists with fixture marker; dropping retires the old lease");

            var foreignInv = guest.getInventory();
            int receiverSlot = emptySlot(foreignInv, 0, Inventory.getSelectionSize(), -1);
            foreignInv.selected = receiverSlot;
            dropped.setTarget(guest.getUUID());
            dropped.setNoPickUpDelay();
            dropped.setPos(guest.getX(), guest.getY(), guest.getZ());
            dropped.playerTouch(guest);
            // Vanilla pickup can choose a slot; locate the exact test token and
            // prove it did not consume or overwrite any pre-existing stack.
            for (int i = 0; i < foreignInv.getContainerSize(); i++) {
                if (ItemStack.matches(before, foreignInv.getItem(i))) guestPickupSlot = i;
            }
            test.assertTrue(guestPickupSlot >= 0 && dropped.isRemoved()
                            && logins.getLast().before().get(guestPickupSlot).isEmpty(),
                    "foreign player actually picked up that singular disposable world item");
            test.assertTrue(guestPickupSlot < Inventory.getSelectionSize(), "actual pickup put item in a selectable hotbar slot");
            foreignInv.selected = guestPickupSlot;
            test.assertTrue(ItemStack.matches(before, guest.getMainHandItem()) && !lease.currentFor(guest)
                            && CarriedManaFixtureStackLease.bind(guest, p.expected(), p.backing(), p.opening(),
                                    guest.getMainHandItem()).isEmpty(),
                    "actual foreign possession of the same fixture token does not transfer private authority");
            assertRetired(p, lease);
        }

        void assertUnchanged() {
            for (var login : logins) {
                var inv = login.actor().getInventory();
                test.assertTrue(inv.selected == login.selected(), "selected slot restored");
                for (int i = 0; i < login.before().size(); i++)
                    test.assertTrue(ItemStack.matches(login.before().get(i), inv.getItem(i)),
                            "all inventory stacks and metadata restored, slot " + i);
            }
            test.assertTrue(ownerPurse.equals(Purse.read(owner)) && guestPurse.equals(Purse.read(guest)),
                    "no actual purse, capacity, spell or escrow changed");
        }

        @Override public void close() {
            if (dropped != null && !dropped.isRemoved()) dropped.discard();
            for (var login : logins.reversed()) {
                if (world.getServer().getPlayerList().getPlayer(login.actor().getUUID()) == login.actor())
                    world.getServer().getPlayerList().remove(login.actor());
                login.link().finishAndReleaseAll();
            }
        }
    }
}
