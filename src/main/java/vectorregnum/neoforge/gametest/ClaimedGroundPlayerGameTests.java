package vectorregnum.neoforge.gametest;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.automation.AutomationRule;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.core.circle.SpellArtifact;
import vectorregnum.core.circle.SpellArtifactPersistence;
import vectorregnum.core.physics.Energy;
import vectorregnum.neoforge.CastingResourceService;
import vectorregnum.neoforge.CircleAuthoringService;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.NeoForgeVmService;
import vectorregnum.neoforge.PlayerAttachmentContent;
import vectorregnum.neoforge.SpellMediaContent;
import vectorregnum.neoforge.SpellTabletBlockEntity;
import vectorregnum.neoforge.ThermalStorage;
import vectorregnum.neoforge.automation.AutomationContent;
import vectorregnum.neoforge.automation.AutomationRelayBlockEntity;
import vectorregnum.neoforge.multiplayer.ClaimLedger;
import vectorregnum.neoforge.multiplayer.ClaimSavedData;
import vectorregnum.neoforge.multiplayer.MultiplayerLifecycleService;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;

/**
 * Another player's claim never limits a player. A visitor can use and break a tablet on claimed
 * ground and can break a relay there. A relay's program still belongs to its owner.
 *
 * <p>Every action uses a genuine entry point: the vanilla break pipeline, a physical right-click or
 * the real {@code /vectorregnum automation ...} commands. Each test has its own batch because a
 * claim covers the whole chunk.
 */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class ClaimedGroundPlayerGameTests {
    private static final InteractionHand HAND = InteractionHand.MAIN_HAND;

    // Relay fixture: copper core under the relay, like AutomationCommandAuthorityGameTests.
    private static final BlockPos RELAY = new BlockPos(5, 3, 3);
    private static final BlockPos CORE = RELAY.below();
    private static final double FUNDS = 5000.0;
    private static final int RELAY_HEAT = 24;

    // Tablet fixture: carving over an amethyst support, like TabletReplacementGameTests.
    private static final BlockPos TABLET = new BlockPos(5, 3, 3);
    private static final BlockPos SUPPORT = TABLET.below();
    private static final double MANA = 5_000;
    private static final int TABLET_HEAT = 32;
    private static final String PAYLOAD = "vector_regnum_artifact";

    // ---------------------------------------------------------------- tablet

    @GameTest(template = "empty", timeoutTicks = 150, batch = "claimed_ground_tablet")
    public void visitorCastsAndBreaksATabletOnClaimedGroundAndGetsItDamaged(GameTestHelper t) {
        var fx = new Fixture(t, TABLET);
        step(fx, () -> {
            var owner = join(fx, 3, 2, 3);
            var visitor = join(fx, 3, 2, 5);
            var pos = t.absolutePos(TABLET);
            buildTabletSupport(t);
            fx.claim.install(owner);

            var ready = SpellArtifact.tablet("claimed-tablet", heatCircle("claimed-tablet", TABLET_HEAT));
            owner.setItemInHand(HAND, CircleAuthoringService.createArtifactStack(ready));
            t.assertTrue(click(t, owner, SUPPORT, Direction.UP).consumesAction(), "claim owner places the carving");
            SpellTabletBlockEntity tablet = t.getBlockEntity(TABLET);
            t.assertTrue(SpellSecurityPolicy.canModifyBlock(visitor, pos, t.getBlockState(TABLET))
                    && tablet.mayActivate(visitor), "a claim does not limit the visitor");
            t.assertTrue(click(t, visitor, TABLET, Direction.WEST, ItemStack.EMPTY).consumesAction(),
                    "visitor click is accepted");
            t.assertTrue(ManaData.available(visitor) < MANA, "the visitor reserves their own mana");
            t.assertValueEqual(ManaData.available(owner), MANA, "the tablet's placer is not charged");
            t.runAfterDelay(42, () -> {
                try {
                    t.assertValueEqual(decoded(t, tablet).successfulActivations(), 1L, "the visitor's cast counted once");
                    t.assertValueEqual(heat(t), Energy.AMBIENT + TABLET_HEAT, "the visitor's spell changed claimed ground");
                    float progress = t.getBlockState(TABLET).getDestroyProgress(visitor, t.getLevel(), pos);
                    t.assertTrue(progress > 0 && progress < 1, "a tablet takes time to break by hand: " + progress);
                    t.assertTrue(visitor.gameMode.destroyBlock(pos), "visitor breaks it with an empty hand");
                    t.assertTrue(t.getBlockState(TABLET).isAir(), "the tablet is gone");

                    var drops = t.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(2),
                            drop -> drop.getItem().is(SpellMediaContent.carvedTabletItem()));
                    t.assertValueEqual(drops.size(), 1, "exactly one tablet drops");
                    var stack = drops.getFirst().getItem().copy();
                    drops.getFirst().discard();
                    var damaged = CircleAuthoringService.readArtifact(stack).orElseThrow();
                    t.assertValueEqual(damaged.state(), SpellArtifact.State.DAMAGED, "the drop is damaged");
                    t.assertValueEqual(damaged.circle(), ready.circle(), "the drop keeps its spell");
                    t.assertValueEqual(damaged.successfulActivations(), 1L, "the drop keeps its history");

                    t.assertTrue(!click(t, visitor, SUPPORT, Direction.UP, stack.copy()).consumesAction()
                            && t.getBlockState(TABLET).isAir(), "a damaged tablet cannot be placed");
                    t.assertTrue(ItemStack.matches(visitor.getMainHandItem(), stack), "refusal keeps the item");
                    t.assertTrue(!vectorregnum.neoforge.TutorialProgress.reached(visitor, "tablet_mended"), "a refusal earns nothing");
                    visitor.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(vectorregnum.neoforge.progression.ProgressionContent.MANA_THREAD.get(), 2));
                    t.assertTrue(visitor.gameMode.useItem(visitor, t.getLevel(), visitor.getMainHandItem(), HAND).consumesAction(),
                            "a thread in the other hand mends it");
                    t.assertValueEqual(visitor.getOffhandItem().getCount(), 1, "one strand is used");
                    t.assertTrue(vectorregnum.neoforge.TutorialProgress.reached(visitor, "tablet_mended"), "a repair is a step");
                    var repaired = visitor.getMainHandItem().copy();
                    var mended = CircleAuthoringService.readArtifact(repaired).orElseThrow();
                    t.assertTrue(mended.state() == SpellArtifact.State.READY && mended.circle().equals(ready.circle())
                            && mended.successfulActivations() == 1, "the spell and its history survive the repair");
                    t.assertTrue(!visitor.gameMode.useItem(visitor, t.getLevel(), visitor.getMainHandItem(), HAND).consumesAction()
                            && visitor.getOffhandItem().getCount() == 1, "a whole tablet uses no thread");
                    visitor.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
                    t.assertTrue(click(t, visitor, SUPPORT, Direction.UP, repaired).consumesAction(),
                            "the repaired state can be placed again");
                } finally {
                    fx.close();
                }
                t.succeed();
            });
        });
    }

    // ----------------------------------------------------------------- relay

    @GameTest(template = "empty", timeoutTicks = 100, batch = "claimed_ground_relay")
    public void visitorCanBreakButNotControlARelayOnClaimedGround(GameTestHelper t) {
        var fx = new Fixture(t, RELAY);
        step(fx, () -> {
            var world = t.getLevel();
            var owner = survivor(fx, 3);
            var visitor = survivor(fx, 5);
            var pos = t.absolutePos(RELAY);
            t.setBlock(CORE, Blocks.COPPER_BLOCK);
            fx.claim.install(owner);
            AutomationRelayBlockEntity relay = placeRelay(t, owner);
            var ownerSource = owner.createCommandSourceStack();
            expect(t, ownerSource, program(pos), 1);
            CompoundTag before = relay.saveWithFullMetadata(world.registryAccess());

            // The program and its diagnostics belong to the relay's owner, with or without a claim.
            var source = visitor.createCommandSourceStack();
            expect(t, source, program(pos), 0);
            expect(t, source, rule(pos), 0);
            expect(t, source, trigger(pos), 0);
            t.assertTrue(!relay.sendAuthorizedStatus(visitor), "visitor receives no diagnostics");
            assertRelayUntouched(t, fx, relay, before, "visitor commands");
            expect(t, ownerSource, rule(pos), 1);
            t.assertValueEqual(AutomationRule.TriggerMode.WHILE_HIGH, relay.rule().mode(), "owner still controls it");

            // Guarding the block itself is the owner's job.
            t.assertTrue(visitor.gameMode.destroyBlock(pos), "anyone can break a relay");
            t.assertTrue(t.getBlockState(RELAY).isAir(), "the relay is gone");
            for (var player : fx.players) {
                t.assertValueEqual(ManaData.available(player), FUNDS, "breaking charged nobody");
            }
            t.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(2)).forEach(ItemEntity::discard);
            fx.close();
            t.succeed();
        });
    }

    // --------------------------------------------------------------- helpers

    private static void buildTabletSupport(GameTestHelper t) {
        t.setBlock(SUPPORT, Blocks.AMETHYST_BLOCK);
        t.setBlock(SUPPORT.below(), Blocks.OBSIDIAN);
        t.setBlock(TABLET, Blocks.AIR);
    }

    private static MagicCircle heatCircle(String id, int heat) {
        return new MagicCircle(1, id, "Claimed ground trial", 1, 8, List.of(
                new PlacedSigil(new CircleCoordinate(0, 0), "VM_HEAT", List.of(CircleValue.number(heat))),
                new PlacedSigil(new CircleCoordinate(0, 1), "EXECUTE")));
    }

    private static AutomationRelayBlockEntity placeRelay(GameTestHelper t, ServerPlayer owner) {
        owner.setItemInHand(HAND, new ItemStack(AutomationContent.automationRelayItem()));
        t.assertTrue(click(t, owner, CORE, Direction.UP).consumesAction(), "owner places the relay with a real item");
        t.assertTrue(owner.getMainHandItem().isEmpty(), "placement consumed the relay item");
        t.assertBlockPresent(AutomationContent.automationRelay(), RELAY);
        AutomationRelayBlockEntity relay = t.getBlockEntity(RELAY);
        return relay;
    }

    /** Everything a denied relay action must leave alone: owner, program, rule, counters, full NBT. */
    private static void assertRelayUntouched(GameTestHelper t, Fixture fx, AutomationRelayBlockEntity relay,
            CompoundTag before, String what) {
        t.assertBlockPresent(AutomationContent.automationRelay(), RELAY);
        AutomationRelayBlockEntity current = t.getBlockEntity(RELAY);
        t.assertTrue(current == relay, what + " left the same block entity in place");
        CompoundTag now = relay.saveWithFullMetadata(t.getLevel().registryAccess());
        t.assertValueEqual(now.getString("program"), before.getString("program"), what + " left the program unchanged");
        t.assertValueEqual(now.getString("owner"), before.getString("owner"), what + " left the owner unchanged");
        t.assertValueEqual(now, before, what + " left the whole persisted relay unchanged");
        t.assertValueEqual(0L, relay.acceptedActivations(), what + " accepted no activation");
        t.assertValueEqual(0L, relay.successfulActivations(), what + " settled no activation");
        t.assertValueEqual(heat(t), Energy.AMBIENT, what + " published no heat");
        for (var player : fx.players) {
            t.assertValueEqual(ManaData.available(player), FUNDS, what + " charged nobody");
            t.assertValueEqual(CastingResourceService.reservedMana(player.getUUID()), 0.0, what + " reserved nothing");
            t.assertValueEqual(CastingResourceService.activeCount(player.getUUID()), 0, what + " started no cast");
        }
    }

    private static int heat(GameTestHelper t) {
        var world = t.getLevel();
        // CORE and SUPPORT are the same local cell, so one reader serves both fixtures.
        BlockPos at = t.absolutePos(CORE);
        return ThermalStorage.get(world).read(at, world.getBlockState(at), world.getGameTime()).heat();
    }

    private static InteractionResult click(GameTestHelper t, ServerPlayer p, BlockPos local, Direction side) {
        return click(t, p, local, side, p.getItemInHand(HAND));
    }

    private static InteractionResult click(GameTestHelper t, ServerPlayer p, BlockPos local, Direction side,
            ItemStack held) {
        p.setItemInHand(HAND, held);
        BlockPos pos = t.absolutePos(local);
        var hit = Vec3.atCenterOf(pos).add(Vec3.atLowerCornerOf(side.getNormal()).scale(.5));
        return p.gameMode.useItemOn(p, t.getLevel(), p.getItemInHand(HAND), HAND,
                new BlockHitResult(hit, side, pos, false));
    }

    private static String payload(GameTestHelper t, SpellTabletBlockEntity tablet) {
        return tablet.saveWithFullMetadata(t.getLevel().registryAccess()).getString(PAYLOAD);
    }

    private static SpellArtifact decoded(GameTestHelper t, SpellTabletBlockEntity tablet) {
        return SpellArtifactPersistence.decode(payload(t, tablet));
    }

    private static String xyz(BlockPos p) { return p.getX() + " " + p.getY() + " " + p.getZ(); }
    private static String program(BlockPos p) { return "automation program " + xyz(p); }
    private static String trigger(BlockPos p) { return "automation trigger " + xyz(p); }
    private static String rule(BlockPos p) { return "automation rule while_high " + xyz(p) + " 9 33"; }

    private static void expect(GameTestHelper t, CommandSourceStack source, String command, int expected) {
        try {
            int result = t.getLevel().getServer().getCommands().getDispatcher().execute("vectorregnum " + command, source);
            t.assertValueEqual(result, expected, command + " expected authority result");
        } catch (CommandSyntaxException e) {
            t.fail("claim fixture must return 0 or 1 for " + command + ", not a target exception: " + e.getMessage());
        }
    }

    /** Connects a real, ordinary survival player carrying fire affinity and mana. */
    private static ServerPlayer join(Fixture fx, int x, int y, int z) {
        var t = fx.t;
        var world = t.getLevel();
        var id = UUID.randomUUID();
        var cookie = CommonListenerCookie.createInitial(
                new GameProfile(id, "cground" + id.toString().substring(0, 8)), false);
        var p = new ServerPlayer(world.getServer(), world, cookie.gameProfile(), cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        world.getServer().getPlayerList().placeNewPlayer(connection, p, cookie);
        fx.players.add(p);
        p.setGameMode(GameType.SURVIVAL);
        p.setNoGravity(true);
        var start = Vec3.atBottomCenterOf(t.absolutePos(new BlockPos(x, y, z)));
        p.moveTo(start.x, start.y, start.z, -90, 0);
        p.setDeltaMovement(Vec3.ZERO);
        p.setKnownMovement(Vec3.ZERO);
        p.setData(PlayerAttachmentContent.NATURAL_ELEMENT, "FIRE");
        ManaData.setForTesting(p, MANA, MANA);
        t.assertTrue(!p.isCreative() && !p.getAbilities().instabuild && !p.hasPermissions(2),
                "ordinary survivor with no claim bypass");
        return p;
    }

    /** Survivor with a valid heat draft, so a refused relay command is refused by ownership, not by a compile error. */
    private static ServerPlayer survivor(Fixture fx, int localZ) {
        var p = join(fx, 2, 3, localZ);
        ManaData.setForTesting(p, FUNDS, FUNDS);
        var source = p.createCommandSourceStack();
        var t = fx.t;
        expect(t, source, "circle new heat_remote", 1);
        expect(t, source, "circle place 0 0 VM_HEAT", 1);
        expect(t, source, "circle parameter 0 0 " + RELAY_HEAT, 1);
        expect(t, source, "circle place 0 1 VM_INSULATE", 1);
        expect(t, source, "circle parameter 0 1 120", 1);
        expect(t, source, "circle place 0 2 EXECUTE", 1);
        return p;
    }

    private static void step(Fixture fx, Runnable action) {
        try {
            action.run();
        } catch (RuntimeException | AssertionError failure) {
            fx.close();
            throw failure;
        }
    }

    /** Owns every connected player, and the chunk claim; closes them exactly once. */
    private static final class Fixture {
        private final GameTestHelper t;
        private final List<ServerPlayer> players = new ArrayList<>();
        private final Claim claim;
        private boolean closed;

        private Fixture(GameTestHelper t, BlockPos device) {
            this.t = t;
            this.claim = new Claim(t, device);
        }

        private void close() {
            if (closed) return;
            closed = true;
            var server = t.getLevel().getServer();
            try {
                claim.release();
            } finally {
                var list = server.getPlayerList();
                for (var player : players) {
                    if (list.getPlayer(player.getUUID()) == player) list.remove(player);
                }
            }
        }
    }

    /** One explicit claim on the device's chunk, installed through the ordinary ledger. */
    private static final class Claim {
        private final GameTestHelper t;
        private final ClaimSavedData data;
        private final ClaimLedger.ClaimKey key;
        private UUID owner;

        private Claim(GameTestHelper t, BlockPos device) {
            this.t = t;
            this.data = ClaimSavedData.get(t.getLevel());
            this.key = MultiplayerLifecycleService.key(t.getLevel(), t.absolutePos(device));
        }

        private void install(ServerPlayer player) {
            var update = data.ledger().claim(key, player.getUUID(), "", ClaimLedger.Access.OWNER_ONLY);
            t.assertTrue(update.accepted() && data.replace(update.ledger()),
                    "fixture installs one explicit claim: " + update.message());
            owner = player.getUUID();
        }

        private void release() {
            if (owner == null) return;
            data.replace(data.ledger().release(key, owner, false).ledger());
            owner = null;
        }
    }
}
