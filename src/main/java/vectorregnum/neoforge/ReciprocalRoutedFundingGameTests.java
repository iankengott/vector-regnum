package vectorregnum.neoforge;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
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
import vectorregnum.core.casting.CastQuote;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.casting.ResourceEscrow.Outcome;
import vectorregnum.core.casting.ResourceEscrow.State;
import vectorregnum.core.physics.Energy;
import vectorregnum.core.physics.LocalManaExchange;
import vectorregnum.core.physics.LocalManaExchange.Bank;
import vectorregnum.core.physics.LocalManaExchange.CellState;
import vectorregnum.core.physics.LocalManaExchange.Snapshot;
import vectorregnum.core.physics.LocalManaExchange.Stores;
import vectorregnum.core.semantic.SemanticOpcode;
import vectorregnum.neoforge.CastingResourceService.PaidCastReceipt;
import vectorregnum.neoforge.CastingResourceService.Reservation;
import vectorregnum.neoforge.progression.ManaCrystalNodeBlock;
import vectorregnum.neoforge.progression.ProgressionContent;

@GameTestHolder(VectorRegnumMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ReciprocalRoutedFundingGameTests {
    private static final BlockPos NODE = new BlockPos(3, 3, 2);
    private static final BlockPos FOCUS = new BlockPos(4, 3, 3);
    private static final BlockPos RECEIVER = FOCUS.south();
    private static final Energy.Face LINK = Energy.Face.SOUTH;
    private static final long Q = LocalManaExchange.QUANTA_PER_MANA;
    private static final long PACKET = 4 * Q;

    @GameTest(template = "empty", timeoutTicks = 35, batch = "reciprocal_routed_funding_isolated")
    public static void finiteOrdinaryDrawFundsExactAuthoredBareQuoteAndCompleteRefund(GameTestHelper test) {
        try (var rig = new Rig(test)) {
            rig.install();
            var actor = rig.actor;
            rig.pointAtCopper();
            rig.edit("new reciprocal_funded_route");
            rig.edit("place 0 0 VM_HEAT");
            rig.edit("parameter 0 0 16");
            rig.edit("place 0 1 VM_LINK");
            rig.edit("parameter 0 1 4");
            rig.edit("place 0 2 VM_CONDUCT");
            rig.edit("parameter 0 2 32");
            rig.edit("place 0 3 EXECUTE");

            var compilation = CircleAuthoringService.compile(actor).vm2();
            test.assertTrue(compilation != null && !compilation.hasErrors(), "ordinary typed editor compiles the new draft");
            var program = compilation.compiledProgram().orElseThrow();
            var steps = program.instructions().stream().map(i -> i.semantic()).filter(java.util.Objects::nonNull)
                    .filter(s -> s.opcode() == SemanticOpcode.ENERGY).map(Energy.Step::read).toList();
            test.assertValueEqual(steps.stream().map(Energy.Step::op).toList(),
                    List.of(Energy.Op.HEAT, Energy.Op.LINK, Energy.Op.CONDUCT), "real compiled route, not an injected program");
            test.assertValueEqual(steps.stream().map(Energy.Step::amount).toList(),
                    List.of(16, 4, 32), "authored exact typed amounts and direction");
            test.assertValueEqual(program.manaCost().total(), 19.25, "actual ordinary compiler aggregate, not a handcrafted baseline");
            test.assertValueEqual(CircleAuthoringService.spellElement(compilation.executionOrder()), Element.FIRE,
                    "explicitly verified inferred elemental pricing context");

            var quote = CircleAuthoringService.quote(actor, CastingMethod.BARE).orElseThrow();
            double base = quote.finalCost().mana();
            double upkeep = quote.finalCost().upkeep();
            test.assertValueEqual(base, 19.25, "actual aligned BARE quote is 19.25 mana; the 1,044-mana demo was a different design");
            test.assertValueEqual(upkeep, CastingResourceService.policy().floors().upkeep(),
                    "zero-duration design reserves only the actual canonical upkeep floor");
            test.assertValueEqual(upkeep, .25, "isolated stock policy canonical upkeep floor");
            test.assertTrue(ReciprocalPaidBudget.q10(base) == 19 * Q + Q / 4
                            && ReciprocalPaidBudget.q10(upkeep) == Q / 4 && PACKET < ReciprocalPaidBudget.q10(base),
                    "both exact Q10 terms permit an actual four-mana sub-budget without rounding");
            test.assertTrue(quote.loadout().totalUnits() == 0 && quote.loadout().offeringUnits() == 0
                            && quote.contributions().isEmpty(),
                    "an actual empty staged inventory, not an override discount or zero-cost quote");

            test.assertTrue(ManaData.available(actor) == 0 && ManaData.attunedSource(actor) == null
                            && reserve(actor, quote).isEmpty() && CastingResourceService.activeCount(actor.getUUID()) == 0
                            && rig.charges() == 1,
                    "valid design alone cannot pay or remotely withdraw the untouched source");
            var firstFocus = rig.hit(FOCUS);
            var geometry = ManaExchangeRoute.prepare(actor, rig.pos(NODE), LINK).orElseThrow();
            test.assertTrue(geometry.binds(actor, firstFocus, LINK), "read-only real sampled copper route before draw");
            var grid = geometry.inputs().grid();
            var opening = new Snapshot(grid, Collections.nCopies(grid.size(), new CellState(50, 50, 256)),
                    new Stores(100 * Q, 0, 0, 0, 0));

            rig.pointAtNode();
            actor.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ProgressionContent.manaCrystalShard()));
            test.assertTrue(rig.use(rig.hit(NODE)).consumesAction() && actor.getMainHandItem().isEmpty(),
                    "normal held shard capacity progression, no spendable mana injected");
            test.assertTrue(ManaData.available(actor) == 0 && ManaData.capacity(actor) == vectorregnum.neoforge.progression.ManaDrawRules.CAPACITY_PER_SHARD
                            && ManaData.attunedSource(actor) == null && rig.charges() == 1,
                    "the shard neither grants mana nor consumes a node charge");
            var nodeHit = rig.hit(NODE);
            var draw = ManaExchangeNodeDraw.begin(actor, nodeHit, opening).orElseThrow();
            var ordinary = rig.use(nodeHit);
            var receipt = ManaExchangeNodeDraw.finish(draw, ordinary).orElseThrow();
            var postDraw = receipt.acceptAgainst(opening).orElseThrow();
            test.assertValueEqual(receipt.accounting(), new ManaExchangeNodeDraw.Accounting(100 * Q, 100 * Q, 0),
                    "witness reads the actual one-shot node debit and independent real purse credit");
            test.assertTrue(rig.charges() == 0 && ManaData.available(actor) == 100
                            && rig.pos(NODE).equals(ManaData.attunedSource(actor)),
                    "one intentional live block use attunes and exhausts the sole source");
            test.assertTrue(postDraw.at(Bank.NODE) == 0 && postDraw.at(Bank.CASTER) == 100 * Q
                            && postDraw.cells().equals(opening.cells())
                            && postDraw.accountedQuanta() == opening.accountedQuanta(),
                    "ordinary draw is a separate conserved transaction with no ambient wake");

            var focusHit = rig.pointAtCopper();
            var route = ManaExchangeRoute.prepare(actor, rig.pos(NODE), LINK).orElseThrow();
            test.assertTrue(route.inputs().grid().equals(grid) && route.binds(actor, focusHit, LINK),
                    "same concrete route and now-depleted visible source still qualify geometrically");
            var issued = reserve(actor, quote).orElseThrow();
            try {
                test.assertValueEqual(issued.quote(), quote, "ordinary editor quote equals exact issued thermal BARE escrow");
                test.assertTrue(issued.funded() && issued.thermal() && ManaData.available(actor) == 100 - base - upkeep
                                && CastingResourceService.activeCount(actor.getUUID()) == 1 && rig.charges() == 0,
                        "reserve comes only from prior real draw; no extra finite or alternate attuned top-up");
                var dry = ReciprocalCopperPublication.prepare(actor, issued, route, focusHit, LINK, postDraw)
                        .orElseThrow();
                test.assertTrue(ReciprocalPaidBudget.capture(actor, issued, postDraw, PACKET).isPresent()
                                && dry.stillValidBefore(postDraw),
                        "route authority, completed draw and issued real quote pass separate read-only gates");
                var plan = dry.prediction();
                test.assertTrue(plan.packetQuanta() == PACKET && plan.exactBaseQuanta() == ReciprocalPaidBudget.q10(base)
                                && plan.otherBaseQuanta() == plan.exactBaseQuanta() - PACKET
                                && plan.focusHeat() > Energy.AMBIENT && plan.receiverHeat() > Energy.AMBIENT,
                        "dry nonzero prediction separates the configured four-mana packet from actual other spend");
                rig.assertAmbient("authoring, quoting, real reserve and dry admission left both physical copper cells alone");

                var paidReceipt = new AtomicReference<PaidCastReceipt>();
                var refunded = CastingResourceService.settleVmObserved(actor, issued, Outcome.POLICY_REJECTED,
                        List.of(), TeachingLessons.Evidence.NONE, paidReceipt::set);
                test.assertTrue(refunded.changed() && refunded.state() == State.REFUNDED && paidReceipt.get() == null,
                        "ordinary complete exact refund closes real escrow and emits no paid success proof");
                test.assertFalse(CastingResourceService.settle(actor, issued, Outcome.POLICY_REJECTED).changed(),
                        "a repeated refund cannot credit twice");
                test.assertTrue(ManaData.available(actor) == 100 && rig.charges() == 0
                                && rig.pos(NODE).equals(ManaData.attunedSource(actor))
                                && CastingResourceService.activeCount(actor.getUUID()) == 0
                                && !NeoForgeVmService.hasActiveSpell(actor.getUUID()) && !dry.stillValidBefore(postDraw),
                        "refund restores only cast base plus floor; earlier draw and attunement stay settled");
                test.assertTrue(postDraw.at(Bank.CASTER) == 100 * Q && postDraw.at(Bank.NODE) == 0
                                && postDraw.at(Bank.IN_FLIGHT) == 0 && postDraw.cells().equals(opening.cells())
                                && postDraw.accountedQuanta() == opening.accountedQuanta(),
                        "no dry or refunded attempt installs a wake, packet or debit in the retained opening");
                rig.assertAmbient("refund did not mutate either copper contact");
            } finally {
                if (CastingResourceService.isLiveExactReservation(actor, issued))
                    CastingResourceService.settle(actor, issued, Outcome.POLICY_REJECTED);
            }
            test.succeed();
        }
    }

    private static java.util.Optional<Reservation> reserve(ServerPlayer actor, CastQuote productionQuote) {
        // Preserve the actual editor quote's pre-reagent baseline in the
        // ordinary service; no custom CastCost, discount or chosen escrow row.
        return CastingResourceService.begin(actor, CastingMethod.BARE, productionQuote.undiscounted(),
                true, true, ItemStack.EMPTY, 0, true);
    }

    private static UUID firePlayerId() {
        // Pick a disposable alignment control before login; the ordinary login
        // assigns its natural element. Never rewrite a player's attachment.
        for (int i = 0; i < 256; i++) {
            var choice = UUID.randomUUID();
            if (NaturalElementSelector.select(choice) == Element.FIRE) return choice;
        }
        throw new IllegalStateException("could not obtain a Fire-aligned disposable identity");
    }

    private static final class Rig implements AutoCloseable {
        private final GameTestHelper test;
        private final ServerLevel world;
        private final ServerPlayer actor;
        private final EmbeddedChannel channel;

        Rig(GameTestHelper test) {
            this.test = test;
            world = test.getLevel();
            var uuid = firePlayerId();
            var cookie = CommonListenerCookie.createInitial(
                    new GameProfile(uuid, "fund" + uuid.toString().substring(0, 8)), false);
            var connection = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(connection);
            actor = new ServerPlayer(world.getServer(), world, cookie.gameProfile(), cookie.clientInformation());
            world.getServer().getPlayerList().placeNewPlayer(connection, actor, cookie);
            actor.setGameMode(GameType.SURVIVAL);
            actor.setNoGravity(true);
        }

        void install() {
            test.assertTrue(ManaData.naturalElement(actor) == Element.FIRE && !actor.hasPermissions(2)
                            && !actor.isCreative() && ManaData.capacity(actor) == 0 && ManaData.available(actor) == 0,
                    "normal aligned survival login with neither capacity nor spendable mana");
            for (var hand : InteractionHand.values()) {
                var held = actor.getItemInHand(hand);
                if (held.isEmpty()) continue;
                int free = actor.getInventory().getFreeSlot();
                test.assertTrue(free >= 0, "preserve existing login items outside the hands");
                actor.getInventory().setItem(free, held);
                actor.setItemInHand(hand, ItemStack.EMPTY);
            }
            for (int x = 2; x <= 5; x++) for (int y = 2; y <= 5; y++) for (int z = 1; z <= 5; z++) {
                var relative = new BlockPos(x, y, z);
                var p = pos(relative);
                test.assertTrue(world.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) != null,
                        "fit the fixture inside already loaded test chunks");
                test.setBlock(relative, Blocks.AIR);
            }
            test.setBlock(FOCUS, Blocks.COPPER_BLOCK);
            test.setBlock(RECEIVER, Blocks.COPPER_BLOCK);
            test.setBlock(NODE, ProgressionContent.manaCrystalNode().defaultBlockState()
                    .setValue(ManaCrystalNodeBlock.NATURAL, false).setValue(ManaCrystalNodeBlock.CHARGE, 1)
                    .setValue(ManaCrystalNodeBlock.AFFINITY, ManaData.channelAffinity(actor)));
            assertAmbient("fresh copper starts ambient");
        }

        private BlockPos pos(BlockPos p) { return test.absolutePos(p); }

        private int charges() { return test.getBlockState(NODE).getValue(ManaCrystalNodeBlock.CHARGE); }

        private void pointAtNode() {
            var node = pos(NODE);
            aim(new Vec3(node.getX() - .35, node.getY(), node.getZ() + .5), Vec3.atCenterOf(node));
        }

        private BlockHitResult pointAtCopper() {
            var feet = Vec3.atBottomCenterOf(pos(new BlockPos(2, 2, 3)));
            var center = Vec3.atCenterOf(pos(FOCUS));
            aim(feet, new Vec3(center.x, feet.y + actor.getEyeHeight(), center.z));
            return hit(FOCUS);
        }

        private void aim(Vec3 feet, Vec3 at) {
            actor.setPos(feet);
            actor.lookAt(EntityAnchorArgument.Anchor.EYES, at);
            actor.connection.teleport(feet.x, feet.y, feet.z, actor.getYRot(), actor.getXRot());
            actor.setDeltaMovement(Vec3.ZERO);
            actor.setKnownMovement(Vec3.ZERO);
        }

        private BlockHitResult hit(BlockPos expected) {
            var eye = actor.getEyePosition();
            var end = eye.add(actor.getViewVector(1).scale(4));
            var first = InstrumentSight.firstLoadedHit(eye, end,
                    (x, z) -> world.getChunkSource().getChunkNow(x, z) != null,
                    (a, b) -> world.clip(new ClipContext(a, b, ClipContext.Block.OUTLINE,
                            ClipContext.Fluid.NONE, actor))).orElseThrow();
            test.assertTrue(first.getType() == HitResult.Type.BLOCK && first.getBlockPos().equals(pos(expected)),
                    "real visible camera first contact: " + expected);
            return first;
        }

        private InteractionResult use(BlockHitResult hit) {
            return actor.gameMode.useItemOn(actor, world, actor.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
        }

        private void edit(String suffix) {
            try {
                int result = world.getServer().getCommands().getDispatcher().execute("vectorregnum circle " + suffix,
                        actor.createCommandSourceStack().withPermission(0));
                test.assertValueEqual(result, 1, "ordinary nonoperator editor command " + suffix);
            } catch (CommandSyntaxException e) {
                test.fail("editor command failed: " + suffix + ": " + e.getMessage());
            }
        }

        private void assertAmbient(String reason) {
            var a = ThermalStorage.get(world).read(pos(FOCUS), test.getBlockState(FOCUS), world.getGameTime());
            var b = ThermalStorage.get(world).read(pos(RECEIVER), test.getBlockState(RECEIVER), world.getGameTime());
            test.assertTrue(a.heat() == Energy.AMBIENT && b.heat() == Energy.AMBIENT
                            && a.insulatedUntil() == 0 && b.insulatedUntil() == 0, reason);
        }

        @Override public void close() {
            world.getServer().getPlayerList().remove(actor);
            channel.finishAndReleaseAll();
        }
    }
}
