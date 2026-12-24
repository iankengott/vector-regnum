package vectorregnum.neoforge;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.List;
import java.util.UUID;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.core.physics.Optics;
import vectorregnum.core.semantic.CreationMaterial;
import vectorregnum.core.vm2.Vector3;
import vectorregnum.neoforge.effect.PersistentEffectSavedData;
import vectorregnum.neoforge.effect.PersistentEffectService;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;

@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class OpticalIceGameTests {
    private static final BlockPos EYE = new BlockPos(1, 3, 3);
    private static final BlockPos ICE = new BlockPos(3, 4, 3);
    private static final BlockPos GLASS = new BlockPos(4, 4, 3);
    private static final BlockPos ENDPOINT = new BlockPos(6, 5, 3);
    private static final BlockPos WALL = new BlockPos(7, 5, 3);

    @GameTest(template = "empty", timeoutTicks = 65, batch = "ice_optics_paid_isolated")
    public void paidAngledBeamTraversesIceAndGlassWithoutChangingEitherMaterial(GameTestHelper t) {
        var level = t.getLevel();
        UUID id = UUID.randomUUID();
        var cookie = CommonListenerCookie.createInitial(
                new GameProfile(id, "icebeam" + id.toString().substring(0, 7)), false);
        var owner = new ServerPlayer(level.getServer(), level, cookie.gameProfile(), cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, owner, cookie);
        try {
            owner.setGameMode(GameType.SURVIVAL);
            t.assertTrue(!owner.hasPermissions(2), "normal survival permissions");
            owner.setNoGravity(true);
            var eye = Vec3.atCenterOf(t.absolutePos(EYE));
            owner.moveTo(eye.x, eye.y - owner.getEyeHeight(), eye.z, -90, 0);
            owner.lookAt(EntityAnchorArgument.Anchor.EYES, eye.add(1, .36, 0));
            t.assertValueEqual(t.absolutePos(EYE), BlockPos.containing(owner.getEyePosition()),
                    "connected survival owner stood on the intended eye row");

            t.setBlock(ICE, Blocks.ICE);
            t.setBlock(GLASS, Blocks.GLASS);
            t.setBlock(ENDPOINT, Blocks.AIR);
            t.setBlock(WALL, Blocks.STONE);
            for (BlockPos sample : List.of(EYE, ICE, GLASS, ENDPOINT, WALL)) {
                BlockPos position = t.absolutePos(sample);
                t.assertTrue(level.hasChunkAt(position)
                        && SpellSecurityPolicy.canModifyBlock(owner, position, level.getBlockState(position)),
                        "the ordinary caster has a loaded permitted fixture cell: " + sample);
            }
            t.assertValueEqual(Optics.Material.ICE, OpticalWorld.material(Blocks.FROSTED_ICE.defaultBlockState()),
                    "frosted remains translucent under the same ice law");
            t.assertValueEqual(Optics.Material.ICE,
                    OpticalWorld.material(TemporarySpellContent.createdForm(CreationMaterial.ICE).defaultBlockState()),
                    "temporary transparent ice obeys the same optical law");
            t.assertValueEqual(Optics.Material.OPAQUE, OpticalWorld.material(Blocks.PACKED_ICE.defaultBlockState()),
                    "packed ice remains opaque");
            t.assertValueEqual(Optics.Material.OPAQUE, OpticalWorld.material(Blocks.BLUE_ICE.defaultBlockState()),
                    "blue ice remains opaque");

            var ray = Optics.trace(vector(owner.getEyePosition()), vector(owner.getViewVector(1)), 40,
                    new OpticalWorld(owner)::sample);
            t.assertValueEqual(Optics.Stop.OPAQUE, ray.stop(), "loaded ray reaches its stop; actual route " + ray);
            t.assertTrue(ray.segments().stream().anyMatch(s -> s.material() == Optics.Material.ICE),
                    "the paid geometry really reaches ordinary ice: " + ray);
            t.assertTrue(ray.segments().stream().anyMatch(s -> s.material() == Optics.Material.GLASS),
                    "the refracted path continues through glass");
            t.assertValueEqual(31, ray.remaining(), "paid path loses nine units");
            t.assertValueEqual(t.absolutePos(ENDPOINT), new BlockPos(ray.x(), ray.y(), ray.z()), "expected elevated endpoint");

            ManaData.setForTesting(owner, 5_000, 5_000);
            var program = new MagicCircle(1, "ice_beam", "Ice beam", 1, 8, List.of(
                    new PlacedSigil(new CircleCoordinate(0, 0), "VM_BEAM", List.of(CircleValue.number(40))),
                    new PlacedSigil(new CircleCoordinate(0, 1), "EXECUTE")));
            t.assertTrue(CircleAuthoringService.activateCircleAt(owner, program, true, owner.getEyePosition()),
                    "actual paid cast admitted");
            t.runAfterDelay(35, () -> {
                try {
                    t.assertTrue(ManaData.available(owner) < 5_000, "beam costs actual mana");
                    t.assertValueEqual(0, CastingResourceService.activeCount(id), "settlement completed");
                    t.assertBlockPresent(Blocks.ICE, ICE);
                    t.assertBlockPresent(Blocks.GLASS, GLASS);
                    t.assertBlockPresent(Blocks.STONE, WALL);
                    t.assertBlockPresent(TemporarySpellContent.mageLight(), ENDPOINT);
                    var leases = PersistentEffectSavedData.get(level).ledger().entries().values().stream()
                            .filter(effect -> effect.ownerId().equals(id)).toList();
                    t.assertValueEqual(1, leases.size(), "one paid light lease");
                    var lease = leases.getFirst();
                    t.assertValueEqual(140L, lease.naturalDeadlineTick() - lease.startTick(),
                            "31 units arrive, stone keeps 17 as heat and 14 light the endpoint");
                } finally {
                    PersistentEffectSavedData.get(level).ledger().entries().values().stream()
                            .filter(effect -> effect.ownerId().equals(id)).toList()
                            .forEach(effect -> PersistentEffectService.cancelCommitted(level.getServer(), effect.effectId()));
                    level.getServer().getPlayerList().remove(owner);
                }
                t.succeed();
            });
        } catch (RuntimeException | Error failure) {
            if (!owner.isRemoved()) level.getServer().getPlayerList().remove(owner);
            throw failure;
        }
    }

    private static Vector3 vector(Vec3 v) { return new Vector3(v.x, v.y, v.z); }
}
