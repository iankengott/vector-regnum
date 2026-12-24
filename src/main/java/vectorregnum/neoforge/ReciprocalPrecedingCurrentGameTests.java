package vectorregnum.neoforge;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.Element;
import vectorregnum.core.NaturalElementSelector;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.physics.AmbientManaField.Scale;
import vectorregnum.core.physics.Energy;
import vectorregnum.core.physics.LocalManaExchange;
import vectorregnum.core.physics.LocalManaExchange.Bank;
import vectorregnum.core.physics.LocalManaExchange.CellState;
import vectorregnum.core.physics.ManaThermalCoupling;
import vectorregnum.core.physics.PrecedingManaFaceCurrent.Calibration;
import vectorregnum.neoforge.ReciprocalManaTrialState.Handle;
import vectorregnum.neoforge.ReciprocalManaTrialState.Revision;
import vectorregnum.neoforge.progression.ManaCrystalNodeBlock;
import vectorregnum.neoforge.progression.ProgressionContent;

/** Two genuine authored paid casts; only the second may consume a preceding closed copper-face step. */
@EventBusSubscriber(modid = VectorRegnumMod.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
@PrefixGameTestTemplate(false)
public final class ReciprocalPrecedingCurrentGameTests {
    private static final String TRIAL_NAMESPACE = "vector_regnum_reciprocal_trial";

    // Auto-scanning @GameTestHolder would register every namespace when no filter
    // is supplied. Explicit registration keeps the default finite-custody suite
    // unchanged and admits these two cases only in a dedicated GameTest process.
    @SubscribeEvent
    public static void registerDedicatedTrials(RegisterGameTestsEvent event) {
        if (TRIAL_NAMESPACE.equals(System.getProperty("neoforge.enabledGameTestNamespaces"))) {
            event.register(ReciprocalPrecedingCurrentGameTests.class);
        }
    }

    private static final long Q = LocalManaExchange.QUANTA_PER_MANA;
    private static final long PACKET = 4 * Q;
    private static final int CAUSAL_HEAT = 34;
    private static final int CAUSAL_CONDUCT = 8;
    private static final Energy.Face LINK = Energy.Face.SOUTH;
    private static final Calibration CALIBRATION = new Calibration(32, .25);

    @GameTest(templateNamespace = TRIAL_NAMESPACE, template = "empty", timeoutTicks = 32, batch = "reciprocal_preceding_copper_causal_isolated")
    public static void exactPreviousTickCopperCurrentChangesNextPaidHeatWithoutAddingMana(GameTestHelper test) {
        runTrial(test, TrialCase.POSITIVE);
    }

    @GameTest(templateNamespace = TRIAL_NAMESPACE, template = "empty", timeoutTicks = 32, batch = "reciprocal_preceding_copper_no_effect_isolated")
    public static void noIntegerChangeRefundsExactCausalHoldWithoutFallback(GameTestHelper test) {
        runTrial(test, TrialCase.NO_INTEGER_CHANGE);
    }

    @GameTest(templateNamespace = TRIAL_NAMESPACE, template = "empty", timeoutTicks = 32,
            batch = "reciprocal_preceding_copper_obstructed_isolated")
    public static void newlyObstructedSecondCausalCastRefundsAndPreservesPriorWake(GameTestHelper test) {
        runTrial(test, TrialCase.OBSTRUCTED);
    }

    private enum TrialCase { POSITIVE, NO_INTEGER_CHANGE, OBSTRUCTED }

    private static void runTrial(GameTestHelper test, TrialCase trialCase) {
        var scene = new Scene(test);
        scene.guard(() -> {
            scene.setup();
            var actor = scene.actor;
            var aim = scene.aimCopper();
            var route = ManaExchangeRoute.prepare(actor, scene.node, LINK).orElseThrow().inputs();
            test.assertTrue(route.authorizedFaces().size() == 2 && route.orderedCells().size() == 3
                            && !route.authorizedFaces().contains(route.authorizedCopperFace()),
                    "two real incoming faces, plus the separately authorized copper interface");
            var cells = new ArrayList<CellState>();
            for (int i = 0; i < route.grid().size(); i++) {
                long q = route.orderedCells().contains(i) || i == route.receiverCell() ? 48 : 0;
                cells.add(new CellState(q, q, LocalManaExchange.AMBIENT_MOBILITY_Q8));
            }
            var domain = UUID.randomUUID();
            var handle = ReciprocalManaTrialState.openRouted(actor, domain, scene.node, aim, LINK, cells).orElseThrow();
            var opening = ReciprocalManaTrialState.view(actor, handle, domain).orElseThrow();
            var fixedEye = actor.getEyePosition();
            BlockHitResult nodeHit = scene.aimNode();
            test.assertTrue(fixedEye.equals(actor.getEyePosition()), "ordinary draw turns but does not move the audited eye");
            scene.assertEmptyHands();
            var draw = ReciprocalManaTrialState.beginDraw(actor, handle, domain, opening, nodeHit).orElseThrow();
            var action = scene.click(nodeHit);
            test.assertTrue(action.consumesAction(), "one actual finite matched node debit");
            var funded = ReciprocalManaTrialState.installDraw(actor, handle, domain, draw, action).orElseThrow();
            test.assertTrue(funded.snapshot().cells().equals(cells) && funded.snapshot().at(Bank.CASTER) == 100 * Q
                            && funded.snapshot().at(Bank.NODE) == 100 * Q && ManaData.available(actor) == 100
                            && scene.charges() == 1 && scene.node.equals(ManaData.attunedSource(actor)),
                    "genuine prior draw with no starting field disturbance, preserves the spare charge");

            scene.at(2, () -> {
                var focus = scene.aimCopper();
                refuse(scene, handle, domain, funded, focus, "a real draw alone is not a causal receipt");
                test.assertValueEqual(scene.quote(), 17.0, "first explicitly marked authored HEAT12 quote");
                Revision paid;
                try (var ordinary = ReciprocalRoutedCast.begin(actor, handle, domain, funded, focus).orElseThrow()) {
                    var result = ordinary.finish();
                    test.assertValueEqual(result.status(), ReciprocalRoutedCast.Status.COMMITTED, "first actual paid wake");
                    var publication = result.publication().orElseThrow();
                    test.assertTrue(publication.causality().isEmpty() && publication.payment().isPresent()
                                    && publication.packet().depositedQuanta() == 1792 && ManaData.available(actor) == 83,
                            "ordinary initial experiment spent once, with no previous-current effect");
                    paid = publication.revision();
                }
                test.assertTrue(paid.snapshot().cellQuanta() - funded.snapshot().cellQuanta() == 1792
                                && paid.snapshot().cells().get(route.focusCell()).manaQuanta() == 48 + 768
                                && paid.snapshot().cells().get(route.receiverCell()).manaQuanta() == 48,
                        "only real paid deposits produce the local passive gradient");

                scene.edit("parameter 0 1 " + CAUSAL_HEAT);
                scene.edit("parameter 0 3 " + CAUSAL_CONDUCT);
                test.assertValueEqual(scene.quote(), 39.0, "actual marked Q10 HEAT34 quote with the smaller Conduct");
                scene.at(1, () -> {
                    var first = passive(scene, route, handle, domain, paid);
                    long firstTick = scene.world.getGameTime();
                    if (trialCase != TrialCase.POSITIVE) {
                        scene.at(1, () -> {
                            test.assertTrue(scene.world.getGameTime() == firstTick + 1,
                                    "refund case starts from a genuinely current passive receipt");
                            proveRefund(scene, handle, domain, first, trialCase);
                            scene.close();
                            test.succeed();
                        });
                        return;
                    }
                    var staleRevision = first.revision();
                    refuse(scene, handle, domain, staleRevision, scene.aimCopper(),
                            "a real face receipt is not usable in its own accepted tick");
                    scene.at(2, () -> {
                        test.assertTrue(scene.world.getGameTime() == firstTick + 2
                                        && ReciprocalManaTrialState.view(actor, handle, domain).orElseThrow() == staleRevision,
                                "the first passive receipt is stale even though its exact revision is still installed");
                        refuse(scene, handle, domain, staleRevision, scene.aimCopper(),
                                "an exact but two-tick old receipt cannot fund a new effect");
                        var fresh = passive(scene, route, handle, domain, staleRevision);
                        long observedTick = scene.world.getGameTime();
                        scene.at(1, () -> {
                            test.assertTrue(scene.world.getGameTime() == observedTick + 1,
                                    "causal spend happens exactly one tick after measured passive flow");
                            proveCausal(scene, handle, domain, fresh, observedTick);
                            scene.close();
                            test.succeed();
                        });
                    });
                });
            });
        });
    }

    private record Measured(Revision revision, long q) {}

    private static Measured passive(Scene scene, ManaExchangeRoute.Inputs route, Handle handle, UUID domain, Revision old) {
        var aim = scene.aimCopper();
        var beforeFocus = scene.heat(scene.focus);
        var beforeReceiver = scene.heat(scene.receiver);
        var accepted = ReciprocalManaTrialState.relax(scene.actor, handle, domain, old, aim).orElseThrow();
        var real = accepted.claimForOwner(scene.actor, aim).orElseThrow();
        var edge = route.authorizedCopperFace();
        var measured = real.faceExchanges().stream().filter(flow -> flow.face().equals(edge)).findFirst().orElseThrow();
        long q = route.focusCell() == edge.a() ? measured.signedQuantaFromAtoB() : -measured.signedQuantaFromAtoB();
        scene.test.assertTrue(real.snapshot() == accepted.revision().snapshot() && accepted.previous() == old
                        && real.snapshot().stores().equals(old.snapshot().stores())
                        && real.snapshot().cellQuanta() == old.snapshot().cellQuanta() && q >= CALIBRATION.referenceQuantaPerStep()
                        && scene.heat(scene.focus).equals(beforeFocus) && scene.heat(scene.receiver).equals(beforeReceiver),
                "an actual conservative focused copper-face receipt, no mana or heat write; measured positive q=" + q);
        return new Measured(accepted.revision(), q);
    }

    private static void proveCausal(Scene scene, Handle handle, UUID domain, Measured observed, long observedTick) {
        var test = scene.test;
        var actor = scene.actor;
        var aim = scene.aimCopper();
        var before = observed.revision();
        double balance = ManaData.available(actor);
        double base = scene.quote();
        double floor = CastingResourceService.policy().floors().upkeep();
        var a = scene.heat(scene.focus);
        var b = scene.heat(scene.receiver);
        var ambient = AmbientManaWorld.sampleForCast(actor, scene.focus, Scale.MIDDLE).orElseThrow();
        var background = ManaThermalCoupling.convert(CAUSAL_HEAT, LINK, ambient);
        double corrected = background.signedCurrentDensity()
                + CALIBRATION.gain() * Math.min(1, observed.q() / (double) CALIBRATION.referenceQuantaPerStep());
        test.assertTrue(Math.abs(background.signedCurrentDensity()) < .70 && corrected < 1,
                "real MIDDLE ambient normal has headroom for the measured positive local correction");
        int expected = (int) Math.floor(CAUSAL_HEAT * (.875 + .125 * corrected));
        test.assertTrue(expected > background.realizedHeat(), "authored cap and calibration yield a real integer difference");

        var outlet = new Energy.Offset(LINK, 1);
        var simulated = Energy.apply(scene.world.getGameTime(), a, Energy.Material.COPPER,
                offset -> {
                    if (!offset.equals(outlet)) throw new AssertionError("unexpected physical route " + offset);
                    return new Energy.Contact(b, Energy.Material.COPPER);
                }, List.of(new Energy.Step(Energy.Op.HEAT, expected), new Energy.Step(Energy.Op.LINK, 4),
                        new Energy.Step(Energy.Op.CONDUCT, CAUSAL_CONDUCT)));
        try (var paid = ReciprocalRoutedCast.beginWithPrecedingCurrent(actor, handle, domain, before, aim, CALIBRATION)
                .orElseThrow()) {
            test.assertTrue(ManaData.available(actor) == balance - base - floor
                            && CastingResourceService.activeCount(actor.getUUID()) == 1
                            && scene.charges() == 1 && scene.heat(scene.focus).equals(a) && scene.heat(scene.receiver).equals(b),
                    "causal cast holds the real quoted base and floor but does not prepublish heat or auto-draw");
            var result = paid.finish();
            test.assertValueEqual(result.status(), ReciprocalRoutedCast.Status.COMMITTED,
                    "actual authorized next-tick causal settlement");
            var publication = result.publication().orElseThrow();
            var causal = publication.causality().orElseThrow();
            test.assertTrue(causal.observedTick() == observedTick && causal.signedFocusToReceiverQuanta() == observed.q()
                            && causal.backgroundOnly().equals(background) && causal.actual().declaredHeat() == CAUSAL_HEAT
                            && causal.actual().realizedHeat() == expected
                            && Math.abs(causal.actual().signedCurrentDensity() - corrected) < 1e-12,
                    "numeric next-cast receipt uses the exact preceding signed q, not a reconstructed vector");
            var packet = publication.packet();
            var receipt = publication.payment().orElseThrow();
            var next = publication.revision();
            long excess = 2304L - 64L * CAUSAL_HEAT;
            test.assertTrue(receipt.baseMana() == base && receipt.upkeepReturned() == floor && receipt.upkeepClaimed() == 0
                            && ManaData.available(actor) == balance - base && CastingResourceService.activeCount(actor.getUUID()) == 0
                            && next.snapshot().at(Bank.CASTER) == before.snapshot().at(Bank.CASTER) - (long) (base * Q)
                            && next.snapshot().at(Bank.NODE) == before.snapshot().at(Bank.NODE)
                            && next.snapshot().at(Bank.IN_FLIGHT) == 0
                            && next.snapshot().accountedQuanta() == before.snapshot().accountedQuanta()
                            && next.snapshot().at(Bank.CONVERTED) - before.snapshot().at(Bank.CONVERTED) == packet.convertedQuanta()
                            && next.snapshot().at(Bank.LOST) - before.snapshot().at(Bank.LOST)
                                == packet.lostQuanta() + (long) (base * Q) - PACKET
                            && next.snapshot().cellQuanta() - before.snapshot().cellQuanta() == packet.depositedQuanta(),
                    "recorded finite purse paid exact authored base; removed upkeep hold/loss/stock conserve");
            test.assertTrue(packet.releasedQuanta() == PACKET && packet.heatUnits() == expected
                            && packet.steps().getLast().remainingQuanta() == 2304 && excess > 0
                            && packet.convertedQuanta() == 64L * expected
                            && packet.lostQuanta() == excess + 64L * (CAUSAL_HEAT - expected)
                            && packet.residualReturnedQuanta() == 0
                            && packet.convertedQuanta() + packet.lostQuanta() + packet.depositedQuanta() == PACKET,
                    "34 authored heat caps the 36 affordable units; exact unused q and field waste tracked separately");
            test.assertTrue(scene.heat(scene.focus).equals(simulated.focus())
                            && scene.heat(scene.receiver).equals(simulated.cells().get(outlet))
                            && simulated.flows().get(new Energy.Edge(Energy.Offset.ZERO, outlet)) == CAUSAL_CONDUCT
                            && scene.heat(scene.focus).heat() + scene.heat(scene.receiver).heat() - a.heat() - b.heat() == expected,
                    "both actual copper readbacks match the authored 8-unit Conduct cap on the measured injection");
            test.assertTrue(ReciprocalManaTrialState.view(actor, handle, domain).orElseThrow() == next
                            && next.generation() == before.generation() + 1
                            && paid.finish().status() == ReciprocalRoutedCast.Status.IGNORED,
                    "published exact successor and no replay of terminal");
            test.assertTrue(ReciprocalRoutedCast.beginWithPrecedingCurrent(actor, handle, domain, before, aim, CALIBRATION).isEmpty(),
                    "older consumed attempt cannot re-enter even with exact previous revision");
            refuse(scene, handle, domain, next, scene.aimCopper(), "new paid revision cannot inherit its used receipt");
        }
    }

    private static void proveRefund(Scene scene, Handle handle, UUID domain, Measured measured, TrialCase trialCase) {
        var test = scene.test;
        var actor = scene.actor;
        var aim = scene.aimCopper();
        var prior = measured.revision();
        boolean obstruct = trialCase == TrialCase.OBSTRUCTED;
        var calibration = obstruct ? CALIBRATION : new Calibration(CALIBRATION.referenceQuantaPerStep(), Double.MIN_VALUE);
        var sample = AmbientManaWorld.sampleForCast(actor, scene.focus, Scale.MIDDLE).orElseThrow();
        var ambient = ManaThermalCoupling.convert(CAUSAL_HEAT, LINK, sample);
        var alignment = ambient.signedCurrentDensity();
        double corrected = alignment + calibration.gain() * Math.min(1, measured.q()
                / (double) calibration.referenceQuantaPerStep());
        test.assertTrue(measured.q() >= calibration.referenceQuantaPerStep(), "genuine measured positive face flow");
        if (obstruct) {
            test.assertTrue(corrected < 1
                            && (int) Math.floor(CAUSAL_HEAT * (.875 + .125 * corrected)) > ambient.realizedHeat(),
                    "second route is heat-producing before the new physical obstruction");
        } else {
            // A subnormal gain may change a zero alignment by one representable
            // step, but cannot change the multiplier or whole heat units.
            test.assertTrue(.875 + .125 * corrected == .875 + .125 * alignment,
                    "flow is real and signed, but this explicit calibration yields no integer change");
        }
        var signedBefore = ReciprocalManaTrialState.observeRoutedInViewport(actor, handle, domain, prior,
                aim, scope -> scope.project(ignored -> true)).orElseThrow();
        test.assertTrue(!signedBefore.transfers().isEmpty(),
                "current custody contains the actual signed passive observation before reserve");
        double balance = ManaData.available(actor);
        double base = scene.quote();
        double floor = CastingResourceService.policy().floors().upkeep();
        var focusBefore = scene.heat(scene.focus);
        var receiverBefore = scene.heat(scene.receiver);
        int charge = scene.charges();
        var nodeBefore = scene.world.getBlockState(scene.node);
        var obstruction = scene.focus.west();
        var stone = Blocks.STONE.defaultBlockState();

        try (var paid = ReciprocalRoutedCast.beginWithPrecedingCurrent(actor, handle, domain, prior, aim, calibration)
                .orElseThrow()) {
            test.assertTrue(ManaData.available(actor) == balance - base - floor
                            && CastingResourceService.activeCount(actor.getUUID()) == 1
                            && scene.charges() == charge && scene.heat(scene.focus).equals(focusBefore)
                            && scene.heat(scene.receiver).equals(receiverBefore),
                    "real current receipt reserved the entire authored price and floor exactly once");
            if (obstruct) {
                // Same eye, same aim, and same copper; add only the owned pad cell
                // between the player and the original first hit after admission.
                scene.put(obstruction, stone);
                var blocked = scene.first(aim.getLocation().add(.25, 0, 0));
                test.assertTrue(blocked.getBlockPos().equals(obstruction) && blocked.getDirection() == Direction.WEST
                                && AmbientManaWorld.sampleForCast(actor, scene.focus, Scale.MIDDLE).isEmpty(),
                        "the fresh stone, not either original contact, is now the actual first collider");
            }
            var result = paid.finish();
            test.assertValueEqual(result.status(), ReciprocalRoutedCast.Status.REFUNDED,
                    obstruct ? "new line obstruction refunds the exact already-held causal cast"
                            : "no integer benefit refuses and exactly refunds rather than running the ordinary cast");
            test.assertTrue(result.publication().isEmpty() && ManaData.available(actor) == balance
                            && CastingResourceService.activeCount(actor.getUUID()) == 0 && scene.charges() == charge
                            && scene.world.getBlockState(scene.node) == nodeBefore
                            && scene.node.equals(ManaData.attunedSource(actor))
                            && scene.heat(scene.focus).equals(focusBefore) && scene.heat(scene.receiver).equals(receiverBefore),
                    "no publication, copper overwrite, finite draw, debit, or remaining hold");
            if (obstruct) {
                // Read after the terminal closed the custody latch: denial must
                // be caused by a newly invalid sightline, not an active reserve.
                test.assertTrue(ReciprocalManaTrialState.observeRoutedInViewport(actor, handle, domain, prior,
                                aim, scope -> scope.project(ignored -> true)).isEmpty(),
                        "the original authorized private read is now masked even after refund");
                scene.restoreObstruction(obstruction, stone);
                var restored = scene.first(aim.getLocation().add(.25, 0, 0));
                test.assertTrue(restored.getBlockPos().equals(scene.focus) && restored.getDirection() == aim.getDirection(),
                        "the exact first copper face returns without moving the actor");
            }
            test.assertTrue(ReciprocalManaTrialState.view(actor, handle, domain).orElseThrow() == prior,
                    "the prior paid-wake revision is still the current object");
            var signedAfter = ReciprocalManaTrialState.observeRoutedInViewport(actor, handle, domain, prior,
                    aim, scope -> scope.project(ignored -> true)).orElseThrow();
            test.assertTrue(signedAfter.equals(signedBefore),
                    "the exact installed passive stock and signed-face observation remain unchanged after refund");
        }
    }

    private static void refuse(Scene scene, Handle handle, UUID domain, Revision prior, BlockHitResult aim, String message) {
        var owner = scene.actor;
        double balance = ManaData.available(owner);
        var a = scene.heat(scene.focus);
        var b = scene.heat(scene.receiver);
        int charges = scene.charges();
        var attempt = ReciprocalRoutedCast.beginWithPrecedingCurrent(owner, handle, domain, prior, aim, CALIBRATION);
        if (attempt.isPresent()) attempt.orElseThrow().close();
        scene.test.assertTrue(attempt.isEmpty() && ManaData.available(owner) == balance
                        && CastingResourceService.activeCount(owner.getUUID()) == 0 && scene.charges() == charges
                        && scene.heat(scene.focus).equals(a) && scene.heat(scene.receiver).equals(b)
                        && ReciprocalManaTrialState.view(owner, handle, domain).orElseThrow() == prior, message);
    }

    private static final class Scene {
        final GameTestHelper test;
        final ServerLevel world;
        final BlockPos focus, receiver, node;
        final Vec3 feet;
        final LinkedHashMap<BlockPos, BlockState> before = new LinkedHashMap<>();
        ServerPlayer actor;
        EmbeddedChannel channel;
        boolean closed;

        Scene(GameTestHelper test) {
            this.test = test;
            world = test.getLevel();
            var template = test.absolutePos(new BlockPos(2, 3, 2));
            var preferred = new BlockPos((template.getX() & ~15) + 8, template.getY() + 2, (template.getZ() & ~15) + 8);
            focus = choose(world, preferred);
            receiver = focus.south();
            var anchor = focus.west(2).below();
            node = anchor.north();
            feet = Vec3.atLowerCornerOf(anchor).add(.5, 0, .25);
        }

        private static BlockPos choose(ServerLevel world, BlockPos preferred) {
            for (int band = 0; band < 6; band++) {
                var site = preferred.above(8 * band);
                if (voidPad(world, site)) return site;
            }
            throw new IllegalStateException("no bounded eligible already-loaded causal test air pad");
        }

        private static boolean voidPad(ServerLevel world, BlockPos site) {
            for (int x = -4; x <= 2; x++) for (int y = -2; y <= 3; y++) for (int z = -2; z <= 3; z++) {
                var pos = site.offset(x, y, z);
                var column = world.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
                if (column == null || world.isOutsideBuildHeight(pos) || !world.getWorldBorder().isWithinBounds(pos)
                        || !column.getBlockState(pos).isAir() || column.getBlockEntities().get(pos) != null) return false;
            }
            return true;
        }

        void setup() {
            var uuid = fireIdentity();
            var cookie = CommonListenerCookie.createInitial(
                    new GameProfile(uuid, "causal" + uuid.toString().substring(0, 8)), false);
            var link = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(link);
            actor = new ServerPlayer(world.getServer(), world, cookie.gameProfile(), cookie.clientInformation());
            world.getServer().getPlayerList().placeNewPlayer(link, actor, cookie);
            actor.setGameMode(GameType.SURVIVAL);
            actor.setNoGravity(true);
            for (var hand : InteractionHand.values()) {
                var held = actor.getItemInHand(hand);
                if (held.isEmpty()) continue;
                var inventory = actor.getInventory();
                int backpack = Inventory.getSelectionSize();
                while (backpack < Inventory.INVENTORY_SIZE && !inventory.getItem(backpack).isEmpty()) backpack++;
                test.assertTrue(backpack < Inventory.INVENTORY_SIZE,
                        "preserve each ordinary starter item outside both hands and the hotbar");
                inventory.setItem(backpack, held);
                actor.setItemInHand(hand, ItemStack.EMPTY);
            }
            assertEmptyHands();
            test.assertTrue(ManaData.naturalElement(actor) == Element.FIRE && !actor.hasPermissions(2)
                            && ManaData.available(actor) == 0 && ManaData.capacity(actor) == 0 && voidPad(world, focus),
                    "fresh aligned linked nonoperator and still-disposable fixture, no injected balance");
            put(focus, Blocks.COPPER_BLOCK.defaultBlockState());
            put(receiver, Blocks.COPPER_BLOCK.defaultBlockState());
            put(node, ProgressionContent.manaCrystalNode().defaultBlockState()
                    .setValue(ManaCrystalNodeBlock.NATURAL, false).setValue(ManaCrystalNodeBlock.CHARGE, 2)
                    .setValue(ManaCrystalNodeBlock.AFFINITY, ManaData.channelAffinity(actor)));
            var shard = new ItemStack(ProgressionContent.manaCrystalShard());
            actor.setItemInHand(InteractionHand.MAIN_HAND, shard);
            test.assertTrue(click(aimNode()).consumesAction() && shard.isEmpty()
                            && ManaData.capacity(actor) == vectorregnum.neoforge.progression.ManaDrawRules.CAPACITY_PER_SHARD && ManaData.available(actor) == 0,
                    "ordinary shard only supplies capacity");
            actor.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            assertEmptyHands();
            edit("new causal_copper_witness");
            edit("place 0 0 VM_MANA_COUPLING"); edit("parameter 0 0 1");
            edit("place 0 1 VM_HEAT"); edit("parameter 0 1 12");
            edit("place 0 2 VM_LINK"); edit("parameter 0 2 4");
            edit("place 0 3 VM_CONDUCT"); edit("parameter 0 3 32");
            edit("place 0 4 EXECUTE");
            test.assertTrue(heat(focus).heat() == Energy.AMBIENT && heat(receiver).heat() == Energy.AMBIENT,
                    "both actual contacts begin at ordinary ambient");
            var hit = aimCopper();
            test.assertTrue(hit.getDirection() == Direction.WEST && first(Vec3.atCenterOf(receiver)).getBlockPos().equals(receiver),
                    "confirmed separate actual receiver sightline, never through the focus");
        }

        private static UUID fireIdentity() {
            var seed = UUID.randomUUID();
            for (int i = 0; i < 256; i++) {
                var choice = new UUID(seed.getMostSignificantBits() + i, seed.getLeastSignificantBits() | 1L);
                if (NaturalElementSelector.select(choice) == Element.FIRE) return choice;
            }
            throw new IllegalStateException("No Fire-aligned fixture identity");
        }

        BlockHitResult aimCopper() {
            return aim(new Vec3(focus.getX() + .5, feet.y + actor.getEyeHeight(), feet.z), focus);
        }

        BlockHitResult aimNode() {
            test.assertTrue(feet.distanceToSqr(Vec3.atCenterOf(node)) < 1, "real matching finite draw full efficiency");
            return aim(Vec3.atCenterOf(node), node);
        }

        private BlockHitResult aim(Vec3 target, BlockPos expected) {
            actor.setPos(feet);
            actor.lookAt(EntityAnchorArgument.Anchor.EYES, target);
            actor.connection.teleport(feet.x, feet.y, feet.z, actor.getYRot(), actor.getXRot());
            actor.setDeltaMovement(Vec3.ZERO);
            actor.setKnownMovement(Vec3.ZERO);
            var hit = first(actor.getEyePosition().add(actor.getViewVector(1).scale(4)));
            test.assertTrue(hit.getBlockPos().equals(expected), "genuine fixed gaze reaches only the expected first collider");
            return hit;
        }

        private BlockHitResult first(Vec3 end) {
            var hit = InstrumentSight.firstLoadedHit(actor.getEyePosition(), end,
                    (x, z) -> world.getChunkSource().getChunkNow(x, z) != null,
                    (a, b) -> world.clip(new ClipContext(a, b, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, actor)))
                    .orElseThrow();
            test.assertTrue(hit.getType() == HitResult.Type.BLOCK && !hit.isInside(), "exact loaded first surface");
            return hit;
        }

        void edit(String suffix) {
            try {
                test.assertValueEqual(world.getServer().getCommands().getDispatcher().execute("vectorregnum circle " + suffix,
                        actor.createCommandSourceStack().withPermission(0)), 1, "ordinary typed editor " + suffix);
            } catch (CommandSyntaxException error) { throw new IllegalStateException("cannot author " + suffix, error); }
        }

        double quote() {
            return CircleAuthoringService.quote(actor, CastingMethod.BARE).orElseThrow().finalCost().mana();
        }

        void assertEmptyHands() {
            test.assertTrue(actor.getMainHandItem().isEmpty() && actor.getOffhandItem().isEmpty(),
                    "ordinary draw has genuinely empty hands");
        }

        InteractionResult click(BlockHitResult hit) {
            return actor.gameMode.useItemOn(actor, world, actor.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
        }

        int charges() { return world.getBlockState(node).getValue(ManaCrystalNodeBlock.CHARGE); }

        Energy.Cell heat(BlockPos pos) {
            return ThermalStorage.get(world).read(pos, world.getBlockState(pos), world.getGameTime());
        }

        private void put(BlockPos pos, BlockState state) {
            var column = world.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
            test.assertTrue(column != null && column.getBlockState(pos).isAir() && column.getBlockEntities().get(pos) == null,
                    "uses only disposable loaded air, never removes an existing device");
            before.put(pos, column.getBlockState(pos));
            world.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }

        void restoreObstruction(BlockPos pos, BlockState expected) {
            var original = before.get(pos);
            var column = world.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
            test.assertTrue(original != null && original.isAir() && column != null
                            && column.getBlockState(pos) == expected && column.getBlockEntities().get(pos) == null,
                    "restore only the exact owned temporary obstruction in its loaded pad");
            world.setBlock(pos, original, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            test.assertTrue(column.getBlockState(pos) == original && column.getBlockEntities().get(pos) == null,
                    "exact original unobstructed pad restored");
            before.remove(pos);
        }

        void at(int delay, Runnable work) { test.runAfterDelay(delay, () -> guard(work)); }
        void guard(Runnable work) {
            try { work.run(); }
            catch (RuntimeException | Error failure) { close(); throw failure; }
        }

        void close() {
            if (closed) return;
            closed = true;
            if (actor != null && world.getServer().getPlayerList().getPlayer(actor.getUUID()) == actor)
                world.getServer().getPlayerList().remove(actor);
            if (channel != null) channel.finishAndReleaseAll();
            before.reversed().forEach((pos, state) -> {
                var column = world.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
                test.assertTrue(column != null, "fixture cleanup does not load chunks");
                world.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                test.assertTrue(column.getBlockState(pos) == state && column.getBlockEntities().get(pos) == null,
                        "exact fixture air reinstated");
            });
        }
    }
}
