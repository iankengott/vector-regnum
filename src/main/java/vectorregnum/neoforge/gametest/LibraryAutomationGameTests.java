package vectorregnum.neoforge.gametest;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.casting.CastQuote;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.circle.SpellArtifact;
import vectorregnum.neoforge.CastingResourceService;
import vectorregnum.neoforge.CircleAuthoringService;
import vectorregnum.neoforge.LibraryEditableCircles;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.NeoForgeVmService;
import vectorregnum.neoforge.OracleSignalBlock;
import vectorregnum.neoforge.SpellMediaContent;
import vectorregnum.neoforge.TemporarySpellContent;
import vectorregnum.neoforge.effect.PersistentEffectSavedData;
import vectorregnum.neoforge.effect.PersistentEffectService;
import vectorregnum.neoforge.multiplayer.ClaimLedger;
import vectorregnum.neoforge.multiplayer.SpellGroundTrial;
import vectorregnum.neoforge.multiplayer.MultiplayerLifecycleService;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;
import vectorregnum.neoforge.progression.ProgressionSpellLibrary;

@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class LibraryAutomationGameTests {
    private static final BlockPos PLAYER = new BlockPos(2, 2, 3);
    private static final BlockPos LENDER = new BlockPos(1, 2, 3);
    private static final int SHORT_TRIAL = 52;
    private static final int HARVEST_TRIAL = 155;
    private static final double START_MANA = 4_000;

    @GameTest(template = "empty", timeoutTicks = 180, batch = "library_sentry_survival")
    public void copiedSentryPulseHonorsHostileSelectionCapRangeAndClaims(GameTestHelper test) {
        var f = Fixture.borrow(test, "sentry_pulse");
        f.check(() -> {
            var passive = f.track(test.spawn(EntityType.PIG, PLAYER.north(2)));
            stationary(passive);
            var far = f.husk(PLAYER.east(14));
            var before = List.of(passive.getHealth(), far.getHealth());
            var missing = f.cast();
            test.runAfterDelay(SHORT_TRIAL, () -> f.check(() -> {
                f.settled(missing, 0);
                test.assertValueEqual(List.of(passive.getHealth(), far.getHealth()), before,
                        "passive and out-of-range hostile are not selected");

                var near = List.of(f.husk(PLAYER.east(2)), f.husk(PLAYER.east(3)),
                        f.husk(PLAYER.east(4)), f.husk(PLAYER.east(5)));
                var starting = near.stream().map(LivingEntity::getHealth).toList();
                near.forEach(target -> f.claim(target.blockPosition()));
                test.assertTrue(near.stream().noneMatch(target -> SpellSecurityPolicy.canAffectEntity(f.payer, target)),
                        "each in-range target is actually protected from the nonoperator borrower");
                var refused = f.cast();
                test.runAfterDelay(SHORT_TRIAL, () -> f.check(() -> {
                    f.settled(refused, 0);
                    test.assertValueEqual(near.stream().map(LivingEntity::getHealth).toList(), starting,
                            "protected targets took no damage and reservation refunded");
                    f.releaseClaims();
                    var paid = f.cast();
                    test.runAfterDelay(SHORT_TRIAL, () -> f.finish(() -> {
                        f.settled(paid, paid.quote.finalCost().mana());
                        for (int index = 0; index < near.size(); index++) {
                            float actual = near.get(index).getHealth();
                            test.assertTrue(Math.abs(actual - (starting.get(index) - (index < 3 ? 1 / vectorregnum.core.physics.Strike.HEALTH : 0))) < .0001,
                                    "the three nearest eligible hostiles share one Arcane strike: 6 mana, half of it past them");
                        }
                        test.assertValueEqual(List.of(passive.getHealth(), far.getHealth()), before,
                                "passive and out-of-range targets stayed untouched by the paid cast");
                    }));
                }));
            }));
        });
    }

    @GameTest(template = "empty", timeoutTicks = 335, batch = "library_harvest_survival")
    public void copiedHarvestCycleHarvestsMaturePermittedCropsAfterItsWait(GameTestHelper test) {
        var f = Fixture.borrow(test, "harvest_cycle");
        f.check(() -> {
            var ready = PLAYER.east(2);
            var young = PLAYER.north(2);
            var outside = PLAYER.east(7);
            f.openHarvestSightline();
            f.assertHarvestSeesNoBlock();
            setWheat(test, ready, 7);
            setWheat(test, young, 0);
            setWheat(test, outside, 7);
            var paid = f.cast();
            test.runAfterDelay(90, () -> f.check(() -> {
                f.assertHarvestSeesNoBlock();
                test.assertTrue(NeoForgeVmService.hasActiveSpell(f.payer.getUUID()), "the actual 100-tick VM wait has not elapsed");
                test.assertBlockPresent(Blocks.WHEAT, ready);
            }));
            test.runAfterDelay(HARVEST_TRIAL, () -> f.check(() -> {
                f.settled(paid, paid.quote.finalCost().mana());
                test.assertBlockPresent(Blocks.AIR, ready);
                test.assertBlockPresent(Blocks.WHEAT, young);
                test.assertBlockPresent(Blocks.WHEAT, outside);
                var drops = test.getLevel().getEntitiesOfClass(ItemEntity.class,
                        new AABB(test.absolutePos(ready)).inflate(1.25));
                test.assertTrue(drops.stream().anyMatch(drop -> drop.getItem().is(Items.WHEAT)),
                        "ordinary mature crop destruction produced a real wheat item");
                f.entities.addAll(drops);

                setWheat(test, ready, 7);
                f.claim(test.absolutePos(ready));
                test.assertTrue(!SpellSecurityPolicy.canModifyBlock(f.payer, test.absolutePos(ready), test.getBlockState(ready)),
                        "the same crop is outside the borrower's authority");
                var skipped = f.cast();
                test.runAfterDelay(HARVEST_TRIAL, () -> f.finish(() -> {
                    f.settled(skipped, skipped.quote.finalCost().mana());
                    test.assertBlockPresent(Blocks.WHEAT, ready);
                    test.assertTrue(test.getBlockState(ready).getValue(CropBlock.AGE) == 7,
                            "paid scan skips a protected mature crop without consuming it");
                }));
            }));
        });
    }

    @GameTest(template = "empty", timeoutTicks = 335, batch = "library_oracle_survival")
    public void copiedRedstoneOracleEmitsRealTemporaryPowerOnlyAtAnAuthorizedOutlet(GameTestHelper test) {
        var f = Fixture.borrow(test, "redstone_oracle");
        f.check(() -> {
            var outlets = Direction.Plane.HORIZONTAL.stream().map(PLAYER::relative).toList();
            outlets.forEach(pos -> {
                test.setBlock(pos, Blocks.AIR);
                test.setBlock(pos.below(), Blocks.STONE);
            });
            var far = f.husk(PLAYER.east(10));
            var absent = f.cast();
            test.runAfterDelay(SHORT_TRIAL, () -> f.check(() -> {
                f.settled(absent, absent.quote.finalCost().mana());
                f.assertEmptyOutlets(outlets);
                test.assertTrue(far.isAlive(), "the outside-range hostile was present but did not trigger a pulse");
                var near = f.husk(PLAYER.east(3));
                var screen = PLAYER.east(2).above();
                test.setBlock(screen, Blocks.STONE);
                test.assertTrue(!f.payer.hasLineOfSight(near), "the same in-range hostile is behind the screen");
                var hidden = f.cast();
                test.runAfterDelay(SHORT_TRIAL, () -> f.check(() -> {
                    f.settled(hidden, hidden.quote.finalCost().mana());
                    f.assertEmptyOutlets(outlets);
                    test.setBlock(screen, Blocks.AIR);
                    test.assertTrue(f.payer.hasLineOfSight(near), "removing only the screen reveals the hostile");
                    outlets.forEach(pos -> f.claim(test.absolutePos(pos)));
                    test.assertTrue(outlets.stream().noneMatch(pos -> SpellSecurityPolicy.canModifyBlock(f.payer,
                            test.absolutePos(pos), test.getBlockState(pos))), "all adjacent outlets are privately claimed");
                    var blocked = f.cast();
                    test.runAfterDelay(SHORT_TRIAL, () -> f.check(() -> {
                        f.settled(blocked, blocked.quote.finalCost().mana());
                        f.assertEmptyOutlets(outlets);
                        f.releaseClaims();
                        var valid = f.cast();
                        test.runAfterDelay(SHORT_TRIAL, () -> f.check(() -> {
                            f.settled(valid, valid.quote.finalCost().mana() + valid.quote.finalCost().upkeep());
                            var signals = outlets.stream().filter(pos ->
                                    test.getBlockState(pos).is(TemporarySpellContent.oracleSignal())).toList();
                            test.assertValueEqual(signals.size(), 1, "one real oracle signal was placed");
                            BlockPos signal = test.absolutePos(signals.getFirst());
                            var state = test.getLevel().getBlockState(signal);
                            test.assertValueEqual(state.getSignal(test.getLevel(), signal, Direction.UP), 15, "real weak power");
                            test.assertValueEqual(state.getDirectSignal(test.getLevel(), signal, Direction.UP), 15, "real direct power");
                            var leases = f.leases();
                            test.assertValueEqual(leases.size(), 1, "one finite paid oracle lease");
                            var lease = leases.getFirst();
                            test.assertValueEqual(lease.naturalDeadlineTick() - lease.startTick(),
                                    (long) OracleSignalBlock.LIFETIME_TICKS, "the real signal has its normal expiry");
                            test.runAfterDelay(OracleSignalBlock.LIFETIME_TICKS + 3, () -> f.finish(() ->
                                    f.assertEmptyOutlets(outlets)));
                        }));
                    }));
                }));
            }));
        });
    }

    private static void setWheat(GameTestHelper test, BlockPos pos, int age) {
        test.setBlock(pos.below(), Blocks.FARMLAND);
        test.setBlock(pos, Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE, age));
    }

    private static void stationary(LivingEntity target) {
        if (target instanceof net.minecraft.world.entity.Mob mob) mob.setNoAi(true);
        target.setNoGravity(true);
        target.setDeltaMovement(Vec3.ZERO);
    }

    private static ServerPlayer connect(GameTestHelper test, BlockPos start) {
        var world = test.getLevel();
        var id = UUID.randomUUID();
        var cookie = CommonListenerCookie.createInitial(
                new GameProfile(id, "library" + id.toString().substring(0, 7)), false);
        var p = new ServerPlayer(world.getServer(), world, cookie.gameProfile(), cookie.clientInformation());
        var link = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(link);
        world.getServer().getPlayerList().placeNewPlayer(link, p, cookie);
        p.setGameMode(GameType.SURVIVAL);
        p.setNoGravity(true);
        var feet = Vec3.atBottomCenterOf(test.absolutePos(start));
        p.connection.teleport(feet.x, feet.y, feet.z, -90, 0);
        return p;
    }

    private static void handOver(GameTestHelper test, ServerPlayer from, ServerPlayer to, ItemStack expected) {
        var item = from.getInventory().removeItem(from.getInventory().selected, 1);
        test.assertTrue(ItemStack.matches(item, expected), "the lender took the exact book from their own hand");
        var dropped = from.drop(item, false, true);
        test.assertTrue(dropped != null && dropped.isAlive() && ItemStack.matches(dropped.getItem(), expected),
                "a real physical spellbook was voluntarily tossed");
        if (dropped == null) return;
        try {
            // Follow the same ordinary toss/pickup fixture used by the tested
            // combat and utility library cases. Moving the entity to the player
            // removes travel variance; the inventory transfer is vanilla pickup.
            dropped.setTarget(to.getUUID());
            dropped.setNoPickUpDelay();
            dropped.setPos(to.getX(), to.getY(), to.getZ());
            dropped.playerTouch(to);
            test.assertTrue(dropped.isRemoved(), "vanilla pickup consumed the loaned item entity");
            test.assertValueEqual(from.getInventory().countItem(SpellMediaContent.spellBook()), 0, "the giver kept no copy");
            test.assertValueEqual(to.getInventory().countItem(SpellMediaContent.spellBook()), 1, "the receiver picked up exactly one book");
            for (int slot = 0; slot < 9; slot++) {
                var picked = to.getInventory().getItem(slot);
                if (ItemStack.matches(picked, expected)) {
                    to.getInventory().selected = slot;
                    return;
                }
            }
            test.fail("the physical pickup's exact original binding was not in the receiver's hotbar");
        } finally {
            if (!dropped.isRemoved()) dropped.discard();
        }
    }

    private record Paid(CastQuote quote, double before) {}

    private static final class Fixture {
        private final GameTestHelper test;
        private final ServerPlayer payer;
        private final ServerPlayer lender;
        private final List<Entity> entities = new ArrayList<>();
        private final List<ClaimLedger.ClaimKey> claims = new ArrayList<>();
        private final LinkedHashMap<BlockPos, BlockState> restoredSky = new LinkedHashMap<>();
        private boolean closed;

        private Fixture(GameTestHelper test, ServerPlayer payer, ServerPlayer lender) {
            this.test = test;
            this.payer = payer;
            this.lender = lender;
        }

        private void openHarvestSightline() {
            var world = test.getLevel();
            // An in-process client can retain a pending login teleport. Set
            // the actual server pitch and replace the pending packet together.
            payer.connection.teleport(payer.getX(), payer.getY(), payer.getZ(), 0, -90);
            payer.setYRot(0);
            payer.setXRot(-90);
            var origin = BlockPos.containing(payer.getEyePosition());
            test.assertTrue(world.getChunkSource().getChunkNow(origin.getX() >> 4, origin.getZ() >> 4) != null,
                    "temporary harvest sight column is already loaded");
            for (int y = 0; y <= 24; y++) {
                var pos = origin.above(y);
                var previous = world.getBlockState(pos);
                if (previous.isAir()) continue;
                test.assertTrue(!previous.hasBlockEntity(), "never remove a block entity to open the sightline: " + pos);
                restoredSky.put(pos, previous);
                world.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
        }

        private void assertHarvestSeesNoBlock() {
            var eye = payer.getEyePosition();
            var aim = payer.getViewVector(1);
            test.assertTrue(aim.y > .999, "harvest pitch points straight up: " + aim);
            var sky = test.getLevel().clip(new ClipContext(eye, eye.add(aim.scale(24)),
                    ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, payer));
            test.assertTrue(sky.getType() == HitResult.Type.MISS,
                    "self-centered cast has no ordinary block target along its actual aim: " + eye + " / " + aim + " / " + sky.getBlockPos());
        }

        private static Fixture borrow(GameTestHelper test, String id) {
            var payer = connect(test, PLAYER);
            var lender = connect(test, LENDER);
            var f = new Fixture(test, payer, lender);
            f.check(() -> {
                test.assertTrue(!payer.hasPermissions(2) && !payer.isCreative()
                        && !lender.hasPermissions(2) && !lender.isCreative(),
                        "the lender and copyist are ordinary online survival players");
                var original = LibraryEditableCircles.copy(ProgressionSpellLibrary.BY_ID.get(id));
                var artifact = SpellArtifact.book("lent_" + id, original);
                var stack = CircleAuthoringService.createArtifactStack(artifact);
                var intact = stack.copy();
                lender.setItemInHand(InteractionHand.MAIN_HAND, stack);
                ManaData.setForTesting(payer, 5_000, START_MANA);
                handOver(test, lender, payer, intact);
                test.assertTrue(CircleAuthoringService.copyHeldArtifact(payer), "copy held made an ordinary editable draft");
                var draft = CircleAuthoringService.session(payer).current();
                test.assertTrue(!draft.id().equals(original.id()), "borrower owns an independent draft identity");
                test.assertValueEqual(draft.sigils(), original.sigils(), "authored sigils and values survived the copy");
                test.assertValueEqual(CircleAuthoringService.readArtifact(payer.getMainHandItem()).orElseThrow(),
                        artifact, "copy did not alter the original physical book");
                handOver(test, payer, lender, intact);
                test.assertTrue(payer.getMainHandItem().isEmpty(), "the real cast uses the copied draft, not the returned book");
                f.balance(START_MANA, "borrowing and copying did not spend mana");
            });
            return f;
        }

        private Paid cast() {
            var quote = CircleAuthoringService.quote(payer, CastingMethod.BARE).orElseThrow();
            double before = ManaData.available(payer);
            try {
                int result = test.getLevel().getServer().getCommands().getDispatcher()
                        .execute("vectorregnum circle cast", payer.createCommandSourceStack());
                test.assertValueEqual(result, 1, "ordinary survival dispatcher admitted a quoted draft");
            } catch (CommandSyntaxException failure) {
                throw new IllegalStateException("ordinary circle cast could not dispatch", failure);
            }
            test.assertValueEqual(CastingResourceService.activeCount(payer.getUUID()), 1, "one actually funded reservation");
            balance(before - quote.finalCost().mana() - quote.finalCost().upkeep(), "exact quoted reserve");
            return new Paid(quote, before);
        }

        private void settled(Paid paid, double charged) {
            test.assertTrue(!NeoForgeVmService.hasActiveSpell(payer.getUUID()), "the actual authored VM settled");
            test.assertValueEqual(CastingResourceService.activeCount(payer.getUUID()), 0, "no active escrow remains");
            balance(paid.before - charged, "exact settled quote rather than a nominal library price");
        }

        private void balance(double expected, String reason) {
            double actual = ManaData.available(payer);
            test.assertTrue(Math.abs(actual - expected) < .000001, reason + ": expected " + expected + ", actual " + actual);
        }

        private Husk husk(BlockPos local) {
            var target = track(test.spawn(EntityType.HUSK, local));
            target.setBaby(false);
            stationary(target);
            return target;
        }

        private <T extends Entity> T track(T entity) {
            entities.add(entity);
            return entity;
        }

        private void claim(BlockPos absolute) {
            var key = MultiplayerLifecycleService.key(test.getLevel(), absolute);
            if (claims.contains(key)) return;
            var data = SpellGroundTrial.get(test.getLevel());
            var change = data.ledger().claim(key, lender.getUUID(), "", ClaimLedger.Access.OWNER_ONLY);
            test.assertTrue(change.accepted() && data.replace(change.ledger()), "fixture's separate owner made a private claim");
            claims.add(key);
        }

        private void releaseClaims() {
            var data = SpellGroundTrial.get(test.getLevel());
            for (var key : claims) data.replace(data.ledger().release(key, lender.getUUID(), false).ledger());
            claims.clear();
        }

        private List<vectorregnum.core.effect.PersistentEffectContract> leases() {
            return PersistentEffectSavedData.get(test.getLevel()).ledger().entries().values().stream()
                    .filter(effect -> effect.ownerId().equals(payer.getUUID())).toList();
        }

        private void assertEmptyOutlets(List<BlockPos> outlets) {
            outlets.forEach(pos -> test.assertBlockPresent(Blocks.AIR, pos));
            test.assertTrue(leases().isEmpty(), "no signal lease was created or left behind");
        }

        private void check(Runnable assertion) {
            try {
                assertion.run();
            } catch (RuntimeException | AssertionError failure) {
                close();
                throw failure;
            }
        }

        private void finish(Runnable assertion) {
            try {
                assertion.run();
            } finally {
                close();
            }
            test.succeed();
        }

        private void close() {
            if (closed) return;
            closed = true;
            releaseClaims();
            var world = test.getLevel();
            restoredSky.reversed().forEach((pos, state) ->
                    world.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE));
            var server = world.getServer();
            leases().forEach(effect -> PersistentEffectService.cancelCommitted(server, effect.effectId()));
            entities.forEach(Entity::discard);
            server.getPlayerList().remove(payer);
            server.getPlayerList().remove(lender);
        }
    }
}
