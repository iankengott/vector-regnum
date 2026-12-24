package vectorregnum.neoforge.gametest;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChiseledBookShelfBlock;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.casting.ResourceEscrow;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.core.physics.Motion;
import vectorregnum.neoforge.CircleAuthoringService;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.PlayerAttachmentContent;
import vectorregnum.neoforge.TemporarySpellContent;
import vectorregnum.neoforge.ThermalStorage;
import vectorregnum.neoforge.multiplayer.ClaimLedger;
import vectorregnum.neoforge.multiplayer.SpellGroundTrial;
import vectorregnum.neoforge.multiplayer.MultiplayerLifecycleService;

@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class TeachingLessonsGameTests {
    @GameTest(template = "empty", timeoutTicks = 200)
    public void optionalLessonsTrackTwoDistinctPaidPersonalExperiments(GameTestHelper test) {
        var p = player(test);
        var outcome = new AtomicReference<ResourceEscrow.Outcome>();
        heat(test, p, 16, outcome);
        test.runAfterDelay(40, () -> {
            test.assertValueEqual(ResourceEscrow.Outcome.SUCCESS, outcome.get(),
                    "non-enrolled survival player casts normally");
            test.assertFalse(fieldwork(p, "heat"), "non-enrolled output is not an advancement trial");
            test.assertFalse(data(p).getBoolean("enrolled"), "no unrequested enrollment");
            test.assertValueEqual(0, data(p).getInt("heat"), "no observation stored before enrollment");
            p.serverLevel().getServer().getCommands().performPrefixedCommand(p.createCommandSourceStack(),
                    "vectorregnum lesson begin");
            test.assertTrue(data(p).getBoolean("enrolled"), "non-operator opted into lessons");
            heat(test, p, 16, outcome);
        });
        test.runAfterDelay(85, () -> {
            test.assertValueEqual(ResourceEscrow.Outcome.SUCCESS, outcome.get(), "first paid trial settled");
            test.assertValueEqual(16, data(p).getInt("heat"), "personal trial recorded");
            test.assertFalse(fieldwork(p, "heat"), "one real sample is not a comparison");
            heat(test, p, 16, outcome);
        });
        test.runAfterDelay(130, () -> {
            test.assertValueEqual(ResourceEscrow.Outcome.SUCCESS, outcome.get(), "repeat cast still succeeds");
            test.assertValueEqual(16, data(p).getInt("heat"), "repeat cannot finish comparison");
            test.assertFalse(fieldwork(p, "heat"), "identical input leaves the criterion unawarded");
            heat(test, p, 32, outcome);
        });
        test.runAfterDelay(175, () -> {
            try {
                test.assertValueEqual(ResourceEscrow.Outcome.SUCCESS, outcome.get(), "varied trial succeeded");
                test.assertValueEqual(-1, data(p).getInt("heat"), "only the new setting completes the lesson");
                test.assertTrue(fieldwork(p, "heat"), "two distinct paid outputs award only heating");
                test.assertFalse(fieldwork(p, "flow") || fieldwork(p, "light") || fieldwork(p, "motion"),
                        "heating cannot award unrelated criteria");
            } finally {
                test.getLevel().getServer().getPlayerList().remove(p);
            }
            test.succeed();
        });
    }

    @GameTest(template = "empty", batch = "paid_lesson_evidence_isolated", timeoutTicks = 140)
    public void paidRadiantNoOpEarnsNoCreditButActualLightDoes(GameTestHelper test) {
        var p = player(test);
        var outcome = new AtomicReference<ResourceEscrow.Outcome>();
        // The fixture faces the western face of the initially ambient plate.
        var lamp = new BlockPos(5, 3, 2);
        p.setData(PlayerAttachmentContent.NATURAL_ELEMENT, "FIRE");
        lesson(p, "begin");
        try {
            radiate(test, p, 0, 16, outcome);
        } catch (RuntimeException failure) {
            test.getLevel().getServer().getPlayerList().remove(p);
            throw failure;
        }
        test.runAfterDelay(40, () -> {
            try {
                test.assertValueEqual(ResourceEscrow.Outcome.SUCCESS, outcome.get(), "ambient RADIATE settled");
                double afterNoOp = ManaData.available(p);
                test.assertTrue(afterNoOp < 5000.0, "no-op genuinely paid ordinary casting cost");
                test.assertFalse(test.getLevel().getBlockState(test.absolutePos(lamp)).is(TemporarySpellContent.mageLight()),
                        "no thermal surplus means no installed light");
                test.assertValueEqual(0, data(p).getInt("light"), "paid no-op did not advance the experiment");
                test.assertFalse(fieldwork(p, "light"), "paid no-op did not award the light criterion");
                radiate(test, p, 96, 40, outcome);
                test.runAfterDelay(40, () -> {
                    try {
                        test.assertValueEqual(ResourceEscrow.Outcome.SUCCESS, outcome.get(), "positive trial settled");
                        test.assertTrue(ManaData.available(p) < afterNoOp, "actual light trial paid too");
                        test.assertTrue(test.getLevel().getBlockState(test.absolutePos(lamp)).is(TemporarySpellContent.mageLight()),
                                "the checked face actually received temporary light");
                        test.assertValueEqual(40, data(p).getInt("light"),
                                "only the paid effect-producing input counts");
                        test.assertFalse(fieldwork(p, "light"), "one published lamp is still only one trial");
                        var secondPlate = new BlockPos(6, 3, 4);
                        var secondLamp = secondPlate.west();
                        var start = test.absolutePos(new BlockPos(1, 2, 4));
                        test.setBlock(secondPlate, Blocks.AMETHYST_BLOCK);
                        p.moveTo(start.getX() + .5, start.getY(), start.getZ() + .5, -90, 0);
                        p.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(test.absolutePos(secondPlate)));
                        radiate(test, p, 96, 60, outcome);
                        test.runAfterDelay(40, () -> {
                            try {
                                test.assertValueEqual(outcome.get(), ResourceEscrow.Outcome.SUCCESS,
                                        "second paid light settlement");
                                test.assertTrue(test.getLevel().getBlockState(test.absolutePos(secondLamp))
                                        .is(TemporarySpellContent.mageLight()), "second face received actual light");
                                test.assertTrue(fieldwork(p, "light"), "two budgets with real lamps award light");
                            } finally {
                                test.getLevel().getServer().getPlayerList().remove(p);
                            }
                            test.succeed();
                        });
                    } catch (RuntimeException | AssertionError failure) {
                        test.getLevel().getServer().getPlayerList().remove(p);
                        throw failure;
                    }
                });
            } catch (RuntimeException failure) {
                test.getLevel().getServer().getPlayerList().remove(p);
                throw failure;
            }
        });
    }

    @GameTest(template = "empty", batch = "paid_lesson_motion_isolated", timeoutTicks = 150)
    public void saturatedSelfPushPaysButOnlyPublishedDifferentAxesAdvanceTeaching(GameTestHelper test) {
        var p = player(test);
        p.setNoGravity(true);
        lesson(p, "begin");
        var result = new AtomicReference<ResourceEscrow.Outcome>();
        var capped = new Vec3(Motion.SPEED_LIMIT, 0, 0);
        p.setKnownMovement(capped);
        p.setDeltaMovement(capped);
        Runnable remove = () -> test.getLevel().getServer().getPlayerList().remove(p);
        runFieldworkStep(remove, () -> {
            force(test, p, 6, result);
            test.runAfterDelay(37, () -> runFieldworkStep(remove, () -> {
                test.assertValueEqual(result.get(), ResourceEscrow.Outcome.SUCCESS, "saturated trial really settled");
                test.assertValueEqual(p.getKnownMovement(), capped, "paid force produced no velocity change at cap");
                double afterNoOp = ManaData.available(p);
                test.assertTrue(afterNoOp < 5_000, "ordinary no-op payment was consumed");
                test.assertValueEqual(data(p).getInt("motion"), 0, "no-pulse axis cannot advance a lesson");
                resetVelocity(p);
                force(test, p, 6, result);
                test.runAfterDelay(37, () -> runFieldworkStep(remove, () -> {
                    test.assertValueEqual(result.get(), ResourceEscrow.Outcome.SUCCESS, "identical paid trial from rest settled");
                    test.assertTrue(p.getKnownMovement().x > .1 && Math.abs(p.getKnownMovement().y) < 1e-9,
                            "same cast now actually moved self east");
                    test.assertTrue(ManaData.available(p) < afterNoOp, "positive control was paid too");
                    test.assertValueEqual(data(p).getInt("motion"), 6, "only the published axis counted");
                    test.assertFalse(fieldwork(p, "motion"), "one actual axis and a no-op do not complete motion");

                    resetVelocity(p);
                    force(test, p, 2, result);
                    test.runAfterDelay(37, () -> {
                        try {
                            test.assertValueEqual(result.get(), ResourceEscrow.Outcome.SUCCESS, "second direction settled");
                            test.assertTrue(p.getKnownMovement().y > .1, "different real upward pulse");
                            test.assertValueEqual(data(p).getInt("motion"), -1, "two distinct actual axes finish comparison");
                            test.assertTrue(fieldwork(p, "motion"), "two paid movements award the motion criterion");
                        } finally {
                            remove.run();
                        }
                        test.succeed();
                    });
                }));
            }));
        });
    }

    private static void resetVelocity(ServerPlayer p) {
        p.setKnownMovement(Vec3.ZERO);
        p.setDeltaMovement(Vec3.ZERO);
    }

    private static void force(GameTestHelper t, ServerPlayer p, int axis,
            AtomicReference<ResourceEscrow.Outcome> result) {
        result.set(null);
        var circle = new MagicCircle(1, "lesson-motion", "Lesson motion", 1, 8, List.of(
                new PlacedSigil(new CircleCoordinate(0, 0), "VM_AXIS", List.of(CircleValue.number(axis))),
                new PlacedSigil(new CircleCoordinate(0, 1), "VM_FORCE", List.of(CircleValue.number(36))),
                new PlacedSigil(new CircleCoordinate(0, 2), "EXECUTE")));
        t.assertTrue(CircleAuthoringService.activateCircleAt(p, circle, true, p.getEyePosition(),
                CastingMethod.BARE, true, ItemStack.EMPTY, result::set), "paid self-force admitted");
    }

    private static void runFieldworkStep(Runnable cleanup, Runnable body) {
        try {
            body.run();
        } catch (RuntimeException | AssertionError failure) {
            cleanup.run();
            throw failure;
        }
    }

    private static void radiate(GameTestHelper test, ServerPlayer p, int heat, int light,
            AtomicReference<ResourceEscrow.Outcome> outcome) {
        outcome.set(null);
        var sigils = new ArrayList<PlacedSigil>();
        if (heat > 0) sigils.add(new PlacedSigil(new CircleCoordinate(0, sigils.size()), "VM_HEAT",
                List.of(new CircleValue.NumberValue(Integer.toString(heat)))));
        sigils.add(new PlacedSigil(new CircleCoordinate(0, sigils.size()), "VM_RADIATE",
                List.of(new CircleValue.NumberValue(Integer.toString(light)))));
        sigils.add(new PlacedSigil(new CircleCoordinate(0, sigils.size()), "EXECUTE"));
        var design = new MagicCircle(1, "lesson_light", "Lesson light", 1, 8, sigils);
        test.assertTrue(CircleAuthoringService.activateCircleAt(p, design, true, p.getEyePosition(),
                CastingMethod.BARE, true, ItemStack.EMPTY, outcome::set), "radiation circle admitted");
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public void onlyAVisibleEligibleVillagerSharesAnOptionalClue(GameTestHelper test) {
        var player = player(test);
        var villager = test.spawn(EntityType.VILLAGER, new BlockPos(4, 2, 2));
        var wallLow = new BlockPos(3, 2, 2);
        var wallHigh = wallLow.above();
        try {
            villager.setNoAi(true);
            villager.setVillagerData(villager.getVillagerData().setProfession(VillagerProfession.FARMER));
            player.lookAt(EntityAnchorArgument.Anchor.EYES, villager.getBoundingBox().getCenter());
            ask(player);
            test.assertValueEqual(0, data(player).getInt("heard_clues"), "an unrelated profession did not teach");

            villager.setVillagerData(villager.getVillagerData().setProfession(VillagerProfession.LIBRARIAN));
            test.setBlock(wallLow, Blocks.STONE);
            test.setBlock(wallHigh, Blocks.STONE);
            ask(player);
            test.assertValueEqual(0, data(player).getInt("heard_clues"), "a wall blocks the conversation");

            test.setBlock(wallLow, Blocks.AIR);
            test.setBlock(wallHigh, Blocks.AIR);
            ask(player);
            test.assertValueEqual(1, data(player).getInt("heard_clues"), "visible librarian offered one early clue");
            test.assertFalse(data(player).getBoolean("enrolled"), "conversation does not enroll the player");
            test.assertValueEqual(0, data(player).getInt("heat"), "conversation does not finish any experiment");
            ask(player);
            test.assertValueEqual(1, data(player).getInt("heard_clues"), "same clue stored only once");
        } finally {
            test.setBlock(wallLow, Blocks.AIR);
            test.setBlock(wallHigh, Blocks.AIR);
            test.getLevel().getServer().getPlayerList().remove(player);
            villager.discard();
        }
        test.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 40, batch = "optional_library_shelf_claim_isolated")
    public void onlyLoadedVisiblePermittedShelvesOfferAnOptionalClue(GameTestHelper test) {
        var player = player(test);
        var world = test.getLevel();
        var claimData = SpellGroundTrial.get(world);
        var claimOwner = UUID.randomUUID();
        record Lane(BlockPos shelf, BlockPos wall, Vec3 feet, ClaimLedger.ClaimKey key,
                    net.minecraft.world.level.block.state.BlockState oldShelf,
                    net.minecraft.world.level.block.state.BlockState oldWall) { }
        Lane lane = null;
        try {
            test.assertFalse(player.hasPermissions(2), "ordinary learner cannot bypass the shelf claim");
            // Batches can share a chunk with a previously saved claim. Only
            // try bounded empty lanes in loaded space, never remove that claim.
            var nominal = test.absolutePos(new BlockPos(5, 3, 2));
            pickLane:
            for (var shelf : List.of(nominal, nominal.south(3), nominal.north(),
                    nominal.east(16), nominal.west(16), nominal.south(16), nominal.north(16))) {
                var key = MultiplayerLifecycleService.key(world, shelf);
                if (claimData.ledger().at(key).isPresent()) continue;
                var wall = shelf.west(2);
                var feet = Vec3.atBottomCenterOf(shelf.west(4).below());
                var eye = feet.add(0, player.getEyeHeight(), 0);
                var end = eye.add(Vec3.atCenterOf(shelf).subtract(eye).normalize().scale(5));
                var from = BlockPos.containing(eye);
                var to = BlockPos.containing(end);
                if (!world.getWorldBorder().isWithinBounds(from) || !world.getWorldBorder().isWithinBounds(to)
                        || world.isOutsideBuildHeight(BlockPos.containing(feet)) || world.isOutsideBuildHeight(to))
                    continue;
                for (int x = (Math.min(from.getX(), to.getX()) - 1) >> 4;
                        x <= (Math.max(from.getX(), to.getX()) + 1) >> 4; x++)
                    for (int z = (Math.min(from.getZ(), to.getZ()) - 1) >> 4;
                            z <= (Math.max(from.getZ(), to.getZ()) + 1) >> 4; z++)
                        if (world.getChunkSource().getChunkNow(x, z) == null) continue pickLane;
                var oldShelf = world.getBlockState(shelf);
                var oldWall = world.getBlockState(wall);
                if (!oldShelf.isAir() || !oldWall.isAir() || world.getBlockEntity(shelf) != null
                        || world.getBlockEntity(wall) != null
                        || !vectorregnum.neoforge.multiplayer.SpellSecurityPolicy.canModifyBlock(player, shelf, oldShelf)
                        || !vectorregnum.neoforge.multiplayer.SpellSecurityPolicy.canModifyBlock(player, wall, oldWall)
                        || !world.noCollision(player, player.getDimensions(player.getPose()).makeBoundingBox(feet)))
                    continue;
                var open = world.clip(new net.minecraft.world.level.ClipContext(eye, end,
                        net.minecraft.world.level.ClipContext.Block.COLLIDER,
                        net.minecraft.world.level.ClipContext.Fluid.NONE, player));
                if (open.getType() != net.minecraft.world.phys.HitResult.Type.MISS) continue;
                lane = new Lane(shelf, wall, feet, key, oldShelf, oldWall);
                break;
            }
            test.assertTrue(lane != null, "no loaded empty library lane with an unused claim near " + nominal);
            var shelf = lane.shelf();
            var wall = lane.wall();
            var key = lane.key();
            var feet = lane.feet();
            player.setPos(feet);
            player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(shelf));
            player.connection.teleport(feet.x, feet.y, feet.z, player.getYRot(), player.getXRot());
            player.setDeltaMovement(Vec3.ZERO);
            java.util.function.Predicate<BlockPos> firstHit = expected -> {
                var eye = player.getEyePosition();
                var hit = world.clip(new net.minecraft.world.level.ClipContext(eye,
                        eye.add(player.getViewVector(1F).scale(5)), net.minecraft.world.level.ClipContext.Block.COLLIDER,
                        net.minecraft.world.level.ClipContext.Fluid.NONE, player));
                return hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK && hit.getBlockPos().equals(expected);
            };

            test.assertTrue(world.setBlockAndUpdate(shelf, Blocks.CHISELED_BOOKSHELF.defaultBlockState())
                            && firstHit.test(shelf),
                    "actual loaded first-contact library cell contains the empty chiseled shelf");
            inspect(player);
            test.assertValueEqual(0, data(player).getInt("found_clues"), "empty chiseled shelf gives no clue");

            test.assertTrue(world.setBlockAndUpdate(shelf, Blocks.BOOKSHELF.defaultBlockState())
                            && world.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState())
                            && firstHit.test(wall),
                    "stone fixture really is the first physical collision ahead of the shelf");
            inspect(player);
            test.assertValueEqual(0, data(player).getInt("found_clues"), "stone blocks the library clue");
            test.assertTrue(world.setBlockAndUpdate(wall, lane.oldWall()) && firstHit.test(shelf),
                    "same physical ray exposes the library shelf once the blocker is gone");

            var beforeClaim = claimData.ledger();
            test.assertTrue(beforeClaim.at(key).isEmpty(), "chosen shelf chunk is genuinely unclaimed: " + key.stableId());
            var protectedShelf = beforeClaim.claim(key, claimOwner, "", ClaimLedger.Access.OWNER_ONLY);
            test.assertTrue(protectedShelf.accepted(), "fresh test shelf claim was refused: " + protectedShelf.message());
            test.assertTrue(claimData.replace(protectedShelf.ledger())
                            && claimData.ledger().at(key).filter(claim -> claim.owner().equals(claimOwner)).isPresent()
                            && !vectorregnum.neoforge.multiplayer.SpellSecurityPolicy.canModifyBlock(
                                player, shelf, world.getBlockState(shelf)),
                    "current newly claimed shelf actually denies this learner");
            inspect(player);
            test.assertValueEqual(0, data(player).getInt("found_clues"), "claimed library gives no unauthorized clue");
            var released = claimData.ledger().release(key, claimOwner, false);
            test.assertTrue(released.accepted() && claimData.replace(released.ledger())
                            && claimData.ledger().at(key).isEmpty()
                            && new java.util.HashSet<>(claimData.ledger().claims())
                                .equals(new java.util.HashSet<>(beforeClaim.claims())),
                    "restored visibility by releasing only our fixture claim, leaving all other entries unchanged");

            inspect(player);
            test.assertValueEqual(1, data(player).getInt("found_clues"), "ordinary library bookshelf gives one clue");
            test.assertFalse(data(player).getBoolean("enrolled"), "library clue does not enroll the player");
            test.assertValueEqual(0, data(player).getInt("heat"), "library clue gives no experiment credit");

            data(player).remove("found_clues");
            world.setBlockAndUpdate(shelf, Blocks.CHISELED_BOOKSHELF.defaultBlockState()
                    .setValue(ChiseledBookShelfBlock.SLOT_OCCUPIED_PROPERTIES.getFirst(), true));
            inspect(player);
            test.assertValueEqual(1, data(player).getInt("found_clues"), "occupied chiseled shelf also gives a clue");
        } finally {
            if (lane != null) {
                var current = claimData.ledger();
                if (current.at(lane.key()).filter(claim -> claim.owner().equals(claimOwner)).isPresent()) {
                    var release = current.release(lane.key(), claimOwner, false);
                    if (release.accepted()) claimData.replace(release.ledger());
                }
                world.setBlockAndUpdate(lane.wall(), lane.oldWall());
                world.setBlockAndUpdate(lane.shelf(), lane.oldShelf());
            }
            world.getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 65, batch = "private_teaching_consent_isolated")
    public void nearbyTeachingRequiresRecipientConsentAndStaysPrivate(GameTestHelper test) {
        var world = test.getLevel();
        record Actor(ServerPlayer player, EmbeddedChannel transport) { }
        record Lane(BlockPos wall, net.minecraft.world.level.block.state.BlockState original,
                    Vec3 teacherAt, Vec3 learnerAt, Vec3 guestAt) { }
        record Seen(String text, long tick, String phase, String path, String commandActor,
                    String recipient, boolean overlay, double rangeFromTeacher) { }
        class Scene {
            final List<Actor> actors = new ArrayList<>();
            final List<String> observed = new ArrayList<>();
            final List<Seen> bystanderObserved = new ArrayList<>();
            final String listenAck = "Listening for one nearby field clue for 30 seconds. "
                    + "Use /vectorregnum lesson listen stop to cancel.";
            String phase = "join/setup", commandPath = "outside command", commandActor = "<unavailable>";
            int backgroundLogged, ownListenAcks;
            ServerPlayer teacher, learner, bystander;
            Lane lane;
            boolean stonePlaced, closed;

            ServerPlayer join(List<String> messages, boolean watchBystander) {
                var id = UUID.randomUUID();
                var cookie = CommonListenerCookie.createInitial(
                        new GameProfile(id, "mentor" + id.toString().substring(0, 8)), false);
                var connection = new Connection(PacketFlow.SERVERBOUND);
                var transport = new EmbeddedChannel(connection);
                var actor = new ServerPlayer(world.getServer(), world, cookie.gameProfile(), cookie.clientInformation()) {
                    @Override public void sendSystemMessage(Component message, boolean overlay) {
                        if (watchBystander) {
                            var seen = new Seen(message.getString(), world.getGameTime(), phase, commandPath, commandActor,
                                    getGameProfile().getName(), overlay,
                                    teacher == null ? Double.NaN : teacher.distanceTo(this));
                            bystanderObserved.add(seen);
                            if ("outside command".equals(seen.path())) background(seen);
                        } else messages.add(message.getString());
                        super.sendSystemMessage(message, overlay);
                    }
                };
                actors.add(new Actor(actor, transport));
                world.getServer().getPlayerList().placeNewPlayer(connection, actor, cookie);
                actor.setGameMode(GameType.SURVIVAL);
                actor.setNoGravity(true);
                test.assertTrue(!actor.hasPermissions(2) && !actor.isCreative()
                                && world.getServer().getPlayerList().getPlayer(id) == actor,
                        "real connected nonoperator pupil");
                return actor;
            }

            Lane selectLane() {
                var nominal = test.absolutePos(new BlockPos(3, 3, 2));
                // Try the fixture first, then only already-loaded and empty
                // alternate lanes; never clear or load another test's area.
                for (var wall : List.of(nominal, nominal.south(2), nominal.east(16),
                        nominal.west(16), nominal.north(16), nominal.south(16))) {
                    var teacherAt = Vec3.atBottomCenterOf(wall.west(2).below());
                    var learnerAt = Vec3.atBottomCenterOf(wall.east().below());
                    var guestAt = learnerAt.add(0, 0, 3);
                    var eye = teacherAt.add(0, teacher.getEyeHeight(), 0);
                    var learnerCenter = learnerAt.add(0, learner.getBbHeight() / 2, 0);
                    var end = eye.add(learnerCenter.subtract(eye).normalize().scale(5));
                    if (!loaded(eye, end, guestAt)) continue;
                    var wallState = world.getBlockState(wall);
                    if (!wallState.isAir() || world.getBlockEntity(wall) != null
                            || !permitted(teacher, wall) || !permitted(teacher, BlockPos.containing(teacherAt))
                            || !permitted(teacher, BlockPos.containing(learnerAt))
                            || !permitted(learner, BlockPos.containing(learnerAt))
                            || !permitted(bystander, BlockPos.containing(guestAt))
                            || !world.noCollision(teacher, teacher.getDimensions(teacher.getPose()).makeBoundingBox(teacherAt))
                            || !world.noCollision(learner, learner.getDimensions(learner.getPose()).makeBoundingBox(learnerAt))
                            || !world.noCollision(bystander, bystander.getDimensions(bystander.getPose()).makeBoundingBox(guestAt))
                            || clip(eye, end).getType() != net.minecraft.world.phys.HitResult.Type.MISS) continue;
                    return new Lane(wall, wallState, teacherAt, learnerAt, guestAt);
                }
                throw new IllegalStateException("no loaded, permitted, empty teaching lane near " + nominal);
            }

            boolean loaded(Vec3 start, Vec3 end, Vec3 guest) {
                var a = BlockPos.containing(start);
                var b = BlockPos.containing(end);
                var g = BlockPos.containing(guest);
                for (var p : List.of(a, b, g)) {
                    if (world.isOutsideBuildHeight(p) || !world.getWorldBorder().isWithinBounds(p)) return false;
                }
                for (int x = (Math.min(Math.min(a.getX(), b.getX()), g.getX()) - 1) >> 4;
                        x <= (Math.max(Math.max(a.getX(), b.getX()), g.getX()) + 1) >> 4; x++) {
                    for (int z = (Math.min(Math.min(a.getZ(), b.getZ()), g.getZ()) - 1) >> 4;
                            z <= (Math.max(Math.max(a.getZ(), b.getZ()), g.getZ()) + 1) >> 4; z++) {
                        if (world.getChunkSource().getChunkNow(x, z) == null) return false;
                    }
                }
                return true;
            }

            boolean permitted(ServerPlayer actor, BlockPos pos) {
                return vectorregnum.neoforge.multiplayer.SpellSecurityPolicy.canModifyBlock(
                        actor, pos, world.getBlockState(pos));
            }

            net.minecraft.world.phys.BlockHitResult clip(Vec3 eye, Vec3 end) {
                return world.clip(new net.minecraft.world.level.ClipContext(eye, end,
                        net.minecraft.world.level.ClipContext.Block.COLLIDER,
                        net.minecraft.world.level.ClipContext.Fluid.NONE, teacher));
            }

            void pin(ServerPlayer actor, Vec3 feet, Vec3 goal) {
                actor.moveTo(feet.x, feet.y, feet.z, 0, 0);
                actor.lookAt(EntityAnchorArgument.Anchor.EYES, goal);
                actor.connection.teleport(feet.x, feet.y, feet.z, actor.getYRot(), actor.getXRot());
                actor.setDeltaMovement(Vec3.ZERO);
                actor.setKnownMovement(Vec3.ZERO);
            }

            void position() {
                pin(learner, lane.learnerAt(), lane.teacherAt());
                pin(bystander, lane.guestAt(), lane.teacherAt());
                pin(teacher, lane.teacherAt(), learner.getBoundingBox().getCenter());
            }

            void assertRay(boolean blocked) {
                var eye = teacher.getEyePosition();
                var end = eye.add(teacher.getViewVector(1F).scale(5));
                test.assertTrue(loaded(eye, end, bystander.position()), "loaded full 5-block teaching ray and fringe");
                var hit = clip(eye, end);
                var stop = hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS ? end : hit.getLocation();
                test.assertTrue(learner.getBoundingBox().clip(eye, end).isPresent()
                                && bystander.getBoundingBox().clip(eye, end).isEmpty(),
                        "true head direction selects the intended learner, never the consenting bystander");
                if (blocked) {
                    test.assertTrue(hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK
                                    && hit.getBlockPos().equals(lane.wall())
                                    && learner.getBoundingBox().clip(eye, stop).isEmpty(),
                            "our actual stone is the first blocker ahead of the recipient");
                } else {
                    test.assertTrue(hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS
                                    && learner.getBoundingBox().clip(eye, stop).isPresent()
                                    && permitted(teacher, learner.blockPosition()) && permitted(learner, learner.blockPosition()),
                            "current loaded surface permits both participants at the physically selected recipient");
                }
            }

            void background(Seen seen) {
                // A system-text component has no attributable sender on this path.
                // The command actor is recorded only while dispatch is on the stack.
                if (backgroundLogged++ < 16) {
                    vectorregnum.neoforge.VectorRegnumMod.LOGGER.warn(
                            "TEACHING_PRIVACY_BACKGROUND teacher={} learner={} bystander={} {}",
                            identity(teacher), identity(learner), seen.recipient(), diagnostic(seen));
                } else if (backgroundLogged == 17) {
                    vectorregnum.neoforge.VectorRegnumMod.LOGGER.warn(
                            "TEACHING_PRIVACY_BACKGROUND further messages retained in fixture; log bounded at 16");
                }
            }

            String identity(ServerPlayer actor) {
                return actor == null ? "<joining>" : actor.getGameProfile().getName();
            }

            String diagnostic(Seen seen) {
                String quoted = seen.text().replace("\r", "\\r").replace("\n", "\\n");
                if (quoted.length() > 320) quoted = quoted.substring(0, 320) + " [truncated]";
                return "tick=" + seen.tick() + " phase=" + seen.phase() + " path=" + seen.path()
                        + " commandActor=" + seen.commandActor() + " recipient=" + seen.recipient()
                        + " overlay=" + seen.overlay() + " rangeFromTeacher=" + seen.rangeFromTeacher()
                        + " text=" + quoted;
            }

            boolean isLessonText(Seen seen) {
                var text = seen.text();
                return text.contains("Fieldwork clue: ") || text.startsWith("Shared one fieldwork clue privately.")
                        || text.startsWith("No visible listener.") || text.startsWith("Start an optional field lesson")
                        || text.startsWith("Listening for one nearby field clue")
                        || text.startsWith("Not listening for player lesson clues.")
                        || text.startsWith("Teaching is busy.") || text.startsWith("Field lessons:")
                        || text.startsWith("To share this clue, ask a learner")
                        || text.startsWith("Library margin:") || text.startsWith("[Begin optional field lessons]")
                        || text.startsWith("Choose a completed lesson to copy as a clue for a friend.");
            }

            void assertNoBystanderLesson() {
                var leaks = bystanderObserved.stream().filter(this::isLessonText)
                        .filter(seen -> !(seen.text().equals(listenAck) && seen.overlay()
                                && seen.path().equals("dispatcher /lesson listen")
                                && seen.commandActor().equals(seen.recipient()))).toList();
                test.assertTrue(leaks.isEmpty() && ownListenAcks == 1,
                        "off-ray bystander got only its own expected listener acknowledgement; leaked="
                                + leaks.stream().limit(8).map(this::diagnostic).toList());
            }

            void show(String label, int expected) {
                phase = label;
                command(teacher, "show", expected);
            }

            void command(ServerPlayer actor, String subcommand, int expected) {
                int oldCount = bystanderObserved.size();
                commandPath = "dispatcher /lesson " + subcommand;
                commandActor = identity(actor);
                try {
                    var value = world.getServer().getCommands().getDispatcher().execute(
                            "vectorregnum lesson " + subcommand, actor.createCommandSourceStack().withPermission(0));
                    var delta = bystanderObserved.subList(oldCount, bystanderObserved.size());
                    if (actor == bystander && subcommand.equals("listen")) {
                        test.assertTrue(delta.size() == 1 && delta.getFirst().text().equals(listenAck)
                                        && delta.getFirst().overlay(),
                                "the off-ray bystander issued only its own listen acknowledgement: "
                                        + delta.stream().limit(8).map(this::diagnostic).toList());
                        ownListenAcks++;
                    } else {
                        // In particular every successful and unsuccessful SHOW must
                        // leave the raw bystander count unchanged, regardless of text.
                        test.assertTrue(delta.isEmpty(), "lesson command sent text to the bystander: "
                                + delta.stream().limit(8).map(this::diagnostic).toList());
                    }
                    test.assertValueEqual(value, expected, "actual nonoperator lesson " + subcommand + " (" + phase + ")");
                } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
                    throw new IllegalStateException("real lesson command unavailable: " + subcommand, e);
                } finally {
                    commandPath = "outside command";
                    commandActor = "<unavailable>";
                }
            }

            void assertOnePrivateClue() {
                test.assertValueEqual(observed.size(), 1, "one private fixed clue is delivered: " + observed);
                test.assertTrue(observed.getFirst().contains("solid plate")
                                && observed.getFirst().startsWith("Fieldwork clue: ")
                                && !observed.getFirst().contains(teacher.getGameProfile().getName()),
                        "fixed experimental instructions without sender identity");
                assertNoBystanderLesson();
                test.assertFalse(data(learner).getBoolean("enrolled"), "recipient wasn't enrolled");
                test.assertValueEqual(data(learner).getInt("heat"), 0, "recipient received no experiment credit");
            }

            void guard(Runnable action) {
                try { action.run(); }
                catch (RuntimeException | Error failure) { close(); throw failure; }
            }

            void close() {
                if (closed) return;
                closed = true;
                if (stonePlaced && world.getBlockState(lane.wall()).is(Blocks.STONE))
                    world.setBlockAndUpdate(lane.wall(), lane.original());
                for (var actor : actors) {
                    world.getServer().getPlayerList().remove(actor.player());
                    actor.transport().finishAndReleaseAll();
                }
            }
        }

        var f = new Scene();
        f.guard(() -> {
            f.teacher = f.join(new ArrayList<>(), false);
            f.learner = f.join(f.observed, false);
            f.bystander = f.join(new ArrayList<>(), true);
            f.lane = f.selectLane();
            f.position();
            f.assertRay(false);
            var learnerBefore = data(f.learner).copy();
            var guestBefore = data(f.bystander).copy();
            f.command(f.teacher, "begin", 1);
            f.command(f.bystander, "listen", 1);
            f.observed.clear();
            f.show("no learner consent", 0);
            test.assertTrue(f.observed.isEmpty(), "no unsolicited invitation or clue: " + f.observed);

            f.command(f.learner, "listen", 1);
            f.command(f.learner, "listen stop", 1);
            f.observed.clear();
            f.show("revoked consent", 0);
            test.assertTrue(f.observed.isEmpty(), "revoked consent sends no clue: " + f.observed);

            f.command(f.learner, "listen", 1);
            f.observed.clear();
            f.stonePlaced = world.setBlockAndUpdate(f.lane.wall(), Blocks.STONE.defaultBlockState());
            test.assertTrue(f.stonePlaced, "installed only the scoped temporary wall");
            f.assertRay(true);
            f.show("occluded consent", 0);
            test.assertTrue(f.observed.isEmpty(), "occluded aim sends no clue: " + f.observed);
            f.assertNoBystanderLesson();
            test.assertTrue(world.setBlockAndUpdate(f.lane.wall(), f.lane.original()), "restored just the wall cell");
            f.stonePlaced = false;
            f.assertRay(false);
            f.show("clear with intact consent", 1);
            f.assertOnePrivateClue();
            f.phase = "41 tick cooldown wait";

            // After the same teacher's cooldown expires, a denial is now
            // evidence of consumed consent, not merely a duplicate cooldown.
            test.runAfterDelay(41, () -> f.guard(() -> {
                f.position();
                f.assertRay(false);
                f.observed.clear();
                f.show("spent consent after cooldown", 0);
                test.assertTrue(f.observed.isEmpty(), "spent consent cannot receive another clue after cooldown: " + f.observed);

                f.command(f.learner, "listen", 1);
                f.observed.clear();
                f.show("clear with fresh consent", 1);
                f.assertOnePrivateClue();
                f.command(f.learner, "listen", 1);
                f.observed.clear();
                f.show("fresh consent immediately throttled", 0);
                test.assertTrue(f.observed.isEmpty(), "immediate re-armed consent cannot bypass throttling: " + f.observed);
                test.assertValueEqual(data(f.learner), learnerBefore, "private clues do not alter learner progress");
                test.assertValueEqual(data(f.bystander), guestBefore, "private clues do not alter bystander progress");
                f.assertNoBystanderLesson();
                f.close();
                test.succeed();
            }));
        });
    }

    @GameTest(template = "empty", batch = "verified_fieldwork_flow_isolated", timeoutTicks = 100)
    public void paidRoutesMustActuallyTransferHeatInTwoDirections(GameTestHelper test) {
        var p = player(test);
        var focus = new BlockPos(6, 3, 2);
        var outcome = new AtomicReference<ResourceEscrow.Outcome>();
        Runnable remove = () -> test.getLevel().getServer().getPlayerList().remove(p);
        test.setBlock(focus, Blocks.COPPER_BLOCK);
        test.setBlock(focus.north(), Blocks.COPPER_BLOCK);
        test.setBlock(focus.south(), Blocks.COPPER_BLOCK);
        lesson(p, "begin");
        runFieldworkStep(remove, () -> {
            transfer(test, p, 3, outcome);
            test.runAfterDelay(40, () -> runFieldworkStep(remove, () -> {
                test.assertValueEqual(outcome.get(), ResourceEscrow.Outcome.SUCCESS, "north route settled");
                test.assertTrue(temperature(test, focus.north()) > 256, "actual north transfer");
                test.assertFalse(fieldwork(p, "flow"), "one published route is not a comparison");
                transfer(test, p, 4, outcome);
                test.runAfterDelay(40, () -> {
                    try {
                        test.assertValueEqual(outcome.get(), ResourceEscrow.Outcome.SUCCESS, "south route settled");
                        test.assertTrue(temperature(test, focus.south()) > 256, "actual south transfer");
                        test.assertTrue(fieldwork(p, "flow"), "two paid observed directions award flow");
                        test.assertFalse(fieldwork(p, "heat"), "eventual flow did not double-count focus heating");
                    } finally {
                        remove.run();
                    }
                    test.succeed();
                });
            }));
        });
    }

    private static int temperature(GameTestHelper test, BlockPos local) {
        var level = test.getLevel();
        var position = test.absolutePos(local);
        return ThermalStorage.get(level).read(position, level.getBlockState(position), level.getGameTime()).heat();
    }

    private static void transfer(GameTestHelper test, ServerPlayer player, int direction,
            AtomicReference<ResourceEscrow.Outcome> outcome) {
        outcome.set(null);
        var circle = new MagicCircle(1, "lesson_flow", "Lesson flow", 1, 8, List.of(
                new PlacedSigil(new CircleCoordinate(0, 0), "VM_HEAT", List.of(CircleValue.number(120))),
                new PlacedSigil(new CircleCoordinate(0, 1), "VM_LINK", List.of(CircleValue.number(direction))),
                new PlacedSigil(new CircleCoordinate(0, 2), "VM_CONDUCT", List.of(CircleValue.number(128))),
                new PlacedSigil(new CircleCoordinate(0, 3), "EXECUTE")));
        test.assertTrue(CircleAuthoringService.activateCircleAt(player, circle, true, player.getEyePosition(),
                CastingMethod.BARE, true, ItemStack.EMPTY, outcome::set), "paid routing circle admitted");
    }

    @GameTest(template = "empty", batch = "fieldwork_report_isolated", timeoutTicks = 40)
    public void fieldworkReportRequiresCurrentMentorAndVerifiedComparisons(GameTestHelper test) {
        var player = player(test);
        var villager = test.spawn(EntityType.VILLAGER, new BlockPos(4, 2, 2));
        var wallLow = new BlockPos(3, 2, 2);
        var wallHigh = wallLow.above();
        var claimData = SpellGroundTrial.get(test.getLevel());
        var original = claimData.ledger();
        try {
            villager.setNoAi(true);
            villager.setVillagerData(villager.getVillagerData().setProfession(VillagerProfession.LIBRARIAN));
            player.lookAt(EntityAnchorArgument.Anchor.EYES, villager.getBoundingBox().getCenter());
            lesson(player, "begin");
            var originalItems = player.getInventory().save(new ListTag());
            double originalMana = ManaData.available(player);
            var lessons = data(player);
            var laws = List.of("heat", "flow", "light", "motion");
            for (String law : laws) lessons.putInt(law, -1);

            lesson(player, "report");
            test.assertFalse(awarded(player, "field_report", "completed"), "old counters alone never award hand-in");
            for (String law : laws) {
                test.assertFalse(fieldwork(player, law), "legacy " + law + " is not proof");
                test.assertValueEqual(lessons.getInt(law), -1, "preserve old lesson display");
            }

            // Seed only the output-backed save format for this command admission test.
            // The separately scheduled live casting cases above exercise real output credit.
            var verified = new CompoundTag();
            for (String law : laws) verified.putInt(law, -1);
            lessons.put("published_comparisons_v1", verified);
            villager.setVillagerData(villager.getVillagerData().setProfession(VillagerProfession.FARMER));
            lesson(player, "report");
            test.assertFalse(verified.getBoolean("reported_to_mentor"), "unrelated villager does not accept the report");

            villager.setVillagerData(villager.getVillagerData().setProfession(VillagerProfession.LIBRARIAN));
            test.setBlock(wallLow, Blocks.STONE);
            test.setBlock(wallHigh, Blocks.STONE);
            lesson(player, "report");
            test.assertFalse(verified.getBoolean("reported_to_mentor"), "occluded librarian does not accept the report");
            test.setBlock(wallLow, Blocks.AIR);
            test.setBlock(wallHigh, Blocks.AIR);

            var key = MultiplayerLifecycleService.key(test.getLevel(), villager.blockPosition());
            var protectedMentor = original.claim(key, UUID.randomUUID(), "", ClaimLedger.Access.OWNER_ONLY);
            test.assertTrue(claimData.replace(protectedMentor.ledger()), "mentor claim is protected");
            lesson(player, "report");
            test.assertFalse(verified.getBoolean("reported_to_mentor"), "claim prevents report");
            test.assertFalse(awarded(player, "field_report", "completed"), "denials do not award a report");
            claimData.replace(original);

            lesson(player, "report");
            for (String law : laws) test.assertTrue(fieldwork(player, law), "validated saved " + law + " reconciled");
            test.assertTrue(awarded(player, "field_report", "completed"), "visible permitted mentor accepted report");
            test.assertTrue(verified.getBoolean("reported_to_mentor"), "published proof preserves one report marker");
            var beforeRepeat = lessons.copy();
            lesson(player, "report");
            test.assertTrue(lessons.equals(beforeRepeat), "repeat does not mutate progress");
            test.assertTrue(originalItems.equals(player.getInventory().save(new ListTag())), "no journal or other item gifted");
            test.assertTrue(originalMana == ManaData.available(player), "no mana granted or charged");
        } finally {
            claimData.replace(original);
            test.setBlock(wallLow, Blocks.AIR);
            test.setBlock(wallHigh, Blocks.AIR);
            test.getLevel().getServer().getPlayerList().remove(player);
            villager.discard();
        }
        test.succeed();
    }

    private static boolean fieldwork(ServerPlayer player, String criterion) {
        return awarded(player, "fieldwork", criterion);
    }

    private static boolean awarded(ServerPlayer player, String id, String criterion) {
        var key = ResourceLocation.fromNamespaceAndPath("vector_regnum", "progression/" + id);
        var advancement = player.serverLevel().getServer().getAdvancements().get(key);
        if (advancement == null) throw new IllegalStateException("Missing tutorial advancement " + key);
        return player.getAdvancements().getOrStartProgress(advancement).getCriterion(criterion).isDone();
    }

    private static void lesson(ServerPlayer player, String action) {
        player.serverLevel().getServer().getCommands().performPrefixedCommand(player.createCommandSourceStack(),
                "vectorregnum lesson " + action);
    }

    private static void inspect(ServerPlayer player) {
        player.serverLevel().getServer().getCommands().performPrefixedCommand(player.createCommandSourceStack(),
                "vectorregnum lesson inspect");
    }

    private static void ask(ServerPlayer player) {
        player.serverLevel().getServer().getCommands().performPrefixedCommand(player.createCommandSourceStack(),
                "vectorregnum lesson ask");
    }

    private static net.minecraft.nbt.CompoundTag data(ServerPlayer player) {
        return player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG)
                .getCompound("vector_regnum.teaching_v1");
    }

    private static void heat(GameTestHelper test, ServerPlayer p, int amount,
            AtomicReference<ResourceEscrow.Outcome> outcome) {
        outcome.set(null);
        var circle = new MagicCircle(1, "lesson_heat", "Lesson heat", 1, 8, List.of(
                new PlacedSigil(new CircleCoordinate(0, 0), "VM_HEAT",
                        List.of(new CircleValue.NumberValue(Integer.toString(amount)))),
                new PlacedSigil(new CircleCoordinate(0, 1), "EXECUTE")));
        test.assertTrue(CircleAuthoringService.activateCircleAt(p, circle, true, p.getEyePosition(),
                CastingMethod.BARE, true, ItemStack.EMPTY, outcome::set), "heat circle admitted");
    }

    private static ServerPlayer player(GameTestHelper test) {
        return player(test, new ArrayList<>());
    }

    private static ServerPlayer player(GameTestHelper test, List<String> clues) {
        var world = test.getLevel();
        var id = UUID.randomUUID();
        var cookie = CommonListenerCookie.createInitial(
                new GameProfile(id, "lesson" + id.toString().substring(0, 8)), false);
        var player = new ServerPlayer(world.getServer(), world, cookie.gameProfile(), cookie.clientInformation()) {
            @Override public void sendSystemMessage(Component message, boolean overlay) {
                clues.add(message.getString());
                super.sendSystemMessage(message, overlay);
            }
        };
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        world.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        var start = test.absolutePos(new BlockPos(1, 2, 2));
        var plate = new BlockPos(6, 3, 2);
        test.setBlock(plate, Blocks.AMETHYST_BLOCK);
        player.moveTo(start.getX() + .5, start.getY(), start.getZ() + .5, -90, 0);
        player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(test.absolutePos(plate)));
        ManaData.setForTesting(player, 5000, 5000);
        return player;
    }
}
