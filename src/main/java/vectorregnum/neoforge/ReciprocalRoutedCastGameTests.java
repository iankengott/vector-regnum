package vectorregnum.neoforge;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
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
import vectorregnum.core.casting.ResourceEscrow;
import vectorregnum.core.physics.Energy;
import vectorregnum.core.physics.LocalManaExchange;
import vectorregnum.core.physics.LocalManaExchange.Bank;
import vectorregnum.core.physics.LocalManaExchange.CellState;
import vectorregnum.core.physics.LocalManaExchange.Edge;
import vectorregnum.neoforge.progression.ManaCrystalNodeBlock;
import vectorregnum.neoforge.progression.ManaDrawRules;
import vectorregnum.neoforge.progression.ProgressionContent;

@GameTestHolder(VectorRegnumMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ReciprocalRoutedCastGameTests {
    private static final long Q = LocalManaExchange.QUANTA_PER_MANA;
    private static final long PACKET = 4 * Q;
    private static final BlockPos NODE = new BlockPos(2, 2, 2);
    private static final BlockPos FOCUS = new BlockPos(4, 3, 3);
    private static final BlockPos RECEIVER = FOCUS.south();
    private static final BlockPos SCREEN = FOCUS.west();
    private static final Energy.Face LINK = Energy.Face.SOUTH;

    @GameTest(template = "empty", batch = "reciprocal_routed_cast_success_isolated", timeoutTicks = 32)
    public static void ordinaryDrawAndAuthoredQuoteCommitOneReciprocalRevision(GameTestHelper test) {
        exercise(test, false);
    }

    @GameTest(template = "empty", batch = "reciprocal_routed_cast_veto_isolated", timeoutTicks = 32)
    public static void paidOccludedRouteRefundsWithoutUndoingTheEarlierDraw(GameTestHelper test) {
        exercise(test, true);
    }

    private static void exercise(GameTestHelper test, boolean blocked) {
        var scene = new Scene(test);
        scene.guard(() -> {
            scene.setup();
            var payer = scene.player;
            var focusHit = scene.pointAtCopper();
            var route = ManaExchangeRoute.prepare(payer, scene.pos(NODE), LINK).orElseThrow().inputs();
            var cells = new ArrayList<CellState>(route.grid().size());
            for (int i = 0; i < route.grid().size(); i++) {
                boolean physical = route.orderedCells().contains(i) || route.receiverCell() == i;
                long regional = physical ? 48 : 0;
                cells.add(new CellState(regional, regional, LocalManaExchange.AMBIENT_MOBILITY_Q8));
            }
            var domain = UUID.randomUUID();
            var handle = ReciprocalManaTrialState.openRouted(payer, domain, scene.pos(NODE),
                    focusHit, LINK, cells).orElseThrow();
            var initial = ReciprocalManaTrialState.view(payer, handle, domain).orElseThrow();
            var openingEye = payer.getEyePosition();
            var realNodeHit = scene.pointAtNode();
            test.assertTrue(openingEye.equals(payer.getEyePosition()),
                    "ordinary node use turns the eye without leaving the audited opening occupancy");
            var draw = ReciprocalManaTrialState.beginDraw(payer, handle, domain, initial, realNodeHit).orElseThrow();
            var actualDraw = scene.click(realNodeHit);
            test.assertTrue(actualDraw.consumesAction(), "genuine empty-hand use of finite source");
            var prior = ReciprocalManaTrialState.installDraw(payer, handle, domain, draw, actualDraw).orElseThrow();
            test.assertTrue(prior.generation() == 1 && scene.charges() == 1
                            && prior.snapshot().at(Bank.NODE) == 100 * Q && prior.snapshot().at(Bank.CASTER) == 100 * Q
                            && ManaData.available(payer) == 100 && scene.pos(NODE).equals(ManaData.attunedSource(payer))
                            && prior.snapshot().cells().equals(cells),
                    "actual one-charge debit and purse credit advanced custody without disturbing the local field");
            var firstInDrawTick = scene.pointAtCopper();
            test.assertTrue(ReciprocalRoutedCast.begin(payer, handle, domain, prior, firstInDrawTick).isEmpty(),
                    "a draw must predate routed reservation");

            test.runAfterDelay(2, () -> scene.guard(() -> {
                var aimed = scene.pointAtCopper();
                scene.edit("parameter 0 1 124");
                var unfunded = CircleAuthoringService.quote(payer, CastingMethod.BARE).orElseThrow();
                double wouldNeed = unfunded.finalCost().mana() + unfunded.finalCost().upkeep();
                int linkedOffer = ManaDrawRules.offeredMana(
                        ManaCrystalNodeBlock.MANA_PER_CHARGE,
                        payer.position().distanceTo(Vec3.atCenterOf(scene.pos(NODE))),
                        test.getBlockState(NODE).getValue(ManaCrystalNodeBlock.AFFINITY), ManaData.channelAffinity(payer));
                test.assertTrue(ReciprocalPaidBudget.q10(unfunded.finalCost().mana()) >= 0
                                && wouldNeed > 100 && wouldNeed <= 100 + linkedOffer && ManaData.capacity(payer) == 2 * ManaDrawRules.CAPACITY_PER_SHARD,
                        "an ordinary top-up really could charge the live linked source");
                test.assertTrue(ReciprocalRoutedCast.begin(payer, handle, domain, prior, aimed).isEmpty()
                                && scene.charges() == 1 && ManaData.available(payer) == 100
                                && CastingResourceService.activeCount(payer.getUUID()) == 0
                                && ReciprocalManaTrialState.view(payer, handle, domain).orElseThrow() == prior,
                        "insufficient recorded draw must not trigger ordinary automatic filling");
                scene.edit("parameter 0 1 12");
                var quote = CircleAuthoringService.quote(payer, CastingMethod.BARE).orElseThrow();
                double base = quote.finalCost().mana();
                double floor = quote.finalCost().upkeep();
                long baseQ = ReciprocalPaidBudget.q10(base);
                test.assertTrue(baseQ > PACKET && floor == CastingResourceService.policy().floors().upkeep(),
                        "genuine authored quote includes bounded packet plus ordinary work and mandatory floor");
                var copiedPrior = new ReciprocalManaTrialState.Revision(prior.generation(), prior.snapshot());
                test.assertTrue(ReciprocalRoutedCast.begin(payer, handle, domain, copiedPrior, aimed).isEmpty(),
                        "same values without exact prior revision cannot reserve");
                try (var attempt = ReciprocalRoutedCast.begin(payer, handle, domain, prior, aimed).orElseThrow()) {
                    test.assertTrue(ManaData.available(payer) == 100 - base - floor
                                    && CastingResourceService.activeCount(payer.getUUID()) == 1
                                    && CastingResourceService.reservedMana(payer.getUUID()) == base + floor,
                            "real authored base and floor held, not merely a dry quote");
                    test.assertTrue(ReciprocalRoutedCast.begin(payer, handle, domain, prior, aimed).isEmpty(),
                            "parallel use of the same exact revision cannot reenter reserve");
                    scene.ambient("genuine reserve and private preparation do not publish heat");

                    if (blocked) test.setBlock(SCREEN, Blocks.STONE);
                    var result = attempt.finish();
                    if (blocked) {
                        test.assertTrue(result.status() == ReciprocalRoutedCast.Status.REFUNDED
                                        && result.publication().isEmpty()
                                        && ManaData.available(payer) == 100
                                        && CastingResourceService.activeCount(payer.getUUID()) == 0,
                                "real midway obstruction returns the exact base and floor without publication");
                        scene.ambient("blocked paid attempt never warms either copper cell");
                        test.assertBlockPresent(Blocks.STONE, SCREEN);
                        test.setBlock(SCREEN, Blocks.AIR);
                        test.assertTrue(ReciprocalManaTrialState.view(payer, handle, domain).orElseThrow() == prior,
                                "exact pre-cast postdraw revision survives refusal");
                    } else {
                        test.assertTrue(result.status() == ReciprocalRoutedCast.Status.COMMITTED,
                                "genuine paid copper and exact custody commit as one experiment");
                        var publication = result.publication().orElseThrow();
                        var observed = ReciprocalManaTrialState.view(payer, handle, domain).orElseThrow();
                        test.assertTrue(observed == publication.revision() && observed.generation() == 2
                                        && ManaData.available(payer) == 100 - base
                                        && publication.payment().orElseThrow().baseMana() == base
                                        && publication.payment().orElseThrow().upkeepReturned() == floor
                                        && publication.payment().orElseThrow().upkeepClaimed() == 0
                                        && CastingResourceService.activeCount(payer.getUUID()) == 0,
                                "published revision installed once and actual terminal returned only unused floor");
                        var next = observed.snapshot();
                        var packet = publication.packet();
                        test.assertTrue(packet.releasedQuanta() == PACKET && packet.residualReturnedQuanta() == 0
                                        && packet.steps().size() == route.authorizedFaces().size()
                                        && packet.convertedQuanta() + packet.lostQuanta() + packet.depositedQuanta() == PACKET
                                        && next.cellQuanta() - prior.snapshot().cellQuanta() == packet.depositedQuanta()
                                        && next.at(Bank.NODE) == 100 * Q && next.at(Bank.IN_FLIGHT) == 0
                                        && next.at(Bank.CASTER) == prior.snapshot().at(Bank.CASTER) - baseQ
                                        && next.at(Bank.CONVERTED) == packet.convertedQuanta()
                                        && next.at(Bank.LOST) == baseQ - PACKET + packet.lostQuanta()
                                        && next.accountedQuanta() == prior.snapshot().accountedQuanta(),
                                "signed packet crossings are not stock; ordinary work is accounted once");
                        long carried = PACKET;
                        for (int i = 0; i < packet.steps().size(); i++) {
                            int departure = route.orderedCells().get(i);
                            int arrival = route.orderedCells().get(i + 1);
                            var crossing = packet.steps().get(i);
                            test.assertTrue(crossing.face().equals(new Edge(departure, arrival))
                                            && crossing.signedCarriedQuanta() == (departure < arrival ? carried : -carried)
                                            && next.cells().get(arrival).manaQuanta() - prior.snapshot().cells().get(arrival).manaQuanta()
                                                == crossing.depositedQuanta(),
                                    "actual signed traversed face before arrival deposit");
                            carried = crossing.remainingQuanta();
                        }
                        test.assertTrue(scene.heat(FOCUS) > Energy.AMBIENT && scene.heat(RECEIVER) > Energy.AMBIENT
                                        && scene.heat(FOCUS) + scene.heat(RECEIVER) - 2 * Energy.AMBIENT == packet.heatUnits(),
                                "one exact committed physical copper pair received the actual paid heat");
                    }
                    test.assertTrue(attempt.finish().status() == ReciprocalRoutedCast.Status.IGNORED
                                    && scene.charges() == 1 && scene.pos(NODE).equals(ManaData.attunedSource(payer)),
                            "replaying terminal does nothing and the prior node draw remains settled");
                }
                if (blocked) {
                    var restoredAim = scene.pointAtCopper();
                    try (var externallyClosed = ReciprocalRoutedCast.begin(payer, handle, domain, prior,
                            restoredAim).orElseThrow()) {
                        test.assertValueEqual(CastingResourceService.refundOwner(payer, ResourceEscrow.Outcome.OWNER_LIFECYCLE),
                                1, "existing exact lifecycle settles the private attempt before it finishes");
                        var ignored = externallyClosed.finish();
                        test.assertTrue(ignored.status() == ReciprocalRoutedCast.Status.IGNORED
                                        && ignored.publication().isEmpty() && ManaData.available(payer) == 100
                                        && CastingResourceService.activeCount(payer.getUUID()) == 0
                                        && ReciprocalManaTrialState.view(payer, handle, domain).orElseThrow() == prior,
                                "already closed hold is neither a new refund nor misleadingly pending");
                    }
                    scene.ambient("external cleanup did not apply either staged heat cell");
                }
                scene.close();
                test.succeed();
            }));
        });
    }

    private static UUID fireAlignedIdentity() {
        var seed = UUID.randomUUID();
        for (int offset = 0; offset < 256; offset++) {
            var candidate = new UUID(seed.getMostSignificantBits() + offset, seed.getLeastSignificantBits() | 1L);
            if (NaturalElementSelector.select(candidate) == Element.FIRE) return candidate;
        }
        throw new IllegalStateException("No Fire-aligned fixture identity");
    }

    private static final class Scene implements AutoCloseable {
        private final GameTestHelper test;
        private final ServerLevel world;
        private final ServerPlayer player;
        private final EmbeddedChannel channel;
        private boolean closed;

        Scene(GameTestHelper test) {
            this.test = test;
            world = test.getLevel();
            var id = fireAlignedIdentity();
            var cookie = CommonListenerCookie.createInitial(
                    new GameProfile(id, "route" + id.toString().substring(0, 8)), false);
            var connection = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(connection);
            player = new ServerPlayer(world.getServer(), world, cookie.gameProfile(), cookie.clientInformation());
            world.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
            player.setGameMode(GameType.SURVIVAL);
            player.setNoGravity(true);
        }

        void setup() {
            test.assertTrue(!player.hasPermissions(2) && !player.isCreative() && ManaData.capacity(player) == 0
                    && ManaData.available(player) == 0 && ManaData.naturalElement(player) == Element.FIRE,
                    "real aligned connected nonoperator without free mana");
            for (var hand : InteractionHand.values()) {
                var held = player.getItemInHand(hand);
                if (held.isEmpty()) continue;
                int free = player.getInventory().getFreeSlot();
                test.assertTrue(free >= 0, "keep starter items outside both hands");
                player.getInventory().setItem(free, held);
                player.setItemInHand(hand, ItemStack.EMPTY);
            }
            for (int x = 2; x <= 5; x++) for (int y = 2; y <= 5; y++) for (int z = 1; z <= 5; z++) {
                var local = new BlockPos(x, y, z);
                var at = pos(local);
                var chunk = world.getChunkSource().getChunkNow(at.getX() >> 4, at.getZ() >> 4);
                test.assertTrue(chunk != null && chunk.getBlockEntities().get(at) == null,
                        "fixture touches only preloaded cells and no existing device");
                test.setBlock(local, Blocks.AIR);
            }
            test.setBlock(FOCUS, Blocks.COPPER_BLOCK);
            test.setBlock(RECEIVER, Blocks.COPPER_BLOCK);
            test.setBlock(NODE, ProgressionContent.manaCrystalNode().defaultBlockState()
                    .setValue(ManaCrystalNodeBlock.NATURAL, false).setValue(ManaCrystalNodeBlock.CHARGE, 2)
                    .setValue(ManaCrystalNodeBlock.AFFINITY, ManaData.channelAffinity(player)));

            var node = pointAtNode();
            var physicalShards = new ItemStack(ProgressionContent.manaCrystalShard(), 2);
            player.setItemInHand(InteractionHand.MAIN_HAND, physicalShards);
            test.assertTrue(click(node).consumesAction() && physicalShards.getCount() == 1
                            && ManaData.capacity(player) == ManaDrawRules.CAPACITY_PER_SHARD && click(node).consumesAction()
                            && physicalShards.isEmpty() && ManaData.capacity(player) == 2 * ManaDrawRules.CAPACITY_PER_SHARD
                            && ManaData.available(player) == 0 && charges() == 2,
                    "two real shard uses give capacity only; both source charges remain");
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            edit("new witnessed_reciprocal_route");
            edit("place 0 0 VM_MANA_COUPLING");
            edit("parameter 0 0 1");
            edit("place 0 1 VM_HEAT");
            edit("parameter 0 1 12");
            edit("place 0 2 VM_LINK");
            edit("parameter 0 2 4");
            edit("place 0 3 VM_CONDUCT");
            edit("parameter 0 3 32");
            edit("place 0 4 EXECUTE");
            ambient("plain copper pair starts ambient");
        }

        BlockPos pos(BlockPos at) { return test.absolutePos(at); }
        int charges() { return test.getBlockState(NODE).getValue(ManaCrystalNodeBlock.CHARGE); }

        BlockHitResult pointAtNode() {
            aim(anchorFeet(), Vec3.atCenterOf(pos(NODE)));
            return hit(NODE);
        }

        BlockHitResult pointAtCopper() {
            var feet = anchorFeet();
            var center = Vec3.atCenterOf(pos(FOCUS));
            aim(feet, new Vec3(center.x, feet.y + player.getEyeHeight(), feet.z));
            return hit(FOCUS);
        }

        private Vec3 anchorFeet() {
            return Vec3.atBottomCenterOf(pos(new BlockPos(2, 2, 3))).add(0, 0, -.25);
        }

        private void aim(Vec3 feet, Vec3 at) {
            player.setPos(feet);
            player.lookAt(EntityAnchorArgument.Anchor.EYES, at);
            player.connection.teleport(feet.x, feet.y, feet.z, player.getYRot(), player.getXRot());
            player.setDeltaMovement(Vec3.ZERO);
            player.setKnownMovement(Vec3.ZERO);
        }

        private BlockHitResult hit(BlockPos expected) {
            var eye = player.getEyePosition();
            var end = eye.add(player.getViewVector(1).scale(4));
            var first = InstrumentSight.firstLoadedHit(eye, end,
                    (x, z) -> world.getChunkSource().getChunkNow(x, z) != null,
                    (a, b) -> world.clip(new ClipContext(a, b, ClipContext.Block.COLLIDER,
                            ClipContext.Fluid.NONE, player))).orElseThrow();
            test.assertTrue(first.getType() == HitResult.Type.BLOCK && first.getBlockPos().equals(pos(expected)),
                    "real visible first collider at " + expected);
            return first;
        }

        InteractionResult click(BlockHitResult hit) {
            return player.gameMode.useItemOn(player, world, player.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
        }

        private void edit(String suffix) {
            try {
                int result = world.getServer().getCommands().getDispatcher().execute("vectorregnum circle " + suffix,
                        player.createCommandSourceStack().withPermission(0));
                test.assertValueEqual(result, 1, "ordinary typed editor " + suffix);
            } catch (CommandSyntaxException error) {
                test.fail("ordinary typed edit failed: " + suffix + ": " + error.getMessage());
            }
        }

        int heat(BlockPos contact) {
            return ThermalStorage.get(world).read(pos(contact), test.getBlockState(contact), world.getGameTime()).heat();
        }

        void ambient(String why) {
            test.assertTrue(heat(FOCUS) == Energy.AMBIENT && heat(RECEIVER) == Energy.AMBIENT, why);
        }

        void guard(Runnable body) {
            try { body.run(); }
            catch (RuntimeException | Error failure) { close(); throw failure; }
        }

        @Override public void close() {
            if (closed) return;
            closed = true;
            if (world.getServer().getPlayerList().getPlayer(player.getUUID()) == player)
                world.getServer().getPlayerList().remove(player);
            channel.finishAndReleaseAll();
        }
    }
}
