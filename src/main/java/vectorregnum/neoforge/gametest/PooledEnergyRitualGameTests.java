package vectorregnum.neoforge.gametest;

import com.mojang.authlib.GameProfile;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPromise;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.ChannelAttributes;
import net.neoforged.neoforge.network.registration.NetworkChannel;
import net.neoforged.neoforge.network.registration.NetworkPayloadSetup;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.casting.SpatialCost;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.physics.Energy;
import vectorregnum.core.physics.SpatialOpening;
import vectorregnum.core.ritual.CooperativeRitual.Mode;
import vectorregnum.core.ritual.CooperativeRitual.ParticipantStatus;
import vectorregnum.core.ritual.CooperativeRitual.State;
import vectorregnum.core.ritual.CooperativeRitual.Terms;
import vectorregnum.core.ritual.CooperativeRitual;
import vectorregnum.neoforge.BodyMotion;
import vectorregnum.neoforge.CastingResourceService;
import vectorregnum.neoforge.CircleAuthoringService;
import vectorregnum.neoforge.LooseMana;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.NeoForgeVmService;
import vectorregnum.neoforge.ThermalStorage;
import vectorregnum.neoforge.presentation.RitualFlowPayload;
import vectorregnum.neoforge.ritual.CooperativeRitualSavedData;
import vectorregnum.neoforge.ritual.CooperativeRitualService;

