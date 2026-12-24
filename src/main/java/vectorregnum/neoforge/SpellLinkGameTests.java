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
import java.util.stream.Collectors;
import net.minecraft.commands.arguments.EntityAnchorArgument;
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
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.core.presentation.PresentationElement;
import vectorregnum.neoforge.effect.PersistentEffectService;
import vectorregnum.neoforge.presentation.SettledImpactPayload;
import vectorregnum.neoforge.presentation.SpellLinkPayload;
import vectorregnum.neoforge.presentation.SpellLinkPayload.End;
import vectorregnum.neoforge.presentation.SpellLinkPayload.Kind;

/** What a client is told about the places a spell joins. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class SpellLinkGameTests {
    private static final BlockPos STAND = new BlockPos(1, 2, 3);

    /** A player whose connection keeps what the server sent. */
    record Witness(ServerPlayer player, List<CustomPacketPayload> got) {
        List<SpellLinkPayload> links() { return got.stream().filter(SpellLinkPayload.class::isInstance).map(SpellLinkPayload.class::cast).toList(); }
        List<SettledImpactPayload> strikes() { return got.stream().filter(SettledImpactPayload.class::isInstance).map(SettledImpactPayload.class::cast).toList(); }
        int first(Class<?> type) {
            for (int i = 0; i < got.size(); i++) if (type.isInstance(got.get(i))) return i;
            return -1;
        }
    }

    @GameTest(template = "empty", timeoutTicks = 100, batch = "spell_link_struck")
    public void aStrikeOnSeveralTellsEachOnlyOfTheBodiesTheySee(GameTestHelper test) {
        clearMonsters(test);
        var caster = join(test, STAND, SettledImpactPayload.TYPE, SpellLinkPayload.TYPE);
        var beside = join(test, new BlockPos(4, 2, 4), SettledImpactPayload.TYPE, SpellLinkPayload.TYPE);
        var behind = join(test, new BlockPos(0, 2, 6), SettledImpactPayload.TYPE, SpellLinkPayload.TYPE);
        var older = join(test, new BlockPos(5, 2, 4), SettledImpactPayload.TYPE);
        var open = husk(test, new BlockPos(0, 2, 1));
        var weak = husk(test, new BlockPos(4, 2, 1));
        var far = husk(test, new BlockPos(6, 2, 3));
        // Stands between the one behind and the last two.
        for (int x = 1; x <= 3; x++) for (int y = 2; y <= 4; y++) test.setBlock(new BlockPos(x, y, 5), Blocks.STONE);
        Runnable cleanup = cleanup(test, List.of(caster, beside, behind, older), List.of(open, weak, far));
        boolean ready = false;
        try {
            weak.setHealth(4);
            var bodies = List.of(open, weak, far);
            var health = bodies.stream().map(Husk::getHealth).toList();
            ManaData.setForTesting(caster.player, 2_000, 2_000);
            double mana = ManaData.available(caster.player);
            test.assertTrue(LibrarySpellService.cast(caster.player, "storm_arc"), "the cast is admitted");
            after(test, 80, cleanup, () -> {
                test.assertTrue(ManaData.available(caster.player) < mana, "the cast was paid");
                var own = only(test, caster, Kind.STRUCK);
                var every = bodies.stream().map(Husk::getId).collect(Collectors.toSet());
                test.assertValueEqual(own.ends().size(), 3, "each body once");
                test.assertValueEqual(reached(own), every, "exactly the bodies hit");
                test.assertValueEqual(own.element(), PresentationElement.LIGHTNING, "the element");
                test.assertValueEqual(own.source(), caster.player.getId(), "whose spell");
                test.assertTrue(own.from().distanceTo(caster.player.position().add(0, caster.player.getBbHeight() * .62, 0)) < .01, "from the chest");
                float strongest = 0;
                for (int i = 0; i < bodies.size(); i++) {
                    var body = bodies.get(i);
                    var end = own.ends().stream().filter(e -> e.entity() == body.getId()).findFirst().orElseThrow();
                    double drop = health.get(i) - body.getHealth();
                    test.assertTrue(drop > 0 && Math.abs(end.strength() - SettledCastPresentation.measuredStrength(drop, 0, 1)) < 1e-4,
                            "strength is the energy that hurt it: " + end.strength() + " for " + drop + " health");
                    test.assertTrue(end.at().distanceTo(body.getBoundingBox().getCenter()) < .5, "where the body is");
                    strongest = Math.max(strongest, end.strength());
                }
                for (var one : List.of(caster, beside)) {
                    test.assertValueEqual(one.strikes().size(), 1, "one strike");
                    test.assertTrue(Math.abs(one.strikes().getFirst().strength() - strongest) < 1e-6, "the strike is as strong as its strongest end");
                    test.assertTrue(one.first(SpellLinkPayload.class) < one.first(SettledImpactPayload.class), "whom it reached comes first");
                }
                test.assertValueEqual(reached(only(test, beside, Kind.STRUCK)), every, "all in sight");
                var seen = only(test, behind, Kind.STRUCK);
                test.assertValueEqual(reached(seen), Set.of(open.getId()), "only the body not behind the wall");
                test.assertValueEqual(seen.instanceId(), own.instanceId(), "one strike, one number");
                test.assertTrue(older.links().isEmpty(), "a client without the channel is sent no link");
            });
            ready = true;
        } finally {
            if (!ready) cleanup.run();
        }
    }

    @GameTest(template = "empty", timeoutTicks = 400, batch = "spell_link_jump")
    public void aJumpIsToldWithBothItsPlaces(GameTestHelper test) {
        var wall = new BlockPos(7, 3, 2);
        var landing = wall.west();
        var caster = join(test, new BlockPos(1, 2, 2), SettledImpactPayload.TYPE, SpellLinkPayload.TYPE);
        var beside = join(test, new BlockPos(3, 2, 5), SpellLinkPayload.TYPE);
        var older = join(test, new BlockPos(5, 2, 5));
        Runnable cleanup = cleanup(test, List.of(caster, beside, older), List.of());
        boolean ready = false;
        try {
            test.setBlock(wall, Blocks.STONE);
            test.setBlock(landing.below(), Blocks.STONE);
            caster.player.setGameMode(GameType.CREATIVE);
            caster.player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(test.absolutePos(wall)));
            ManaData.setForTesting(caster.player, 5_000, 5_000);
            var start = caster.player.position();
            test.assertTrue(LibrarySpellService.cast(caster.player, "teleport"), "the clear landing is admitted");
            after(test, caster.player, 60, cleanup, () -> {
                var came = Vec3.atBottomCenterOf(test.absolutePos(landing));
                test.assertTrue(caster.player.position().distanceTo(came) < 1, "the jump itself");
                var links = caster.links();
                test.assertTrue(!links.isEmpty(), "the jump is told");
                // Somebody near both ends may be told twice, under the same number.
                test.assertValueEqual(links.stream().distinct().count(), 1L, "one jump");
                var jump = links.getFirst();
                test.assertValueEqual(jump.kind(), Kind.JUMP, "what it is");
                test.assertValueEqual(jump.element(), PresentationElement.SPACE, "the element");
                test.assertValueEqual(jump.source(), caster.player.getId(), "who jumped");
                test.assertTrue(jump.from().distanceTo(start) < .01, "the place left");
                test.assertValueEqual(jump.ends().size(), 1, "one other place");
                test.assertValueEqual(jump.ends().getFirst().entity(), caster.player.getId(), "who is there");
                test.assertTrue(jump.ends().getFirst().at().distanceTo(came) < .01, "the place reached");
                test.assertTrue(!beside.links().isEmpty() && beside.links().stream().allMatch(jump::equals), "somebody near is told the same");
                test.assertTrue(older.links().isEmpty(), "a client without the channel is sent no link");
            });
            ready = true;
        } finally {
            if (!ready) cleanup.run();
        }
    }

    @GameTest(template = "empty", timeoutTicks = 100, batch = "spell_link_bound")
    public void aSlowThatHurtsNobodyIsAHoldWithoutAStrike(GameTestHelper test) {
        clearMonsters(test);
        var caster = join(test, STAND, SettledImpactPayload.TYPE, SpellLinkPayload.TYPE);
        var beside = join(test, new BlockPos(4, 2, 5), SettledImpactPayload.TYPE, SpellLinkPayload.TYPE);
        var one = husk(test, new BlockPos(4, 2, 1));
        var two = husk(test, new BlockPos(5, 2, 3));
        Runnable cleanup = cleanup(test, List.of(caster, beside), List.of(one, two));
        boolean ready = false;
        try {
            ManaData.setForTesting(caster.player, 2_000, 2_000);
            test.assertTrue(LibrarySpellService.cast(caster.player, "tidal_prison"), "the cast is admitted");
            after(test, 80, cleanup, () -> {
                for (var body : List.of(one, two)) test.assertTrue(body.hasEffect(MobEffects.MOVEMENT_SLOWDOWN), "slowed");
                for (var witness : List.of(caster, beside)) {
                    var link = only(test, witness, Kind.BOUND);
                    test.assertValueEqual(reached(link), Set.of(one.getId(), two.getId()), "whom it holds");
                    test.assertValueEqual(link.element(), PresentationElement.WATER, "the element");
                    for (End end : link.ends()) test.assertTrue(end.strength() > 0, "a hold has some strength");
                    test.assertTrue(witness.strikes().isEmpty(), "no strike to show");
                }
            });
            ready = true;
        } finally {
            if (!ready) cleanup.run();
        }
    }

    @GameTest(template = "empty", timeoutTicks = 140, batch = "spell_link_held")
    public void aBodyDrawnToAPlaceIsToldAsHeldWhileItLasts(GameTestHelper test) { force(test, false); }

    @GameTest(template = "empty", timeoutTicks = 140, batch = "spell_link_fended")
    public void aBodyKeptAwayIsToldAsFendedWhileItLasts(GameTestHelper test) { force(test, true); }

    private static void force(GameTestHelper test, boolean away) {
        var caster = join(test, STAND, SpellLinkPayload.TYPE);
        var husk = husk(test, new BlockPos(4, 2, 3));
        Runnable cleanup = cleanup(test, List.of(caster), List.of(husk));
        boolean ready = false;
        try {
            var point = caster.player.position().add(0, 3, 0);
            var sigils = new ArrayList<PlacedSigil>();
            add(sigils, "VM_DURATION", CircleValue.number(30));
            add(sigils, "VM_PUSH_SELF");
            if (away) {
                add(sigils, "VM_PUSH_ENTITY", CircleValue.text(husk.getStringUUID()));
                add(sigils, "VM_PUSH_NUMBER", CircleValue.number(6));
                add(sigils, "VM_KEEP_DISTANCE", CircleValue.number(240), CircleValue.number(0));
            } else {
                add(sigils, "VM_PUSH_POINT", CircleValue.number(point.x), CircleValue.number(point.y), CircleValue.number(point.z));
                add(sigils, "VM_PUSH_NUMBER", CircleValue.number(.5));
                add(sigils, "VM_MOVE_TOWARD", CircleValue.number(240), CircleValue.number(0));
            }
            add(sigils, "EXECUTE");
            ManaData.setForTesting(caster.player, 2_000, 2_000);
            CircleAuthoringService.session(caster.player).replaceDraft(
                    new MagicCircle(MagicCircle.CURRENT_SCHEMA_VERSION, UUID.randomUUID().toString(), "Tether", 1, 8, sigils));
            test.assertTrue(CircleAuthoringService.cast(caster.player), "the force is admitted");
            // Something keeps stopping them, so the force has work to do every tick.
            test.onEachTick(() -> caster.player.setKnownMovement(Vec3.ZERO));
            var told = new int[1];
            test.runAfterDelay(90, () -> {
                boolean passed = false;
                try {
                    var links = caster.links();
                    told[0] = links.size();
                    // Thirty ticks, told every fifth one.
                    test.assertTrue(told[0] >= 4 && told[0] <= 8, "told again and again: " + told[0]);
                    test.assertValueEqual(links.stream().map(SpellLinkPayload::instanceId).distinct().count(), 1L, "under one number");
                    var other = away ? husk.getBoundingBox().getCenter() : point.add(0, caster.player.getBbHeight() / 2, 0);
                    for (var link : links) {
                        test.assertValueEqual(link.kind(), away ? Kind.FENDED : Kind.HELD, "which way the force works");
                        test.assertValueEqual(link.source(), away ? husk.getId() : SpellLinkPayload.NOBODY, "what it is held to");
                        test.assertTrue(link.from().distanceTo(other) < .01, "where it is held to");
                        test.assertValueEqual(link.ends().size(), 1, "one held body");
                        test.assertValueEqual(link.ends().getFirst().entity(), caster.player.getId(), "who is held");
                        test.assertTrue(link.ends().getFirst().strength() > 0, "how hard");
                    }
                    passed = true;
                } finally {
                    if (!passed) cleanup.run();
                }
            });
            after(test, 115, cleanup, () -> {
                test.assertTrue(PersistentEffectService.ownedBy(caster.player).isEmpty(), "the force is over");
                test.assertValueEqual(caster.links().size(), told[0], "and it is told no more");
            });
            ready = true;
        } finally {
            if (!ready) cleanup.run();
        }
    }

    private static void add(List<PlacedSigil> sigils, String type, CircleValue... values) {
        sigils.add(new PlacedSigil(new CircleCoordinate(0, sigils.size()), type, List.of(values)));
    }

    static void after(GameTestHelper test, int ticks, Runnable cleanup, Runnable check) {
        test.runAfterDelay(ticks, () -> {
            try { check.run(); }
            finally { cleanup.run(); }
            test.succeed();
        });
    }

    private static void after(GameTestHelper test, ServerPlayer caster, int least, Runnable cleanup, Runnable check) {
        AfterCast.run(test, caster, least, () -> after(test, 1, cleanup, check));
    }

    static Runnable cleanup(GameTestHelper test, List<Witness> players, List<Husk> husks) {
        return () -> {
            for (var one : players) test.getLevel().getServer().getPlayerList().remove(one.player);
            husks.forEach(Husk::discard);
        };
    }

    /** A monster left by an earlier test would be reached too. */
    private static void clearMonsters(GameTestHelper test) {
        test.getLevel().getEntitiesOfClass(Monster.class, new AABB(test.absolutePos(STAND)).inflate(16)).forEach(Monster::discard);
    }

    static Husk husk(GameTestHelper test, BlockPos where) {
        var husk = test.spawn(EntityType.HUSK, where);
        husk.setNoAi(true);
        husk.setNoGravity(true);
        return husk;
    }

    private static SpellLinkPayload only(GameTestHelper test, Witness witness, Kind kind) {
        var links = witness.links();
        test.assertValueEqual(links.size(), 1, "links");
        test.assertValueEqual(links.getFirst().kind(), kind, "what it is");
        return links.getFirst();
    }

    private static Set<Integer> reached(SpellLinkPayload link) {
        return link.ends().stream().map(End::entity).collect(Collectors.toSet());
    }

    static Witness join(GameTestHelper test, BlockPos where, CustomPacketPayload.Type<?>... known) {
        var server = test.getLevel().getServer();
        var id = UUID.randomUUID();
        var cookie = CommonListenerCookie.createInitial(new GameProfile(id, "link" + id.toString().substring(0, 8)), false);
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
        // Links and strikes are registered under the same version.
        for (var type : known) channels.put(type.id(), new NetworkChannel(type.id(), SettledImpactPayload.VERSION));
        ChannelAttributes.setPayloadSetup(connection, new NetworkPayloadSetup(Map.of(ConnectionProtocol.PLAY, channels)));
        var got = new ArrayList<CustomPacketPayload>();
        embedded.pipeline().addLast("spell_link_witness", new ChannelOutboundHandlerAdapter() {
            @Override public void write(ChannelHandlerContext context, Object message, ChannelPromise promise) throws Exception {
                if (message instanceof ClientboundCustomPayloadPacket packet) got.add(packet.payload());
                context.write(message, promise);
            }
        });
        return new Witness(player, got);
    }
}
