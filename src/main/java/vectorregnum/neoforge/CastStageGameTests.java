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
import java.util.UUID;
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
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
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
import vectorregnum.neoforge.presentation.CastStagePayload;
import vectorregnum.neoforge.presentation.CastStagePayload.Stage;
import vectorregnum.neoforge.presentation.SettledImpactPayload;

/** What the caster and the people around are told about a cast. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class CastStageGameTests {
    /** A player whose connection keeps what the server sent. */
    private record Witness(ServerPlayer player, List<CustomPacketPayload> got) {
        List<Stage> stages() { return casts().stream().map(CastStagePayload::stage).distinct().toList(); }
        List<CastStagePayload> casts() { return got.stream().filter(CastStagePayload.class::isInstance).map(CastStagePayload.class::cast)
                .filter(cast -> cast.stage() != Stage.FLIGHT && cast.stage() != Stage.LANDED).toList(); }
        List<CastStagePayload> flights() { return got.stream().filter(CastStagePayload.class::isInstance).map(CastStagePayload.class::cast)
                .filter(cast -> cast.stage() == Stage.FLIGHT || cast.stage() == Stage.LANDED).toList(); }
        long strikes() { return got.stream().filter(SettledImpactPayload.class::isInstance).count(); }
    }

    private static Witness join(GameTestHelper test, BlockPos where, boolean upgraded) {
        var server = test.getLevel().getServer();
        var id = UUID.randomUUID();
        var cookie = CommonListenerCookie.createInitial(new GameProfile(id, "stage" + id.toString().substring(0, 8)), false);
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
        if (upgraded) {
            channels.put(CastStagePayload.TYPE.id(), new NetworkChannel(CastStagePayload.TYPE.id(), CastStagePayload.VERSION));
            channels.put(SettledImpactPayload.TYPE.id(), new NetworkChannel(SettledImpactPayload.TYPE.id(), SettledImpactPayload.VERSION));
        }
        ChannelAttributes.setPayloadSetup(connection, new NetworkPayloadSetup(Map.of(ConnectionProtocol.PLAY, channels)));
        var got = new ArrayList<CustomPacketPayload>();
        embedded.pipeline().addLast("cast_stage_witness", new ChannelOutboundHandlerAdapter() {
            @Override public void write(ChannelHandlerContext context, Object message, ChannelPromise promise) throws Exception {
                if (message instanceof ClientboundCustomPayloadPacket packet) got.add(packet.payload());
                context.write(message, promise);
            }
        });
        return new Witness(player, got);
    }

    private static MagicCircle bolt() {
        var sigils = new ArrayList<PlacedSigil>();
        for (var type : List.of("ORIGIN_SELF", "LOOK_VECTOR", "ELEMENT_ICE", "SHAPE_PROJECTILE", "SET_MAGNITUDE", "APPLY_DAMAGE"))
            sigils.add(new PlacedSigil(new CircleCoordinate(0, sigils.size()), "VM_SEM_" + type,
                    type.equals("SET_MAGNITUDE") ? List.of(CircleValue.number(2)) : List.of()));
        sigils.add(new PlacedSigil(new CircleCoordinate(0, 6), "EXECUTE", List.of()));
        return new MagicCircle(MagicCircle.CURRENT_SCHEMA_VERSION, UUID.randomUUID().toString(), "Quiet Name", 1, 8, sigils);
    }

    @GameTest(template = "empty", timeoutTicks = 95, batch = "cast_stage_seen")
    public void peopleAroundSeeACastGatherGoOffAndStrikeUnlessAWallIsInTheWay(GameTestHelper test) { trial(test, false, false); }

    @GameTest(template = "empty", timeoutTicks = 95, batch = "cast_stage_returned")
    public void aCastThatLosesItsTargetGivesItsManaBackInSight(GameTestHelper test) { trial(test, true, false); }

    @GameTest(template = "empty", timeoutTicks = 95, batch = "cast_stage_dodged")
    public void manaIsSpentOnAThrowThatMisses(GameTestHelper test) { trial(test, false, true); }

    private static void trial(GameTestHelper test, boolean blocked, boolean dodged) {
        var caster = join(test, new BlockPos(1, 2, 3), true);
        var beside = join(test, new BlockPos(6, 2, 6), true);
        var behind = join(test, new BlockPos(1, 2, 6), true);
        var older = join(test, new BlockPos(5, 2, 6), false);
        var all = List.of(caster, beside, behind, older);
        var husk = test.spawn(EntityType.HUSK, new BlockPos(5, 2, 3));
        husk.setNoAi(true);
        husk.setNoGravity(true);
        for (int x = 1; x <= 3; x++) for (int y = 2; y <= 4; y++) test.setBlock(new BlockPos(x, y, 5), Blocks.STONE);
        var between = new BlockPos(3, 2, 3);
        Runnable cleanup = () -> {
            for (var one : all) test.getLevel().getServer().getPlayerList().remove(one.player);
            husk.discard();
        };
        try {
            ManaData.setForTesting(caster.player, 2_000, 2_000);
            caster.player.lookAt(EntityAnchorArgument.Anchor.EYES, husk.getBoundingBox().getCenter());
            CircleAuthoringService.session(caster.player).replaceDraft(bolt());
            test.assertTrue(CircleAuthoringService.cast(caster.player), "the cast is admitted");
            test.runAfterDelay(3, () -> {
                if (blocked) for (int y = 0; y < 2; y++) test.setBlock(between.above(y), Blocks.STONE);
            });
            if (dodged) test.onEachTick(() -> {
                if (husk.getZ() < test.absolutePos(new BlockPos(5, 2, 3)).getZ() + 1 && caster.stages().contains(Stage.RELEASED)) husk.setPos(husk.position().add(0, 0, 2));
            });
            test.runAfterDelay(80, () -> {
                try {
                    var end = blocked ? Stage.RETURNED : Stage.RELEASED;
                    for (var one : List.of(caster, beside, behind)) {
                        test.assertValueEqual(one.stages(), List.of(Stage.WIND_UP, end), "the stages in order");
                        for (var cast : one.casts()) {
                            test.assertValueEqual(cast.caster(), caster.player.getUUID(), "whose hand it is");
                            test.assertValueEqual(cast.element(), PresentationElement.ICE, "the authored element");
                            test.assertTrue(cast.instanceId() == one.casts().getFirst().instanceId(), "one cast, one number");
                            test.assertTrue(cast.power() > 0 && cast.at().distanceTo(caster.player.getEyePosition()) < .01, "from the caster's eye");
                        }
                        test.assertTrue(one.casts().getFirst().ticks() > 0, "how long it gathers");
                    }
                    test.assertValueEqual(caster.strikes(), blocked || dodged ? 0L : 1L, "the caster's own strike");
                    test.assertValueEqual(beside.strikes(), blocked || dodged ? 0L : 1L, "a strike in plain sight");
                    test.assertValueEqual(beside.flights().stream().map(CastStagePayload::stage).toList(), blocked ? List.of() : List.of(Stage.FLIGHT, Stage.LANDED), "what flew");
                    if (!blocked) test.assertValueEqual(beside.flights().getLast().power() == 0, !dodged, "the strike itself tells how hard it hit");
                    test.assertValueEqual(husk.getHealth() < husk.getMaxHealth(), !blocked && !dodged, "whom it hurt");
                    test.assertValueEqual(ManaData.available(caster.player) > 1_999.9, blocked, "whether the mana came back");
                    test.assertValueEqual(behind.strikes(), 0L, "a strike behind a wall");
                    test.assertTrue(older.casts().isEmpty() && older.strikes() == 0, "an older client is sent nothing it cannot read");
                } finally { cleanup.run(); }
                test.succeed();
            });
        } catch (RuntimeException | AssertionError failure) {
            cleanup.run();
            throw failure;
        }
    }
}
