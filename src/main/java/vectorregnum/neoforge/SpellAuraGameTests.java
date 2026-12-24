package vectorregnum.neoforge;

import com.mojang.authlib.GameProfile;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPromise;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.ChannelAttributes;
import net.neoforged.neoforge.network.registration.NetworkChannel;
import net.neoforged.neoforge.network.registration.NetworkPayloadSetup;
import vectorregnum.core.presentation.PresentationElement;
import vectorregnum.neoforge.effect.PersistentEffectService;
import vectorregnum.neoforge.presentation.SettledImpactPayload;
import vectorregnum.neoforge.presentation.SpellAuraPayload;
import vectorregnum.neoforge.presentation.SpellAuraPayload.Kind;

/** What a client is told about what a spell keeps up on a body or around a place. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class SpellAuraGameTests {
    private static final BlockPos STAND = new BlockPos(1, 2, 3);
    private static final int NOBODY = SpellAuraPayload.NOBODY;

    /** A player whose connection keeps what the server sent. */
    private record Witness(ServerPlayer player, List<CustomPacketPayload> got) {
        List<SpellAuraPayload> auras() { return got.stream().filter(SpellAuraPayload.class::isInstance).map(SpellAuraPayload.class::cast).toList(); }
        /** Those on one body. An earlier test may have left something else behind. */
        List<SpellAuraPayload> on(int body) { return auras().stream().filter(aura -> aura.body() == body).toList(); }
        List<SpellAuraPayload> numbered(long id) { return auras().stream().filter(aura -> aura.id() == id).toList(); }
    }

    /** A check to run some ticks after the one before it. */
    private record Step(int later, Runnable check) {}

    @GameTest(template = "empty", timeoutTicks = 200, batch = "spell_aura_barrier")
    public void aBarrierIsToldToThoseWhoSeeItWhileItLasts(GameTestHelper test) {
        var caster = join(test, STAND, SettledImpactPayload.TYPE, SpellAuraPayload.TYPE);
        var beside = join(test, new BlockPos(4, 2, 4), SpellAuraPayload.TYPE);
        var behind = join(test, new BlockPos(1, 2, 6), SpellAuraPayload.TYPE);
        var older = join(test, new BlockPos(5, 2, 4), SettledImpactPayload.TYPE);
        for (int x = 0; x <= 3; x++) for (int y = 2; y <= 4; y++) test.setBlock(new BlockPos(x, y, 5), Blocks.STONE);
        Runnable cleanup = cleanup(test, List.of(caster, beside, behind, older), List.of());
        boolean ready = false;
        try {
            ManaData.setForTesting(caster.player, 2_000, 2_000);
            test.assertTrue(LibrarySpellService.cast(caster.player, "stone_aegis"), "the cast is admitted");
            int body = caster.player.getId();
            var told = new int[1];
            follow(test, cleanup, () -> !caster.on(body).isEmpty(),
                    new Step(25, () -> {
                        for (var one : List.of(caster, beside)) {
                            var auras = one.on(body);
                            test.assertValueEqual(auras.stream().map(SpellAuraPayload::age).toList(), List.of(1, 11, 21), "told every ten ticks");
                            test.assertValueEqual(auras.stream().map(SpellAuraPayload::id).distinct().count(), 1L, "under one number");
                            for (var aura : auras) {
                                test.assertValueEqual(aura.kind(), Kind.BARRIER, "what it is");
                                test.assertValueEqual(aura.element(), PresentationElement.EARTH, "the element");
                                test.assertValueEqual(aura.ticks(), 160, "how long");
                                test.assertValueEqual(aura.other(), NOBODY, "no second body");
                                test.assertTrue(aura.at().distanceTo(caster.player.position()) < .01, "where the body is");
                                test.assertTrue(!aura.over(), "still up");
                                test.assertTrue(Math.abs(aura.energy() - 24) < .01, "the energy it holds: " + aura.energy());
                            }
                        }
                        test.assertValueEqual(beside.on(body).getFirst().id(), caster.on(body).getFirst().id(), "one number for everybody");
                        test.assertTrue(behind.on(body).isEmpty(), "nothing through a wall");
                        test.assertTrue(older.auras().isEmpty(), "a client without the channel is sent nothing");
                        caster.player.setAbsorptionAmount(1);
                    }),
                    new Step(15, () -> {
                        var auras = caster.on(body);
                        test.assertValueEqual(auras.size(), 5, "wearing it down does not stop it");
                        test.assertTrue(auras.stream().noneMatch(SpellAuraPayload::over), "nor end it");
                        caster.player.setAbsorptionAmount(0);
                    }),
                    new Step(3, () -> {
                        for (var one : List.of(caster, beside)) {
                            var auras = one.on(body);
                            test.assertValueEqual(auras.stream().filter(SpellAuraPayload::over).count(), 1L, "told once that it is over");
                            test.assertTrue(auras.getLast().over() && auras.getLast().age() < 160, "long before its time");
                        }
                        told[0] = caster.on(body).size() + beside.on(body).size();
                    }),
                    new Step(15, () -> {
                        test.assertValueEqual(caster.on(body).size() + beside.on(body).size(), told[0], "and no more after");
                        test.assertTrue(behind.on(body).isEmpty(), "whoever never heard of it hears no end");
                    }));
            ready = true;
        } finally {
            if (!ready) cleanup.run();
        }
    }

    @GameTest(template = "empty", timeoutTicks = 200, batch = "spell_aura_slow")
    public void eachSlowedBodyIsToldOnItsOwn(GameTestHelper test) {
        clearMonsters(test);
        var caster = join(test, STAND, SpellAuraPayload.TYPE);
        var one = husk(test, new BlockPos(4, 2, 1));
        var two = husk(test, new BlockPos(5, 2, 3));
        Runnable cleanup = cleanup(test, List.of(caster), List.of(one, two));
        boolean ready = false;
        try {
            ManaData.setForTesting(caster.player, 2_000, 2_000);
            test.assertTrue(LibrarySpellService.cast(caster.player, "tidal_prison"), "the cast is admitted");
            var told = new int[2];
            follow(test, cleanup, () -> !caster.on(one.getId()).isEmpty(),
                    new Step(0, () -> {
                        var slows = caster.auras().stream().filter(aura -> aura.kind() == Kind.SLOW).toList();
                        test.assertValueEqual(slows.size(), 2, "each body once");
                        test.assertValueEqual(slows.stream().map(SpellAuraPayload::body).collect(Collectors.toSet()),
                                Set.of(one.getId(), two.getId()), "which bodies");
                        test.assertValueEqual(slows.stream().map(SpellAuraPayload::id).distinct().count(), 2L, "a number each");
                        for (var slow : slows) {
                            test.assertValueEqual(slow.element(), PresentationElement.WATER, "the element");
                            test.assertValueEqual(slow.ticks(), 60, "how long, with one hold shared by two");
                        }
                    }),
                    new Step(10, () -> {
                        for (var husk : List.of(one, two)) {
                            var auras = caster.on(husk.getId());
                            test.assertValueEqual(auras.size(), 2, "told again");
                            test.assertValueEqual(auras.getLast().id(), auras.getFirst().id(), "under the same number");
                        }
                        one.removeEffect(MobEffects.MOVEMENT_SLOWDOWN);
                    }),
                    new Step(3, () -> {
                        var gone = caster.on(one.getId());
                        test.assertTrue(gone.getLast().over() && gone.getLast().id() == gone.getFirst().id(), "the freed one is over");
                        test.assertTrue(caster.on(two.getId()).stream().noneMatch(SpellAuraPayload::over), "the other is not");
                        told[0] = gone.size();
                        told[1] = caster.on(two.getId()).size();
                    }),
                    new Step(12, () -> {
                        test.assertValueEqual(caster.on(one.getId()).size(), told[0], "no more of the freed one");
                        test.assertTrue(caster.on(two.getId()).size() > told[1], "the other goes on");
                    }));
            ready = true;
        } finally {
            if (!ready) cleanup.run();
        }
    }

    @GameTest(template = "empty", timeoutTicks = 100, batch = "spell_aura_refunded")
    public void aStatusTakenBackAtOnceIsNeverTold(GameTestHelper test) {
        var caster = join(test, STAND, SpellAuraPayload.TYPE);
        var refunded = husk(test, new BlockPos(4, 2, 1));
        var kept = husk(test, new BlockPos(5, 2, 3));
        Runnable cleanup = cleanup(test, List.of(caster), List.of(refunded, kept));
        boolean ready = false;
        try {
            for (var husk : List.of(refunded, kept)) {
                husk.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 100, 2));
                SpellAuras.status(Kind.SLOW, husk, MobEffects.MOVEMENT_SLOWDOWN, 2, PresentationElement.WATER, 100);
            }
            refunded.removeEffect(MobEffects.MOVEMENT_SLOWDOWN);
            follow(test, cleanup, () -> true, new Step(15, () -> {
                test.assertTrue(!caster.on(kept.getId()).isEmpty(), "what stays is told");
                test.assertTrue(caster.on(refunded.getId()).isEmpty(), "what was taken back is not, not even its end");
            }));
            ready = true;
        } finally {
            if (!ready) cleanup.run();
        }
    }

    @GameTest(template = "empty", timeoutTicks = 100, batch = "spell_aura_unseen")
    public void anInvisibleBodysBarrierIsToldOnlyToItself(GameTestHelper test) {
        var caster = join(test, STAND, SpellAuraPayload.TYPE);
        var beside = join(test, new BlockPos(4, 2, 4), SpellAuraPayload.TYPE);
        Runnable cleanup = cleanup(test, List.of(caster, beside), List.of());
        boolean ready = false;
        try {
            int body = caster.player.getId();
            caster.player.setInvisible(true);
            caster.player.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 100, 1));
            SpellAuras.barrier(caster.player, 24, PresentationElement.EARTH, 100);
            follow(test, cleanup, () -> true,
                    new Step(15, () -> {
                        test.assertValueEqual(caster.on(body).size(), 2, "its owner is told");
                        test.assertTrue(beside.on(body).isEmpty(), "nobody else is");
                        caster.player.setInvisible(false);
                    }),
                    // Shows that only the invisibility kept it from the neighbour.
                    new Step(12, () -> test.assertTrue(!beside.on(body).isEmpty(), "whoever sees it later is told then")));
            ready = true;
        } finally {
            if (!ready) cleanup.run();
        }
    }

    @GameTest(template = "empty", timeoutTicks = 100, batch = "spell_aura_reach")
    public void aReachArrivesAsGivenAndCanBeCalledOff(GameTestHelper test) {
        var owner = join(test, STAND, SpellAuraPayload.TYPE);
        var beside = join(test, new BlockPos(4, 2, 4), SpellAuraPayload.TYPE);
        Runnable cleanup = cleanup(test, List.of(owner, beside), List.of());
        boolean ready = false;
        try {
            var at = owner.player.position();
            var lasts = new boolean[] {true};
            long id = SpellAuras.reach(test.getLevel(), at, 4, PresentationElement.FIRE, 15, 60, owner.player, () -> lasts[0]);
            follow(test, cleanup, () -> true,
                    new Step(5, () -> {
                        test.assertValueEqual(owner.numbered(id).size(), 1, "told at once");
                        var first = owner.numbered(id).getFirst();
                        test.assertValueEqual(first, new SpellAuraPayload(id, Kind.REACH, PresentationElement.FIRE, NOBODY, NOBODY, at,
                                0, 60, 15, 4, 0, false), "as given");
                        lasts[0] = false;
                    }),
                    new Step(3, () -> {
                        var auras = owner.numbered(id);
                        test.assertValueEqual(auras.size(), 2, "told that it is off");
                        test.assertTrue(auras.getLast().over() && auras.getLast().age() < 15, "before it could strike");
                    }),
                    new Step(15, () -> {
                        test.assertValueEqual(owner.numbered(id).size(), 2, "and no more");
                        test.assertTrue(beside.numbered(id).isEmpty(), "only the one it was meant for");
                    }));
            ready = true;
        } finally {
            if (!ready) cleanup.run();
        }
    }

    @GameTest(template = "empty", timeoutTicks = 100, batch = "spell_aura_gaze")
    public void aGazeNamesItsCasterOnlyToThoseWhoSeeThem(GameTestHelper test) {
        var caster = join(test, STAND, SpellAuraPayload.TYPE);
        var target = join(test, new BlockPos(5, 2, 3), SpellAuraPayload.TYPE);
        // Sees the target straight on, but the wall hides the caster.
        var behind = join(test, new BlockPos(5, 2, 6), SpellAuraPayload.TYPE);
        for (int z = 4; z <= 5; z++) for (int y = 2; y <= 4; y++) test.setBlock(new BlockPos(3, y, z), Blocks.STONE);
        Runnable cleanup = cleanup(test, List.of(caster, target, behind), List.of());
        boolean ready = false;
        try {
            long id = SpellAuras.gaze(target.player, caster.player, 30, .5, 40, () -> true);
            follow(test, cleanup, () -> true, new Step(3, () -> {
                for (var one : List.of(target, behind)) {
                    test.assertValueEqual(one.numbered(id).size(), 1, "told");
                    var gaze = one.numbered(id).getFirst();
                    test.assertValueEqual(gaze.kind(), Kind.GAZE, "what it is");
                    test.assertValueEqual(gaze.body(), target.player.getId(), "whose eyes");
                    test.assertValueEqual(gaze.ticks(), 40, "how long");
                    test.assertValueEqual(gaze.amount(), 30F, "how wide");
                }
                test.assertValueEqual(target.numbered(id).getFirst().other(), caster.player.getId(), "drawn to the caster");
                test.assertValueEqual(behind.numbered(id).getFirst().other(), NOBODY, "who is hidden is not named");
            }));
            ready = true;
        } finally {
            if (!ready) cleanup.run();
        }
    }

    /** Once {@code ready}, runs each step in turn and then passes. */
    private static void follow(GameTestHelper test, Runnable cleanup, BooleanSupplier ready, Step... steps) {
        var due = new long[] {-1};
        var next = new int[1];
        test.onEachTick(() -> {
            boolean passed = false;
            try {
                if (due[0] < 0 && ready.getAsBoolean()) due[0] = test.getTick() + steps[0].later();
                test.assertTrue(due[0] >= 0 || test.getTick() < 120, "nothing was told in time");
                if (due[0] == test.getTick()) {
                    steps[next[0]].check().run();
                    if (++next[0] < steps.length) due[0] += steps[next[0]].later();
                    else {
                        cleanup.run();
                        test.succeed();
                    }
                }
                passed = true;
            } finally {
                if (!passed) cleanup.run();
            }
        });
    }

    private static Runnable cleanup(GameTestHelper test, List<Witness> players, List<Husk> husks) {
        return () -> {
            var server = test.getLevel().getServer();
            for (var one : players) {
                PersistentEffectService.ownedBy(one.player)
                        .forEach(effect -> PersistentEffectService.cancelCommitted(server, effect.effectId()));
                server.getPlayerList().remove(one.player);
            }
            husks.forEach(Husk::discard);
        };
    }

    /** A monster left by an earlier test would be reached too. */
    private static void clearMonsters(GameTestHelper test) {
        test.getLevel().getEntitiesOfClass(Monster.class, new AABB(test.absolutePos(STAND)).inflate(16)).forEach(Monster::discard);
    }

    private static Husk husk(GameTestHelper test, BlockPos where) {
        var husk = test.spawn(EntityType.HUSK, where);
        husk.setNoAi(true);
        husk.setNoGravity(true);
        return husk;
    }

    private static Witness join(GameTestHelper test, BlockPos where, CustomPacketPayload.Type<?>... known) {
        var server = test.getLevel().getServer();
        var id = UUID.randomUUID();
        var cookie = CommonListenerCookie.createInitial(new GameProfile(id, "aura" + id.toString().substring(0, 8)), false);
        var connection = new Connection(PacketFlow.SERVERBOUND);
        var embedded = new EmbeddedChannel(connection);
        var player = new ServerPlayer(server, test.getLevel(), cookie.gameProfile(), cookie.clientInformation());
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        player.setNoGravity(true);
        var feet = Vec3.atBottomCenterOf(test.absolutePos(where));
        player.connection.teleport(feet.x, feet.y, feet.z, 0, 0);
        player.setDeltaMovement(Vec3.ZERO);
        player.setKnownMovement(Vec3.ZERO);
        var channels = new HashMap<ResourceLocation, NetworkChannel>();
        // Auras and strikes are registered under the same version.
        for (var type : known) channels.put(type.id(), new NetworkChannel(type.id(), SettledImpactPayload.VERSION));
        ChannelAttributes.setPayloadSetup(connection, new NetworkPayloadSetup(Map.of(ConnectionProtocol.PLAY, channels)));
        var got = new ArrayList<CustomPacketPayload>();
        embedded.pipeline().addLast("spell_aura_witness", new ChannelOutboundHandlerAdapter() {
            @Override public void write(ChannelHandlerContext context, Object message, ChannelPromise promise) throws Exception {
                if (message instanceof ClientboundCustomPayloadPacket packet) got.add(packet.payload());
                context.write(message, promise);
            }
        });
        return new Witness(player, got);
    }
}
