package vectorregnum.neoforge.gametest;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPromise;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.ChannelAttributes;
import vectorregnum.core.casting.CastQuote;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.physics.AmbientManaField;
import vectorregnum.core.physics.Energy;
import vectorregnum.core.presentation.PresentationTraceKind;
import vectorregnum.neoforge.AmbientManaWorld;
import vectorregnum.neoforge.CastingResourceService;
import vectorregnum.neoforge.CircleAuthoringService;
import vectorregnum.neoforge.LooseMana;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.ThermalStorage;
import vectorregnum.neoforge.VectorRegnumContent;
import vectorregnum.neoforge.presentation.PresentationTracePayload;

/** Paid in-world comparison: ambient conversion changes output, not measured copper conduction. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class ManaThermalCurrentObserverGameTests {
    private static final int INPUT = 256;
    private static final int AMBIENT = Energy.AMBIENT;
    private static final double FUNDS = 5_000;
    private static final List<Direction> HORIZONTAL =
            List.of(Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST);

    private record Site(BlockPos focus, AmbientManaField.Sample ambient) {}
    private record Pair(Site first, Site second, Direction direction, double score) {}
    private record Trial(BlockPos focus, Direction direction, boolean coupled, boolean goggles, int realized) {
        BlockPos receiver() { return focus.relative(direction); }
        int transfer() { return realized / 2; }
        Heat expected() { return new Heat(AMBIENT + realized - transfer(), AMBIENT + transfer()); }
    }
    private record Heat(int source, int receiver) {}
    private record Observed(PresentationTracePayload trace, Heat committed, AmbientManaField.Sample ambient) {}

    @GameTest(template = "empty", timeoutTicks = 210, batch = "mana_thermal_current_observer_isolated")
    public void paidDirectionChangesConversionButOnlyActualHeatMovesAndGogglesDoNotAlterLegacy(GameTestHelper test) {
        var viewer = connect(test);
        try {
            var sites = new ArrayList<Site>();
            for (int x : new int[] {1, 3, 5}) {
                for (int z : new int[] {1, 3, 5}) {
                    BlockPos focus = new BlockPos(x, 2, z);
                    test.setBlock(focus, Blocks.COPPER_BLOCK);
                    aim(test, viewer.player, focus);
                    AmbientManaWorld.sampleForCast(viewer.player, test.absolutePos(focus),
                            AmbientManaField.Scale.MIDDLE).ifPresent(sample -> sites.add(new Site(focus, sample)));
                }
            }
            Pair best = mostAlignedPair(sites);
            test.assertTrue(best != null, "no same-axis mirrored pair with a real whole-unit contrast; admitted="
                    + sites.size() + ", strongest projected current="
                    + sites.stream().flatMapToDouble(site -> HORIZONTAL.stream()
                            .mapToDouble(side -> projection(site.ambient(), side))).max().orElse(Double.NaN));
            Direction aiding = best.direction();
            Direction opposed = aiding.getOpposite();
            var a = new Trial(best.first().focus(), aiding, true, false, realized(best.first().ambient(), aiding));
            var b = new Trial(best.second().focus(), opposed, true, false, realized(best.second().ambient(), opposed));
            test.assertTrue(a.transfer() > b.transfer(), "observed opposite signed current must change delivered heat");
            var legacy = chooseControl(test, sites, aiding, false, List.of(a, b));
            var wearer = chooseControl(test, sites, opposed, true, List.of(a, b, legacy));
            var trials = List.of(a, b, legacy, wearer);
            for (var t : trials) test.setBlock(t.receiver(), Blocks.COPPER_BLOCK);
            run(test, viewer, trials, 0, null, null);
        } catch (RuntimeException | AssertionError failure) {
            viewer.close();
            throw failure;
        }
    }

    private static Pair mostAlignedPair(List<Site> sites) {
        Pair best = null;
        for (int i = 0; i < sites.size(); ++i) {
            for (int j = i + 1; j < sites.size(); ++j) {
                var a = sites.get(i);
                var b = sites.get(j);
                for (var direction : HORIZONTAL) {
                    double score = Math.min(projection(a.ambient(), direction), projection(b.ambient(), direction));
                    var reverse = direction.getOpposite();
                    if (score <= 1e-12 || realized(a.ambient(), direction) / 2 <= realized(b.ambient(), reverse) / 2
                            || a.focus().relative(direction).equals(b.focus().relative(reverse))) continue;
                    if (best == null || score > best.score()) best = new Pair(a, b, direction, score);
                }
            }
        }
        return best;
    }

    private static Trial chooseControl(GameTestHelper test, List<Site> sites, Direction direction,
            boolean goggles, List<Trial> occupied) {
        for (var site : sites) {
            var t = new Trial(site.focus(), direction, false, goggles, INPUT);
            boolean overlaps = occupied.stream().anyMatch(other -> other.focus().equals(t.focus())
                    || other.receiver().equals(t.focus()) || other.focus().equals(t.receiver())
                    || other.receiver().equals(t.receiver()));
            if (!overlaps) return t;
        }
        test.fail("the fixture has no fresh distinct copper control for " + direction + "; admitted=" + sites.size());
        throw new AssertionError("no fresh copper control");
    }

    @GameTest(template = "empty", timeoutTicks = 65, batch = "mana_thermal_current_refund_isolated")
    public void paidCouplingRefundsExactlyWhenSolidCoverBlocksTheTargetDuringWindup(GameTestHelper test) {
        var viewer = connect(test);
        var focus = new BlockPos(3, 2, 3);
        var target = new Trial(focus, Direction.EAST, true, false, 0);
        var cover = focus.above();
        var original = test.getLevel().getBlockState(test.absolutePos(cover));
        try {
            test.setBlock(focus, Blocks.COPPER_BLOCK);
            test.setBlock(target.receiver(), Blocks.COPPER_BLOCK);
            test.setBlock(cover, Blocks.AIR);
            test.setBlock(cover.relative(Direction.EAST), Blocks.AIR);
            aim(test, viewer.player, focus);
            var p = viewer.player;
            test.assertTrue(AmbientManaWorld.sampleForCast(p, test.absolutePos(focus),
                    AmbientManaField.Scale.MIDDLE).isPresent(), "original focus really allows a current sample");
            ManaData.setForTesting(p, FUNDS, FUNDS);
            var quote = prepare(test, p, target);
            viewer.active = target;
            command(test, p, "circle cast");
            double committed = quote.finalCost().mana() + quote.finalCost().upkeep();
            test.assertTrue(Math.abs(FUNDS - ManaData.available(p) - committed) < 1e-6,
                    "exact paid mana and upkeep were reserved");
            test.assertValueEqual(CastingResourceService.activeCount(p.getUUID()), 1, "original route entered windup");
            test.runAfterDelay(1, () -> {
                try {
                    test.assertValueEqual(CastingResourceService.activeCount(p.getUUID()), 1, "still winding up");
                    test.setBlock(cover, Blocks.STONE);
                    assertFirstHit(test, p, cover);
                    test.assertTrue(test.getLevel().getBlockState(test.absolutePos(cover.east())).isAir(),
                            "intervening solid has no eligible east recipient of its own");
                    test.assertTrue(AmbientManaWorld.sampleForCast(p, test.absolutePos(focus),
                            AmbientManaField.Scale.MIDDLE).isEmpty(), "actual cover denies the old sample");
                } catch (RuntimeException | AssertionError failure) {
                    test.setBlock(cover, original);
                    viewer.close();
                    throw failure;
                }
            });
            test.runAfterDelay(46, () -> {
                try {
                    test.assertValueEqual(CastingResourceService.activeCount(p.getUUID()), 0, "the blocked cast terminated");
                    test.assertValueEqual(ManaData.available(p), FUNDS, "the full original reservation was refunded exactly");
                    test.assertValueEqual(heat(test, target), new Heat(AMBIENT, AMBIENT),
                            "neither original copper site reached publication");
                    test.assertValueEqual(heat(test, cover), AMBIENT, "invalid redirected branch does not even heat the cover");
                    test.assertTrue(viewer.received.isEmpty(), "no heat-flow cue escaped from the refunded cast");
                } finally {
                    test.setBlock(cover, original);
                    viewer.close();
                }
                test.succeed();
            });
        } catch (RuntimeException | AssertionError failure) {
            test.setBlock(cover, original);
            viewer.close();
            throw failure;
        }
    }

    private static double projection(AmbientManaField.Sample sample, Direction side) {
        var flow = sample.flow();
        return sample.density() * (flow.x() * side.getStepX() + flow.z() * side.getStepZ());
    }

    private static int realized(AmbientManaField.Sample sample, Direction side) {
        return (int) Math.floor(INPUT * (.875 + .125 * Math.clamp(projection(sample, side), -1, 1)));
    }

    private static void run(GameTestHelper test, View viewer, List<Trial> trials, int i,
            CastQuote aided, CastQuote bare) {
        var planned = trials.get(i);
        var t = planned;
        var player = viewer.player;
        aim(test, player, t.focus());
        player.setItemSlot(EquipmentSlot.HEAD, t.goggles()
                ? new ItemStack(VectorRegnumContent.MANA_GOGGLES.get()) : ItemStack.EMPTY);
        ManaData.setForTesting(player, FUNDS, FUNDS);
        // The trial before warmed the caster, and hot hands are slow.
        vectorregnum.neoforge.BodyHeat.rest(player);
        test.assertValueEqual(heat(test, t), new Heat(AMBIENT, AMBIENT), "each trial starts with fresh ambient copper");
        if (t.coupled()) {
            var published = AmbientManaWorld.sampleForCast(player, test.absolutePos(t.focus()),
                    AmbientManaField.Scale.MIDDLE).orElseThrow();
            // The ground may still be working out how nearby blocks turn the current aside.
            test.assertTrue(Math.abs(realized(published, t.direction()) - t.realized()) <= INPUT / 32,
                    "fresh authorized pre-hit sample predicts nearly the same conversion");
        }
        var quote = prepare(test, player, t);
        if (i == 1) test.assertValueEqual(quote.finalCost(), aided.finalCost(), "mirrored coupled routes cost the same");
        if (i == 3) test.assertValueEqual(quote.finalCost(), bare.finalCost(), "goggles do not alter the legacy quote");
        viewer.active = t;
        viewer.received.clear();
        double looseBefore = LooseMana.get(test.getLevel()).accounted();
        command(test, player, "circle cast");
        test.assertTrue(ManaData.available(player) < FUNDS, "real survival cast prepaid");
        test.runAfterDelay(46, () -> {
            try {
                double debit = FUNDS - ManaData.available(player);
                test.assertTrue(Math.abs(debit - quote.finalCost().mana()) < 1e-6,
                        "same paid scalar work, final debit equals the no-upkeep quote");
                test.assertValueEqual(CastingResourceService.activeCount(player.getUUID()), 0, "trial settled once");
                test.assertValueEqual(viewer.received.size(), 1, "one public cue for one actual copper link");
                var observed = viewer.received.getFirst();
                // The conversion uses the current at settlement, not the one seen before the wind-up. Cues leave
                // at the end of that tick, when the current may have moved on by a unit.
                int made = observed.committed().source() + observed.committed().receiver() - 2 * AMBIENT;
                var settled = planned.coupled() ? new Trial(planned.focus(), planned.direction(), true, planned.goggles(), made) : planned;
                if (planned.coupled()) test.assertTrue(Math.abs(made - realized(observed.ambient(), planned.direction())) <= 1,
                        "the current at settlement decides the conversion: " + made);
                test.assertValueEqual(observed.committed(), settled.expected(),
                        "source and receiver were already committed at public trace send time");
                var p = observed.trace();
                var absoluteFrom = test.absolutePos(t.focus());
                var absoluteTo = test.absolutePos(t.receiver());
                test.assertTrue(Math.abs(p.x() - absoluteFrom.getX() - .5) < 1e-6
                        && Math.abs(p.z() - absoluteFrom.getZ() - .5) < 1e-6
                        && Math.abs(p.targetX() - absoluteTo.getX() - .5) < 1e-6
                        && Math.abs(p.targetZ() - absoluteTo.getZ() - .5) < 1e-6,
                        "cue moves from the heated focus to the one real neighbor, even when current opposes");
                test.assertValueEqual(p.intensity(), settled.transfer() / 128F, "only measured delivered heat sets cue strength");
                test.assertValueEqual(observed.committed().source() + observed.committed().receiver(),
                        2 * AMBIENT + settled.realized(), "no ambient energy or extra committed heat is invented");
                double left = LooseMana.get(test.getLevel()).accounted() - looseBefore;
                int waste = INPUT - settled.realized();
                test.assertTrue(Math.abs(left - Math.min(waste, debit * waste / INPUT)) < .01 && left < debit,
                        "what did not become heat stays as loose mana: " + left + " for " + waste + " waste of " + debit);
                com.mojang.logging.LogUtils.getLogger().info("MANA_WASTE coupled={} realized={} waste={} paid={} loose={}",
                        planned.coupled(), settled.realized(), waste, debit, left);
                if (i + 1 == trials.size()) {
                    viewer.close();
                    test.succeed();
                } else {
                    run(test, viewer, trials, i + 1, i == 0 ? quote : aided, i == 2 ? quote : bare);
                }
            } catch (RuntimeException | AssertionError failure) {
                viewer.close();
                throw failure;
            }
        });
    }

    private static CastQuote prepare(GameTestHelper test, ServerPlayer player, Trial t) {
        command(test, player, "circle new thermal_current_trial");
        int slot = 0;
        if (t.coupled()) slot = step(test, player, slot, "MANA_COUPLING", 1);
        slot = step(test, player, slot, "HEAT", INPUT);
        slot = step(test, player, slot, "LINK", t.direction().get3DDataValue() + 1);
        slot = step(test, player, slot, "CONDUCT", 128);
        command(test, player, "circle place 0 " + slot + " EXECUTE");
        command(test, player, "circle compile");
        return CircleAuthoringService.quote(player, CastingMethod.BARE).orElseThrow();
    }

    private static int step(GameTestHelper test, ServerPlayer p, int slot, String sigil, int value) {
        command(test, p, "circle place 0 " + slot + " VM_" + sigil);
        command(test, p, "circle parameter 0 " + slot + " " + value);
        return slot + 1;
    }

    private static void command(GameTestHelper test, ServerPlayer p, String command) {
        try {
            int result = p.serverLevel().getServer().getCommands().getDispatcher()
                    .execute("vectorregnum " + command, p.createCommandSourceStack().withPermission(0));
            test.assertValueEqual(result, 1, command);
        } catch (CommandSyntaxException failure) {
            throw new IllegalStateException("Normal survival command rejected: " + command, failure);
        }
    }

    private static void aim(GameTestHelper test, ServerPlayer player, BlockPos focus) {
        Vec3 above = Vec3.atBottomCenterOf(test.absolutePos(focus.above(2)));
        player.connection.teleport(above.x, above.y, above.z, 0, 90);
        player.setXRot(90);
        player.setYRot(0);
        player.setYHeadRot(0);
        player.setDeltaMovement(Vec3.ZERO);
        assertFirstHit(test, player, focus);
    }

    private static void assertFirstHit(GameTestHelper test, ServerPlayer player, BlockPos focus) {
        Vec3 eye = player.getEyePosition();
        Vec3 aim = player.getViewVector(1);
        var hit = test.getLevel().clip(new ClipContext(eye, eye.add(aim.scale(7)),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        test.assertTrue(hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(test.absolutePos(focus)),
                "actual current camera ray must first hit " + test.absolutePos(focus)
                        + "; hit=" + hit.getLocation() + ", eye=" + eye + ", direction=" + aim);
    }

    private static Heat heat(GameTestHelper test, Trial trial) {
        return new Heat(heat(test, trial.focus()), heat(test, trial.receiver()));
    }

    private static int heat(GameTestHelper test, BlockPos local) {
        var level = test.getLevel();
        var at = test.absolutePos(local);
        return ThermalStorage.get(level).read(at, level.getBlockState(at), level.getGameTime()).heat();
    }

    private static View connect(GameTestHelper test) {
        var level = test.getLevel();
        var id = UUID.randomUUID();
        var cookie = CommonListenerCookie.createInitial(
                new GameProfile(id, "current" + id.toString().substring(0, 8)), false);
        var player = new ServerPlayer(level.getServer(), level, cookie.gameProfile(), cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        var channel = new EmbeddedChannel(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        var viewer = new View(player, channel);
        try {
            player.setGameMode(GameType.SURVIVAL);
            player.setNoGravity(true);
            test.assertFalse(player.hasPermissions(2) || player.getAbilities().instabuild, "ordinary payer and observer");
            ChannelAttributes.getOrCreateAdHocChannels(connection).add(PresentationTracePayload.TYPE.id());
            test.assertTrue(player.connection.hasChannel(PresentationTracePayload.TYPE), "linked observer negotiates public trace");
            channel.pipeline().addLast("thermal_current_observer", new ChannelOutboundHandlerAdapter() {
                @Override
                public void write(ChannelHandlerContext ctx, Object msg, ChannelPromise promise) throws Exception {
                    if (viewer.active != null && viewer.received.size() < 4
                            && msg instanceof ClientboundCustomPayloadPacket packet
                            && packet.payload() instanceof PresentationTracePayload p
                            && p.kind() == PresentationTraceKind.HEAT_FLOW) {
                        Heat committed = level.getServer().isSameThread()
                                ? ManaThermalCurrentObserverGameTests.heat(test, viewer.active) : null;
                        viewer.received.add(new Observed(p, committed, viewer.active.coupled()
                                ? AmbientManaWorld.sampleForCast(viewer.player, test.absolutePos(viewer.active.focus()),
                                        AmbientManaField.Scale.MIDDLE).orElseThrow() : null));
                    }
                    ctx.write(msg, promise);
                }
            });
            return viewer;
        } catch (RuntimeException | AssertionError failure) {
            viewer.close();
            throw failure;
        }
    }

    private static final class View {
        private final ServerPlayer player;
        private final EmbeddedChannel channel;
        private final List<Observed> received = new ArrayList<>();
        private Trial active;
        private boolean closed;

        private View(ServerPlayer player, EmbeddedChannel channel) {
            this.player = player;
            this.channel = channel;
        }

        private void close() {
            if (closed) return;
            closed = true;
            player.serverLevel().getServer().getPlayerList().remove(player);
            channel.finishAndReleaseAll();
        }
    }
}
