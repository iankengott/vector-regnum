package vectorregnum.neoforge.gametest;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CirclePersistence;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.core.circle.SpellArtifact;
import vectorregnum.core.physics.Energy;
import vectorregnum.neoforge.CircleAuthoringService;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.NeoForgeVmService;
import vectorregnum.neoforge.PlayerAttachmentContent;
import vectorregnum.neoforge.ThermalStorage;
import vectorregnum.neoforge.multiplayer.MultiplayerLifecycleService;
import vectorregnum.neoforge.multiplayer.PlayerDataMigration;
import vectorregnum.neoforge.progression.ProgressionData;

/** Exercises the player-facing retirement of research gates, not simply the legacy codec. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class SurvivalMigrationParityGameTests {
    private static final InteractionHand HAND = InteractionHand.MAIN_HAND;
    private static final double CAPACITY = 5_000;
    private static final int SOURCE_HEAT = 24;
    private static final int REVISED_HEAT = 48;
    private static final BlockPos FRESH_PLATE = new BlockPos(6, 3, 2);
    private static final BlockPos LEGACY_PLATE = new BlockPos(6, 3, 5);

    @GameTest(template = "empty", batch = "survival_migration_parity_isolated", timeoutTicks = 145)
    public void freshAndMigratedBorrowersPayForTheSameAdvancedDesignAndTheirOwnRevisions(GameTestHelper t) {
        var fresh = join(t);
        var migrated = join(t);
        Runnable cleanup = () -> {
            var players = t.getLevel().getServer().getPlayerList();
            players.remove(fresh);
            players.remove(migrated);
        };
        step(cleanup, () -> {
            t.assertTrue(ProgressionData.get(fresh).ids().isEmpty(), "new player has no retired research");
            t.assertValueEqual(0.0, ManaData.available(fresh), "new player starts without mana");
            // Whoever reached the old limit gets what their shards give now, like everybody else.
            ManaData.setForTesting(fresh, 3 * CAPACITY, 0);
            fresh.setData(PlayerAttachmentContent.MANA_AFFINITY, "ICE");
            fresh.setData(PlayerAttachmentContent.NATURAL_ELEMENT, "FIRE");
            loadLegacySave(t, migrated);
            t.assertValueEqual(ManaData.capacity(fresh), ManaData.capacity(migrated), "equal capacity");
            t.assertValueEqual(ManaData.available(fresh), ManaData.available(migrated), "equal starting mana");
            t.assertValueEqual(ManaData.channelAffinity(fresh), ManaData.channelAffinity(migrated), "equal affinity");
            t.assertValueEqual(ManaData.naturalElement(fresh), ManaData.naturalElement(migrated),
                    "equal natural element");

            aim(t, fresh, FRESH_PLATE);
            aim(t, migrated, LEGACY_PLATE);
            var design = new MagicCircle(1, "advanced-borrowed-heater", "Borrowed copper study", 1, 8, List.of(
                    number(0, "VM_BELOW", 400), number(1, "VM_HEAT", SOURCE_HEAT),
                    number(2, "VM_INSULATE", 200), new PlacedSigil(new CircleCoordinate(0, 3), "EXECUTE")));
            var bound = SpellArtifact.book("one-borrowed-spellbook", design);
            var book = CircleAuthoringService.createArtifactStack(bound);

            fresh.setItemInHand(HAND, book);
            var freshDraft = copyAndTestEmpty(t, fresh, FRESH_PLATE, bound, book);
            double freshBookPrepaid = fundAndUse(t, fresh, book);

            t.runAfterDelay(40, () -> step(cleanup, () -> {
                double freshBookCost = paid(t, fresh);
                var once = bound.recordSuccessfulActivation().artifact();
                t.assertValueEqual(once, CircleAuthoringService.readArtifact(book).orElseThrow(),
                        "only one paid activation was recorded; source design remained unchanged");
                t.assertValueEqual(Energy.AMBIENT + SOURCE_HEAT, heat(t, FRESH_PLATE), "original fresh output");
                t.assertValueEqual(Energy.AMBIENT, heat(t, LEGACY_PLATE), "no heating of other plate yet");

                t.assertTrue(fresh.getMainHandItem() == book, "the original stack is still held after casting");
                fresh.setItemInHand(HAND, ItemStack.EMPTY);
                migrated.setItemInHand(HAND, book);
                var migratedDraft = copyAndTestEmpty(t, migrated, LEGACY_PLATE, once, book);
                t.assertTrue(!freshDraft.id().equals(migratedDraft.id()), "each borrower has an independent draft");
                t.assertValueEqual(freshDraft.sigils(), migratedDraft.sigils(), "both made the same revision");
                double migratedBookPrepaid = fundAndUse(t, migrated, book);
                samePrice(t, freshBookPrepaid, migratedBookPrepaid, "equal original escrow");

                t.runAfterDelay(40, () -> step(cleanup, () -> {
                    samePrice(t, freshBookCost, paid(t, migrated), "equal original paid cost");
                    var twice = once.recordSuccessfulActivation().artifact();
                    t.assertValueEqual(twice, CircleAuthoringService.readArtifact(book).orElseThrow(),
                            "the same stack recorded two successes and preserved the bound source");
                    t.assertValueEqual(Energy.AMBIENT + SOURCE_HEAT, heat(t, LEGACY_PLATE), "identical original output");
                    t.assertTrue(migrated.getMainHandItem() == book, "still the same physical bound book");
                    migrated.setItemInHand(HAND, ItemStack.EMPTY);

                    fundRevision(t, fresh);
                    fundRevision(t, migrated);
                    samePrice(t, paid(t, fresh), paid(t, migrated), "equal revised escrow");
                    t.runAfterDelay(40, () -> {
                        try {
                            var expected = Energy.AMBIENT + SOURCE_HEAT + REVISED_HEAT;
                            t.assertValueEqual(expected, heat(t, FRESH_PLATE), "fresh revised output paid");
                            t.assertValueEqual(expected, heat(t, LEGACY_PLATE), "migrated revised output paid");
                            samePrice(t, paid(t, fresh), paid(t, migrated), "equal revised paid cost");
                            t.assertValueEqual(freshDraft, savedDraft(fresh), "fresh revision persisted independently");
                            t.assertValueEqual(migratedDraft, savedDraft(migrated), "migrated revision persisted independently");
                            t.assertValueEqual(twice, CircleAuthoringService.readArtifact(book).orElseThrow(),
                                    "neither revised cast edited or used the borrowed source");
                        } finally {
                            cleanup.run();
                        }
                        t.succeed();
                    });
                }));
            }));
        });
    }

    private static MagicCircle copyAndTestEmpty(GameTestHelper t, Borrower p, BlockPos target,
            SpellArtifact before, ItemStack book) {
        t.assertTrue(p.getMainHandItem() == book, "holding the single borrowed stack");
        t.assertTrue(CircleAuthoringService.copyHeldArtifact(p), "can copy a bound advanced book without mana");
        var copy = CircleAuthoringService.session(p).current();
        t.assertTrue(!copy.id().equals(before.circle().id()), "copy owns its identity");
        t.assertValueEqual(before.circle().sigils(), copy.sigils(), "advanced typed source copied exactly");
        t.assertTrue(CircleAuthoringService.parameterize(p, 0, 1, Integer.toString(REVISED_HEAT)),
                "can parameterize independent draft");
        t.assertFalse(CircleAuthoringService.compile(p).hasErrors(), "revised advanced draft is valid");
        t.assertTrue(CircleAuthoringService.quote(p, CastingMethod.BARE).orElseThrow().finalCost().mana() > 0,
                "valid revision still has a real cost");
        p.feedback.clear();
        rightClick(p);
        t.assertFalse(p.getCooldowns().isOnCooldown(book.getItem()), "unfunded book not admitted");
        t.assertFalse(CircleAuthoringService.cast(p), "valid revision also denied at zero mana");
        t.assertValueEqual(2L, p.feedback.stream()
                .filter(message -> message.contains("prepaid upkeep; only 0.00 μ is available")).count(),
                "both otherwise-valid casts report ordinary insufficient mana, not a retired gate");
        t.assertFalse(NeoForgeVmService.hasActiveSpell(p.getUUID()), "neither unfunded spell queued");
        t.assertValueEqual(0.0, ManaData.available(p), "copy, edit and denial do not spend or grant mana");
        t.assertValueEqual(Energy.AMBIENT, heat(t, target), "unfunded attempts made no heat");
        t.assertValueEqual(before, CircleAuthoringService.readArtifact(book).orElseThrow(),
                "copy, edit and failed use left source and counters untouched");
        return CircleAuthoringService.session(p).current();
    }

    private static double fundAndUse(GameTestHelper t, ServerPlayer p, ItemStack book) {
        ManaData.setForTesting(p, CAPACITY, CAPACITY);
        rightClick(p);
        t.assertTrue(p.getCooldowns().isOnCooldown(book.getItem()), "actual item use admitted the funded source");
        return paid(t, p);
    }

    private static void fundRevision(GameTestHelper t, ServerPlayer p) {
        ManaData.setForTesting(p, CAPACITY, CAPACITY);
        t.assertTrue(CircleAuthoringService.cast(p), "ordinary cast admitted the funded independent revision");
    }

    private static void loadLegacySave(GameTestHelper t, ServerPlayer p) {
        ManaData.setForTesting(p, CAPACITY, 0);
        p.setData(PlayerAttachmentContent.PLAYER_DATA_SCHEMA, 1);
        p.setData(PlayerAttachmentContent.MANA_AFFINITY, "FROST");
        p.setData(PlayerAttachmentContent.NATURAL_ELEMENT, "fire");
        var old = p.saveWithoutId(new CompoundTag());
        var attachments = old.getCompound(AttachmentHolder.ATTACHMENTS_NBT_KEY);
        var flags = new ListTag();
        flags.add(StringTag.valueOf("automation_weaving"));
        flags.add(StringTag.valueOf("retired_in_a_different_build"));
        attachments.put("vector_regnum:progression_unlocks", flags);
        old.put(AttachmentHolder.ATTACHMENTS_NBT_KEY, attachments);
        p.load(old);
        t.assertValueEqual(1, p.getData(PlayerAttachmentContent.PLAYER_DATA_SCHEMA), "actual old schema decoded");
        t.assertValueEqual("FROST", p.getData(PlayerAttachmentContent.MANA_AFFINITY), "old alias decoded");
        t.assertValueEqual(List.of("automation_weaving"), ProgressionData.get(p).ids(),
                "real legacy flags decoded without a synthetic grant");
        MultiplayerLifecycleService.onLogin(new PlayerEvent.PlayerLoggedInEvent(p));
        t.assertValueEqual(PlayerDataMigration.CURRENT_SCHEMA,
                p.getData(PlayerAttachmentContent.PLAYER_DATA_SCHEMA), "normal login migration applied");
        t.assertValueEqual("ICE", p.getData(PlayerAttachmentContent.MANA_AFFINITY), "login normalized old alias");
    }

    private static void rightClick(ServerPlayer p) {
        p.gameMode.useItem(p, p.serverLevel(), p.getMainHandItem(), HAND);
    }

    private static MagicCircle savedDraft(ServerPlayer p) {
        return CirclePersistence.decode(p.getData(PlayerAttachmentContent.AUTHORED_CIRCLE));
    }

    private static double paid(GameTestHelper t, ServerPlayer p) {
        double spent = CAPACITY - ManaData.available(p);
        t.assertTrue(spent > 0, "ordinary action debited positive mana");
        return spent;
    }

    private static void samePrice(GameTestHelper t, double a, double b, String label) {
        t.assertTrue(Math.abs(a - b) < 1.0e-6, label + ": " + a + " vs " + b);
    }

    private static int heat(GameTestHelper t, BlockPos local) {
        var world = t.getLevel();
        var pos = t.absolutePos(local);
        return ThermalStorage.get(world).read(pos, world.getBlockState(pos), world.getGameTime()).heat();
    }

    private static PlacedSigil number(int slot, String id, int value) {
        return new PlacedSigil(new CircleCoordinate(0, slot), id,
                List.of(new CircleValue.NumberValue(Integer.toString(value))));
    }

    private static Borrower join(GameTestHelper t) {
        var id = UUID.randomUUID();
        var cookie = CommonListenerCookie.createInitial(
                new GameProfile(id, "p31" + id.toString().substring(0, 8)), false);
        var level = t.getLevel();
        var p = new Borrower(t, cookie);
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, p, cookie);
        p.setGameMode(GameType.SURVIVAL);
        t.assertTrue(!p.isCreative() && !p.getAbilities().instabuild && !p.hasPermissions(2),
                "connected survival player has no creative or operator powers");
        return p;
    }

    private static final class Borrower extends ServerPlayer {
        private final List<String> feedback = new ArrayList<>();

        private Borrower(GameTestHelper t, CommonListenerCookie cookie) {
            super(t.getLevel().getServer(), t.getLevel(), cookie.gameProfile(), cookie.clientInformation());
        }

        @Override
        public void sendSystemMessage(Component message, boolean overlay) {
            feedback.add(message.getString());
            super.sendSystemMessage(message, overlay);
        }
    }

    private static void aim(GameTestHelper t, ServerPlayer p, BlockPos plate) {
        t.setBlock(plate, Blocks.COPPER_BLOCK);
        var start = Vec3.atBottomCenterOf(t.absolutePos(new BlockPos(1, 2, plate.getZ())));
        p.setNoGravity(true);
        p.moveTo(start.x, start.y, start.z, -90, 0);
        p.setDeltaMovement(Vec3.ZERO);
        p.setKnownMovement(Vec3.ZERO);
        p.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(t.absolutePos(plate)));
    }

    private static void step(Runnable cleanup, Runnable body) {
        try {
            body.run();
        } catch (RuntimeException | AssertionError failure) {
            cleanup.run();
            throw failure;
        }
    }
}
