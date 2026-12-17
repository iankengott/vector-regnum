package vectorregnum.neoforge;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.automation.AutomationRule;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.neoforge.automation.AutomationContent;
import vectorregnum.neoforge.automation.AutomationRelayBlockEntity;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;

@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class InstalledFieldSightGameTests {
    private static final BlockPos RELAY = new BlockPos(5, 3, 4);
    private static final BlockPos SIGNAL = RELAY.north();
    private static final BlockPos CENTER_WALL = new BlockPos(3, 3, 4);
    private static final BlockPos BODY_WALL = CENTER_WALL.south();
    private static final double MANA = 5_000;

    @GameTest(template = "empty", batch = "installed_field_sight_isolated", timeoutTicks = 75)
    public void paidInstalledCenterIsVisibleOnlyWhenInstallationAndMovingBodyAreVisible(GameTestHelper t) {
        var owner = survival(t, RELAY.south().east());
        var observer = survival(t, RELAY.west(4));
        var world = t.getLevel();
        // The dedicated test server may disable PvP; use a normal creature body
        // so that a foreign observer can inspect without bypassing entity policy.
        Pig body = t.spawn(EntityType.PIG, RELAY.above());
        body.setNoAi(true);
        body.setNoGravity(true);
        BlockPos launchStop = RELAY.above(2);
        Runnable cleanup = () -> {
            wall(t, CENTER_WALL, false);
            wall(t, BODY_WALL, false);
            t.setBlock(SIGNAL, Blocks.AIR);
            t.setBlock(launchStop, Blocks.AIR);
            body.discard();
            var players = world.getServer().getPlayerList();
            players.remove(observer);
            players.remove(owner);
        };
        try {
            t.setBlock(RELAY.below(), Blocks.COPPER_BLOCK);
            t.setBlock(RELAY, AutomationContent.automationRelay());
            // Keep the pig in the relay's controller range during wind-up and
            // settlement, without tuning the actual cast or pausing its ticks.
            t.setBlock(launchStop, Blocks.STONE);
            AutomationRelayBlockEntity relay = t.getBlockEntity(RELAY);
            var design = new MagicCircle(1, "installed-visible-field", "Installed visible field", 1, 8, List.of(
                    sigil(0, "BODY", 3), sigil(1, "ANCHOR", 1), sigil(2, "FIELD_RADIUS", 8),
                    sigil(3, "FIELD_PROFILE", 2), sigil(4, "AXIS", 2), sigil(5, "THRUST", 70),
                    new PlacedSigil(new CircleCoordinate(0, 6), "EXECUTE")));
            t.assertTrue(relay.configure(owner, design, AutomationRule.risingEdge()), "live owner programmed relay");
            ManaData.setForTesting(owner, MANA, MANA);
            var center = Vec3.atBottomCenterOf(t.absolutePos(RELAY));
            t.assertTrue(!FieldSight.hasObservableActivity(observer), "unpowered station does not register");
            t.setBlock(SIGNAL, Blocks.REDSTONE_BLOCK);

            t.runAfterDelay(36, () -> step(cleanup, () -> {
                t.assertValueEqual(1L, relay.successfulActivations(), "one real redstone-triggered settlement");
                t.assertTrue(ManaData.available(owner) < MANA, "the installed thrust was paid");
                // Separate the rays horizontally now that the relay has selected
                // and paid for its body. The pig remains within three blocks.
                Vec3 beside = Vec3.atBottomCenterOf(t.absolutePos(RELAY.south(2)));
                body.moveTo(beside.x, beside.y, beside.z, 0, 0);
                // No-AI keeps selection deterministic on the relay; normal
                // animal travel is required to observe motion beside it.
                body.setNoAi(false);
                body.setDeltaMovement(Vec3.ZERO);
                t.setBlock(launchStop, Blocks.AIR);
                t.assertTrue(SpellSecurityPolicy.canAffectEntity(observer, body, 24),
                        "observer has ordinary animal permission irrespective of Player PvP: " + world.getServer().isPvpAllowed());
                t.assertTrue(MotionCast.visibleFields(owner).stream().anyMatch(f -> f.center().equals(center)),
                        "funded owner's controller and selected body remain valid before testing observer rays");
                t.assertValueEqual(ray(observer, center).getBlockPos(), t.absolutePos(RELAY),
                        "the center ray really hits its opaque installation, not air");
                t.assertValueEqual(HitResult.Type.MISS, ray(observer, body.getBoundingBox().getCenter()).getType(), "observer sees the body");
                assertVisible(t, observer, center, true);

                wall(t, CENTER_WALL, true);
                var centerHit = ray(observer, center);
                t.assertTrue(centerHit.getType() == HitResult.Type.BLOCK
                                && insideWall(t, centerHit.getBlockPos(), CENTER_WALL),
                        "an earlier opaque wall intercepts the actual center ray");
                t.assertValueEqual(HitResult.Type.MISS, ray(observer, body.getBoundingBox().getCenter()).getType(),
                        "center wall does not intercept the separate body ray");
                assertVisible(t, observer, center, false);
                wall(t, CENTER_WALL, false);
                assertVisible(t, observer, center, true);

                wall(t, BODY_WALL, true);
                t.assertValueEqual(t.absolutePos(RELAY), ray(observer, center).getBlockPos(),
                        "the installation itself remains the first center hit");
                var bodyHit = ray(observer, body.getBoundingBox().getCenter());
                t.assertTrue(bodyHit.getType() == HitResult.Type.BLOCK
                                && insideWall(t, bodyHit.getBlockPos(), BODY_WALL),
                        "a different opaque wall blocks only the body ray");
                assertVisible(t, observer, center, false);
                double before = body.getY();
                body.setDeltaMovement(Vec3.ZERO);
                t.runAfterDelay(4, () -> {
                    try {
                        t.assertTrue(MotionCast.visibleFields(owner).stream().anyMatch(f -> f.center().equals(center)),
                                "observer-only occlusion did not cancel or invalidate the paid controller");
                        t.assertTrue(body.getY() > before + .02 || body.getDeltaMovement().y > .01,
                                "the selected pig still receives an upward pulse behind the observer wall: "
                                        + (body.getY() - before) + " blocks and " + body.getDeltaMovement());
                        t.assertValueEqual(1L, relay.acceptedActivations(), "held signal did not retrigger");
                        assertVisible(t, observer, center, false);
                        wall(t, BODY_WALL, false);
                        assertVisible(t, observer, center, true);
                    } finally {
                        cleanup.run();
                    }
                    t.succeed();
                });
            }));
        } catch (RuntimeException | AssertionError failure) {
            cleanup.run();
            throw failure;
        }
    }

    private static void assertVisible(GameTestHelper t, ServerPlayer observer, Vec3 center, boolean expected) {
        var fields = FieldSight.visible(observer).stream().filter(view -> view.center().equals(center)).toList();
        t.assertValueEqual(fields.size(), expected ? 1 : 0, "public geometry by actual center and body visibility");
        t.assertValueEqual(FieldSight.hasObservableActivity(observer), expected,
                "nearby activity uses the same permissions and visibility as the detailed view");
        if (expected) {
            var view = fields.getFirst();
            t.assertValueEqual(8.0, view.radius(), "actual authored radius");
            t.assertValueEqual(view.falloff(), vectorregnum.core.physics.FieldGeometry.Falloff.QUADRATIC,
                    "v3 exports the active authored falloff only after both visibility checks");
            t.assertTrue(Math.abs(view.spatialStrength() - .25) < 1e-9 && view.strength() < view.spatialStrength(),
                    "v3 source potential is independent of the visibly displaced body's local weight");
            t.assertTrue(view.direction().y > .99 && view.strength() > 0,
                    "only the permitted active upward field reports its local force");
        }
    }

    private static BlockHitResult ray(ServerPlayer observer, Vec3 to) {
        return observer.serverLevel().clip(new ClipContext(observer.getEyePosition(), to,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, observer));
    }

    private static boolean insideWall(GameTestHelper t, BlockPos actual, BlockPos wall) {
        return actual.equals(t.absolutePos(wall)) || actual.equals(t.absolutePos(wall.above()));
    }

    private static void wall(GameTestHelper t, BlockPos at, boolean on) {
        t.setBlock(at, on ? Blocks.STONE : Blocks.AIR);
        t.setBlock(at.above(), on ? Blocks.STONE : Blocks.AIR);
    }

    private static ServerPlayer survival(GameTestHelper t, BlockPos local) {
        var id = UUID.randomUUID();
        var cookie = CommonListenerCookie.createInitial(
                new GameProfile(id, "field" + id.toString().substring(0, 8)), false);
        var level = t.getLevel();
        var p = new ServerPlayer(level.getServer(), level, cookie.gameProfile(), cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, p, cookie);
        p.setGameMode(GameType.SURVIVAL);
        p.setNoGravity(true);
        var start = Vec3.atBottomCenterOf(t.absolutePos(local));
        p.moveTo(start.x, start.y, start.z, 0, 0);
        p.setDeltaMovement(Vec3.ZERO);
        p.setKnownMovement(Vec3.ZERO);
        t.assertTrue(!p.isCreative() && !p.getAbilities().instabuild && !p.hasPermissions(2), "ordinary survival fixture");
        return p;
    }

    private static PlacedSigil sigil(int slot, String name, int n) {
        return new PlacedSigil(new CircleCoordinate(0, slot), "VM_" + name, List.of(CircleValue.number(n)));
    }

    private static void step(Runnable cleanup, Runnable action) {
        try {
            action.run();
        } catch (RuntimeException | AssertionError failure) {
            cleanup.run();
            throw failure;
        }
    }
}
