package vectorregnum.neoforge;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.casting.ResourceEscrow;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.core.physics.AmbientManaField;
import vectorregnum.core.physics.Energy;
import vectorregnum.core.physics.ManaThermalCoupling;
import vectorregnum.neoforge.multiplayer.ClaimLedger;
import vectorregnum.neoforge.multiplayer.SpellGroundTrial;
import vectorregnum.neoforge.multiplayer.MultiplayerLifecycleService;
import vectorregnum.neoforge.progression.ManaAffinity;
import vectorregnum.neoforge.progression.ManaCrystalNodeBlock;
import vectorregnum.neoforge.progression.ManaReservoirBlockEntity;
import vectorregnum.neoforge.progression.ProgressionContent;

/** Independent real supply path: finite node, passive raw conduit, ordinary draw, then a paid spell. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class ManaCurrentNetworkSupplyGameTests {
    private static final BlockPos VIAL = new BlockPos(3, 2, 3);
    private static final BlockPos CONDUIT = VIAL.east();
    private static final BlockPos NODE = VIAL.east(2);
    private static final BlockPos FOCUS = new BlockPos(4, 2, 5);
    private static final BlockPos SINK = FOCUS.east();
    private static final int DECLARED_HEAT = 16;
    private static final int DRAW = 100;

    // Exact readings are compared while blocks move and chunks load, so the ground's part is held still.
    @net.minecraft.gametest.framework.BeforeBatch(batch = "mana_current_network_supply")
    public static void holdGround(net.minecraft.server.level.ServerLevel world) { LooseMana.get(world).holdStill(); }

    /** Charges that stay in the crystal. A vial fills to 160 only from a crystal that stays fuller than that. */
    private static final int SPARE = 6;

    @net.minecraft.gametest.framework.AfterBatch(batch = "mana_current_network_supply")
    public static void releaseGround(net.minecraft.server.level.ServerLevel world) { LooseMana.get(world).release(); }

    @GameTest(template = "empty", timeoutTicks = 140, batch = "mana_current_network_supply")
    public void ordinaryTwoChargeNetworkFundsTheSameBareRouteThatAmbientAloneCannotPay(GameTestHelper test) {
        var rig = new Rig(test);
        rig.guard(() -> {
            test.setBlock(CONDUIT, Blocks.AIR);
            test.setBlock(VIAL, ProgressionContent.crystalVial());
            test.setBlock(NODE, ProgressionContent.manaCrystalNode().defaultBlockState()
                    .setValue(ManaCrystalNodeBlock.CHARGE, 2 + SPARE)
                    .setValue(ManaCrystalNodeBlock.AFFINITY, ManaAffinity.ARCANE)
                    .setValue(ManaCrystalNodeBlock.NATURAL, false));
            test.setBlock(FOCUS, Blocks.COPPER_BLOCK);
            test.setBlock(SINK, Blocks.COPPER_BLOCK);

            // Real login starts with no capacity and no mana. Use the ordinary shard
            // interaction so even the ability to hold the drawn mana is not seeded.
            test.assertValueEqual(ManaData.capacity(rig.player), 0.0, "fresh capacity");
            rig.assertEmptyPayer();
            rig.prepareCapacity();
            test.assertValueEqual(ManaData.capacity(rig.player), (double) vectorregnum.neoforge.progression.ManaDrawRules.CAPACITY_PER_SHARD, "one ordinary shard only grows capacity");
            rig.assertEmptyPayer();
            test.assertValueEqual(rig.charges(), 2, "capacity preparation does not consume either source charge");
            test.assertValueEqual(rig.vial().stored(), 0, "unconnected vial starts empty");
            rig.prepareDraw();
            test.assertTrue(!rig.draw().consumesAction(), "an empty reservoir cannot credit a player");
            rig.assertEmptyPayer();

            rig.prepareCast();
            var quote = CircleAuthoringService.quote(rig.player, CastingMethod.BARE).orElseThrow();
            double price = quote.finalCost().mana();
            double upkeepReserve = quote.finalCost().upkeep();
            test.assertTrue(price > 0 && price + upkeepReserve < DRAW,
                    "the identical bare quote is positive and affordable after one draw");
            var refused = new AtomicReference<ResourceEscrow.Outcome>();
            test.assertTrue(!rig.cast(refused::set), "a visible ambient sample cannot pay the valid heat route");
            test.assertTrue(refused.get() == null, "insufficient funds never admit a transaction");
            rig.assertEmptyPayer();
            rig.assertCold();

            test.setBlock(CONDUIT, ProgressionContent.rawCrystalConduit());
            test.runAfterDelay(50, () -> rig.guard(() -> {
                test.assertValueEqual(rig.charges(), 0, "ordinary conduit consumed both finite charges");
                test.assertValueEqual(rig.vial().stored(), 160, "200 extracted, 160 delivered, 40 ordinary route loss");
                rig.assertEmptyPayer();
                rig.prepareDraw();
                rig.assertForeignClaimRefusesFullDraw();
                // A drained vial would take a third charge.
                test.setBlock(CONDUIT, Blocks.AIR);

                test.assertTrue(rig.draw().consumesAction(), "ordinary empty-handed reachable sneak draw pays actual player mana");
                test.assertValueEqual(ManaData.available(rig.player), (double) DRAW, "the draw was the payer's only credit");
                test.assertValueEqual(rig.vial().stored(), 160 - DRAW, "reserve retains the ordinary unspent 60");
                test.assertTrue(ManaData.attunedSource(rig.player) == null, "reservoir draw does not secretly attune a node");
                rig.prepareCast();
                var beforeSample = rig.sampleFocus();
                var predicted = ManaThermalCoupling.convert(DECLARED_HEAT, Energy.Face.EAST, beforeSample);
                int delivered = predicted.realizedHeat() / 2;
                var terminal = new AtomicReference<Settlement>();
                test.assertTrue(rig.cast(outcome -> terminal.set(new Settlement(outcome, rig.heat(FOCUS), rig.heat(SINK),
                        ManaData.available(rig.player), CastingResourceService.activeCount(rig.player.getUUID()),
                        rig.charges(), rig.vial().stored()))), "same opened draft now admits the normally funded bare cast");
                test.assertValueEqual(CastingResourceService.activeCount(rig.player.getUUID()), 1,
                        "admission actually stakes the quote instead of minting heat");
                test.assertTrue(Math.abs(ManaData.available(rig.player) - (DRAW - price - upkeepReserve)) <= 1e-8,
                        "the admitted reserve debits the original full heat quote and any staged upkeep");
                rig.assertCold();

                test.runAfterDelay(45, () -> rig.guard(() -> {
                    var result = terminal.get();
                    test.assertTrue(result != null && result.outcome() == ResourceEscrow.Outcome.SUCCESS,
                            "the actual bare spell settles successfully with network funds");
                    test.assertValueEqual(result.focus(), Energy.AMBIENT + predicted.realizedHeat() - delivered,
                            "committed copper focus matches the actual permitted MIDDLE sample");
                    test.assertValueEqual(result.sink(), Energy.AMBIENT + delivered,
                            "the directly attached copper receives the predicted ordinary conduct");
                    test.assertValueEqual(result.focus() + result.sink() + predicted.residualWaste(),
                            2 * Energy.AMBIENT + DECLARED_HEAT, "exact source heat, conduct and conversion ledger");
                    test.assertTrue(Math.abs(result.balance() - (DRAW - price)) <= 1e-8,
                            "settled mana debit equals the staged quote, not the lower realized heat");
                    test.assertValueEqual(result.active(), 0, "no active escrow remains");
                    test.assertValueEqual(result.charges(), 0, "no additional hidden node payout during casting");
                    test.assertValueEqual(result.vial(), 60, "the spell never directly drains the reservoir");
                    test.assertTrue(ManaData.attunedSource(rig.player) == null, "still no ambient or node-fallback subsidy");
                    rig.close();
                    test.succeed();
                }));
            }));
        });
    }

    private record Settlement(ResourceEscrow.Outcome outcome, int focus, int sink, double balance,
                              int active, int charges, int vial) { }

    private static final class Rig {
        private final GameTestHelper test;
        private final ServerPlayer player;
        private final MagicCircle design;
        private boolean closed;

        Rig(GameTestHelper test) {
            this.test = test;
            var level = test.getLevel();
            var id = UUID.randomUUID();
            var profile = new GameProfile(id, "netsupply" + id.toString().substring(0, 7));
            var cookie = CommonListenerCookie.createInitial(profile, false);
            player = new ServerPlayer(level.getServer(), level, profile, cookie.clientInformation());
            var link = new Connection(PacketFlow.SERVERBOUND);
            new EmbeddedChannel(link);
            level.getServer().getPlayerList().placeNewPlayer(link, player, cookie);
            player.setGameMode(GameType.SURVIVAL);
            player.setNoGravity(true);
            var sigils = new ArrayList<>(List.of(sigil(0, "MANA_COUPLING", 1), sigil(1, "HEAT", DECLARED_HEAT),
                    sigil(2, "LINK", 6), sigil(3, "CONDUCT", 32)));
            sigils.add(new PlacedSigil(new CircleCoordinate(0, 4), "EXECUTE"));
            design = new MagicCircle(1, "network_current", "Network current trial", 1, 8, sigils);
            CircleAuthoringService.session(player).replaceDraft(design);
            test.assertTrue(!player.hasPermissions(2) && !player.isCreative(), "actual nonoperator survival player");
        }

        void prepareCapacity() {
            // Preserve any tutorial media granted on first join outside the interaction hands.
            var hand = player.getMainHandItem();
            if (!hand.isEmpty()) player.getInventory().setItem(10, hand);
            var off = player.getOffhandItem();
            if (!off.isEmpty()) player.getInventory().setItem(11, off);
            player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
            var shard = new ItemStack(ProgressionContent.manaCrystalShard());
            player.setItemInHand(InteractionHand.MAIN_HAND, shard);
            move(NODE.north(2), NODE);
            test.assertTrue(click(NODE, Direction.NORTH).consumesAction() && shard.isEmpty(),
                    "ordinary survival node interaction consumes the real capacity shard");
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        }

        void prepareDraw() {
            move(VIAL.west(2), VIAL);
            test.assertTrue(player.getMainHandItem().isEmpty() && player.getOffhandItem().isEmpty(),
                    "both hands genuinely empty for the sneak draw");
        }

        InteractionResult draw() {
            player.setShiftKeyDown(true);
            try {
                return click(VIAL, Direction.WEST);
            } finally {
                player.setShiftKeyDown(false);
            }
        }

        void assertForeignClaimRefusesFullDraw() {
            var world = test.getLevel();
            var data = SpellGroundTrial.get(world);
            var key = MultiplayerLifecycleService.key(world, test.absolutePos(VIAL));
            var unrelated = UUID.randomUUID();
            var claim = data.ledger().claim(key, unrelated, "", ClaimLedger.Access.OWNER_ONLY);
            test.assertTrue(claim.accepted(), "fixture vial is unclaimed outside this check");
            data.replace(claim.ledger());
            try {
                test.assertTrue(!draw().consumesAction(), "a foreign claim refuses the full vial");
                assertEmptyPayer();
                test.assertValueEqual(vial().stored(), 160, "denial leaves all available stored mana untouched");
                test.assertValueEqual(charges(), 0, "denial does not change depleted node or pending transfer");
            } finally {
                data.replace(data.ledger().release(key, unrelated, false).ledger());
            }
        }

        void prepareCast() {
            move(FOCUS.west(3), FOCUS);
            test.assertTrue(sampleFocus().density() > 0, "authorized ambient current sampling is available at the real focus");
        }

        AmbientManaField.Sample sampleFocus() {
            return AmbientManaWorld.sampleForCast(player, test.absolutePos(FOCUS), AmbientManaField.Scale.MIDDLE)
                    .orElseThrow(() -> new AssertionError("fixture cannot see and sample its copper focus"));
        }

        boolean cast(java.util.function.Consumer<ResourceEscrow.Outcome> terminal) {
            return CircleAuthoringService.activateCircleAt(player, design, true, player.getEyePosition(),
                    CastingMethod.BARE, true, ItemStack.EMPTY, terminal);
        }

        private void move(BlockPos local, BlockPos aim) {
            var feet = Vec3.atBottomCenterOf(test.absolutePos(local));
            player.moveTo(feet.x, feet.y, feet.z, 0, 0);
            player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(test.absolutePos(aim)));
            player.connection.teleport(feet.x, feet.y, feet.z, player.getYRot(), player.getXRot());
            player.setDeltaMovement(Vec3.ZERO);
            player.setKnownMovement(Vec3.ZERO);
        }

        private InteractionResult click(BlockPos local, Direction face) {
            var pos = test.absolutePos(local);
            var hit = new BlockHitResult(Vec3.atCenterOf(pos).add(Vec3.atLowerCornerOf(face.getNormal()).scale(.5)),
                    face, pos, false);
            return player.gameMode.useItemOn(player, test.getLevel(), player.getMainHandItem(),
                    InteractionHand.MAIN_HAND, hit);
        }

        ManaReservoirBlockEntity vial() { return test.getBlockEntity(VIAL); }

        int charges() { return test.getBlockState(NODE).getValue(ManaCrystalNodeBlock.CHARGE) - SPARE; }

        int heat(BlockPos local) {
            var pos = test.absolutePos(local);
            var world = test.getLevel();
            return ThermalStorage.get(world).read(pos, world.getBlockState(pos), world.getGameTime()).heat();
        }

        void assertEmptyPayer() {
            test.assertValueEqual(ManaData.available(player), 0.0, "no available mana");
            test.assertValueEqual(CastingResourceService.activeCount(player.getUUID()), 0, "no paid reservation");
            test.assertTrue(ManaData.attunedSource(player) == null && !NeoForgeVmService.hasActiveSpell(player.getUUID()),
                    "no attuned node fallback and no active effect");
        }

        void assertCold() {
            test.assertValueEqual(List.of(heat(FOCUS), heat(SINK)), List.of(Energy.AMBIENT, Energy.AMBIENT),
                    "nothing heated both thermal sites ahead of settled paid work");
        }

        void guard(Runnable action) {
            try {
                action.run();
            } catch (RuntimeException | Error failure) {
                close();
                throw failure;
            }
        }

        void close() {
            if (closed) return;
            closed = true;
            test.getLevel().getServer().getPlayerList().remove(player);
        }
    }

    private static PlacedSigil sigil(int slot, String op, int amount) {
        return new PlacedSigil(new CircleCoordinate(0, slot), "VM_" + op, List.of(CircleValue.number(amount)));
    }
}