/** Several people pay for one execution that heats, moves or jumps, and nobody pays twice or gets it free. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class PooledEnergyRitualGameTests {
    private static final double FUNDS = 5000;
    private static final BlockPos LEADER = new BlockPos(1, 2, 3);
    private static final BlockPos WALL = new BlockPos(6, 3, 3);
    private static final List<String> JUMP = List.of("VM_SEM_ORIGIN_SELF", "VM_SEM_LOOK_VECTOR",
            "VM_SEM_RAYCAST_BLOCK", "VM_SEM_ELEMENT_SPACE", "VM_SEM_TELEPORT_CASTER", "EXECUTE");

    private static final double PUSHED = 16;
    private static final List<String> PUSH = List.of("VM_PUSH_SELF", "VM_PUSH_VECTOR 1 0 0", "VM_IMPULSE 16 0", "VM_DELAY 60", "EXECUTE");

    @GameTest(template = "empty", batch = "pooled_gathering", timeoutTicks = 200)
    public void bothContributorsGatherAtOnePageWithoutAnotherDebit(GameTestHelper t) {
        var f = new Party(t);
        f.guard(() -> {
            f.design(JUMP);
            double[] shares = f.ready(SpatialCost.surcharge(Math.sqrt(17)));
            var seen = new ArrayList<RitualFlowPayload>();
            var connection = f.leader.connection.getConnection();
            var type = RitualFlowPayload.TYPE.id();
            var channel = new NetworkChannel(type, vectorregnum.neoforge.presentation.SettledImpactPayload.VERSION);
            ChannelAttributes.setPayloadSetup(connection,
                    new NetworkPayloadSetup(Map.of(
                            ConnectionProtocol.PLAY, Map.of(type, channel))));
            connection.channel().pipeline().addLast("ritual_streams", new ChannelOutboundHandlerAdapter() {
                @Override public void write(ChannelHandlerContext ctx, Object message,
                        ChannelPromise promise) throws Exception {
                    if (message instanceof ClientboundCustomPayloadPacket packet
                            && packet.payload() instanceof RitualFlowPayload flow) seen.add(flow);
                    ctx.write(message, promise);
                }
            });
            t.assertTrue(CooperativeRitualService.start(f.leader, f.code), "both shares start");
            f.whenOver(done -> {
                t.assertValueEqual(done.state(), State.SUCCEEDED, "jump succeeds");
                var ours = seen.stream().filter(v -> v.source() == f.leader.getId() || v.source() == f.second.getId()).toList();
                t.assertValueEqual(ours.stream().map(RitualFlowPayload::source).distinct().count(), 2L, "both payers");
                t.assertValueEqual(ours.stream().map(RitualFlowPayload::page).distinct().count(), 1L, "one fixed page");
                t.assertValueEqual(ours.stream().map(RitualFlowPayload::id).distinct().count(), 2L, "one stream per payer");
                t.assertTrue(ours.getLast().stock() < ours.getFirst().stock(), "the source share diminishes");
                t.assertTrue(ours.stream().allMatch(v -> v.flow() == ours.getFirst().flow()), "equal shares gather equally");
                f.balance(f.leader, FUNDS - shares[0], "leader pays once");
                f.balance(f.second, FUNDS - shares[1], "unused approval comes back");
                f.nothingHeld();
            });
        });
    }

    @GameTest(template = "empty", batch = "pooled_energy_heat", timeoutTicks = 160)
    public void aSplitRitualHeatsOnceAndAnAbsentContributorStillPays(GameTestHelper t) {
        var f = new Party(t);
        f.guard(() -> {
            f.design(List.of("VM_HEAT 64", "EXECUTE"));
            double[] shares = f.ready(0);
            int before = f.heat();
            t.assertTrue(CooperativeRitualService.start(f.leader, f.code), "the pooled heater starts");
            // Leaving after the start is not a way out of a share that is already being spent.
            t.getLevel().getServer().getPlayerList().remove(f.second);
            f.whenOver(ritual -> {
                t.assertValueEqual(ritual.state(), State.SUCCEEDED, "one execution, reason " + ritual.terminalReason());
                int gained = f.heat() - before;
                t.assertTrue(gained > 48 && gained <= 64, "heated once, not once per person: " + gained);
                f.balance(f.leader, FUNDS - shares[0], "the leader paid the first share");
                f.second = join(t, f.second.getGameProfile());
                f.balance(f.second, FUNDS - shares[1], "the returning contributor paid the other share");
                f.nothingHeld();
            });
        });
    }

    @GameTest(template = "empty", batch = "pooled_energy_refund", timeoutTicks = 160)
    public void aHeaterWithoutItsTargetHeatsNothingAndReturnsEveryShare(GameTestHelper t) {
        var f = new Party(t);
        f.guard(() -> {
            f.design(List.of("VM_HEAT 64", "EXECUTE"));
            f.ready(0);
            t.assertTrue(CooperativeRitualService.start(f.leader, f.code), "the pooled heater starts");
            t.setBlock(WALL, Blocks.GLASS);
            f.whenOver(ritual -> {
                t.assertValueEqual(ritual.state(), State.CANCELLED, "refused, not faulted");
                f.balance(f.leader, FUNDS, "the leader has everything back");
                f.balance(f.second, FUNDS, "so has the contributor");
                t.assertValueEqual(f.leader.getInventory().countItem(Items.QUARTZ), 1, "and the offering");
                f.nothingHeld();
            });
        });
    }

    @GameTest(template = "empty", batch = "pooled_jump", timeoutTicks = 200)
    public void twoPeopleFundAJumpAndOnlyTheLeaderTravels(GameTestHelper t) {
        var f = new Party(t);
        f.guard(() -> {
            f.design(JUMP);
            double[] shares = f.ready(SpatialCost.surcharge(Math.sqrt(17)));
            t.assertTrue(shares[0] + shares[1] > SpatialCost.OPENING, "the whole opening price is in the pool");
            var stayed = f.second.position();
            t.assertTrue(CooperativeRitualService.start(f.leader, f.code), "the pooled jump starts");
            f.whenOver(ritual -> {
                t.assertValueEqual(ritual.state(), State.SUCCEEDED, "landed, reason " + ritual.terminalReason());
                var landing = Vec3.atBottomCenterOf(t.absolutePos(WALL.west()));
                t.assertTrue(f.leader.position().distanceToSqr(landing) < 1e-6, "the leader is at " + f.leader.position());
                t.assertTrue(f.second.position().distanceToSqr(stayed) < 1e-6, "the other payer stays");
                f.balance(f.leader, FUNDS - shares[0], "the leader's share");
                f.balance(f.second, FUNDS - shares[1], "the contributor's share");
                f.nothingHeld();
            });
        });
    }

    @GameTest(template = "empty", batch = "pooled_opening", timeoutTicks = 900)
    public void twoPeopleHoldOneOpeningAndTheOneWhoStayedCanWalkThrough(GameTestHelper t) {
        var f = new Party(t);
        f.guard(() -> {
            f.design(List.of("VM_SEM_RAYCAST_BLOCK", "VM_SEM_SET_RADIUS 1", "VM_SEM_SET_DURATION 200", "VM_SEM_TELEPORT_CASTER", "EXECUTE"));
            double work = SpatialOpening.work(Math.sqrt(17), 1), hold = SpatialOpening.hold(Math.sqrt(17), 1, 200);
            double[] shares = f.ready(work + hold);
            t.assertTrue(shares[0] + shares[1] > work + hold, "the whole time is in the pool");
            f.stand(f.second, new BlockPos(1, 2, 5));
            t.assertTrue(CooperativeRitualService.start(f.leader, f.code), "the pooled opening starts");
            f.whenOver(false, ritual -> {
                t.assertValueEqual(ritual.state(), State.SUCCEEDED, "open, reason " + ritual.terminalReason());
                f.balance(f.leader, FUNDS - shares[0], "the leader's share");
                f.balance(f.second, FUNDS - shares[1], "the contributor's share");
                f.nothingHeld();
                t.runAfterDelay(2, () -> f.guard(() -> {
                    // Around the wall, so nothing stands in the way at the other end.
                    t.setBlock(WALL, Blocks.AIR);
                    f.second.setPos(f.second.getX(), f.second.getY(), f.second.getZ() - 1.4);
                    t.runAfterDelay(2, () -> f.guard(() -> {
                        var far = Vec3.atBottomCenterOf(t.absolutePos(WALL.west()));
                        t.assertTrue(Math.abs(f.second.getX() - far.x) < .1 && f.second.getZ() < far.z, "the second is at " + f.second.position() + " by " + far);
                        f.close();
                        t.succeed();
                    }));
                }));
            });
        });
    }

    @GameTest(template = "empty", batch = "pooled_jump_blocked", timeoutTicks = 200)
    public void aBlockedPooledJumpLeavesAllItsManaAroundTheLeader(GameTestHelper t) {
        var f = new Party(t);
        f.guard(() -> {
            f.design(JUMP);
            double[] shares = f.ready(SpatialCost.surcharge(Math.sqrt(17)));
            var loose = LooseMana.get(t.getLevel());
            double before = loose.accounted();

            // A bad aim costs a word of advice. It does not send everyone back to approve again.
            f.leader.setXRot(-90);
            t.setBlock(WALL.west(), Blocks.STONE_SLAB);
            aim(f.leader, WALL, t);
            t.assertTrue(!CooperativeRitualService.start(f.leader, f.code), "nowhere to land yet");
            t.assertValueEqual(f.record().state(), State.READY, "the approvals stand");
            t.setBlock(WALL.west(), Blocks.AIR);

            t.assertTrue(CooperativeRitualService.start(f.leader, f.code), "the pooled jump starts");
            t.assertTrue(loose.accounted() == before, "starting spills nothing");
            t.setBlock(WALL.west(), Blocks.STONE_SLAB);
            var stood = f.leader.position();
            f.whenOver(ritual -> {
                t.assertValueEqual(ritual.state(), State.SPILLED, "reason " + ritual.terminalReason());
                t.assertTrue(ritual.participants().stream().allMatch(p -> p.status() == ParticipantStatus.SPILLED),
                        "both shares are recorded as spilled");
                t.assertTrue(f.leader.position().distanceToSqr(stood) < 1e-6, "nobody moved");
                double spilled = loose.accounted() - before;
                t.assertTrue(Math.abs(spilled - shares[0] - shares[1]) < 1 / 512.0,
                        "every paid unit is loose: " + spilled + " of " + (shares[0] + shares[1]));
                f.balance(f.leader, FUNDS - shares[0], "the leader's share left them");
                f.balance(f.second, FUNDS - shares[1], "the contributor's too");
                t.assertValueEqual(f.leader.getInventory().countItem(Items.QUARTZ), 1, "the offering returns");
                var registries = t.getLevel().registryAccess();
                var data = CooperativeRitualSavedData.get(t.getLevel().getServer());
                var loaded = CooperativeRitualSavedData.load(data.save(new CompoundTag(), registries), registries);
                t.assertValueEqual(loaded.ledger().get(ritual.ritualId()), ritual, "the outcome survives a save");
                f.nothingHeld();
            });
        });
    }

    @GameTest(template = "empty", batch = "pooled_energy_refused")
    public void workThatCannotBeUndoneNeedsOneExecution(GameTestHelper t) {
        var f = new Party(t);
        f.guard(() -> {
            f.design(List.of("VM_HEAT 64", "EXECUTE"));
            f.refused(Mode.REPLICATE, "a copy's heat cannot be taken back when another copy fails");
            f.design(JUMP);
            f.refused(Mode.REPLICATE, "nor can a jump");
            f.design(List.of("VM_HEAT 64", "VM_PULSE 10", "EXECUTE"));
            t.assertTrue(CircleAuthoringService.quote(f.leader, CastingMethod.BARE).isPresent(), "one person can pulse");
            f.refused(Mode.SPLIT, "a pulse stays personal");
            f.design(JUMP);
            t.setBlock(WALL.west(), Blocks.STONE_SLAB);
            f.refused(Mode.SPLIT, "a jump without a landing has no price to agree to");
        });
        f.close();
        t.succeed();
    }

    /** The shared push has happened, so everyone keeps paying their part of it, also someone who left. */
    @GameTest(template = "empty", batch = "pooled_push_refund", timeoutTicks = 160)
    public void aPushThatHappenedStaysPaidByEveryShare(GameTestHelper t) {
        var f = new Party(t);
        f.guard(() -> {
            f.design(PUSH);
            double[] shares = f.ready(0);
            t.assertTrue(CooperativeRitualService.start(f.leader, f.code), "the pooled push starts");
            t.getLevel().getServer().getPlayerList().remove(f.second);
            f.cancelOncePushed(f.leader);
            f.whenOver(ritual -> {
                t.assertValueEqual(ritual.state(), State.CANCELLED, "reason " + ritual.terminalReason());
                double each = PUSHED * shares[0] / (shares[0] + shares[1]);
                t.assertTrue(each < shares[0] - 1, "most of the price was not used: " + shares[0]);
                f.balance(f.leader, FUNDS - each, "the leader pays half the motion");
                var registries = t.getLevel().registryAccess();
                var saved = CooperativeRitualSavedData.get(t.getLevel().getServer()).save(new CompoundTag(), registries);
                t.assertValueEqual(CooperativeRitualSavedData.load(saved, registries).ledger().get(ritual.ritualId()), ritual,
                        "the spent part survives a save");
                f.second = join(t, f.second.getGameProfile());
                f.balance(f.second, FUNDS - each, "the returning contributor pays the other half");
                f.nothingHeld();
            });
        });
    }

    /** One copy was stopped after its push and the other finished. Neither did its work for free. */
    @GameTest(template = "empty", batch = "pooled_copies_refund", timeoutTicks = 200)
    public void aFailedCopyDoesNotRefundWhatTheOthersDid(GameTestHelper t) {
        var f = new Party(t);
        f.guard(() -> {
            f.design(PUSH);
            t.assertTrue(f.leader.getInventory().add(new ItemStack(Items.QUARTZ))
                    && CastingResourceService.stageOffering(f.leader, 1), "a real offering");
            f.gather(Mode.REPLICATE, new Terms(40, 1, 90), new Terms(500, 0, 90));
            t.assertTrue(CooperativeRitualService.start(f.leader, f.code), "both copies start");
            f.cancelOncePushed(f.second);
            f.whenOver(ritual -> {
                t.assertTrue(ritual.state() != State.SUCCEEDED, "one copy did not finish");
                double first = ritual.participant(f.leader.getUUID()).allocatedMana();
                double other = ritual.participant(f.second.getUUID()).allocatedMana(), pool = first + other;
                double part = (pool / 2 + PUSHED) / pool;
                t.assertTrue(other > 1 && part < .9, "both paid and some comes back: " + first + " and " + other);
                f.balance(f.leader, FUNDS - first * part, "one whole copy and one push stay paid");
                f.balance(f.second, FUNDS - other * part, "by both, as they shared the price");
                f.nothingHeld();
            });
        });
    }

    private static final class Party {
        private final GameTestHelper t;
        private final ServerPlayer leader;
        private ServerPlayer second;
        private UUID ritual;
        private String code;

        private Party(GameTestHelper t) {
            this.t = t;
            for (int x = 1; x < WALL.getX(); x++) for (int y = 2; y < 5; y++) t.setBlock(new BlockPos(x, y, 3), Blocks.AIR);
            t.setBlock(WALL, Blocks.STONE);
            leader = join(t, profile());
            second = join(t, profile());
            stand(leader, LEADER);
            stand(second, new BlockPos(1, 2, 6));
            aim(leader, WALL, t);
            for (var p : List.of(leader, second)) ManaData.setForTesting(p, FUNDS, FUNDS);
        }

        private void stand(ServerPlayer p, BlockPos where) {
            var at = Vec3.atBottomCenterOf(t.absolutePos(where));
            p.moveTo(at.x, at.y, at.z, 0, 0);
            p.setNoGravity(true);
            p.setDeltaMovement(Vec3.ZERO);
            p.setKnownMovement(Vec3.ZERO);
        }

        private void design(List<String> sigils) {
            CircleAuthoringService.newCircle(leader, "pooled");
            for (int slot = 0; slot < sigils.size(); slot++) {
                var words = sigils.get(slot).split(" ");
                t.assertTrue(CircleAuthoringService.place(leader, 0, slot, words[0]), "place " + words[0]);
                if (words.length > 2) t.assertTrue(CircleAuthoringService.session(leader).parameterize(new CircleCoordinate(0, slot),
                        java.util.Arrays.stream(words).skip(1).<CircleValue>map(CircleValue.NumberValue::new).toList()).changed(), "set " + words[0]);
                else if (words.length > 1) t.assertTrue(CircleAuthoringService.parameterize(leader, 0, slot, words[1]), "set " + words[0]);
            }
            t.assertTrue(!CircleAuthoringService.compile(leader).hasErrors(), "compiles: " + sigils);
        }

        /** Both people approve about half of the independently computed price. Returns what each will pay. */
        private double[] ready(double jump) {
            t.assertTrue(leader.getInventory().add(new ItemStack(Items.QUARTZ))
                    && CastingResourceService.stageOffering(leader, 1), "a real offering");
            var circle = CircleAuthoringService.session(leader).current();
            var steady = circle.linework().steady(CircleAuthoringService.cooperativeBaseline(leader, circle, true).orElseThrow());
            var price = circle.linework().apply(SpatialCost.add(CastingResourceService.policy().quote(CastingMethod.RITUAL,
                    steady, CastingResourceService.staged(leader)), jump + CircleAuthoringService.cooperativeStrike(leader, circle))).finalCost();
            double half = price.mana() / 2;
            gather(Mode.SPLIT, new Terms(half, 1, price.upkeep()), new Terms(half + 20, 0, 5));
            return new double[] {half, half};
        }

        private void gather(Mode mode, Terms own, Terms offered) {
            var created = CooperativeRitualService.create(leader, mode, own).orElseThrow();
            ritual = created.ritualId();
            code = ritual.toString().substring(0, 8);
            t.assertTrue(CooperativeRitualService.invite(leader, code, second, offered), "invited");
            t.assertTrue(!CooperativeRitualService.start(leader, code), "no start before both approve");
            t.assertTrue(CooperativeRitualService.approve(leader, code) && CooperativeRitualService.approve(second, code),
                    "both approve");
        }

        private void cancelOncePushed(ServerPlayer pushed) {
            var done = new boolean[1];
            t.onEachTick(() -> {
                if (done[0] || BodyMotion.of(pushed).length() < .5) return;
                done[0] = true;
                NeoForgeVmService.cancelOwner(pushed.getUUID(), "test");
            });
        }

        private void refused(Mode mode, String why) {
            t.assertTrue(CooperativeRitualService.create(leader, mode, new Terms(4000, 0, 90)).isEmpty(), why);
            balance(leader, FUNDS, "a refusal takes nothing");
        }

        private CooperativeRitual record() {
            return CooperativeRitualSavedData.get(t.getLevel().getServer()).ledger().get(ritual);
        }

        private int heat() {
            var at = t.absolutePos(WALL);
            return ThermalStorage.get(t.getLevel()).read(at, t.getLevel().getBlockState(at), t.getLevel().getGameTime()).heat();
        }

        private void balance(ServerPlayer p, double expected, String what) {
            double actual = ManaData.available(p);
            t.assertTrue(Math.abs(expected - actual) < 1e-6, what + ": expected " + expected + ", got " + actual);
        }

        private void nothingHeld() {
            for (var p : List.of(leader, second))
                t.assertTrue(CastingResourceService.ritualEscrows(p).escrows().isEmpty(), "no share is still held");
        }

        private void whenOver(Consumer<CooperativeRitual> check) { whenOver(true, check); }

        private void whenOver(boolean last, Consumer<CooperativeRitual> check) {
            t.runAfterDelay(1, () -> guard(() -> {
                var now = record();
                if (!now.state().terminal()) {
                    whenOver(last, check);
                    return;
                }
                check.accept(now);
                if (!last) return;
                close();
                t.succeed();
            }));
        }

        private void guard(Runnable work) {
            try {
                work.run();
            } catch (RuntimeException | Error failure) {
                close();
                throw failure;
            }
        }

        private void close() {
            var players = t.getLevel().getServer().getPlayerList();
            for (var p : List.of(leader, second)) if (players.getPlayer(p.getUUID()) == p) players.remove(p);
        }
    }

    static GameProfile profile() {
        var id = UUID.randomUUID();
        return new GameProfile(id, "pool" + id.toString().substring(0, 8));
    }

    static ServerPlayer join(GameTestHelper t, GameProfile profile) {
        var server = t.getLevel().getServer();
        var cookie = CommonListenerCookie.createInitial(profile, false);
        var p = new ServerPlayer(server, t.getLevel(), profile, cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, p, cookie);
        p.setGameMode(GameType.SURVIVAL);
        return p;
    }

    static void aim(ServerPlayer p, BlockPos wall, GameTestHelper t) {
        var target = t.absolutePos(wall);
        var at = p.position();
        p.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES,
                new Vec3(target.getX(), p.getEyeY(), target.getZ() + .5));
        p.connection.teleport(at.x, at.y, at.z, p.getYRot(), p.getXRot());
    }
}
