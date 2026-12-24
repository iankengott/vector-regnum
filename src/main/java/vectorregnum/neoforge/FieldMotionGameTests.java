package vectorregnum.neoforge;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.casting.ResourceEscrow;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.neoforge.multiplayer.ClaimLedger;
import vectorregnum.neoforge.multiplayer.SpellGroundTrial;
import vectorregnum.neoforge.multiplayer.MultiplayerLifecycleService;

@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class FieldMotionGameTests {
    private static final BlockPos SUPPORT = new BlockPos(6, 3, 2);

    @GameTest(template = "empty", timeoutTicks = 60)
    public void fundedOpposedFieldsCancelBeforeEitherHitsTheSpeedLimit(GameTestHelper t) {
        var owner = caster(t);
        cast(t, owner, "AXIS 6", "THRUST 50");
        cast(t, owner, "AXIS 5", "THRUST 50");
        t.runAfterDelay(32, () -> {
            var sameBody = MotionCast.visibleFields(owner).stream()
                    .filter(f -> f.center().equals(owner.getBoundingBox().getCenter())).toList();
            t.assertTrue(sameBody.size() == 2 && ManaData.available(owner) < 5000, "both fields are active and paid");
            t.assertTrue(sameBody.stream().allMatch(f -> Math.abs(f.strength() - .25) < 1e-9), "normalized strength");
            // Independent sequential pulses lose the outward pulse at the speed
            // limit on one of these two trials. Settlement must combine first.
            owner.setKnownMovement(new Vec3(3.78, 0, 0));
            t.runAfterDelay(2, () -> {
                t.assertTrue(Math.abs(owner.getKnownMovement().x - 3.78) < 1e-9, "east edge unchanged");
                owner.setKnownMovement(new Vec3(-3.78, 0, 0));
                t.runAfterDelay(2, () -> {
                    t.assertTrue(Math.abs(owner.getKnownMovement().x + 3.78) < 1e-9, "west edge unchanged");
                    finish(t, owner);
                });
            });
        });
    }

    @GameTest(template = "empty", timeoutTicks = 65, batch = "field_invisibility_isolated")
    public void invisibleBodyIsNotAFieldSightCandidate(GameTestHelper t) {
        var owner = caster(t);
        var support = t.absolutePos(SUPPORT);
        var feet = Vec3.atBottomCenterOf(support.west(2).above());
        owner.moveTo(feet.x, feet.y, feet.z, -90, 0);
        owner.setNoGravity(true);
        owner.setKnownMovement(Vec3.ZERO);
        owner.setDeltaMovement(Vec3.ZERO);
        owner.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(support));
        // Keep the initial login teleport from restoring a stale pose during wind-up.
        owner.connection.teleport(feet.x, feet.y, feet.z, owner.getYRot(), owner.getXRot());
        var pig = t.spawn(EntityType.PIG, SUPPORT.above());
        pig.setNoAi(true);
        pig.setNoGravity(true);
        var result = new AtomicReference<ResourceEscrow.Outcome>();
        t.assertTrue(SemanticSpellExecutor.motionTarget(owner, 3, support, null) == pig
                && owner.hasLineOfSight(pig), "visible pig is the selected platform occupant");
        t.assertTrue(CircleAuthoringService.activateCircleAt(owner,
                circle("BODY 3", "ANCHOR 1", "AXIS 1", "THRUST 50"), true, owner.getEyePosition(),
                CastingMethod.BARE, true, ItemStack.EMPTY, result::set), "paid field admitted");
        t.runAfterDelay(35, () -> {
            try {
                var center = pig.getBoundingBox().getCenter();
                var diagnostic = " outcome=" + result.get() + " owner=" + owner.position()
                        + " body=" + center + " lineOfSight=" + owner.hasLineOfSight(pig);
                t.assertTrue(result.get() == ResourceEscrow.Outcome.SUCCESS && ManaData.available(owner) < 5000,
                        "paid field settled before observation:" + diagnostic);
                t.assertTrue(MotionCast.visibleFields(owner).stream().anyMatch(f -> f.center().equals(center)),
                        "visible body exposes an eligible field:" + diagnostic);
                pig.setInvisible(true);
                t.assertTrue(MotionCast.visibleFields(owner).stream().noneMatch(f -> f.center().equals(center)),
                        "no field is exposed after the body becomes invisible");
                pig.setInvisible(false);
                t.assertTrue(MotionCast.visibleFields(owner).stream().anyMatch(f -> f.center().equals(center)),
                        "the same paid field returns without a recast when visibility returns");
            } finally {
                pig.discard();
                t.getLevel().getServer().getPlayerList().remove(owner);
            }
            t.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 125)
    public void changingOnlyRadiusLetsTheWiderFieldWinOnTheSameBody(GameTestHelper t) {
        var owner = caster(t);
        shapedPair(t, owner, 8);
        t.runAfterDelay(33, () -> {
            assertRadii(t, owner, 8, 8);
            owner.setKnownMovement(Vec3.ZERO);
            t.runAfterDelay(3, () -> t.assertTrue(Math.abs(owner.getKnownMovement().x) < 1e-9,
                    "identical geometry and opposed directions cancel"));
        });
        t.runAfterDelay(72, () -> {
            owner.setKnownMovement(Vec3.ZERO);
            shapedPair(t, owner, 2);
            t.runAfterDelay(33, () -> {
                var views = assertRadii(t, owner, 8, 2);
                var west = views.stream().filter(f -> f.direction().x < 0).findFirst().orElseThrow();
                var east = views.stream().filter(f -> f.direction().x > 0).findFirst().orElseThrow();
                t.assertValueEqual(0.0, west.strength(), "out-of-radius field has no local push, but retains direction");
                t.assertTrue(east.strength() > 0 && east.strength() < .25, "the wider field shows its weighted impulse");
                owner.setKnownMovement(Vec3.ZERO);
                t.runAfterDelay(3, () -> {
                    t.assertTrue(owner.getKnownMovement().x > .02,
                            "body lies in the wider eastbound field but outside the tighter westbound sphere");
                    finish(t, owner);
                });
            });
        });
    }

    @GameTest(template = "empty", timeoutTicks = 65, batch = "field_profile_isolated")
    public void samePaidRadiusProducesDifferentLocalStrengthAndNetMotionByProfile(GameTestHelper t) {
        var owner = caster(t);
        owner.setNoGravity(true);
        owner.setKnownMovement(Vec3.ZERO);
        Vec3 center = Vec3.atCenterOf(t.absolutePos(SUPPORT)).add(0, .5, 0);
        Vec3 body = owner.getBoundingBox().getCenter();
        double linear = 1 - center.distanceTo(body) / 8;
        t.assertTrue(linear > .2 && linear < .8, "fixed, off-center body inside the radius");

        // Same target, radius, duration and peak. Distinct axes identify the
        // profiles, and uniform should beat the opposing linear field.
        cast(t, owner, "ANCHOR 1", "FIELD_RADIUS 8", "FIELD_PROFILE 1", "AXIS 5", "THRUST 45");
        cast(t, owner, "ANCHOR 1", "FIELD_RADIUS 8", "FIELD_PROFILE 2", "AXIS 4", "THRUST 45");
        cast(t, owner, "ANCHOR 1", "FIELD_RADIUS 8", "FIELD_PROFILE 3", "AXIS 6", "THRUST 45");
        t.assertTrue(ManaData.available(owner) < 5000, "the casts reserved real mana");

        t.runAfterDelay(33, () -> {
            var views = MotionCast.visibleFields(owner).stream().filter(f -> f.center().equals(center)).toList();
            t.assertTrue(views.size() == 3 && views.stream().allMatch(f -> f.radius() == 8),
                    "three funded fields share the exact same geometry");
            t.assertTrue(owner.getBoundingBox().getCenter().distanceTo(body) < 1e-8,
                    "the comparison samples one fixed body point");
            for (var view : views) {
                double weight = view.direction().x > .99 ? 1
                        : view.direction().x < -.99 ? linear : linear * linear;
                t.assertTrue(Math.abs(view.strength() - .25 * weight) < 1e-8,
                        "the visible local impulse matches the authored profile: " + view);
            }
            owner.setKnownMovement(Vec3.ZERO);
            t.runAfterDelay(3, () -> {
                var velocity = owner.getKnownMovement();
                t.assertTrue(velocity.x > .025 && velocity.z > .003
                        && Math.abs(velocity.z / velocity.x - linear * linear / (1 - linear)) < 1e-7,
                        "uniform beats opposing linear and quadratic adds a smaller south component: " + velocity);
                finish(t, owner);
            });
        });
    }

    @GameTest(template = "empty", timeoutTicks = 60)
    public void missingAnchorRefundsThePaidGeometryAndPublishesNothing(GameTestHelper t) {
        var owner = caster(t);
        owner.setNoGravity(true);
        owner.setKnownMovement(Vec3.ZERO);
        cast(t, owner, "ANCHOR 1", "FIELD_RADIUS 8", "AXIS 6", "THRUST 40");
        t.assertTrue(ManaData.available(owner) < 5000, "the valid authored geometry reserved a paid cast");
        t.setBlock(SUPPORT, Blocks.AIR);
        owner.lookAt(EntityAnchorArgument.Anchor.EYES, owner.getEyePosition().add(0, 1, 0));
        t.runAfterDelay(35, () -> {
            t.assertValueEqual(5000.0, ManaData.available(owner), "unavailable anchor refunds the full reserve");
            t.assertValueEqual(Vec3.ZERO, owner.getKnownMovement(), "no partial pulse");
            Vec3 vanished = Vec3.atCenterOf(t.absolutePos(SUPPORT)).add(0, .5, 0);
            t.assertTrue(MotionCast.visibleFields(owner).stream().noneMatch(f -> f.center().equals(vanished)),
                    "no footprint was published");
            finish(t, owner);
        });
    }

    @GameTest(template = "empty", timeoutTicks = 60, batch = "field_cross_caster_claim_isolated")
    public void opposingCastersSettleOnlyTheirOwnStillPermittedFields(GameTestHelper t) {
        var first = caster(t);
        var second = caster(t);
        t.assertTrue(!first.getUUID().equals(second.getUUID()), "separate funded casters");
        var pig = t.spawn(EntityType.PIG, SUPPORT.above());
        pig.setNoGravity(true);
        cast(t, first, "BODY 3", "ANCHOR 1", "FIELD_RADIUS 8", "AXIS 2", "THRUST 48");
        cast(t, second, "BODY 3", "ANCHOR 1", "FIELD_RADIUS 8", "AXIS 1", "THRUST 48");
        t.runAfterDelay(31, () -> {
            assertRadii(t, first, 8, 8);
            t.assertTrue(ManaData.available(first) < 5000 && ManaData.available(second) < 5000,
                    "neither caster borrowed the other's reserve");
            pig.setDeltaMovement(Vec3.ZERO);
            double before = pig.getY();
            t.runAfterDelay(3, () -> {
                t.assertTrue(Math.abs(pig.getY() - before) < .01,
                        "two differently owned opposing fields cancel on one body");
                var data = SpellGroundTrial.get(t.getLevel());
                var original = data.ledger();
                var support = t.absolutePos(SUPPORT);
                var key = MultiplayerLifecycleService.key(t.getLevel(), support);
                var privateClaim = original.claim(key, first.getUUID(), "", ClaimLedger.Access.OWNER_ONLY);
                t.assertTrue(data.replace(privateClaim.ledger()), "first caster's exclusive claim established");
                t.runAfterDelay(6, () -> {
                    try {
                        Vec3 center = Vec3.atCenterOf(support).add(0, .5, 0);
                        var visible = MotionCast.visibleFields(first).stream()
                                .filter(f -> f.center().equals(center)).toList();
                        t.assertTrue(visible.size() == 1 && visible.getFirst().direction().y > .99,
                                "only the still-permitted upward field remains");
                        t.assertTrue(pig.getY() > before + .03,
                                "the formerly canceled field moves the same pig after the downward field loses permission; delta " + pig.getDeltaMovement() + " positions " + before + "/" + pig.getY());
                    } finally {
                        data.replace(original);
                        t.getLevel().getServer().getPlayerList().remove(second);
                        t.getLevel().getServer().getPlayerList().remove(first);
                    }
                    t.succeed();
                });
            });
        });
    }

    @GameTest(template = "empty", timeoutTicks = 60, batch = "field_target_sight_isolated")
    public void visibleAnchorDoesNotDiscloseTheStrengthOfAnOccludedBody(GameTestHelper t) {
        var owner = caster(t);
        var observer = caster(t);
        var support = t.absolutePos(SUPPORT);
        var origin = Vec3.atCenterOf(support);
        var center = origin.add(0, .5, 0);
        owner.moveTo(origin.x + 1, center.y + .30, origin.z, 0, 0);
        owner.setNoGravity(true);
        owner.lookAt(EntityAnchorArgument.Anchor.EYES, origin);
        observer.moveTo(origin.x - 5, center.y - .97, origin.z, 0, 0);
        observer.setNoGravity(true);
        var pig = t.spawn(EntityType.PIG, SUPPORT.above());
        pig.setNoAi(true);
        pig.setNoGravity(true);
        cast(t, owner, "BODY 3", "ANCHOR 1", "FIELD_RADIUS 8", "AXIS 1", "THRUST 45");
        t.runAfterDelay(33, () -> {
            try {
                Vec3 body = pig.getBoundingBox().getCenter();
                t.assertTrue(clearRay(observer, center) && clearRay(observer, body), "both rays start unobstructed");
                t.assertTrue(FieldSight.visible(observer).stream().anyMatch(f -> f.center().equals(center)
                        && f.strength() > 0 && f.strength() < .25), "observable field shows weighed local strength");
                BlockPos screen = BlockPos.containing(observer.getEyePosition().lerp(body, .60));
                var world = t.getLevel();
                var previous = world.getBlockState(screen);
                t.assertTrue(previous.isAir(), "no existing screen in the body ray");
                try {
                    world.setBlockAndUpdate(screen, Blocks.STONE_SLAB.defaultBlockState()
                            .setValue(SlabBlock.TYPE, SlabType.TOP));
                    t.assertTrue(clearRay(observer, center) && !clearRay(observer, body),
                            "screen blocks only the body ray, not the visible anchor: " + center + " / " + body);
                    t.assertTrue(FieldSight.visible(observer).stream().noneMatch(f -> f.center().equals(center)),
                            "body-dependent strength is not sent even though the anchor stays visible");
                } finally {
                    world.setBlockAndUpdate(screen, previous);
                }
                t.assertTrue(FieldSight.visible(observer).stream().anyMatch(f -> f.center().equals(center)),
                        "opening both sight rays restores the same field");
            } finally {
                t.getLevel().getServer().getPlayerList().remove(observer);
                t.getLevel().getServer().getPlayerList().remove(owner);
            }
            t.succeed();
        });
    }

    private static boolean clearRay(ServerPlayer observer, Vec3 target) {
        return observer.serverLevel().clip(new ClipContext(observer.getEyePosition(), target,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, observer)).getType() == HitResult.Type.MISS;
    }

    private static void shapedPair(GameTestHelper t, ServerPlayer owner, int westRadius) {
        cast(t, owner, "ANCHOR 1", "FIELD_RADIUS 8", "AXIS 6", "THRUST 36");
        cast(t, owner, "ANCHOR 1", "FIELD_RADIUS " + westRadius, "AXIS 5", "THRUST 36");
    }

    private static List<FieldSight.FieldView> assertRadii(GameTestHelper t, ServerPlayer owner, int a, int b) {
        Vec3 center = Vec3.atCenterOf(t.absolutePos(SUPPORT)).add(0, .5, 0);
        var views = MotionCast.visibleFields(owner).stream().filter(f -> f.center().equals(center)).toList();
        var radii = views.stream().map(FieldSight.FieldView::radius).sorted().toList();
        t.assertValueEqual(List.of((double) Math.min(a, b), (double) Math.max(a, b)), radii,
                "both paid geometry fields are centered on the support");
        return views;
    }

    private static ServerPlayer caster(GameTestHelper t) {
        var player = t.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        var start = t.absolutePos(new BlockPos(1, 2, 2));
        t.setBlock(SUPPORT, Blocks.AMETHYST_BLOCK);
        player.moveTo(start.getX() + .5, start.getY(), start.getZ() + .5, -90, 0);
        player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(t.absolutePos(SUPPORT)));
        ManaData.setForTesting(player, 5000, 5000);
        return player;
    }

    private static MagicCircle circle(String... spells) {
        List<PlacedSigil> sigils = new ArrayList<>();
        for (String spell : spells) {
            var parts = spell.split(" ");
            sigils.add(new PlacedSigil(new CircleCoordinate(0, sigils.size()), "VM_" + parts[0],
                    List.of(new CircleValue.NumberValue(parts[1]))));
        }
        sigils.add(new PlacedSigil(new CircleCoordinate(0, sigils.size()), "EXECUTE"));
        return new MagicCircle(1, "field_motion", "Field motion", 1, 8, sigils);
    }

    private static void cast(GameTestHelper t, ServerPlayer player, String... spells) {
        t.assertTrue(CircleAuthoringService.activateCircleAt(player, circle(spells), true, player.getEyePosition()),
                "field cast admitted");
    }

    private static void finish(GameTestHelper t, ServerPlayer player) {
        t.getLevel().getServer().getPlayerList().remove(player);
        t.succeed();
    }
}
