package vectorregnum.neoforge.progression;

import static vectorregnum.neoforge.progression.CarriedManaFixtureStackLease.ID_KEY;
import static vectorregnum.neoforge.progression.CarriedManaFixtureStackLease.TOKEN_KEY;
import static vectorregnum.neoforge.progression.CarriedManaFixtureStackLease.VERSION;
import static vectorregnum.neoforge.progression.CarriedManaFixtureStackLease.VERSION_KEY;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.MoverType;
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
import vectorregnum.core.physics.CarrierManaExchange.Boundary;
import vectorregnum.core.physics.CarrierManaExchange.DirectionPolicy;
import vectorregnum.core.physics.LocalManaExchange;
import vectorregnum.neoforge.CastingResourceService;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.NeoForgeVmService;
import vectorregnum.neoforge.VectorRegnumMod;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;
import vectorregnum.neoforge.progression.CarriedManaStockCodec.Cell;
import vectorregnum.neoforge.progression.CarriedManaStockCodec.Provision;
import vectorregnum.neoforge.progression.CarriedManaStockCodec.Row;

/** An inert fixture feather gates a private finite ledger; it is not a gameplay mana item. */
@EventBusSubscriber(modid = VectorRegnumMod.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
@PrefixGameTestTemplate(false)
public final class CarriedManaLinkedWorldGameTests {
    private static final String TRIAL_NAMESPACE = "vector_regnum_carrier_linked_trial";
    private static final long ISSUED_Q = 4608;
    private static final int MOBILITY = LocalManaExchange.AMBIENT_MOBILITY_Q8;
    private static final Boundary DRAW = new Boundary(MOBILITY, 512, DirectionPolicy.REVERSIBLE);
    private static final Boundary RELEASE = new Boundary(MOBILITY, 512, DirectionPolicy.RELEASE_ONLY);

    @SubscribeEvent
    public static void registerDedicatedTrial(RegisterGameTestsEvent event) {
        if (TRIAL_NAMESPACE.equals(System.getProperty("neoforge.enabledGameTestNamespaces")))
            event.register(CarriedManaLinkedWorldGameTests.class);
    }

    @GameTest(templateNamespace = TRIAL_NAMESPACE, template = "empty", timeoutTicks = 40,
            batch = "finite_carrier_linked_contacts_isolated")
    public static void heldFixtureTokenFollowsCommittedRowsButDropDoesNotMovePriorStock(GameTestHelper test) {
        String phase = System.getenv("VR_CARRIER_CHECKPOINT");
        if (phase != null && !phase.equals("write")) {
            verifySuspended(test, phase);
            return;
        }
        var scene = new Scene(test);
        scene.guard(() -> {
            scene.setup();
            var opening = scene.link();
            long tick = scene.world.getGameTime();
            var draw = scene.fixture.advance(scene.owner(), opening, DRAW).orElseThrow();
            test.assertTrue(draw.tick() == tick && draw.contactIndex() == 0 && draw.installedRevision() == 1
                            && draw.signedCarrierToCellQuanta() == -384,
                    "observed intake at real first contact debits the finite cell by 384 quanta");
            var charged = scene.committed(1, 384, 4224, 0);

            scene.at(1, () -> {
                // Passive relaxation evaluates exactly one air face without
                // touching the still-present carried token or its carried stock.
                var flow = scene.fixture.relax(scene.owner(), charged).orElseThrow();
                test.assertTrue(flow.tick() == tick + 1 && flow.installedRevision() == 2
                                && flow.signedFirstToSecondQuanta() == 352 && scene.owner().blockPosition().equals(scene.first),
                        "stationary sealed holder; actual first-to-second ambient redistribution is 352 quanta");
                var redistributed = scene.committed(2, 384, 3872, 352);
                scene.at(1, () -> {
                    scene.walkSecond();
                    var release = scene.fixture.advance(scene.owner(), redistributed, RELEASE).orElseThrow();
                    test.assertTrue(release.tick() == tick + 2 && release.contactIndex() == 1
                                    && release.installedRevision() == 3 && release.signedCarrierToCellQuanta() == 2,
                            "only real movement changes the contact and delivers the measured two quanta");
                    var settled = scene.committed(3, 382, 3872, 354);
                    byte[] previousRecord = scene.bytes();
                    scene.backing.setDirty(false); // In-memory observation of refusal, not a game save.
                    scene.at(1, () -> {
                        test.assertTrue(scene.world.getGameTime() == tick + 3
                                        && scene.fixture.read(scene.owner()).orElseThrow() == settled
                                        && scene.owner().blockPosition().equals(scene.second)
                                        && (settled.carrierQ() - settled.secondQ()) * MOBILITY / (12 * MOBILITY) == 2,
                                "otherwise eligible new tick and a real remaining release gradient");
                        scene.dropForGuest();
                        test.assertTrue(scene.fixture.advance(scene.guest(), settled, RELEASE).isEmpty()
                                        && scene.fixture.advance(scene.owner(), settled, RELEASE).isEmpty()
                                        && scene.fixture.read(scene.owner()).isEmpty()
                                        && scene.fixture.read(scene.guest()).isEmpty()
                                        && !scene.lease.currentFor(scene.guest()) && !scene.lease.currentFor(scene.owner()),
                                "actual foreign pickup cannot carry the linked authority or let old owner continue");
                        scene.intactAfterDenial(settled, previousRecord);
                        scene.at(1, () -> {
                            scene.owner().getInventory().setItem(scene.ownerSlot, scene.tokenCopy.copy());
                            test.assertTrue(scene.world.getGameTime() == tick + 4
                                            && ItemStack.matches(scene.tokenCopy, scene.owner().getMainHandItem())
                                            && !scene.lease.currentFor(scene.owner())
                                            && scene.fixture.advance(scene.owner(), settled, RELEASE).isEmpty()
                                            && scene.fixture.read(scene.owner()).isEmpty(),
                                    "later selected lookalike on a fresh tick cannot revive the linked role");
                            scene.intactAfterDenial(settled, previousRecord);
                            scene.close();
                            scene.assertOriginalInventories();
                            if ("write".equals(phase)) checkpoint(scene);
                            test.succeed();
                        });
                    });
                });
            });
        });
    }

    // Exclusive to the opt-in GameTest namespace. The first JVM reports the
    // independently provisioned identities and sites to the test runner. The
    // next JVM receives them from the runner, never from the saved stock row.
    private static void checkpoint(Scene scene) {
        var p = scene.provision;
        var storage = scene.world.getDataStorage();
        String key = "vector_regnum_trial_" + p.bootstrap();
        scene.test.assertTrue(storage.get(CarriedManaTrialSavedData.factory(p), key) == null,
                "unique checkpoint key must not replace an existing row");
        storage.set(key, scene.backing);
        scene.backing.setDirty();
        storage.save();
        VectorRegnumMod.LOGGER.info("CARRIER_PROVISION={},{},{},{},{},{},{},{},{}",
                p.owner(), p.token(), p.bootstrap(), p.first().x(), p.first().y(), p.first().z(),
                p.second().x(), p.second().y(), p.second().z());
    }

    private static void verifySuspended(GameTestHelper test, String receipt) {
        test.assertTrue(receipt.length() <= 192, "bounded carrier receipt");
        String[] fields = receipt.split(",", -1);
        test.assertTrue(fields.length == 9, "expected three identities and two positions");
        var world = test.getLevel();
        var p = new Provision(UUID.fromString(fields[0]), UUID.fromString(fields[1]), UUID.fromString(fields[2]),
                world.dimension().location().toString(), receiptCell(fields, 3), receiptCell(fields, 6),
                8192, 8192, 8192, 0, 0, 0, ISSUED_Q);
        var storage = world.getDataStorage();
        String key = "vector_regnum_trial_" + p.bootstrap();
        var data = storage.get(CarriedManaTrialSavedData.factory(p), key);
        test.assertTrue(data != null, "the previous process saved the complete stock row");
        var row = data.current().orElseThrow();
        test.assertValueEqual(row, new Row(p, 3, 382, 3872, 354), "exact third revision after server restart");
        test.assertTrue(!data.authorizes(row) && !data.replaceExact(row, new Row(p, 4, 380, 3872, 356))
                        && data.current().orElseThrow() == row && !data.isDirty(),
                "restored stock is suspended even with the exact prior and a conserved successor");
        VectorRegnumMod.LOGGER.info("CARRIER_SUSPENDED={} revision=3 quanta={}", p.bootstrap(), ISSUED_Q);
        test.succeed();
    }

    private static Cell receiptCell(String[] fields, int start) {
        return new Cell(Integer.parseInt(fields[start]), Integer.parseInt(fields[start + 1]),
                Integer.parseInt(fields[start + 2]));
    }

    private record Connected(ServerPlayer actor, EmbeddedChannel connection, int selection, List<ItemStack> inventory) {}

    private record Purse(double amount, double capacity, double reserve, double ritual, int active, boolean spell) {
        static Purse snapshot(ServerPlayer p) {
            var id = p.getUUID();
            return new Purse(ManaData.available(p), ManaData.capacity(p), CastingResourceService.reservedMana(id),
                    CastingResourceService.reservedRitualMana(p), CastingResourceService.activeCount(id),
                    NeoForgeVmService.hasActiveSpell(id));
        }
    }

    private static final class Scene implements AutoCloseable {
        final GameTestHelper test;
        final ServerLevel world;
        final BlockPos first, second;
        Connected carrier, recipient;
        Purse carrierPurse, recipientPurse;
        int ownerSlot = -1, recipientSlot = -1, inventoryEpoch;
        ItemStack token, tokenCopy;
        CustomData marker;
        ItemEntity dropped;
        Provision provision;
        CarriedManaTrialSavedData backing;
        CarriedManaFixtureStackLease lease;
        CarriedManaWorldFixture fixture;
        boolean closed;

        Scene(GameTestHelper test) {
            this.test = test;
            world = test.getLevel();
            var origin = test.absolutePos(new BlockPos(2, 3, 2));
            int x = (origin.getX() & ~15) + 8, z = (origin.getZ() & ~15) + 7;
            BlockPos candidate = null;
            for (int band = 0; band < 5; band++) {
                var site = new BlockPos(x, origin.getY() + 2 + 7 * band, z);
                if (padLoaded(site)) {
                    candidate = site;
                    break;
                }
            }
            if (candidate == null) throw new IllegalStateException("No bounded loaded dry-air contact pair");
            first = candidate;
            second = first.south();
        }

        boolean padLoaded(BlockPos at) {
            for (int x = -1; x <= 2; x++) for (int y = 0; y <= 2; y++) for (int z = -1; z <= 2; z++) {
                var p = at.offset(x, y, z);
                if (world.isOutsideBuildHeight(p) || !world.getWorldBorder().isWithinBounds(p)) return false;
                var chunk = world.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4);
                if (chunk == null) return false;
                var state = chunk.getBlockState(p);
                if (!state.isAir() || !state.getFluidState().isEmpty() || chunk.getBlockEntities().containsKey(p)) return false;
            }
            return true;
        }

        ServerPlayer owner() { return carrier.actor(); }
        ServerPlayer guest() { return recipient.actor(); }

        void setup() {
            carrier = login(first);
            recipient = login(second.east());
            carrierPurse = Purse.snapshot(owner());
            recipientPurse = Purse.snapshot(guest());
            test.assertTrue(padLoaded(first) && SpellSecurityPolicy.canModifyBlock(owner(), first, world.getBlockState(first))
                            && SpellSecurityPolicy.canModifyBlock(owner(), second, world.getBlockState(second))
                            && !carrierPurse.spell() && carrierPurse.active() == 0,
                    "actual eligible loaded contacts and no live spell");
        }

        Row link() {
            var inv = owner().getInventory();
            ownerSlot = emptyHotbar(inv);
            inv.selected = ownerSlot;
            provision = new Provision(owner().getUUID(), UUID.randomUUID(), UUID.randomUUID(),
                    world.dimension().location().toString(), cell(first), cell(second),
                    8192, 8192, 8192, 0, 0, 0, ISSUED_Q);
            backing = CarriedManaTrialSavedData.initialFixture(provision).orElseThrow();
            var row = backing.current().orElseThrow();
            var contents = new CompoundTag();
            contents.putByte(VERSION_KEY, VERSION);
            contents.putUUID(ID_KEY, provision.token());
            var root = new CompoundTag();
            root.put(TOKEN_KEY, contents);
            marker = CustomData.of(root);
            token = new ItemStack(Items.FEATHER);
            token.set(DataComponents.CUSTOM_DATA, marker);
            tokenCopy = token.copy();
            inv.setItem(ownerSlot, token);
            inventoryEpoch = inv.getTimesChanged();
            // Attempt replay before the live issue reaches either uniqueness registry.
            var restored = CarriedManaTrialSavedData.restore(provision,
                    backing.save(new CompoundTag(), world.registryAccess())).orElseThrow();
            var replay = restored.current().orElseThrow();
            test.assertTrue(replay.equals(row) && !restored.isDirty()
                            && CarriedManaFixtureStackLease.bind(owner(), provision, restored, replay, token).isEmpty()
                            && CarriedManaWorldFixture.openBacked(owner(), provision, replay, restored).isEmpty(),
                    "a restored opening cannot claim the real token or open the two loaded contacts");
            lease = CarriedManaFixtureStackLease.bind(owner(), provision, backing, row, token).orElseThrow();
            test.assertTrue(lease.currentFor(owner()) && backing.current().orElseThrow() == row && !backing.isDirty(),
                    "exact item preflight alone neither installs nor dirties a private stock revision");
            fixture = CarriedManaWorldFixture.openLinked(owner(), provision, row, backing, lease).orElseThrow();
            return committed(0, 0, ISSUED_Q, 0);
        }

        private static Cell cell(BlockPos p) { return new Cell(p.getX(), p.getY(), p.getZ()); }

        Row committed(long n, long holder, long a, long b) {
            var latest = backing.current().orElseThrow();
            stocks(latest, n, holder, a, b);
            var inv = owner().getInventory();
            test.assertTrue(owner().getMainHandItem() == token && token.get(DataComponents.CUSTOM_DATA) == marker
                            && ItemStack.matches(tokenCopy, token) && inv.getTimesChanged() == inventoryEpoch
                            && inv.selected == ownerSlot && owner().inventoryMenu.getCarried().isEmpty()
                            && lease.currentFor(owner()) && fixture.read(owner()).orElseThrow() == latest
                            && fixture.read(guest()).isEmpty(),
                    "one unchanged exact held stack and inventory epoch attest the same current backing and fixture row");
            stocks(detached(bytes()), n, holder, a, b);
            assertPurses();
            return latest;
        }

        void stocks(Row row, long n, long holder, long a, long b) {
            test.assertTrue(row.provision().equals(provision) && row.revision() == n
                            && row.carrierQ() == holder && row.firstQ() == a && row.secondQ() == b
                            && row.carrierQ() + row.firstQ() + row.secondQ() == ISSUED_Q,
                    "complete private row: revision=" + row.revision() + " carrier=" + row.carrierQ()
                            + " first=" + row.firstQ() + " second=" + row.secondQ());
        }

        void intactAfterDenial(Row settled, byte[] saved) {
            test.assertTrue(!backing.authorizes(settled)
                            && !backing.replaceExact(settled, new Row(provision, 4, 380, 3872, 356))
                            && backing.current().orElseThrow() == settled && !backing.isDirty()
                            && Arrays.equals(saved, bytes()) && padLoaded(first),
                    "denial cannot change last exact private revision, complete numeric bytes, or dirty bit");
            stocks(detached(saved), 3, 382, 3872, 354);
            assertPurses();
        }

        void walkSecond() {
            var next = Vec3.atBottomCenterOf(second);
            var distance = next.subtract(owner().position());
            test.assertTrue(padLoaded(first) && distance.lengthSqr() == 1, "actual move stays in preflight loaded pad");
            owner().move(MoverType.SELF, distance);
            test.assertTrue(owner().position().distanceToSqr(next) < 1.0e-8
                            && owner().blockPosition().equals(second),
                    "collision-aware world movement reached the distinct adjacent contact");
            pin(owner());
        }

        void dropForGuest() {
            var source = owner().getInventory();
            var exact = source.removeItemNoUpdate(ownerSlot);
            test.assertTrue(exact == token && owner().getMainHandItem().isEmpty(), "drop takes only the intended exact stack");
            dropped = owner().drop(exact, false, false);
            test.assertTrue(dropped != null && dropped.isAlive() && world.getEntity(dropped.getUUID()) == dropped
                            && ItemStack.matches(tokenCopy, dropped.getItem()),
                    "actual disposable world item carries the unchanged opaque marker");
            var destination = guest().getInventory();
            destination.selected = emptyHotbar(destination);
            dropped.setTarget(guest().getUUID());
            dropped.setNoPickUpDelay();
            dropped.setPos(guest().getX(), guest().getY(), guest().getZ());
            dropped.playerTouch(guest());
            for (int i = 0; i < destination.getContainerSize(); i++) {
                if (recipient.inventory().get(i).isEmpty() && ItemStack.matches(tokenCopy, destination.getItem(i)))
                    recipientSlot = i;
            }
            test.assertTrue(dropped.isRemoved() && recipientSlot >= 0 && recipientSlot < Inventory.getSelectionSize(),
                    "linked authority did not move; vanilla pickup moved only the fixture feather");
            destination.selected = recipientSlot;
            test.assertTrue(ItemStack.matches(tokenCopy, guest().getMainHandItem()), "foreign holder genuinely selects the received item");
        }

        byte[] bytes() {
            var output = new ByteArrayOutputStream();
            try (var out = new DataOutputStream(output)) {
                NbtIo.write(backing.save(new CompoundTag(), world.registryAccess()), out);
            } catch (IOException e) {
                throw new IllegalStateException("in-memory record write", e);
            }
            return output.toByteArray();
        }

        Row detached(byte[] encoded) {
            try (var in = new DataInputStream(new ByteArrayInputStream(encoded))) {
                return CarriedManaTrialSavedData.restore(provision, NbtIo.read(in)).orElseThrow()
                        .current().orElseThrow();
            } catch (IOException e) {
                throw new IllegalStateException("in-memory record read", e);
            }
        }

        void assertPurses() {
            test.assertTrue(carrierPurse.equals(Purse.snapshot(owner())) && recipientPurse.equals(Purse.snapshot(guest())),
                    "neither live player's purse, capacity, escrow, nor spell state changed");
        }

        Connected login(BlockPos at) {
            var id = UUID.randomUUID();
            var cookie = CommonListenerCookie.createInitial(new GameProfile(id, "cl" + id.toString().substring(0, 8)), false);
            var connection = new Connection(PacketFlow.SERVERBOUND);
            var link = new EmbeddedChannel(connection);
            var actor = new ServerPlayer(world.getServer(), world, cookie.gameProfile(), cookie.clientInformation());
            try {
                world.getServer().getPlayerList().placeNewPlayer(connection, actor, cookie);
                actor.setGameMode(GameType.SURVIVAL);
                actor.setNoGravity(true);
                actor.setPos(Vec3.atBottomCenterOf(at));
                pin(actor);
                var inv = actor.getInventory();
                var baseline = new ArrayList<ItemStack>(inv.getContainerSize());
                for (int i = 0; i < inv.getContainerSize(); i++) baseline.add(inv.getItem(i).copy());
                test.assertTrue(connection.isConnected() && world.getServer().getPlayerList().getPlayer(id) == actor
                                && !actor.hasPermissions(2) && actor.gameMode.getGameModeForPlayer() == GameType.SURVIVAL,
                        "real connected survival nonoperator");
                return new Connected(actor, link, inv.selected, List.copyOf(baseline));
            } catch (RuntimeException | Error failure) {
                if (world.getServer().getPlayerList().getPlayer(id) == actor) world.getServer().getPlayerList().remove(actor);
                link.finishAndReleaseAll();
                throw failure;
            }
        }

        private static void pin(ServerPlayer player) {
            Vec3 feet = player.position();
            player.connection.teleport(feet.x, feet.y, feet.z, player.getYRot(), player.getXRot());
            player.setDeltaMovement(Vec3.ZERO);
            player.setKnownMovement(Vec3.ZERO);
        }

        private static int emptyHotbar(Inventory inv) {
            for (int i = 0; i < Inventory.getSelectionSize(); i++) if (inv.getItem(i).isEmpty()) return i;
            throw new IllegalStateException("No empty test hotbar slot");
        }

        void at(int delay, Runnable body) { test.runAfterDelay(delay, () -> guard(body)); }

        void guard(Runnable body) {
            try { body.run(); }
            catch (RuntimeException | Error failure) { close(); throw failure; }
        }

        void assertOriginalInventories() {
            for (var user : List.of(carrier, recipient)) {
                var inv = user.actor().getInventory();
                test.assertTrue(inv.selected == user.selection(), "restored selected slot");
                for (int i = 0; i < inv.getContainerSize(); i++)
                    test.assertTrue(ItemStack.matches(inv.getItem(i), user.inventory().get(i)),
                            "preserve every unrelated inventory slot; slot=" + i);
            }
        }

        @Override public void close() {
            if (closed) return;
            closed = true;
            if (fixture != null) fixture.close(owner());
            else if (lease != null) lease.close(owner());
            if (carrier != null && ownerSlot >= 0) clearToken(carrier, ownerSlot);
            if (recipient != null && recipientSlot >= 0) clearToken(recipient, recipientSlot);
            if (dropped != null && !dropped.isRemoved()) dropped.discard();
            disconnect(recipient);
            disconnect(carrier);
        }

        private void clearToken(Connected user, int slot) {
            var inv = user.actor().getInventory();
            if (ItemStack.matches(tokenCopy, inv.getItem(slot))) inv.setItem(slot, ItemStack.EMPTY);
        }

        private void disconnect(Connected user) {
            if (user == null) return;
            user.actor().getInventory().selected = user.selection();
            if (world.getServer().getPlayerList().getPlayer(user.actor().getUUID()) == user.actor())
                world.getServer().getPlayerList().remove(user.actor());
            user.connection().finishAndReleaseAll();
        }
    }
}
