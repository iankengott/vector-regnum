package vectorregnum.neoforge.gametest;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.CastResult;
import vectorregnum.core.Element;
import vectorregnum.core.Sigil;
import vectorregnum.core.balance.BalanceTuning;
import vectorregnum.core.casting.CastCost;
import vectorregnum.core.casting.CastQuote;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.casting.CastingPolicy;
import vectorregnum.core.casting.ReagentKind;
import vectorregnum.core.casting.ReagentLoadout;
import vectorregnum.neoforge.CastService;
import vectorregnum.neoforge.CastingResourceService;
import vectorregnum.neoforge.CircleAuthoringService;
import vectorregnum.neoforge.LibrarySpellService;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.NeoForgeVmService;
import vectorregnum.neoforge.multiplayer.PlayerDataMigration;
import vectorregnum.neoforge.progression.ManaAffinity;
import vectorregnum.neoforge.progression.ManaCrystalNodeBlock;
import vectorregnum.neoforge.progression.ProgressionContent;
import vectorregnum.neoforge.progression.ProgressionData;
import vectorregnum.neoforge.progression.ProgressionUnlock;

/** Real-server survival, policy, contention, admission, and clone coverage for priority 28. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class Priority28GameTests {
    private static final BlockPos SOURCE_POS = new BlockPos(2, 1, 2);
    private static final BlockPos TARGET_POS = SOURCE_POS.east(3).above();
    private static final List<Sigil> IMMEDIATE_AURA = List.of(
            new Sigil("ORIGIN_SELF"),
            new Sigil("SHAPE_AURA"),
            new Sigil("EXECUTE"));

    @GameTest(template = "empty", timeoutTicks = 90, batch = "priority28_survival")
    public void survivalZeroStartReachesFirstManaAndLibraryCast(GameTestHelper context) {
        ServerPlayer player = connectedSurvivalPlayer(context);
        context.setBlock(SOURCE_POS, ProgressionContent.manaCrystalNode().defaultBlockState());
        context.setBlock(TARGET_POS, Blocks.STONE.defaultBlockState());
        standAbove(context, player, SOURCE_POS);

        context.assertValueEqual(0.0, ManaData.capacity(player),
                "a fresh survival player must start with zero mana capacity");
        context.assertValueEqual(0.0, ManaData.available(player),
                "a fresh survival player must start with zero available mana");

        // The GameTest fixture supplies the shard directly. This deliberately does
        // not claim that the recipe manager crafted it.
        player.setItemInHand(InteractionHand.MAIN_HAND,
                new ItemStack(ProgressionContent.manaCrystalShard()));
        context.useBlock(SOURCE_POS, player);
        context.assertValueEqual((double) vectorregnum.neoforge.progression.ManaDrawRules.CAPACITY_PER_SHARD, ManaData.capacity(player),
                "one consumed capacity shard must add exactly its share of capacity");
        context.assertValueEqual(0.0, ManaData.available(player),
                "growing capacity must not mint available mana");
        context.assertTrue(player.getItemInHand(InteractionHand.MAIN_HAND).isEmpty(),
                "survival shard use must consume the supplied shard");
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        context.useBlock(SOURCE_POS, player);
        context.assertValueEqual(100.0, ManaData.available(player),
                "a nearby full source charge must fill the new 100-mana capacity");
        context.assertValueEqual(7, context.getBlockState(SOURCE_POS)
                        .getValue(ManaCrystalNodeBlock.CHARGE),
                "the first accepted draw must consume exactly one source charge");
        context.assertValueEqual(context.absolutePos(SOURCE_POS), ManaData.attunedSource(player),
                "the first accepted draw must persist the exact source attachment");
        context.assertTrue(ProgressionData.get(player).ids().isEmpty(),
                "capacity and draw must not award research");
        player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES,
                Vec3.atCenterOf(context.absolutePos(TARGET_POS)));
        context.assertTrue(LibrarySpellService.cast(player, "vector_step"),
                "the first unresearched library cast must be admitted through vm2");
        context.runAfterDelay(50, () -> {
            context.assertTrue(!NeoForgeVmService.hasActiveSpell(player.getUUID()),
                    "the first library cast must settle its server reservation");
            context.assertTrue(ManaData.available(player) < 100.0
                            && ManaData.available(player) > 0.0,
                    "the accepted first cast must spend a finite positive mana amount");
            cleanup(context, player);
        });
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "priority28_multiplayer")
    public void twoPlayersContendForOneSourceWithoutAttachmentOrCircleLeak(
            GameTestHelper context) {
        ServerPlayer first = connectedSurvivalPlayer(context);
        ServerPlayer second = connectedSurvivalPlayer(context);
        context.setBlock(SOURCE_POS, ProgressionContent.manaCrystalNode().defaultBlockState()
                .setValue(ManaCrystalNodeBlock.CHARGE, 1));
        standAbove(context, first, SOURCE_POS);
        standAbove(context, second, SOURCE_POS);

        growCapacityFromFixture(context, first);
        growCapacityFromFixture(context, second);
        first.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        second.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);

        context.useBlock(SOURCE_POS, first);
        context.useBlock(SOURCE_POS, second);
        context.assertValueEqual(0, context.getBlockState(SOURCE_POS)
                        .getValue(ManaCrystalNodeBlock.CHARGE),
                "one finite source charge must be consumed once");
        context.assertValueEqual(100.0, ManaData.available(first),
                "the first accepted contender must receive the complete charge");
        context.assertValueEqual(0.0, ManaData.available(second),
                "the losing contender must receive no mana from an empty source");
        context.assertValueEqual(context.absolutePos(SOURCE_POS), ManaData.attunedSource(first),
                "only the accepted contender may receive an attuned source");
        context.assertTrue(ManaData.attunedSource(second) == null,
                "the rejected contender must not receive an attuned source");
        context.assertTrue(ProgressionData.get(first).ids().isEmpty(),
                "drawing does not create research");
        context.assertTrue(!ProgressionData.get(second).has(ProgressionUnlock.MANA_STORAGE),
                "a rejected draw must not leak progression to the other player");

        CircleAuthoringService.newCircle(first, "priority28-first");
        CircleAuthoringService.newCircle(second, "priority28-second");
        context.assertTrue(CircleAuthoringService.place(first, 0, 0, "ORIGIN_SELF"),
                "the first player's circle edit should be accepted");
        context.assertTrue(CircleAuthoringService.place(second, 0, 0, "ELEMENT_FIRE"),
                "the second player's circle edit should be accepted");
        context.assertValueEqual("priority28-first",
                CircleAuthoringService.session(first).current().id(),
                "the first circle ID must remain in its own attachment");
        context.assertValueEqual("priority28-second",
                CircleAuthoringService.session(second).current().id(),
                "the second circle ID must remain in its own attachment");
        context.assertValueEqual("ORIGIN_SELF",
                CircleAuthoringService.session(first).current().sigils().getFirst().type(),
                "the first player's sigil edit must not be replaced");
        context.assertValueEqual("ELEMENT_FIRE",
                CircleAuthoringService.session(second).current().sigils().getFirst().type(),
                "the second player's sigil edit must not be replaced");
        cleanup(context, first, second);
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "priority28_policy")
    public void liveCastingPolicyMatchesCanonicalDefaultsAndKeepsEveryFloor(
            GameTestHelper context) {
        ServerPlayer player = connectedSurvivalPlayer(context);
        CastingPolicy live = CastingResourceService.policy();
        BalanceTuning canonical = BalanceTuning.canonical();

        context.assertValueEqual(canonical, vectorregnum.neoforge.CastingConfig.tuning(),
                "the live server config must expose the loader-neutral canonical defaults");
        context.assertValueEqual(canonical.floors(), live.floors(),
                "live casting floors must match the canonical floors");
        context.assertValueEqual(canonical.discountCaps(), live.discountCaps(),
                "live discount caps must match the canonical caps");
        context.assertValueEqual(canonical.maxUnitsPerKind(), live.maxUnitsPerKind(),
                "live per-kind reagent cap must match the canonical cap");
        context.assertValueEqual(canonical.maxTotalUnits(), live.maxTotalUnits(),
                "live aggregate reagent cap must match the canonical cap");
        context.assertValueEqual(canonical.maxOfferingUnits(), live.maxOfferingUnits(),
                "live offering cap must match the canonical cap");
        context.assertValueEqual(5.0, live.discountPerUnit(ReagentKind.MANA).mana(),
                "one mana reagent must contribute five mana discount");
        context.assertValueEqual(4.0,
                live.discountPerUnit(ReagentKind.CASTING_TIME).castingTime(),
                "one casting-time reagent must contribute four ticks");
        context.assertValueEqual(1.0, live.discountPerUnit(ReagentKind.UPKEEP).upkeep(),
                "one upkeep reagent must contribute one upkeep unit");
        context.assertValueEqual(0.15,
                live.discountPerUnit(ReagentKind.INSTABILITY).instability(),
                "one instability reagent must contribute 0.15 instability");

        CastCost baseline = CastingResourceService.baseline(CastingMethod.BARE,
                0.0, 0, 0.0, 0.0);
        context.assertTrue(baseline.atLeast(live.floors()),
                "the live baseline adapter must apply every configured floor");
        CastQuote exactFloorQuote = CastingResourceService.quote(player, CastingMethod.BARE,
                live.floors(), false);
        context.assertValueEqual(live.floors(), exactFloorQuote.finalCost(),
                "a live quote at the floor must remain exactly at the floor");

        for (ReagentKind kind : ReagentKind.values()) {
            double applied = Math.min(live.discountCaps().value(kind),
                    live.discountPerUnit(kind).value(kind) * live.maxUnitsPerKind());
            CastCost floorBaseline = withComponent(live.floors(), kind,
                    live.floors().value(kind) + applied);
            ReagentLoadout loadout = ReagentLoadout.of(kind, live.maxUnitsPerKind(), live);
            CastQuote quote = live.quote(CastingMethod.BARE, floorBaseline, loadout);
            context.assertValueEqual(live.floors().value(kind), quote.finalCost().value(kind),
                    kind.stableId() + " reagent discounts must stop at its live floor");
            context.assertTrue(quote.finalCost().atLeast(live.floors()),
                    kind.stableId() + " quote must not reduce another dimension below its floor");
        }
        cleanup(context, player);
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "priority28_abuse")
    public void immediateCastBurstRejectsWithoutManaOrReagentLoss(GameTestHelper context) {
        ServerPlayer player = connectedSurvivalPlayer(context);
        ManaData.setForTesting(player, 1_000.0, 1_000.0);

        for (int attempt = 0; attempt < vectorregnum.neoforge.multiplayer.CastAbuseGuard
                .MAX_STARTS_PER_WINDOW; attempt++) {
            CastResult result = CastService.cast(player, IMMEDIATE_AURA, false);
            context.assertValueEqual(CastResult.Status.SUCCESS, result.status(),
                    "the bounded immediate-cast window should accept its first twelve entries");
        }

        player.getInventory().placeItemBackInInventory(new ItemStack(Items.AMETHYST_SHARD));
        context.assertTrue(CastingResourceService.stage(player, ReagentKind.MANA, 1),
                "the rejection fixture should have one staged mana reagent");
        double beforeMana = ManaData.available(player);
        ReagentLoadout beforeLoadout = CastingResourceService.staged(player);

        CastResult rejected = CastService.cast(player, IMMEDIATE_AURA, true);
        context.assertTrue(rejected instanceof CastResult.EngineFailure,
                "the thirteenth immediate cast must be rejected before resource admission");
        context.assertValueEqual("RATE_LIMITED", ((CastResult.EngineFailure) rejected).code(),
                "the immediate burst rejection must expose the rate-limit reason");
        context.assertValueEqual(beforeMana, ManaData.available(player),
                "a rate-limited cast must not spend mana");
        context.assertValueEqual(beforeLoadout, CastingResourceService.staged(player),
                "a rate-limited cast must not consume staged reagents");
        context.assertValueEqual(0, CastingResourceService.activeCount(player.getUUID()),
                "a rate-limited cast must not leave an escrow reservation");
        cleanup(context, player);
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "priority28_lifecycle")
    public void lifecycleRefundAndDeathMigrationClearTransientState(GameTestHelper context) {
        ServerPlayer original = connectedSurvivalPlayer(context);
        ManaData.setForTesting(original, 100.0, 100.0);
        Element natural = ManaData.naturalElement(original);

        context.assertTrue(NeoForgeVmService.startAuthored(original,
                        NeoForgeVmService.impulseProgram(original.getStringUUID(),
                                new vectorregnum.core.vm2.Vector3(0.1, 0.0, 0.0), 40, 1),
                        true, "Priority 28 death clone", ignored -> { }),
                "a delayed cast must be queued before the death clone event");
        double charged = ManaData.available(original);
        context.assertTrue(charged < 100.0,
                "the queued cast must reserve a positive amount before cloning");
        context.assertValueEqual(1, CastingResourceService.activeCount(original.getUUID()),
                "the queued cast must have one live escrow before cloning");
        ManaData.lockChannel(original, 200L);

        context.assertValueEqual(CastingResourceService.refundOwner(original,
                        vectorregnum.core.casting.ResourceEscrow.Outcome.OWNER_LIFECYCLE), 1,
                "the live lifecycle player must receive one exact queued-cast refund");
        NeoForgeVmService.cancelOwner(original.getUUID(), "priority28 death migration fixture");
        ManaData.migrateAndSanitize(original, true, PlayerDataMigration.CURRENT_SCHEMA);

        context.assertValueEqual(ManaData.capacity(original), 100.0,
                "death migration must preserve capacity progression");
        context.assertValueEqual(ManaData.available(original), 100.0,
                "lifecycle settlement must restore the exact queued-cast commitment");
        context.assertValueEqual(ManaData.naturalElement(original), natural,
                "death migration must preserve permanent natural identity");
        context.assertTrue(!ManaData.isChannelLocked(original),
                "death migration must clear the transient channel lock");
        context.assertValueEqual(CastingResourceService.activeCount(original.getUUID()), 0,
                "lifecycle refund must close the original cast escrow immediately");
        cleanup(context, original);
    }

    private static CastCost withComponent(CastCost source, ReagentKind kind, double value) {
        return switch (kind) {
            case MANA -> new CastCost(value, source.castingTime(), source.upkeep(), source.instability());
            case CASTING_TIME -> new CastCost(source.mana(), value, source.upkeep(), source.instability());
            case UPKEEP -> new CastCost(source.mana(), source.castingTime(), value, source.instability());
            case INSTABILITY -> new CastCost(source.mana(), source.castingTime(), source.upkeep(), value);
        };
    }

    private static void growCapacityFromFixture(GameTestHelper context, ServerPlayer player) {
        player.setItemInHand(InteractionHand.MAIN_HAND,
                new ItemStack(ProgressionContent.manaCrystalShard()));
        context.useBlock(SOURCE_POS, player);
        context.assertValueEqual((double) vectorregnum.neoforge.progression.ManaDrawRules.CAPACITY_PER_SHARD, ManaData.capacity(player),
                "each contention participant must receive one fixture capacity shard");
    }

    private static void standAbove(GameTestHelper context, ServerPlayer player, BlockPos position) {
        BlockPos absolute = context.absolutePos(position);
        player.moveTo(absolute.getX() + 0.5, absolute.getY() + 1.0,
                absolute.getZ() + 0.5, 0.0F, 0.0F);
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "priority28_crowding")
    public void crowdedAreaRejectsBeforeFilteringOrResourceEscrow(GameTestHelper context) {
        ServerPlayer player = connectedSurvivalPlayer(context);
        standAbove(context, player, SOURCE_POS);
        ManaData.setForTesting(player, 1_000.0, 1_000.0);
        player.getInventory().placeItemBackInInventory(new ItemStack(Items.AMETHYST_SHARD));
        context.assertTrue(CastingResourceService.stage(player, ReagentKind.MANA, 1),
                "crowding fixture must stage a reagent");
        ReagentLoadout loadout = CastingResourceService.staged(player);
        var entities = new java.util.ArrayList<net.minecraft.world.entity.Entity>();
        try {
            var hostile = new net.minecraft.world.entity.monster.Zombie(
                    net.minecraft.world.entity.EntityType.ZOMBIE, context.getLevel());
            hostile.moveTo(player.getX() + 1.0, player.getY(), player.getZ(), 0, 0);
            hostile.setNoAi(true);
            context.assertTrue(context.getLevel().addFreshEntity(hostile), "hostile target added");
            entities.add(hostile);
            // Non-hostile items must count toward query work before the hostile filter.
            for (int i = 0; i < 270; i++) {
                var item = new net.minecraft.world.entity.item.ItemEntity(context.getLevel(),
                        player.getX(), player.getY(), player.getZ(), new ItemStack(Items.STONE));
                context.assertTrue(context.getLevel().addFreshEntity(item), "crowding entity added");
                entities.add(item);
            }
            context.assertTrue(!LibrarySpellService.cast(player, "storm_arc"),
                    "a crowded query must reject cleanly rather than escape as an exception");
            context.assertValueEqual(1_000.0, ManaData.available(player),
                    "crowded query rejection must not spend mana");
            context.assertValueEqual(loadout, CastingResourceService.staged(player),
                    "crowded query rejection must preserve reagents");
            context.assertValueEqual(0, CastingResourceService.activeCount(player.getUUID()),
                    "crowded query rejection must not reserve escrow");
        } finally {
            entities.forEach(net.minecraft.world.entity.Entity::discard);
        }
        cleanup(context, player);
    }

    private static ServerPlayer connectedSurvivalPlayer(GameTestHelper context) {
        ServerPlayer player = context.makeMockServerPlayerInLevel();
        player.getAbilities().instabuild = false;
        player.setGameMode(GameType.SURVIVAL);
        return player;
    }

    private static void cleanup(GameTestHelper context, ServerPlayer... players) {
        for (ServerPlayer player : players) {
            CastingResourceService.refundOwner(player, vectorregnum.core.casting.ResourceEscrow.Outcome.OWNER_LIFECYCLE);
            NeoForgeVmService.cancelOwner(player.getUUID(), "priority28 GameTest cleanup");
            if (!player.isRemoved()) {
                player.remove(net.minecraft.world.entity.Entity.RemovalReason.DISCARDED);
            }
            if (context.getLevel().getServer().getPlayerList().getPlayer(player.getUUID()) != null) {
                context.getLevel().getServer().getPlayerList().remove(player);
            }
        }
        context.succeed();
    }
}
