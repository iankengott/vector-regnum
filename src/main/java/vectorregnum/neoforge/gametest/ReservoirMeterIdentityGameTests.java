package vectorregnum.neoforge.gametest;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.VectorRegnumContent;
import vectorregnum.neoforge.multiplayer.ClaimLedger;
import vectorregnum.neoforge.multiplayer.SpellGroundTrial;
import vectorregnum.neoforge.multiplayer.MultiplayerLifecycleService;
import vectorregnum.neoforge.progression.ManaReservoirBlockEntity;
import vectorregnum.neoforge.progression.ProgressionContent;

/** Exercise the real on-item use path, without touching production sample caches. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class ReservoirMeterIdentityGameTests {
    private static final BlockPos RESERVOIR = new BlockPos(3, 2, 3);
    private static final BlockPos SCREEN = RESERVOIR.west();
    private static final String KEY = "message.vector_regnum.mana_meter.";
    private static final InteractionHand HAND = InteractionHand.MAIN_HAND;

    @GameTest(template = "empty", timeoutTicks = 85, batch = "reservoir_meter_identity_isolated")
    public void realMeterClearsReservoirHistoryAfterReplacementDenialAndChangeOfHolder(GameTestHelper test) {
        var fixture = new Fixture(test);
        fixture.guard(() -> {
            var original = install(test, 80);
            fixture.baseline(fixture.author, original, 80);
            var originalState = test.getBlockState(RESERVOIR);

            test.runAfterDelay(12, () -> fixture.guard(() -> {
                test.setBlock(RESERVOIR, Blocks.AIR);
                var replacement = install(test, 110);
                test.assertTrue(original != replacement && test.getBlockState(RESERVOIR) == originalState,
                        "same reservoir state and coordinate now have a different live physical identity");
                fixture.baseline(fixture.author, replacement, 110);

                test.runAfterDelay(12, () -> fixture.guard(() -> {
                    var lower = test.getBlockState(SCREEN);
                    var upper = test.getBlockState(SCREEN.above());
                    try {
                        test.setBlock(SCREEN, Blocks.STONE);
                        test.setBlock(SCREEN.above(), Blocks.STONE);
                        setStored(test, replacement, 120);
                        fixture.denySneaking(replacement, 120);
                    } finally {
                        test.setBlock(SCREEN, lower);
                        test.setBlock(SCREEN.above(), upper);
                    }
                    fixture.baseline(fixture.author, replacement, 120);

                    test.runAfterDelay(12, () -> fixture.guard(() -> {
                        var changed = fixture.claims.ledger().claim(fixture.key, fixture.reader.player.getUUID(), "",
                                ClaimLedger.Access.OWNER_ONLY);
                        test.assertTrue(changed.accepted() && fixture.claims.replace(changed.ledger()),
                                "the other ordinary player owns the exclusive claim");
                        fixture.claimed = true;
                        setStored(test, replacement, 130);
                        fixture.denySneaking(replacement, 130);
                        fixture.releaseClaim();
                        fixture.baseline(fixture.author, replacement, 130);

                        test.runAfterDelay(12, () -> {
                            try {
                                var stack = fixture.author.player.getItemInHand(HAND);
                                test.assertTrue(stack == fixture.meter, "same tested physical meter instance is still held");
                                fixture.author.player.setItemInHand(HAND, ItemStack.EMPTY);
                                fixture.reader.player.setItemInHand(HAND, stack);
                                test.assertTrue(fixture.reader.player.getItemInHand(HAND) == fixture.meter,
                                        "transfer changed holder without copying or replacing the meter");
                                setStored(test, replacement, 145);
                                fixture.baseline(fixture.reader, replacement, 145);
                                test.assertTrue(ItemStack.matches(fixture.reader.player.getItemInHand(HAND), fixture.originalMeter),
                                        "neither rate nor ownership history is written to the meter");
                            } finally {
                                fixture.close();
                            }
                            test.succeed();
                        });
                    }));
                }));
            }));
        });
    }

    private static ManaReservoirBlockEntity install(GameTestHelper test, int stored) {
        test.setBlock(RESERVOIR, ProgressionContent.crystalVial());
        ManaReservoirBlockEntity cell = test.getBlockEntity(RESERVOIR);
        setStored(test, cell, stored);
        return cell;
    }

    private static void setStored(GameTestHelper test, ManaReservoirBlockEntity cell, int stored) {
        var data = new CompoundTag();
        data.putInt("stored_mana", stored);
        data.putString("affinity", "arcane");
        cell.loadWithComponents(data, test.getLevel().registryAccess());
        test.assertValueEqual(cell.stored(), stored, "fixture sets the same physical cell's storage without meter use");
    }

    private static Observer connect(GameTestHelper test, Direction side) {
        var world = test.getLevel();
        var id = UUID.randomUUID();
        var cookie = CommonListenerCookie.createInitial(
                new GameProfile(id, "cellmeter" + id.toString().substring(0, 7)), false);
        List<Component> overlay = new ArrayList<>();
        var player = new ServerPlayer(world.getServer(), world, cookie.gameProfile(), cookie.clientInformation()) {
            @Override public void sendSystemMessage(Component component, boolean actionBar) {
                if (actionBar) overlay.add(component);
                super.sendSystemMessage(component, actionBar);
            }
        };
        var link = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(link);
        world.getServer().getPlayerList().placeNewPlayer(link, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        player.setNoGravity(true);
        var feet = Vec3.atBottomCenterOf(test.absolutePos(RESERVOIR.relative(side, 2)));
        player.moveTo(feet.x, feet.y, feet.z, 0, 0);
        player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(test.absolutePos(RESERVOIR)));
        player.connection.teleport(feet.x, feet.y, feet.z, player.getYRot(), player.getXRot());
        player.setKnownMovement(Vec3.ZERO);
        player.setDeltaMovement(Vec3.ZERO);
        test.assertTrue(!player.isCreative() && !player.hasPermissions(2), "genuine connected nonoperator");
        overlay.clear();
        return new Observer(player, overlay, side);
    }

    private record Observer(ServerPlayer player, List<Component> feedback, Direction side) {
        InteractionResult use(GameTestHelper test) {
            BlockPos pos = test.absolutePos(RESERVOIR);
            Vec3 center = Vec3.atCenterOf(pos);
            player.lookAt(EntityAnchorArgument.Anchor.EYES, center);
            Vec3 face = center.add(Vec3.atLowerCornerOf(side.getNormal()).scale(.5));
            return player.gameMode.useItemOn(player, test.getLevel(), player.getItemInHand(HAND), HAND,
                    new BlockHitResult(face, side, pos, false));
        }

        void expect(GameTestHelper test, String suffix, Object... args) {
            test.assertValueEqual(feedback.size(), 1, "meter sends one message to the actual holder only");
            if (!(feedback.getFirst().getContents() instanceof TranslatableContents message))
                throw new IllegalStateException("meter feedback is not a localizable component");
            test.assertValueEqual(message.getKey(), KEY + suffix, "first/restored reading must not leak a prior delta or rate");
            test.assertValueEqual(List.of(message.getArgs()), List.of(args), "only the allowed fields are exposed");
        }
    }

    private static final class Fixture {
        final GameTestHelper test;
        final Observer author, reader;
        final ItemStack meter = new ItemStack(VectorRegnumContent.MANA_METER.get());
        final ItemStack originalMeter = meter.copy();
        final SpellGroundTrial claims;
        final ClaimLedger.ClaimKey key;
        boolean claimed, closed;

        Fixture(GameTestHelper test) {
            this.test = test;
            author = connect(test, Direction.WEST);
            reader = connect(test, Direction.NORTH);
            claims = SpellGroundTrial.get(test.getLevel());
            key = MultiplayerLifecycleService.key(test.getLevel(), test.absolutePos(RESERVOIR));
            author.player.setItemInHand(HAND, meter);
            ManaData.setForTesting(author.player, 200, 25);
            ManaData.setForTesting(reader.player, 300, 45);
        }

        void baseline(Observer observer, ManaReservoirBlockEntity reservoir, int expected) {
            clearFeedback();
            test.assertTrue(observer.use(test).consumesAction(), "ordinary right click reads the open reservoir");
            observer.expect(test, "reservoir", expected, reservoir.capacity());
            test.assertTrue((observer == author ? reader : author).feedback.isEmpty(),
                    "the other player sees no baseline or transfer history");
            unchanged(reservoir, expected);
        }

        void denySneaking(ManaReservoirBlockEntity reservoir, int expected) {
            clearFeedback();
            author.player.setShiftKeyDown(true);
            try {
                test.assertValueEqual(author.use(test), InteractionResult.FAIL, "denied sneaking meter use cannot fall through to draw");
                author.expect(test, "denied");
                test.assertTrue(reader.feedback.isEmpty(), "the denial doesn't broadcast another player's read");
                unchanged(reservoir, expected);
            } finally {
                author.player.setShiftKeyDown(false);
            }
        }

        void unchanged(ManaReservoirBlockEntity reservoir, int stored) {
            test.assertValueEqual(reservoir.stored(), stored, "neither successful nor denied readings consume stored mana");
            test.assertValueEqual(ManaData.available(author.player), 25.0, "the former/current holder gained or spent nothing");
            test.assertValueEqual(ManaData.available(reader.player), 45.0, "a reading does not credit the other player");
        }

        void clearFeedback() {
            author.feedback.clear();
            reader.feedback.clear();
        }

        void releaseClaim() {
            if (!claimed) return;
            claims.replace(claims.ledger().release(key, reader.player.getUUID(), false).ledger());
            claimed = false;
        }

        void guard(Runnable checks) {
            try {
                checks.run();
            } catch (RuntimeException | AssertionError failure) {
                close();
                throw failure;
            }
        }

        void close() {
            if (closed) return;
            closed = true;
            releaseClaim();
            var players = test.getLevel().getServer().getPlayerList();
            players.remove(author.player);
            players.remove(reader.player);
        }
    }
}
