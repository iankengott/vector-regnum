package vectorregnum.neoforge.gametest;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.ticks.LevelChunkTicks;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.neoforge.AfterCast;
import vectorregnum.neoforge.ThermalStorage;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.core.circle.SpellArtifact;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.casting.ReagentKind;
import vectorregnum.core.casting.ResourceEscrow;
import vectorregnum.neoforge.CastingResourceService;
import vectorregnum.neoforge.CircleAuthoringService;
import vectorregnum.neoforge.LibrarySpellService;
import vectorregnum.neoforge.MageLightBlock;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.OracleSignalBlock;
import vectorregnum.neoforge.SpellMediaContent;
import vectorregnum.neoforge.SpellTabletBlockEntity;
import vectorregnum.neoforge.TemporarySpellContent;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;
import vectorregnum.neoforge.progression.ManaAffinity;
import vectorregnum.neoforge.progression.ManaCrystalNodeBlock;
import vectorregnum.neoforge.progression.ManaCrystalNodeBlockEntity;
import vectorregnum.neoforge.progression.ManaDrawRules;
import vectorregnum.neoforge.progression.ManaSourceGrowthRules;
import vectorregnum.neoforge.progression.ProgressionContent;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Production NeoForge GameTests for server-authoritative integration boundaries.
 *
 * <p>The reload scenarios below exercise Minecraft's actual NBT codecs and tick
 * scheduler serialization. A complete process stop/start remains an external server
 * integration test because vanilla GameTest deliberately cannot reboot its host.</p>
 */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class VectorRegnumGameTests {
    private static final BlockPos CRYSTAL_POS = new BlockPos(2, 1, 2);
    private static final BlockPos TABLET_SUPPORT_POS = new BlockPos(2, 1, 2);
    private static final BlockPos TABLET_POS = TABLET_SUPPORT_POS.above();

    @GameTest(template = "empty")
    public void crystalNodeCanBePlaced(GameTestHelper context) {
        context.setBlock(CRYSTAL_POS, ProgressionContent.manaCrystalNode().defaultBlockState());
        context.assertBlockPresent(ProgressionContent.manaCrystalNode(), CRYSTAL_POS);
        context.assertBlockProperty(CRYSTAL_POS, ManaCrystalNodeBlock.AFFINITY, ManaAffinity.ARCANE);
        context.assertBlockProperty(CRYSTAL_POS, ManaCrystalNodeBlock.CHARGE, 8);
        context.succeed();
    }

    @GameTest(template = "empty")
    public void naturalSourceAdvancesOnlyWhenSupported(GameTestHelper context) {
        var natural = ManaSourceGrowthRules.SourceState.youngNatural();
        var blocked = ManaSourceGrowthRules.advance(natural,
                new ManaSourceGrowthRules.Environment(true, false, 0),
                ManaSourceGrowthRules.TICKS_PER_DAY * 7L);
        context.assertValueEqual(natural, blocked, "unsupported geology must not advance");
        var advanced = ManaSourceGrowthRules.advance(natural,
                new ManaSourceGrowthRules.Environment(true, true, 0),
                ManaSourceGrowthRules.TICKS_PER_DAY * 3L);
        context.assertTrue(advanced.growthStage() > 0,
                "supported natural source should mature over three days");
        context.succeed();
    }

    @GameTest(template = "empty")
    public void commandsUseRealParserAndKeepPlayersIsolated(GameTestHelper context) {
        ServerPlayer first = connectedCreativePlayer(context);
        ServerPlayer second = connectedCreativePlayer(context);

        execute(context, first, "vectorregnum mana attune fire", 1);
        execute(context, second, "vectorregnum mana attune ice", 1);
        execute(context, first, "vectorregnum circle new multiplayer-alpha", 1);
        execute(context, second, "vectorregnum circle new multiplayer-beta", 1);
        execute(context, first, "vectorregnum circle place 0 0 VM_PUSH_SELF", 1);
        var firstNatural = ManaData.naturalElement(first);
        var secondNatural = ManaData.naturalElement(second);

        context.assertValueEqual(ManaAffinity.FIRE, ManaData.channelAffinity(first),
                "the first command source should retain its own affinity");
        context.assertValueEqual(ManaAffinity.ICE, ManaData.channelAffinity(second),
                "the second command source should retain its own affinity");
        context.assertValueEqual(firstNatural, ManaData.naturalElement(first),
                "the first player's natural identity should be stable");
        context.assertValueEqual(secondNatural, ManaData.naturalElement(second),
                "the second player's natural identity should be stable");
        context.assertValueEqual("multiplayer-alpha", CircleAuthoringService.session(first).current().id(),
                "the first command source should edit only its own attachment/session");
        context.assertValueEqual("multiplayer-beta", CircleAuthoringService.session(second).current().id(),
                "the second command source should edit only its own attachment/session");
        context.assertValueEqual(1, CircleAuthoringService.session(first).current().sigils().size(),
                "the first player's edit should be retained");
        context.assertTrue(CircleAuthoringService.session(second).current().sigils().isEmpty(),
                "the first player's edit must not leak to the second player");
        completeAfterCleanup(context, first, second);
    }

    @GameTest(template = "empty")
    public void playerAttachmentsSurviveMinecraftNbtRoundTrip(GameTestHelper context) {
        ServerPlayer original = connectedCreativePlayer(context);
        ManaData.setForTesting(original, 600.0, 425.0);
        ManaData.setChannelAffinity(original, ManaAffinity.VOID);
        ManaData.recordAttunedSource(original, context.absolutePos(CRYSTAL_POS));
        ManaData.lockChannel(original, 77L);
        execute(context, original, "vectorregnum circle new persisted-circle", 1);
        execute(context, original, "vectorregnum circle place 0 0 VM_PUSH_SELF", 1);
        original.getInventory().placeItemBackInInventory(new ItemStack(Items.SUGAR, 2));
        context.assertTrue(CastingResourceService.stage(original, ReagentKind.CASTING_TIME, 2),
                "reagent fixture should stage before player NBT save");

        CompoundTag saved = original.saveWithoutId(new CompoundTag());
        ServerPlayer reloaded = detachedPlayer(context);
        reloaded.load(saved.copy());

        context.assertValueEqual(600.0, ManaData.capacity(reloaded),
                "capacity attachment should decode from player NBT");
        context.assertValueEqual(425.0, ManaData.available(reloaded),
                "mana attachment should decode from player NBT");
        context.assertValueEqual(ManaAffinity.VOID, ManaData.channelAffinity(reloaded),
                "affinity attachment should decode from player NBT");
        context.assertValueEqual(ManaData.naturalElement(original), ManaData.naturalElement(reloaded),
                "natural element attachment should decode from player NBT");
        context.assertValueEqual(ManaData.attunedSource(original), ManaData.attunedSource(reloaded),
                "source position attachment should decode from player NBT");
        context.assertValueEqual(ManaData.attunedDimension(original), ManaData.attunedDimension(reloaded),
                "source dimension attachment should decode from player NBT");
        context.assertValueEqual(ManaData.remainingLockTicks(original), ManaData.remainingLockTicks(reloaded),
                "channel lock attachment should decode from player NBT");
        context.assertValueEqual("persisted-circle", CircleAuthoringService.session(reloaded).current().id(),
                "authored-circle attachment should decode before a session is materialized");
        context.assertValueEqual(1, CircleAuthoringService.session(reloaded).current().sigils().size(),
                "authored-circle contents should survive player NBT");
        context.assertValueEqual(2,
                CastingResourceService.staged(reloaded).units(ReagentKind.CASTING_TIME),
                "checksummed staged reagents should survive player NBT");
        CastingResourceService.clearStaged(original);
        completeAfterCleanup(context, original);
    }

    @GameTest(template = "empty")
    public void spellMediaSurviveItemStackCodecRoundTrips(GameTestHelper context) {
        MagicCircle circle = artifactCircle();
        List<SpellArtifact> artifacts = List.of(
                SpellArtifact.scroll("gametest-scroll", circle),
                SpellArtifact.book("gametest-book", circle),
                SpellArtifact.engraving("gametest-engraving", circle),
                SpellArtifact.tablet("gametest-tablet", circle));

        for (SpellArtifact artifact : artifacts) {
            ItemStack stack = CircleAuthoringService.createArtifactStack(artifact);
            Tag encoded = stack.save(context.getLevel().registryAccess());
            ItemStack decoded = ItemStack.parse(
                    context.getLevel().registryAccess(), encoded).orElse(ItemStack.EMPTY);
            context.assertTrue(!decoded.isEmpty(), artifact.medium() + " should decode as an item stack");
            context.assertTrue(ItemStack.matches(stack, decoded),
                    artifact.medium() + " item and data components should round-trip exactly");
            context.assertValueEqual(Optional.of(artifact), CircleAuthoringService.readArtifact(decoded),
                    artifact.medium() + " checksum payload should remain valid after item decoding");
        }
        context.succeed();
    }

    @GameTest(template = "empty")
    public void tabletPlacementAndBlockEntityNbtRoundTripPreserveAnchor(GameTestHelper context) {
        ServerPlayer player = connectedCreativePlayer(context);
        ManaData.setForTesting(player, 1_000.0, 1_000.0);
        context.setBlock(TABLET_SUPPORT_POS, Blocks.STONE);
        ItemStack tabletStack = CircleAuthoringService.createArtifactStack(
                SpellArtifact.tablet("placed-tablet", artifactCircle()));
        player.setItemInHand(InteractionHand.MAIN_HAND, tabletStack);
        context.placeAt(player, tabletStack, TABLET_SUPPORT_POS, Direction.UP);
        context.assertBlockPresent(SpellMediaContent.carvedTablet(), TABLET_POS);

        SpellTabletBlockEntity placed = context.getBlockEntity(TABLET_POS);
        var registries = context.getLevel().registryAccess();
        CompoundTag beforeInstall = placed.saveWithFullMetadata(registries);
        SpellTabletBlockEntity recreated = new SpellTabletBlockEntity(
                context.absolutePos(TABLET_POS), SpellMediaContent.carvedTablet().defaultBlockState());
        recreated.loadWithComponents(beforeInstall.copy(), registries);
        context.assertValueEqual(beforeInstall, recreated.saveWithFullMetadata(registries),
                "tablet payload should survive block-entity reconstruction");

        context.getLevel().setBlockEntity(recreated);
        var besideTablet = net.minecraft.world.phys.Vec3.atBottomCenterOf(context.absolutePos(TABLET_POS.west()));
        player.moveTo(besideTablet.x, besideTablet.y, besideTablet.z, -90, 0);
        recreated.activate(player);
        CompoundTag installed = recreated.saveWithFullMetadata(registries);
        String payload = installed.getString("vector_regnum_artifact");
        SpellArtifact decoded = vectorregnum.core.circle.SpellArtifactPersistence.decode(payload);
        context.assertValueEqual(SpellArtifact.State.INSTALLED, decoded.state(),
                "first use should persist the installed lifecycle state");
        BlockPos absoluteTablet = context.absolutePos(TABLET_POS);
        context.assertValueEqual(new SpellArtifact.WorldAnchor(
                        context.getLevel().dimension().location().toString(),
                        absoluteTablet.getX(), absoluteTablet.getY(), absoluteTablet.getZ()),
                decoded.installedAt().orElseThrow(),
                "tablet anchor should be the verified placed dimension and position");

        SpellTabletBlockEntity reloaded = new SpellTabletBlockEntity(
                absoluteTablet, SpellMediaContent.carvedTablet().defaultBlockState());
        reloaded.loadWithComponents(installed.copy(), registries);
        context.assertValueEqual(installed, reloaded.saveWithFullMetadata(registries),
                "installed tablet lifecycle and anchor should survive another NBT round-trip");
        completeAfterCleanup(context, player);
    }

    @GameTest(template = "empty")
    public void crystalInteractionsAreFiniteAndPlayerScoped(GameTestHelper context) {
        ServerPlayer consumer = connectedCreativePlayer(context);
        ServerPlayer observer = connectedCreativePlayer(context);
        context.setBlock(CRYSTAL_POS, ProgressionContent.manaCrystalNode().defaultBlockState());
        consumer.moveTo(context.absolutePos(CRYSTAL_POS).east(), 90.0F, 0.0F);

        consumer.setItemInHand(InteractionHand.MAIN_HAND,
                new ItemStack(ProgressionContent.manaCrystalShard()));
        context.useBlock(CRYSTAL_POS, consumer);
        context.assertValueEqual((double) ManaDrawRules.CAPACITY_PER_SHARD, ManaData.capacity(consumer),
                "a shard interaction should grow only the acting player's capacity");
        context.assertValueEqual(0.0, ManaData.capacity(observer),
                "another player's capacity attachment must remain unchanged");

        consumer.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BLAZE_POWDER));
        context.useBlock(CRYSTAL_POS, consumer);
        context.assertBlockProperty(CRYSTAL_POS, ManaCrystalNodeBlock.AFFINITY, ManaAffinity.ARCANE);
        context.setBlock(CRYSTAL_POS, context.getBlockState(CRYSTAL_POS).setValue(ManaCrystalNodeBlock.CHARGE, 0));
        context.useBlock(CRYSTAL_POS, consumer);
        context.assertBlockProperty(CRYSTAL_POS, ManaCrystalNodeBlock.AFFINITY, ManaAffinity.FIRE);
        context.setBlock(CRYSTAL_POS, context.getBlockState(CRYSTAL_POS).setValue(ManaCrystalNodeBlock.CHARGE, 8));
        ManaData.setChannelAffinity(consumer, ManaAffinity.FIRE);
        ManaData.setForTesting(consumer, 500.0, 0.0);
        consumer.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        consumer.moveTo(context.absolutePos(CRYSTAL_POS).east(), 90.0F, 0.0F);
        context.useBlock(CRYSTAL_POS, consumer);

        context.assertTrue(ManaData.available(consumer) > 0.0,
                "a compatible nearby player should receive finite mana");
        context.assertValueEqual(0.0, ManaData.available(observer),
                "crystal draw must not credit a non-acting player");
        context.assertBlockProperty(CRYSTAL_POS, ManaCrystalNodeBlock.CHARGE, 7);
        context.assertValueEqual(context.absolutePos(CRYSTAL_POS), ManaData.attunedSource(consumer),
                "successful draw should attach the exact source position");
        completeAfterCleanup(context, consumer, observer);
    }

    @GameTest(template = "empty")
    public void insufficientRemoteSourceDrawIsAtomic(GameTestHelper context) {
        ServerPlayer player = connectedCreativePlayer(context);
        BlockState source = ProgressionContent.manaCrystalNode().defaultBlockState()
                .setValue(ManaCrystalNodeBlock.CHARGE, 1)
                .setValue(ManaCrystalNodeBlock.AFFINITY, ManaAffinity.ARCANE);
        context.setBlock(CRYSTAL_POS, source);
        ManaData.setForTesting(player, 500.0, 0.0);
        ManaData.setChannelAffinity(player, ManaAffinity.ARCANE);
        ManaData.recordAttunedSource(player, context.absolutePos(CRYSTAL_POS));
        player.moveTo(context.absolutePos(CRYSTAL_POS).east(), 90.0F, 0.0F);

        context.assertTrue(!ManaData.ensureAvailable(player, 150.0),
                "a one-charge source must reject a request larger than its total offer");
        context.assertValueEqual(0.0, ManaData.available(player),
                "a rejected remote draw must not partially credit player mana");
        context.assertBlockProperty(CRYSTAL_POS, ManaCrystalNodeBlock.CHARGE, 1);
        completeAfterCleanup(context, player);
    }

    @GameTest(template = "empty")
    public void naturalCrystalProgressSurvivesBlockEntityNbtRoundTrip(GameTestHelper context) {
        BlockState natural = ProgressionContent.manaCrystalNode().defaultBlockState()
                .setValue(ManaCrystalNodeBlock.NATURAL, true)
                .setValue(ManaCrystalNodeBlock.GROWTH_STAGE, 1)
                .setValue(ManaCrystalNodeBlock.CHARGE, 2);
        context.setBlock(CRYSTAL_POS, natural);
        ManaCrystalNodeBlockEntity original = context.getBlockEntity(CRYSTAL_POS);
        var expected = new ManaSourceGrowthRules.SourceState(
                ManaSourceGrowthRules.SourceOrigin.NATURAL, 1, 2, 12_345, 54_321);
        original.setProgress(expected);

        var registries = context.getLevel().registryAccess();
        CompoundTag saved = original.saveWithFullMetadata(registries);
        ManaCrystalNodeBlockEntity reloaded = new ManaCrystalNodeBlockEntity(
                context.absolutePos(CRYSTAL_POS), natural);
        reloaded.loadWithComponents(saved.copy(), registries);
        context.assertValueEqual(expected, reloaded.sourceState(natural),
                "natural source tick progress should survive block-entity reconstruction");
        context.assertValueEqual(saved, reloaded.saveWithFullMetadata(registries),
                "natural source NBT should round-trip without losing persisted progress");
        context.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 1_240)
    public void temporaryBlocksQueueAndExpireOnScheduledWorldTicks(GameTestHelper context) {
        BlockPos light = new BlockPos(1, 1, 1);
        BlockPos oracle = new BlockPos(3, 1, 1);
        context.setBlock(light, TemporarySpellContent.mageLight());
        context.setBlock(oracle, TemporarySpellContent.oracleSignal());
        BlockPos absoluteLight = context.absolutePos(light);
        BlockPos absoluteOracle = context.absolutePos(oracle);
        context.assertTrue(context.getLevel().getBlockTicks()
                        .hasScheduledTick(absoluteLight, TemporarySpellContent.mageLight()),
                "mage light placement should enqueue a world block tick");
        context.assertTrue(context.getLevel().getBlockTicks()
                        .hasScheduledTick(absoluteOracle, TemporarySpellContent.oracleSignal()),
                "oracle placement should enqueue a world block tick");

        context.runAfterDelay(OracleSignalBlock.LIFETIME_TICKS + 1L, () -> {
            context.assertBlockPresent(TemporarySpellContent.mageLight(), light);
            context.assertBlockPresent(Blocks.AIR, oracle);
        });
        context.runAfterDelay(MageLightBlock.LIFETIME_TICKS + 1L, () -> {
            context.assertBlockPresent(Blocks.AIR, light);
            context.assertBlockPresent(Blocks.AIR, oracle);
            context.succeed();
        });
    }

    @GameTest(template = "empty")
    public void scheduledEffectQueueSurvivesChunkTickNbtRoundTrip(GameTestHelper context) {
        BlockPos light = new BlockPos(1, 1, 1);
        BlockPos oracle = new BlockPos(3, 1, 1);
        context.setBlock(light, TemporarySpellContent.mageLight());
        context.setBlock(oracle, TemporarySpellContent.oracleSignal());
        BlockPos absoluteLight = context.absolutePos(light);
        BlockPos absoluteOracle = context.absolutePos(oracle);
        long worldTime = context.getLevel().getGameTime();
        LevelChunkTicks<Block> reloadedLight = reloadScheduler(context, absoluteLight, worldTime);
        LevelChunkTicks<Block> reloadedOracle = reloadScheduler(context, absoluteOracle, worldTime);
        context.assertTrue(reloadedLight.hasScheduledTick(absoluteLight, TemporarySpellContent.mageLight()),
                "serialized mage-light expiry should remain queued after scheduler reload");
        context.assertTrue(reloadedOracle.hasScheduledTick(absoluteOracle, TemporarySpellContent.oracleSignal()),
                "serialized oracle expiry should remain queued after scheduler reload");
        context.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 60)
    public void semanticImpulseSettlesDuringParentExecutionWithoutOrphanedCasts(GameTestHelper context) {
        ServerPlayer player = connectedCreativePlayer(context);
        ManaData.setForTesting(player, 1_000.0, 1_000.0);
        context.assertTrue(LibrarySpellService.cast(player, "vector_step"),
                "Vector Step should queue its semantic VM");

        context.runAfterDelay(40, () -> {
            context.assertTrue(player.getDeltaMovement().lengthSqr() > 0.0,
                    "the paid parent VM should have applied its impulse");
            completeAfterCleanup(context, player);
        });
    }

    @GameTest(template = "empty", timeoutTicks = 70)
    public void fireballUsesTheLibraryVmAndDamagesAVisibleBoundedImpact(GameTestHelper context) {
        ServerPlayer player = connectedCreativePlayer(context);
        player.moveTo(context.absolutePos(new BlockPos(1, 2, 2)).getCenter().x,
                context.absolutePos(new BlockPos(1, 2, 2)).getY(),
                context.absolutePos(new BlockPos(1, 2, 2)).getCenter().z,
                -90.0F, 0.0F);
        var target = context.spawn(EntityType.HUSK, new BlockPos(7, 2, 2));
        target.setNoAi(true);
        player.lookAt(EntityAnchorArgument.Anchor.EYES, target.getEyePosition());
        float health = target.getHealth();
        ManaData.setForTesting(player, 1_000.0, 1_000.0);

        context.assertTrue(LibrarySpellService.cast(player, "fireball"),
                "Fireball should queue through the real library VM");
        context.runAfterDelay(45, () -> {
            context.assertTrue(target.getHealth() < health,
                    "Fireball should damage its visible impact target after the cast wind-up");
            context.assertTrue(target.getHealth() >= health - 20.0F,
                    "Fireball damage must remain inside the semantic damage cap");
            target.discard();
            completeAfterCleanup(context, player);
        });
    }

    @GameTest(template = "empty", timeoutTicks = 70)
    public void tidalPrisonSlowsAtMostSixNearbyHostiles(GameTestHelper context) {
        BlockPos start = context.absolutePos(new BlockPos(5, 2, 5));
        ServerPlayer player = connectedCreativePlayer(context);
        player.moveTo(start.getX() + 0.5, start.getY(), start.getZ() + 0.5,
                0.0F, 0.0F);
        var targets = List.of(
                context.spawn(EntityType.HUSK, new BlockPos(3, 2, 5)),
                context.spawn(EntityType.HUSK, new BlockPos(4, 2, 5)),
                context.spawn(EntityType.HUSK, new BlockPos(5, 2, 3)),
                context.spawn(EntityType.HUSK, new BlockPos(5, 2, 4)),
                context.spawn(EntityType.HUSK, new BlockPos(6, 2, 5)),
                context.spawn(EntityType.HUSK, new BlockPos(5, 2, 6)),
                context.spawn(EntityType.HUSK, new BlockPos(9, 2, 5)));
        targets.forEach(target -> target.setNoAi(true));
        ManaData.setForTesting(player, 1_000.0, 1_000.0);

        context.assertTrue(LibrarySpellService.cast(player, "tidal_prison"),
                "Tidal Prison should queue through the real library VM");
        // The wind-up takes 25 ticks, and one hold of 120 ticks shared by six lasts 20.
        context.runAfterDelay(34, () -> {
            long slowed = targets.stream()
                    .filter(target -> target.hasEffect(MobEffects.MOVEMENT_SLOWDOWN)).count();
            context.assertValueEqual(6L, slowed,
                    "Tidal Prison should enforce its six-target semantic limit");
            int longestRemaining = targets.stream()
                    .map(target -> target.getEffect(MobEffects.MOVEMENT_SLOWDOWN))
                    .filter(java.util.Objects::nonNull)
                    .mapToInt(net.minecraft.world.effect.MobEffectInstance::getDuration)
                    .max().orElse(0);
            context.assertTrue(longestRemaining > 0 && longestRemaining <= 20,
                    "Tidal Prison should share its explicit 120-tick hold");
            targets.forEach(net.minecraft.world.entity.Entity::discard);
            completeAfterCleanup(context, player);
        });
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public void tidalPrisonRejectsAnEmptyHostileSelectionBeforeCharging(GameTestHelper context) {
        ServerPlayer player = connectedCreativePlayer(context);
        ManaData.setForTesting(player, 1_000.0, 1_000.0);
        double before = ManaData.available(player);

        context.assertTrue(!LibrarySpellService.cast(player, "tidal_prison"),
                "Tidal Prison should reject an empty hostile selection during preflight");
        context.assertTrue(ManaData.available(player) == before,
                "Rejected Tidal Prison preflight must not consume mana");
        completeAfterCleanup(context, player);
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public void teleportMovesTheCasterOnlyToAClearLoadedBlockFace(GameTestHelper context) {
        BlockPos start = new BlockPos(1, 2, 2);
        BlockPos target = new BlockPos(7, 3, 2);
        BlockPos destination = new BlockPos(6, 3, 2);
        context.setBlock(target, Blocks.STONE);
        context.setBlock(destination.below(), Blocks.STONE);
        ServerPlayer player = connectedCreativePlayer(context);
        BlockPos absoluteStart = context.absolutePos(start);
        player.moveTo(absoluteStart.getX() + 0.5, absoluteStart.getY(),
                absoluteStart.getZ() + 0.5, -90.0F, 0.0F);
        player.lookAt(EntityAnchorArgument.Anchor.EYES,
                net.minecraft.world.phys.Vec3.atCenterOf(context.absolutePos(target)));
        ManaData.setForTesting(player, 1_000.0, 1_000.0);

        context.assertTrue(!LibrarySpellService.cast(player, "teleport"),
                "a thousand mana cannot fund even a short jump");
        context.assertValueEqual(1000.0, ManaData.available(player), "refusal must not debit mana");
        ManaData.setForTesting(player, 5000, 5000);
        context.assertTrue(LibrarySpellService.cast(player, "teleport"),
                "Teleport should queue through the real library VM");
        AfterCast.run(context, player, 45, () -> {
            context.assertValueEqual(context.absolutePos(destination), player.blockPosition(),
                    "Teleport should place the caster at the visible block face");
            context.assertTrue(player.getDeltaMovement().lengthSqr() == 0.0,
                    "Teleport should clear stale movement at arrival");
            context.assertTrue(ManaData.available(player) <= 5000 - 2500 - 6 * 75,
                    "the 3D distance rounds up to six blocks plus the opening cost");
            completeAfterCleanup(context, player);
        });
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public void longerDestinationDuringWindupSpillsTheJump(GameTestHelper context) {
        BlockPos start = context.absolutePos(new BlockPos(1, 2, 2));
        BlockPos near = new BlockPos(4, 3, 2);
        BlockPos far = new BlockPos(7, 3, 2);
        context.setBlock(near, Blocks.STONE);
        context.setBlock(far, Blocks.STONE);
        context.setBlock(new BlockPos(6, 2, 2), Blocks.STONE);
        ServerPlayer player = connectedCreativePlayer(context);
        player.moveTo(start.getX() + 0.5, start.getY(), start.getZ() + 0.5, -90.0F, 0.0F);
        player.lookAt(EntityAnchorArgument.Anchor.EYES,
                net.minecraft.world.phys.Vec3.atCenterOf(context.absolutePos(far)));
        ManaData.setForTesting(player, 5000, 5000);
        context.assertTrue(LibrarySpellService.cast(player, "teleport"), "near cast admitted");
        double reserved = ManaData.available(player);
        context.assertTrue(reserved < 2500, "near cast reserved its surcharge");
        context.setBlock(near, Blocks.AIR);
        AfterCast.run(context, player, 45, () -> {
            context.assertValueEqual(start, player.blockPosition(), "longer jump rejected");
            double returned = ManaData.available(player) - reserved;
            context.assertTrue(returned >= 0 && returned <= 1, "only the unused upkeep returned: " + returned);
            context.assertTrue(vectorregnum.neoforge.LooseMana.get(context.getLevel()).at(player.position()) > 1_000,
                    "the reserved mana spilled around the caster");
            completeAfterCleanup(context, player);
        });
    }

    private static MagicCircle energyCircle(String operation, int units) {
        return new MagicCircle(1, "thermal", "Thermal", 1, 8, List.of(
                new PlacedSigil(new CircleCoordinate(0, 0), operation,
                        List.of(new CircleValue.NumberValue(Integer.toString(units)))),
                new PlacedSigil(new CircleCoordinate(0, 1), "EXECUTE")));
    }

    @GameTest(template = "empty", timeoutTicks = 110)
    public void separateCastersShareHeatThroughCopper(GameTestHelper test) {
        var level = test.getLevel();
        var local = new BlockPos(6, 3, 2);
        var pos = test.absolutePos(local);
        var first = connectedCreativePlayer(test);
        var second = connectedCreativePlayer(test);
        var start = test.absolutePos(new BlockPos(1, 2, 2));
        test.setBlock(local, Blocks.COPPER_BLOCK);
        test.setBlock(local.below(), Blocks.COPPER_BLOCK);
        for (var caster : List.of(first, second)) {
            caster.moveTo(start.getX() + .5, start.getY(), start.getZ() + .5, -90, 0);
            caster.lookAt(EntityAnchorArgument.Anchor.EYES, net.minecraft.world.phys.Vec3.atCenterOf(pos));
            ManaData.setForTesting(caster, 5000, 5000);
        }
        test.assertTrue(CircleAuthoringService.activateCircleAt(first, energyCircle("VM_HEAT", 120),
                true, first.getEyePosition()), "heat program admitted");
        test.runAfterDelay(34, () -> {
            var storage = ThermalStorage.get(level);
            var focus = storage.read(pos, level.getBlockState(pos), level.getGameTime());
            test.assertTrue(focus.heat() >= 374 && focus.heat() <= 376, "charged heat retained");
            test.assertTrue(ManaData.available(first) < 5000, "heat paid for");
            var copy = ThermalStorage.load(storage.save(new CompoundTag(), level.registryAccess()), level.registryAccess());
            test.assertValueEqual(focus, copy.read(pos, level.getBlockState(pos), level.getGameTime()), "thermal save roundtrip");
            test.assertTrue(CircleAuthoringService.activateCircleAt(second, energyCircle("VM_CONDUCT", 128),
                    true, second.getEyePosition()), "second circle admitted");
        });
        test.runAfterDelay(72, () -> {
            var storage = ThermalStorage.get(level);
            int x = storage.read(pos, level.getBlockState(pos), level.getGameTime()).heat();
            int y = storage.read(pos.below(), level.getBlockState(pos.below()), level.getGameTime()).heat();
            test.assertTrue(Math.abs(x - y) <= 1 && y > 310 && x + y <= 632,
                    "copper equalizes without creating heat: " + x + " / " + y);
            completeAfterCleanup(test, first, second);
        });
    }

    @GameTest(template = "empty", timeoutTicks = 60)
    public void relaySplitsHeatAcrossTwoFaces(GameTestHelper test) {
        var local = new BlockPos(4, 2, 4);
        var anchor = test.absolutePos(local);
        var level = test.getLevel();
        test.setBlock(local, vectorregnum.neoforge.automation.AutomationContent.automationRelay());
        test.setBlock(local.below(), Blocks.COPPER_BLOCK);
        test.setBlock(local.below().west(), Blocks.IRON_BLOCK);
        test.setBlock(local.below().east(), Blocks.OAK_PLANKS);
        var caster = connectedCreativePlayer(test);
        ManaData.setForTesting(caster, 5000, 5000);
        MagicCircle circle = new MagicCircle(1, "divide", "Divide", 1, 8, List.of(
                energyStep(0, "VM_HEAT", 200), energyStep(1, "VM_LINK", 5),
                energyStep(2, "VM_CONDUCT", 128), energyStep(3, "VM_LINK", 6),
                energyStep(4, "VM_CONDUCT", 128), energyStep(5, "VM_INSULATE", 100),
                new PlacedSigil(new CircleCoordinate(0, 6), "EXECUTE")));
        test.assertTrue(CircleAuthoringService.activateCircleAt(caster, circle, true,
                net.minecraft.world.phys.Vec3.atCenterOf(anchor).add(0, .55, 0),
                vectorregnum.core.casting.CastingMethod.INSTALLED_CIRCLE, false, ItemStack.EMPTY,
                outcome -> {}), "branch program admitted");
        test.runAfterDelay(32, () -> {
            java.util.function.ToIntFunction<BlockPos> heat = pos -> ThermalStorage.get(level)
                    .read(pos, level.getBlockState(pos), level.getGameTime()).heat();
            test.assertValueEqual(384, heat.applyAsInt(anchor.below()), "200 minus 64 and 8");
            test.assertTrue(heat.applyAsInt(anchor.below().west()) >= 318, "iron received heat");
            test.assertTrue(heat.applyAsInt(anchor.below().east()) >= 262, "wood received heat");
            completeAfterCleanup(test, caster);
        });
    }

    @GameTest(template = "empty", timeoutTicks = 60)
    public void copperPathRetainsHeatAlongItsLength(GameTestHelper test) {
        checkThermalPath(test, false);
    }

    @GameTest(template = "empty", timeoutTicks = 60)
    public void brokenPathRefundsTheEntireCast(GameTestHelper test) {
        checkThermalPath(test, true);
    }

    private static void checkThermalPath(GameTestHelper test, boolean broken) {
        var local = new BlockPos(2, 2, 4);
        var anchor = test.absolutePos(local);
        var level = test.getLevel();
        test.setBlock(local, vectorregnum.neoforge.automation.AutomationContent.automationRelay());
        for (int i = 0; i <= 3; i++) {
            test.setBlock(local.below().east(i), broken && i == 2 ? Blocks.AIR : Blocks.COPPER_BLOCK);
        }
        var caster = connectedCreativePlayer(test);
        ManaData.setForTesting(caster, 5000, 5000);
        MagicCircle circle = new MagicCircle(1, "span", "Span", 1, 8, List.of(
                energyStep(0, "VM_HEAT", 256), energyStep(1, "VM_LINK", 6),
                energyStep(2, "VM_SPAN", 3), energyStep(3, "VM_CONDUCT", 128),
                energyStep(4, "VM_INSULATE", 100),
                new PlacedSigil(new CircleCoordinate(0, 5), "EXECUTE")));
        test.assertTrue(CircleAuthoringService.activateCircleAt(caster, circle, true,
                net.minecraft.world.phys.Vec3.atCenterOf(anchor).add(0, .55, 0),
                vectorregnum.core.casting.CastingMethod.INSTALLED_CIRCLE, false, ItemStack.EMPTY,
                outcome -> {}), "path program admitted");
        test.runAfterDelay(32, () -> {
            int[] expected = {384, 272, 270, 354};
            for (int i = 0; i <= 3; i++) {
                var pos = anchor.below().east(i);
                int heat = ThermalStorage.get(level).read(pos, level.getBlockState(pos), level.getGameTime()).heat();
                if (broken) test.assertValueEqual(256, heat, "no heat across a gap");
                else test.assertTrue(heat <= expected[i] && heat >= expected[i] - 2, "heat at offset " + i);
            }
            if (broken) test.assertValueEqual(5000.0, ManaData.available(caster), "gap refunded");
            else test.assertTrue(ManaData.available(caster) < 5000, "working path charged");
            completeAfterCleanup(test, caster);
        });
    }

    @GameTest(template = "empty", timeoutTicks = 70)
    public void hotCopperSmeltsOneOwnedDrop(GameTestHelper test) {
        checkContact(test, new ItemStack(Items.RAW_IRON), true, Items.IRON_INGOT);
    }

    @GameTest(template = "empty", timeoutTicks = 70)
    public void hotCopperUsesTheWorldSandRecipe(GameTestHelper test) {
        checkContact(test, new ItemStack(Items.SAND), true, Items.GLASS);
    }

    @GameTest(template = "empty", timeoutTicks = 70)
    public void hotCopperRespectsOtherPlayersDrops(GameTestHelper test) {
        checkContact(test, new ItemStack(Items.RAW_IRON), false, Items.RAW_IRON);
    }

    @GameTest(template = "empty", timeoutTicks = 70, batch = "hot_copper_stacked_contact_isolated")
    public void hotCopperLeavesStacksIntact(GameTestHelper test) {
        checkContact(test, new ItemStack(Items.RAW_IRON, 2), true, Items.RAW_IRON);
    }

    @GameTest(template = "empty", timeoutTicks = 70)
    public void hotCopperPreservesNamedSamples(GameTestHelper test) {
        var named = new ItemStack(Items.RAW_IRON);
        named.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Sample"));
        checkContact(test, named, true, Items.RAW_IRON);
    }

    private static void checkContact(GameTestHelper test, ItemStack stack, boolean own,
            net.minecraft.world.item.Item expected) {
        var level = test.getLevel();
        var storage = ThermalStorage.get(level);
        BlockPos local = null;
        for (int z = 2; z <= 5; z++) {
            var candidate = new BlockPos(5, 3, z);
            var at = test.absolutePos(candidate);
            var feet = Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(2, 2, z)));
            var nearEnd = Vec3.atCenterOf(at).add(.65, 0, 0);
            if (!contactLoaded(test, feet, nearEnd)) continue;
            var before = storage.read(at, Blocks.COPPER_BLOCK.defaultBlockState(), level.getGameTime());
            if (before.heat() == 256 && before.insulatedUntil() == 0) {
                local = candidate;
                break;
            }
        }
        test.assertTrue(local != null, "fixture needs an already-loaded fresh ambient copper site");
        final var plate = java.util.Objects.requireNonNull(local);
        var pos = test.absolutePos(plate);
        var feet = Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(2, 2, plate.getZ())));
        for (int x = 2; x < 5; x++) {
            var line = new BlockPos(x, 3, plate.getZ());
            test.assertTrue(!test.getBlockState(line).hasBlockEntity(), "contact sightline is disposable fixture space");
            test.setBlock(line, Blocks.AIR);
        }
        for (Direction side : Direction.values()) {
            var neighbor = plate.relative(side);
            test.assertTrue(!test.getBlockState(neighbor).hasBlockEntity(), "contact surrounds contain no devices");
            test.setBlock(neighbor, side == Direction.DOWN || side == Direction.EAST ? Blocks.OBSIDIAN : Blocks.AIR);
        }
        test.assertTrue(!test.getBlockState(plate).hasBlockEntity(), "contact plate cannot replace a device");
        test.setBlock(plate, Blocks.COPPER_BLOCK);
        var original = stack.copy();
        var item = new net.minecraft.world.entity.item.ItemEntity(level, pos.getX() + .5,
                pos.getY() + 1.01, pos.getZ() + .5, stack);
        var caster = contactPlayer(test);
        var other = own ? caster : contactPlayer(test);
        Runnable cleanup = () -> {
            item.discard();
            for (var player : own ? List.of(caster) : List.of(caster, other)) {
                if (level.getServer().getPlayerList().getPlayer(player.getUUID()) == player)
                    level.getServer().getPlayerList().remove(player);
            }
        };
        try {
            caster.setPos(feet);
            caster.lookAt(EntityAnchorArgument.Anchor.EYES, caster.getEyePosition().add(1, 0, 0));
            caster.connection.teleport(feet.x, feet.y, feet.z, caster.getYRot(), caster.getXRot());
            caster.setDeltaMovement(Vec3.ZERO);
            caster.setKnownMovement(Vec3.ZERO);
            ManaData.setForTesting(caster, 5000, 5000);
            assertContactFocus(test, caster, pos);
            item.setThrower(other);
            item.setDeltaMovement(Vec3.ZERO);
            item.setPickUpDelay(100);
            test.assertTrue(level.addFreshEntity(item), "surface sample placed");
            var circle = energyCircle("VM_HEAT", 256);
            CircleAuthoringService.session(caster).replaceDraft(circle);
            var quote = CircleAuthoringService.quote(caster, CastingMethod.BARE).orElseThrow().finalCost();
            var outcomes = new java.util.ArrayList<ResourceEscrow.Outcome>();
            test.runAfterDelay(5, () -> {
                try {
                    assertContactFocus(test, caster, pos);
                    test.assertTrue(item.isAlive() && item.onGround() && item.blockPosition().equals(pos.above())
                                    && item.getOwner() == other && ItemStack.matches(original, item.getItem()),
                            "unchanged real input rests on the actual target before paid heating");
                    test.assertValueEqual(storage.read(pos, level.getBlockState(pos), level.getGameTime()).heat(),
                            256, "real copper ambient before reservation");
                    test.assertTrue(CircleAuthoringService.activateCircleAt(caster, circle, true, caster.getEyePosition(),
                            CastingMethod.BARE, false, ItemStack.EMPTY, outcomes::add), "plate heating admitted");
                    test.assertTrue(CastingResourceService.activeCount(caster.getUUID()) == 1
                                    && Math.abs(ManaData.available(caster) - (5000 - quote.mana() - quote.upkeep())) < 1e-8,
                            "actual base and upkeep were reserved before contact");
                } catch (RuntimeException | Error failed) {
                    cleanup.run();
                    throw failed;
                }
            });
            test.runAfterDelay(12, () -> {
                try {
                    assertContactFocus(test, caster, pos);
                    test.assertTrue(outcomes.isEmpty() && CastingResourceService.activeCount(caster.getUUID()) == 1,
                            "same live loaded copper focus throughout thermal wind-up");
                } catch (RuntimeException | Error failed) {
                    cleanup.run();
                    throw failed;
                }
            });
            test.runAfterDelay(42, () -> {
                try {
                    assertContactFocus(test, caster, pos);
                    var cell = storage.read(pos, level.getBlockState(pos), level.getGameTime());
                    test.assertValueEqual(outcomes, List.of(ResourceEscrow.Outcome.SUCCESS),
                            "paid thermal terminal before verifying the surface result");
                    test.assertTrue(CastingResourceService.activeCount(caster.getUUID()) == 0
                                    && Math.abs(ManaData.available(caster) - (5000 - quote.mana())) < 1e-8,
                            "one completed quote paid in full with unused upkeep refunded");
                    test.assertTrue(item.isAlive() && item.getItem().is(expected),
                            "expected " + expected + " found " + item.getItem());
                    boolean converted = !original.is(expected);
                    if (!converted) test.assertTrue(ItemStack.matches(original, item.getItem()),
                            "same item, component/NBT patch and full input count preserved");
                    else test.assertValueEqual(item.getItem().getCount(), 1, "one output");
                    // The hot ingot warms the air, and the plate keeps it warm.
                    test.assertTrue(converted ? cell.heat() <= 312 && cell.heat() >= 309 : cell.heat() == 512, "settled recipe heat: " + cell.heat());
                    test.assertTrue(cell.insulatedUntil() > level.getGameTime() + 150,
                            "both actual obsidian faces contain heat");
                } finally {
                    cleanup.run();
                }
                test.succeed();
            });
        } catch (RuntimeException | Error failed) {
            cleanup.run();
            throw failed;
        }
    }

    private static ServerPlayer contactPlayer(GameTestHelper test) {
        var level = test.getLevel();
        var id = UUID.randomUUID();
        var cookie = CommonListenerCookie.createInitial(new GameProfile(id, "heat" + id.toString().substring(0, 8)), false);
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        var player = new ServerPlayer(level.getServer(), level, cookie.gameProfile(), cookie.clientInformation());
        level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        player.setNoGravity(true);
        player.setDeltaMovement(Vec3.ZERO);
        player.setKnownMovement(Vec3.ZERO);
        test.assertTrue(!player.isCreative() && !player.hasPermissions(2), "live genuine nonoperator surface fixture");
        return player;
    }

    private static boolean contactLoaded(GameTestHelper test, Vec3 start, Vec3 end) {
        int minX = ((int) Math.floor(Math.min(start.x, end.x)) - 1) >> 4;
        int maxX = ((int) Math.floor(Math.max(start.x, end.x)) + 1) >> 4;
        int minZ = ((int) Math.floor(Math.min(start.z, end.z)) - 1) >> 4;
        int maxZ = ((int) Math.floor(Math.max(start.z, end.z)) + 1) >> 4;
        for (int x = minX; x <= maxX; x++) for (int z = minZ; z <= maxZ; z++) {
            if (test.getLevel().getChunkSource().getChunkNow(x, z) == null) return false;
        }
        return true;
    }

    private static void assertContactFocus(GameTestHelper test, ServerPlayer caster, BlockPos expected) {
        var world = test.getLevel();
        var eye = caster.getEyePosition();
        var aim = caster.getViewVector(1);
        var end = eye.add(aim.scale(4.15));
        test.assertTrue(world.getServer().getPlayerList().getPlayer(caster.getUUID()) == caster
                        && contactLoaded(test, eye, end),
                "same connected payer and loaded first-hit fringe at " + eye + " looking " + aim);
        var hit = world.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, caster));
        test.assertTrue(hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(expected)
                        && hit.getDirection() == Direction.WEST && world.getBlockState(expected).is(Blocks.COPPER_BLOCK)
                        && SpellSecurityPolicy.canModifyBlock(caster, expected, world.getBlockState(expected)),
                "exact authorized copper first hit, got " + hit.getType() + " at " + hit.getBlockPos()
                        + " with eye " + eye + " and look " + aim);
    }

    @GameTest(template = "empty", timeoutTicks = 110)
    public void relayPulsesSmeltAcrossAConductor(GameTestHelper test) {
        var level = test.getLevel();
        var local = new BlockPos(3, 2, 3);
        var anchor = test.absolutePos(local);
        var plate = anchor.below().east(2);
        test.setBlock(local, vectorregnum.neoforge.automation.AutomationContent.automationRelay());
        for (int i = 0; i <= 2; i++) test.setBlock(local.below().east(i), Blocks.COPPER_BLOCK);
        test.setBlock(local.below().east(2).south(), Blocks.OBSIDIAN);
        var caster = connectedCreativePlayer(test);
        ManaData.setForTesting(caster, 5000, 5000);
        var item = new net.minecraft.world.entity.item.ItemEntity(level, plate.getX() + .5,
                plate.getY() + 1, plate.getZ() + .5, new ItemStack(Items.RAW_GOLD));
        item.setThrower(caster);
        item.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        item.setPickUpDelay(120);
        test.assertTrue(level.addFreshEntity(item), "gold sample placed");
        MagicCircle circle = new MagicCircle(1, "transfer", "Transfer", 1, 8, List.of(
                energyStep(0, "VM_HEAT", 128), energyStep(1, "VM_LINK", 6),
                energyStep(2, "VM_SPAN", 2), energyStep(3, "VM_PUMP", 128),
                new PlacedSigil(new CircleCoordinate(0, 4), "EXECUTE")));
        Runnable cast = () -> test.assertTrue(CircleAuthoringService.activateCircleAt(caster, circle, true,
                net.minecraft.world.phys.Vec3.atCenterOf(anchor).add(0, .55, 0),
                vectorregnum.core.casting.CastingMethod.INSTALLED_CIRCLE, false, ItemStack.EMPTY,
                outcome -> {}), "relay pulse admitted");
        test.runAfterDelay(5, cast);
        test.runAfterDelay(40, () -> {
            test.assertValueEqual(384, ThermalStorage.get(level).read(plate,
                    level.getBlockState(plate), level.getGameTime()).heat(), "112 delivered plus 16 of pump work");
            test.assertTrue(item.getItem().is(Items.RAW_GOLD), "first pulse is below ignition");
            cast.run();
        });
        test.runAfterDelay(75, () -> {
            // The second pulse works against a hotter plate, so it moves less and stops just short of ignition.
            test.assertTrue(item.getItem().is(Items.RAW_GOLD), "the second pulse is not enough");
            cast.run();
        });
        test.runAfterDelay(110, () -> {
            test.assertTrue(item.getItem().is(Items.GOLD_INGOT), "third pulse smelted the gold");
            int left = ThermalStorage.get(level).read(plate, level.getBlockState(plate), level.getGameTime()).heat();
            test.assertTrue(left <= 410 && left >= 370, "about 595 minus 200 cooking ticks, less what the hot ingot gives the air: " + left);
            item.discard();
            completeAfterCleanup(test, caster);
        });
    }

    private static PlacedSigil energyStep(int slot, String op, int amount) {
        return new PlacedSigil(new CircleCoordinate(0, slot), op,
                List.of(new CircleValue.NumberValue(Integer.toString(amount))));
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public void installedCircleSharesOneHeatSupplyBetweenLightAndLift(GameTestHelper test) {
        var local = new BlockPos(4, 2, 4);
        var anchor = test.absolutePos(local);
        var level = test.getLevel();
        test.setBlock(local.below(), Blocks.IRON_BLOCK);
        test.setBlock(local, vectorregnum.neoforge.automation.AutomationContent.automationRelay());
        ServerPlayer caster = connectedCreativePlayer(test);
        caster.moveTo(anchor.getX() + .5, anchor.getY() + 1, anchor.getZ() + .5, 0, -90);
        ManaData.setForTesting(caster, 5000, 5000);
        MagicCircle circle = new MagicCircle(1, "exchange", "Exchange", 1, 8, List.of(
                energyStep(0, "VM_BELOW", 300), energyStep(1, "VM_HEAT", 100),
                energyStep(2, "VM_RADIATE", 4), energyStep(3, "VM_LIFT", 20),
                energyStep(4, "VM_INSULATE", 100),
                new PlacedSigil(new CircleCoordinate(0, 5), "EXECUTE")));
        test.assertTrue(CircleAuthoringService.activateCircleAt(caster, circle, true,
                net.minecraft.world.phys.Vec3.atCenterOf(anchor).add(0, .55, 0),
                vectorregnum.core.casting.CastingMethod.INSTALLED_CIRCLE, false, ItemStack.EMPTY,
                outcome -> {}), "installed program admitted");
        test.runAfterDelay(23, () -> {
            test.assertTrue(level.getBlockState(anchor.above()).is(TemporarySpellContent.mageLight()),
                    "the light appeared over the relay, independent of aim");
            var lift = caster.getEffect(MobEffects.LEVITATION);
            test.assertTrue(lift != null && lift.getDuration() > 0 && lift.getDuration() <= 44,
                    "20 of heat at 352 hold five of work, which is 43 ticks of lift");
            var cell = ThermalStorage.get(level).read(anchor.below(),
                    level.getBlockState(anchor.below()), level.getGameTime());
            test.assertValueEqual(332, cell.heat(), "100 heat minus 24 output units");
        });
        // GameTest mock connections do not drive the vanilla player effect countdown.
        for (int tick = 24; tick < 70; tick++) test.runAfterDelay(tick, caster::doTick);
        test.runAfterDelay(80, () -> {
            test.assertTrue(level.isEmptyBlock(anchor.above()), "prepaid light expired");
            test.assertTrue(!caster.hasEffect(MobEffects.LEVITATION), "lift expired");
            completeAfterCleanup(test, caster);
        });
    }

    @GameTest(template = "empty", timeoutTicks = 60)
    public void rejectedLightLeavesBothManaAndHeatUntouched(GameTestHelper test) {
        BlockPos local = new BlockPos(3, 2, 3);
        BlockPos anchor = test.absolutePos(local);
        test.setBlock(local.below(), Blocks.STONE);
        test.setBlock(local, vectorregnum.neoforge.automation.AutomationContent.automationRelay());
        test.setBlock(local.above(), Blocks.STONE);
        test.setBlock(local.below().east(), Blocks.IRON_BLOCK);
        var caster = connectedCreativePlayer(test);
        ManaData.setForTesting(caster, 5000, 5000);
        MagicCircle circle = new MagicCircle(1, "blocked", "Blocked", 1, 8, List.of(
                energyStep(0, "VM_HEAT", 120), energyStep(1, "VM_LINK", 6),
                energyStep(2, "VM_CONDUCT", 24), energyStep(3, "VM_RADIATE", 4),
                new PlacedSigil(new CircleCoordinate(0, 4), "EXECUTE")));
        test.assertTrue(CircleAuthoringService.activateCircleAt(caster, circle, true,
                net.minecraft.world.phys.Vec3.atCenterOf(anchor).add(0, .55, 0),
                vectorregnum.core.casting.CastingMethod.INSTALLED_CIRCLE, false, ItemStack.EMPTY,
                outcome -> {}), "cast reaches execution");
        test.runAfterDelay(30, () -> {
            var level = test.getLevel();
            test.assertValueEqual(5000.0, ManaData.available(caster), "failed cast refunded");
            var neighbor = anchor.below().east();
            test.assertValueEqual(256, ThermalStorage.get(level).read(neighbor,
                    level.getBlockState(neighbor), level.getGameTime()).heat(), "branch also rolled back");
            test.assertValueEqual(256, ThermalStorage.get(level).read(anchor.below(),
                    level.getBlockState(anchor.below()), level.getGameTime()).heat(), "no free heat");
            completeAfterCleanup(test, caster);
        });
    }

    private static LevelChunkTicks<Block> reloadScheduler(
            GameTestHelper context, BlockPos position, long worldTime) {
        LevelChunk chunk = context.getLevel().getChunkAt(position);
        ListTag persisted = (ListTag) chunk.getTicksForSerialization().blocks().save(
                worldTime, block -> BuiltInRegistries.BLOCK.getKey(block).toString());
        context.assertTrue(!persisted.isEmpty(),
                "owning chunk should serialize its scheduled spell effect");
        return LevelChunkTicks.load(persisted.copy(),
                id -> Optional.ofNullable(ResourceLocation.tryParse(id))
                        .flatMap(BuiltInRegistries.BLOCK::getOptional), chunk.getPos());
    }

    private static ServerPlayer connectedCreativePlayer(GameTestHelper context) {
        ServerPlayer player = context.makeMockServerPlayerInLevel();
        player.getAbilities().instabuild = true;
        player.setGameMode(GameType.CREATIVE);
        return player;
    }

    private static ServerPlayer detachedPlayer(GameTestHelper context) {
        return new ServerPlayer(context.getLevel().getServer(), context.getLevel(),
                new GameProfile(UUID.randomUUID(), "vr-reload-fixture"), ClientInformation.createDefault());
    }

    private static void completeAfterCleanup(GameTestHelper context, ServerPlayer... players) {
        for (ServerPlayer player : players) {
            if (context.getLevel().getServer().getPlayerList().getPlayer(player.getUUID()) != null) {
                context.getLevel().getServer().getPlayerList().remove(player);
            }
        }
        context.succeed();
    }

    private static void execute(
            GameTestHelper context, ServerPlayer player, String command, int expectedResult) {
        CommandDispatcher<CommandSourceStack> dispatcher = context.getLevel().getServer()
                .getCommands().getDispatcher();
        try {
            int result = dispatcher.execute(dispatcher.parse(command,
                    player.createCommandSourceStack().withPermission(4)));
            context.assertValueEqual(expectedResult, result,
                    "unexpected result for parsed command: /" + command);
        } catch (CommandSyntaxException exception) {
            context.fail("command failed to parse/execute: /" + command
                    + " (" + exception.getMessage() + ")");
        }
    }

    private static MagicCircle artifactCircle() {
        return new MagicCircle(MagicCircle.CURRENT_SCHEMA_VERSION,
                "gametest-artifact", "GameTest Artifact", 1, 4, List.of(
                new PlacedSigil(new CircleCoordinate(0, 0), "ORIGIN_SELF"),
                new PlacedSigil(new CircleCoordinate(0, 1), "ELEMENT_FIRE"),
                new PlacedSigil(new CircleCoordinate(0, 2), "SHAPE_AURA"),
                new PlacedSigil(new CircleCoordinate(0, 3), "EXECUTE")));
    }
}
