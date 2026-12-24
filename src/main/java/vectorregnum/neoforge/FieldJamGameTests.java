package vectorregnum.neoforge;

import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleConsumer;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.PlacedSigil;

/** A field that selects nobody still drives mana, and so weakens other casters' shaped pushes. */
@GameTestHolder(VectorRegnumMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FieldJamGameTests {
    private static final BlockPos SUPPORT = new BlockPos(6, 3, 2);
    private static final String BATCH = "field_jam_isolated";

    @GameTest(template = "empty", timeoutTicks = 60, batch = BATCH)
    public void anotherCastersFieldStopsALiftWithoutMovingTheBody(GameTestHelper t) {
        var scene = new Scene(t);
        scene.field(scene.pusher, "BODY 3", "AXIS 2", "THRUST 40");
        scene.field(scene.warden, "BODY 4", "AXIS 1", "THRUST 40");
        scene.measure(33, rise -> {
            t.assertTrue(Math.abs(rise) < 1e-6, "equal mana the other way holds the pig still, not down: " + rise);
            t.assertTrue(ManaData.available(scene.warden) < 5000 && ManaData.available(scene.pusher) < 5000, "both paid");
            var up = scene.view(1);
            var down = scene.view(-1);
            t.assertTrue(up.strength() < 1e-9 && up.spatialStrength() > .2, "sight shows the lift as stopped: " + up);
            t.assertTrue(down.strength() > .2, "the field without a body is visible: " + down);
            // Once the other field ends, the lift comes back without a recast.
            MotionCast.cancel(scene.warden.getUUID());
            scene.measure(1, back -> {
                t.assertTrue(back > .1, "the lift returns: " + back);
                scene.finish();
            });
        });
    }

    @GameTest(template = "empty", timeoutTicks = 60, batch = BATCH)
    public void pullingManaInwardAlsoStopsALiftAboveItsCentre(GameTestHelper t) {
        var scene = new Scene(t);
        scene.field(scene.pusher, "BODY 3", "AXIS 2", "THRUST 40");
        scene.field(scene.warden, "BODY 4", "AXIS 8", "THRUST 40");
        scene.measure(33, rise -> {
            t.assertTrue(Math.abs(rise) < 1e-6, "the pull points down above its centre: " + rise);
            t.assertTrue(MotionCast.visibleFields(scene.warden).stream().anyMatch(f -> f.toward() == 1),
                    "sight can draw it as a pull");
            scene.finish();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 60, batch = BATCH)
    public void aFieldThatSelectsNobodyMovesNobody(GameTestHelper t) {
        var scene = new Scene(t);
        scene.field(scene.warden, "BODY 4", "AXIS 2", "THRUST 40");
        scene.measure(33, rise -> {
            t.assertTrue(Math.abs(rise) < 1e-9, "no push on a body it did not select: " + rise);
            t.assertTrue(scene.view(1).strength() > .2, "though the field is running");
            scene.finish();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 60, batch = BATCH)
    public void gravityNeedsNoManaSoItIsNotStopped(GameTestHelper t) {
        var scene = new Scene(t);
        scene.field(scene.pusher, "BODY 3", "AXIS 2", "GRAVITY 40");
        scene.field(scene.warden, "BODY 4", "AXIS 1", "THRUST 40");
        scene.measure(33, rise -> {
            t.assertTrue(rise > .1, "gravity still lifts: " + rise);
            scene.finish();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 60, batch = BATCH)
    public void aProtectedTeammatesOwnLiftIsLeftAlone(GameTestHelper t) {
        var scene = new Scene(t);
        var board = t.getLevel().getScoreboard();
        var team = board.addPlayerTeam("vr_jam_" + Long.toHexString(t.getLevel().getGameTime()));
        team.setAllowFriendlyFire(false);
        board.addPlayerToTeam(scene.pusher.getScoreboardName(), team);
        board.addPlayerToTeam(scene.warden.getScoreboardName(), team);
        scene.field(scene.pusher, "BODY 1", "AXIS 2", "THRUST 40");
        scene.field(scene.warden, "BODY 4", "AXIS 1", "THRUST 40");
        t.runAfterDelay(33, () -> {
            scene.pusher.setKnownMovement(Vec3.ZERO);
            t.runAfterDelay(3, () -> {
                double rise = scene.pusher.getKnownMovement().y;
                board.removePlayerTeam(team);
                t.assertTrue(rise > .1, "no friendly fire, so no say in how they move: " + rise);
                scene.finish();
            });
        });
    }

    private static final class Scene {
        final GameTestHelper t;
        final ServerPlayer pusher, warden;
        final Pig pig;

        Scene(GameTestHelper t) {
            this.t = t;
            t.setBlock(SUPPORT, Blocks.AMETHYST_BLOCK);
            pusher = caster(new BlockPos(2, 3, 2));
            warden = caster(new BlockPos(2, 3, 4));
            pig = t.spawn(EntityType.PIG, SUPPORT.above());
            pig.setNoAi(true);
            pig.setNoGravity(true);
            // On the centre line, so a pull straight at the centre has no sideways part.
            var top = Vec3.atBottomCenterOf(t.absolutePos(SUPPORT.above()));
            pig.moveTo(top.x, top.y, top.z);
        }

        private ServerPlayer caster(BlockPos at) {
            var player = t.makeMockServerPlayerInLevel();
            player.setGameMode(GameType.SURVIVAL);
            var feet = Vec3.atBottomCenterOf(t.absolutePos(at));
            player.moveTo(feet.x, feet.y, feet.z, -90, 0);
            player.setNoGravity(true);
            player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(t.absolutePos(SUPPORT)));
            player.connection.teleport(feet.x, feet.y, feet.z, player.getYRot(), player.getXRot());
            ManaData.setForTesting(player, 5000, 5000);
            // What runs off them would carry the pig along.
            LooseMana.get(t.getLevel()).catchForTesting(player);
            return player;
        }

        /** Anchored on the shared support, eight blocks wide and equally strong up to the rim. */
        void field(ServerPlayer player, String body, String axis, String force) {
            List<PlacedSigil> sigils = new ArrayList<>();
            for (String spell : List.of(body, "ANCHOR 1", "FIELD_RADIUS 8", "FIELD_PROFILE 3", axis, force)) {
                var parts = spell.split(" ");
                sigils.add(new PlacedSigil(new CircleCoordinate(0, sigils.size()), "VM_" + parts[0],
                        List.of(new CircleValue.NumberValue(parts[1]))));
            }
            sigils.add(new PlacedSigil(new CircleCoordinate(0, sigils.size()), "EXECUTE"));
            t.assertTrue(CircleAuthoringService.activateCircleAt(player,
                    new MagicCircle(1, "field_jam", "Field jam", 1, 8, sigils), true, player.getEyePosition()),
                    "field cast admitted");
        }

        /** Upward speed the pig gains over three ticks. */
        void measure(int delay, DoubleConsumer check) {
            t.runAfterDelay(delay, () -> {
                pig.setDeltaMovement(Vec3.ZERO);
                t.runAfterDelay(3, () -> check.accept(pig.getDeltaMovement().y));
            });
        }

        FieldSight.FieldView view(int up) {
            var centre = Vec3.atCenterOf(t.absolutePos(SUPPORT)).add(0, .5, 0);
            return MotionCast.visibleFields(warden).stream()
                    .filter(f -> f.center().equals(centre) && f.direction().y * up > .9).findFirst().orElseThrow();
        }

        void finish() {
            pig.discard();
            var players = t.getLevel().getServer().getPlayerList();
            players.remove(pusher);
            players.remove(warden);
            t.succeed();
        }
    }
}
