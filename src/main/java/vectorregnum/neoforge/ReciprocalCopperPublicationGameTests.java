package vectorregnum.neoforge;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.Element;
import vectorregnum.core.NaturalElementSelector;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.casting.ResourceEscrow.Outcome;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.core.physics.Energy;
import vectorregnum.core.physics.LocalManaExchange;
import vectorregnum.neoforge.CastingResourceService.PaidCastReceipt;
import vectorregnum.neoforge.CastingResourceService.Reservation;
import vectorregnum.neoforge.progression.ManaCrystalNodeBlock;
import vectorregnum.neoforge.progression.ProgressionContent;

@GameTestHolder(VectorRegnumMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ReciprocalCopperPublicationGameTests {
    private static final BlockPos NODE = new BlockPos(3, 3, 2);
    private static final BlockPos FOCUS = new BlockPos(4, 3, 3);
    private static final BlockPos RECEIVER = FOCUS.south();
    private static final Energy.Face LINK = Energy.Face.SOUTH;
    private static final long Q = LocalManaExchange.QUANTA_PER_MANA;

    @GameTest(template = "empty", timeoutTicks = 25, batch = "reciprocal_copper_dry_authority_isolated")
    public static void authorizedDryPairRequiresActualLedgerReceiptAndBothMeasuredCopperCells(GameTestHelper test) {
        var rig = new Fixture(test);
        try {
            rig.installAndEarnMana();
            var actor = rig.actor;
            var actual = rig.pointAtCopper();
            var path = ManaExchangeRoute.prepare(actor, rig.pos(NODE), LINK).orElseThrow();
            test.assertTrue(path.binds(actor, actual, LINK), "same bounded acquired path, focus hit, actor and face");
            long tick = rig.world.getGameTime();

            // Private model cells begin at a fixed numerical test baseline. The
            // actual caster account came from one real finite vanilla node draw.
            var grid = path.inputs().grid();
            var prior = new LocalManaExchange.Snapshot(grid, Collections.nCopies(grid.size(),
                    new LocalManaExchange.CellState(50, 50, LocalManaExchange.AMBIENT_MOBILITY_Q8)),
                    new LocalManaExchange.Stores(100 * Q, 100 * Q, 0, 0, 0));
            double floor = CastingResourceService.policy().floors().upkeep();
            var extra = reserve(actor, 12, floor + 1);
            test.assertTrue(ReciprocalCopperPublication.prepare(actor, extra, path, actual, LINK, prior).isEmpty(),
                    "above-floor continuing upkeep cannot enter dry plain-copper experiment");
            test.assertTrue(CastingResourceService.settle(actor, extra, Outcome.POLICY_REJECTED).changed(),
                    "ordinary refusal refund closes only the rejected over-floor reservation");
            rig.assertMana(100, "above-floor preflight did not spend");

            var paid = reserve(actor, 12, floor);
            var copy = new Reservation(paid.id(), paid.quote(), paid.castingTicks(), paid.funded(), paid.thermal());
            test.assertTrue(ReciprocalCopperPublication.prepare(actor, copy, path, actual, LINK, prior).isEmpty(),
                    "equal-looking public quote cannot pass private issued-handle guard");
            var dry = ReciprocalCopperPublication.prepare(actor, paid, path, actual, LINK, prior).orElseThrow();
            var prediction = dry.prediction();
            test.assertTrue(dry.stillValidBefore(prior) && prediction.focusHeat() > Energy.AMBIENT
                            && prediction.receiverHeat() > Energy.AMBIENT,
                    "both authorized plain copper sites have a positive dry prediction");
            test.assertValueEqual(List.of(prediction.exactBaseQuanta(), (long) prediction.packetQuanta(),
                    prediction.otherBaseQuanta()), List.of(12 * Q, 4 * Q, 8 * Q),
                    "packet tranche and other paid base remain distinct");
            var equalButNotSame = new LocalManaExchange.Snapshot(prior.grid(), prior.cells(), prior.stores());
            test.assertFalse(dry.stillValidBefore(equalButNotSame), "exact prior lattice reference, not equality");
            test.assertTrue(dry.budgetContext(equalButNotSame).isEmpty(), "numeric context is bound to the exact prior");
            var budget = dry.budgetContext(prior).orElseThrow();
            var planned = budget.planned().orElseThrow();
            test.assertValueEqual(planned.packetDepositedQuanta() + planned.packetConvertedQuanta()
                    + planned.packetLostQuanta(), 4 * Q, "all of the exact dry packet is explicitly accounted");
            test.assertTrue(budget.paid(null).isEmpty(), "dry numbers cannot authenticate paid money");
            rig.assertBoth(Energy.AMBIENT, Energy.AMBIENT, "all genuine preflights are read-only");
            rig.assertMana(88 - floor, "only ordinary actual upfront reserve deducted");

            // Comparator-only fixture: money is settled through the ordinary
            // authenticated ledger, then test setup changes physical readings.
            // There is deliberately no product copper writer, coupled commit or cue.
            var proof = new AtomicReference<PaidCastReceipt>();
            var receipt = CastingResourceService.settleVmObserved(actor, paid, Outcome.SUCCESS, List.of(),
                    TeachingLessons.Evidence.NONE, proof::set);
            test.assertTrue(receipt.changed() && proof.get() != null, "real exact private terminal money proof exists");
            rig.assertMana(88, "mandatory floor reserve was returned, not treated as spent heat");
            test.assertFalse(dry.stillValidBefore(prior), "terminal cannot repeat a before-payment staging step");
            test.assertTrue(budget.planned().isEmpty(), "after monetary terminal the original preflight no longer opens");
            test.assertValueEqual(budget.paid(proof.get()).orElseThrow(), planned,
                    "payment binds the same private exact model, not an alternate packet proposal");
            test.assertFalse(dry.matchesSettledHeat(prior, proof.get()), "real money and numeric reconciliation prove no heat");
            rig.write(FOCUS, prediction.focusHeat(), tick);
            test.assertFalse(dry.matchesSettledHeat(prior, proof.get()), "one measured side is insufficient");
            rig.write(RECEIVER, prediction.receiverHeat(), tick);
            test.assertFalse(dry.matchesSettledHeat(prior, null), "correct heat alone is not a paid proof");
            test.assertFalse(dry.matchesSettledHeat(equalButNotSame, proof.get()), "equal old ledger object is not the staged identity");
            test.assertTrue(dry.matchesSettledHeat(prior, proof.get()), "both actual copper cells now exactly match");
            rig.assertBoth(prediction.focusHeat(), prediction.receiverHeat(), "comparing does not write a second time");
            rig.assertMana(88, "comparing never credits a packet remainder, spends twice, or refunds");
            test.assertValueEqual(prior.at(LocalManaExchange.Bank.CASTER), 100 * Q,
                    "read-only bridge never installs a lattice wake or changes the prior");
            test.assertValueEqual(test.getBlockState(NODE).getValue(ManaCrystalNodeBlock.CHARGE), 1,
                    "the only finite node debit was ordinary prior funding");
            test.succeed();
        } finally {
            rig.close();
        }
    }

    @GameTest(template = "empty", timeoutTicks = 25, batch = "reciprocal_copper_authored_preparation_isolated")
    public static void genuineAuthoredCeilingsConstrainOnlyTheBoundedCopperCapability(GameTestHelper test) {
        var rig = new Fixture(test);
        try {
            rig.installAndEarnMana();
            var actor = rig.actor;
            var actual = rig.pointAtCopper();
            var route = ManaExchangeRoute.prepare(actor, rig.pos(NODE), LINK).orElseThrow();
            var grid = route.inputs().grid();
            var prior = new LocalManaExchange.Snapshot(grid, Collections.nCopies(grid.size(),
                    new LocalManaExchange.CellState(50, 50, LocalManaExchange.AMBIENT_MOBILITY_Q8)),
                    new LocalManaExchange.Stores(100 * Q, 100 * Q, 0, 0, 0));
            var editor = CircleAuthoringService.session(actor);
            editor.replaceDraft(authoredDesign(4, 16, 2));
            var inexact = CircleAuthoringService.quote(actor, CastingMethod.BARE).orElseThrow();
            test.assertTrue(inexact.finalCost().mana() == Math.nextUp(21.0)
                            && ReciprocalPaidBudget.q10(inexact.finalCost().mana()) < 0
                            && ReciprocalCopperPublication.captureAuthored(actor).isEmpty()
                            && CastingResourceService.activeCount(actor.getUUID()) == 0,
                    "real marked HEAT 16 quote is not Q10 exact and fails closed before escrow");
            rig.assertMana(100, "nonrepresentable marked quote did not round or debit the actual purse");

            editor.replaceDraft(authoredDesign(3, 12, 2));
            var differentLink = ReciprocalCopperPublication.captureAuthored(actor).orElseThrow();
            var wrong = reserveAuthored(actor, differentLink);
            test.assertTrue(ReciprocalCopperPublication.prepareBounded(differentLink, wrong, route, actual, prior).isEmpty(),
                    "even the exact paid north draft cannot retarget the captured south ray");
            CastingResourceService.settle(actor, wrong, Outcome.POLICY_REJECTED);

            editor.replaceDraft(authoredDesign(4, 12, 2));
            var authored = ReciprocalCopperPublication.captureAuthored(actor).orElseThrow();
            test.assertTrue(authored.quote().finalCost().mana() == 17.0
                            && ReciprocalPaidBudget.q10(authored.quote().finalCost().mana()) == 17 * Q,
                    "real marked HEAT 12 aligned quote is exactly representable without rounding");
            double floor = CastingResourceService.policy().floors().upkeep();
            var arbitrary = reserve(actor, 12, floor);
            test.assertTrue(ReciprocalCopperPublication.prepare(actor, arbitrary, route, actual, LINK, prior).isPresent()
                            && ReciprocalCopperPublication.prepareBounded(authored, arbitrary, route, actual, prior).isEmpty(),
                    "the old dry control accepts arbitrary numerical funding but cannot produce writable authority");
            CastingResourceService.settle(actor, arbitrary, Outcome.POLICY_REJECTED);

            var paid = reserveAuthored(actor, authored);
            var copy = new Reservation(paid.id(), paid.quote(), paid.castingTicks(), paid.funded(), paid.thermal());
            test.assertTrue(ReciprocalCopperPublication.prepareBounded(authored, copy, route, actual, prior).isEmpty(),
                    "no stage could accept a fabricated copy of the exact issued handle");
            var prepared = ReciprocalCopperPublication.prepareBounded(authored, paid, route, actual, prior).orElseThrow();
            var terms = prepared.planned(prior).orElseThrow();
            var pair = prepared.copperStage(prior).orElseThrow();
            var successor = prepared.plannedSuccessor(prior).orElseThrow();
            var dryPacket = prepared.plannedPacket(prior).orElseThrow();
            var equalButDistinct = new LocalManaExchange.Snapshot(prior.grid(), prior.cells(), prior.stores());
            var fine = prepared.plannedFineMath(prior).orElseThrow();
            test.assertTrue(prepared.plannedFineMath(prior).orElseThrow() == fine
                            && prepared.plannedFineMath(equalButDistinct).isEmpty()
                            && fine.project(null).isEmpty(),
                    "pure preallocated math is exact and cannot read without installed custody");
            test.assertTrue(prepared.boundTo(actor, prior, paid) && !prepared.boundTo(actor, equalButDistinct, paid)
                            && !prepared.boundTo(actor, prior, copy),
                    "actual actor, immutable prior reference and issued reservation are jointly bound");
            test.assertTrue(terms.authoredHeat() == 12 && terms.authoredConduct() == 2 && terms.effectiveConduct() == 2
                            && terms.convertedHeat() > 0 && terms.convertedHeat() <= 12
                            && pair.focusAfter().heat() + pair.receiverAfter().heat() - 2 * Energy.AMBIENT == terms.convertedHeat()
                            && pair.receiverAfter().heat() - Energy.AMBIENT == 2,
                    "the production solver is capped by actual native Heat and Conduct");
            test.assertTrue(terms.unusedQuanta() > 0
                            && terms.unusedQuanta() + terms.fieldWasteQuanta() == terms.totals().packetLostQuanta()
                            && terms.totals().packetDepositedQuanta() + terms.totals().packetConvertedQuanta()
                            + terms.totals().packetLostQuanta() == 4 * Q
                            && successor.at(LocalManaExchange.Bank.CASTER) == 100 * Q - terms.totals().baseQuanta()
                            && dryPacket.residualReturnedQuanta() == 0 && dryPacket.heatUnits() == terms.convertedHeat()
                            && dryPacket.steps().size() == route.inputs().authorizedFaces().size(),
                    "the separate unused packet sink cannot become a real purse refund");
            test.assertTrue(prepared.provisionalSuccessor(prior).isEmpty() && prepared.acceptPaid(prior, null).isEmpty(),
                    "pure forecast never proves either provisional heat or paid settlement");
            rig.assertBoth(Energy.AMBIENT, Energy.AMBIENT, "no production write or payment from Stage itself");

            // Fixture invokes the real private transaction directly. A future
            // coordinator still has to own revision installation and terminal effects.
            var token = CastingResourceService.prepareAtomicBarePayment(actor, paid).orElseThrow();
            rig.touchedHeat = true;
            var terminal = CastingResourceService.settleAtomicBareCopper(token, pair,
                    () -> prepared.provisionalSuccessor(prior).orElse(null) == successor);
            test.assertTrue(terminal.settlement().changed() && terminal.payment().isPresent(),
                    "the exact private provisional observations pass the real atomic transaction");
            var matched = prepared.acceptPaid(prior, terminal).orElseThrow();
            test.assertValueEqual(matched.accounting(), terms, "real atomic result confirms the exact capped arithmetic");
            test.assertTrue(prepared.acceptPaid(prior, terminal).isEmpty()
                            && prepared.plannedSuccessor(prior).isEmpty()
                            && prepared.plannedFineMath(prior).isEmpty() && fine.project(null).isEmpty(),
                    "private Stage correlation is one-shot; before gate cannot reopen");
            rig.assertBoth(pair.focusAfter().heat(), pair.receiverAfter().heat(), "both real copper readings committed together");
            rig.assertMana(100 - (double) terms.totals().baseQuanta() / Q, "only actual full base remained spent");
            test.assertValueEqual(prior.at(LocalManaExchange.Bank.CASTER), 100 * Q,
                    "the test does not install ordinary custody or render effects");
            test.succeed();
        } finally {
            rig.close();
        }
    }

    private static MagicCircle authoredDesign(int link, int heat, int conduct) {
        return new MagicCircle(1, "authored_copper", "Authored copper", 1, 8,
                List.of(energy(0, "MANA_COUPLING", 1), energy(1, "HEAT", heat), energy(2, "LINK", link),
                        energy(3, "CONDUCT", conduct), new PlacedSigil(new CircleCoordinate(0, 4), "EXECUTE")));
    }

    private static PlacedSigil energy(int slot, String id, int amount) {
        return new PlacedSigil(new CircleCoordinate(0, slot), "VM_" + id, List.of(CircleValue.number(amount)));
    }

    private static Reservation reserveAuthored(ServerPlayer player, ReciprocalCopperPublication.Authored authored) {
        return CastingResourceService.begin(player, CastingMethod.BARE, authored.baseline(), true,
                false, ItemStack.EMPTY, 0, true).orElseThrow();
    }

    private static Reservation reserve(ServerPlayer player, double mana, double declaredUpkeep) {
        return CastingResourceService.begin(player, CastingMethod.BARE,
                CastingResourceService.baseline(CastingMethod.BARE, mana, 1, declaredUpkeep, 1), true,
                false, ItemStack.EMPTY, 0, true).orElseThrow();
    }

    private static final class Fixture {
        final GameTestHelper test;
        final ServerLevel world;
        final ServerPlayer actor;
        final EmbeddedChannel transport;
        boolean touchedHeat;

        Fixture(GameTestHelper test) {
            this.test = test;
            world = test.getLevel();
            var random = UUID.randomUUID();
            var uuid = new UUID(random.getMostSignificantBits(), random.getLeastSignificantBits() | 1L);
            for (int i = 0; i < 256 && NaturalElementSelector.select(uuid) != Element.FIRE; i++)
                uuid = new UUID(uuid.getMostSignificantBits() + 1, uuid.getLeastSignificantBits());
            test.assertTrue(NaturalElementSelector.select(uuid) == Element.FIRE, "authentic aligned player profile");
            var cookie = CommonListenerCookie.createInitial(
                    new GameProfile(uuid, "copper" + uuid.toString().substring(0, 8)), false);
            var link = new Connection(PacketFlow.SERVERBOUND);
            transport = new EmbeddedChannel(link);
            actor = new ServerPlayer(world.getServer(), world, cookie.gameProfile(), cookie.clientInformation());
            world.getServer().getPlayerList().placeNewPlayer(link, actor, cookie);
        }

        void installAndEarnMana() {
            for (int x = 2; x <= 5; x++) for (int y = 2; y <= 5; y++) for (int z = 1; z <= 5; z++) {
                var local = new BlockPos(x, y, z);
                var p = pos(local);
                test.assertTrue(world.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) != null,
                        "already loaded small disposable test geometry");
                test.setBlock(local, Blocks.AIR);
            }
            test.setBlock(FOCUS, Blocks.COPPER_BLOCK);
            test.setBlock(RECEIVER, Blocks.COPPER_BLOCK);
            test.setBlock(NODE, ProgressionContent.manaCrystalNode().defaultBlockState()
                    .setValue(ManaCrystalNodeBlock.CHARGE, 2));
            actor.setGameMode(GameType.SURVIVAL);
            actor.setNoGravity(true);
            test.assertTrue(!actor.isCreative() && !actor.hasPermissions(2) && ManaData.available(actor) == 0,
                    "actual fresh peaceful survival payer");
            for (var hand : InteractionHand.values()) {
                var item = actor.getItemInHand(hand);
                if (!item.isEmpty()) {
                    int free = actor.getInventory().getFreeSlot();
                    test.assertTrue(free >= 0, "preserve ordinary join items outside hands");
                    actor.getInventory().setItem(free, item);
                    actor.setItemInHand(hand, ItemStack.EMPTY);
                }
            }
            var node = pos(NODE);
            point(new Vec3(node.getX() - .35, node.getY(), node.getZ() + .5), Vec3.atCenterOf(node));
            var shard = new ItemStack(ProgressionContent.manaCrystalShard());
            actor.setItemInHand(InteractionHand.MAIN_HAND, shard);
            test.assertTrue(click(NODE).consumesAction() && shard.isEmpty(), "ordinary capacity shard interaction");
            actor.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            assertMana(0, "the capacity shard minted no funds");
            test.assertTrue(click(NODE).consumesAction(), "ordinary actual empty-hand finite node draw");
            assertMana(100, "node draw supplied the exact ordinary balance");
        }

        BlockHitResult pointAtCopper() {
            var feet = pos(new BlockPos(2, 2, 3));
            var rest = Vec3.atBottomCenterOf(feet);
            var center = Vec3.atCenterOf(pos(FOCUS));
            point(rest, new Vec3(center.x, rest.y + actor.getEyeHeight(), center.z));
            return hit(FOCUS);
        }

        private void point(Vec3 feet, Vec3 aim) {
            actor.setPos(feet);
            actor.lookAt(EntityAnchorArgument.Anchor.EYES, aim);
            actor.connection.teleport(feet.x, feet.y, feet.z, actor.getYRot(), actor.getXRot());
            actor.setDeltaMovement(Vec3.ZERO);
            actor.setKnownMovement(Vec3.ZERO);
        }

        private InteractionResult click(BlockPos target) {
            return actor.gameMode.useItemOn(actor, world, actor.getMainHandItem(), InteractionHand.MAIN_HAND, hit(target));
        }

        private BlockHitResult hit(BlockPos expected) {
            var eye = actor.getEyePosition();
            var end = eye.add(actor.getViewVector(1).scale(4));
            var picked = InstrumentSight.firstLoadedHit(eye, end,
                    (x, z) -> world.getChunkSource().getChunkNow(x, z) != null,
                    (a, b) -> world.clip(new ClipContext(a, b, ClipContext.Block.OUTLINE,
                            ClipContext.Fluid.NONE, actor))).orElseThrow();
            test.assertTrue(picked.getType() == HitResult.Type.BLOCK && picked.getBlockPos().equals(pos(expected)),
                    "actual authenticated eye ray first strikes " + expected);
            return picked;
        }

        BlockPos pos(BlockPos local) { return test.absolutePos(local); }

        void write(BlockPos local, int heat, long tick) {
            touchedHeat = true;
            var p = pos(local);
            ThermalStorage.get(world).write(p, world.getBlockState(p), Energy.Cell.ambient(tick).withHeat(heat), actor);
        }

        void assertBoth(int a, int b, String stage) {
            long tick = world.getGameTime();
            var store = ThermalStorage.get(world);
            test.assertValueEqual(List.of(store.read(pos(FOCUS), test.getBlockState(FOCUS), tick).heat(),
                    store.read(pos(RECEIVER), test.getBlockState(RECEIVER), tick).heat()), List.of(a, b), stage);
        }

        void assertMana(double expected, String stage) {
            double current = ManaData.available(actor);
            test.assertTrue(Math.abs(current - expected) < 1e-8, stage + ": expected " + expected + ", got " + current);
        }

        void close() {
            if (touchedHeat) {
                write(FOCUS, Energy.AMBIENT, world.getGameTime());
                write(RECEIVER, Energy.AMBIENT, world.getGameTime());
            }
            world.getServer().getPlayerList().remove(actor);
            transport.finishAndReleaseAll();
        }
    }
}
