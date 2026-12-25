package vectorregnum.neoforge;

import net.minecraft.ChatFormatting;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.casting.ResourceEscrow;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.core.circle.SpellArtifact;
import vectorregnum.core.physics.Energy;
import vectorregnum.core.physics.FieldGeometry;
import vectorregnum.core.physics.Optics;
import vectorregnum.core.vm2.Vector3;
import vectorregnum.neoforge.progression.ProgressionContent;
import vectorregnum.neoforge.progression.ProgressionSpellLibrary;
import vectorregnum.core.semantic.CreationForm;
import vectorregnum.core.semantic.CreationMaterial;
import vectorregnum.core.semantic.CreationSpec;
import vectorregnum.neoforge.automation.AutomationContent;
import vectorregnum.neoforge.automation.AutomationRelayBlockEntity;
import vectorregnum.neoforge.multiplayer.ClaimLedger;
import vectorregnum.neoforge.multiplayer.ClaimSavedData;
import vectorregnum.neoforge.multiplayer.MultiplayerLifecycleService;
import vectorregnum.neoforge.multiplayer.PlayerDataMigration;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;
import vectorregnum.neoforge.effect.PersistentEffectService;
import vectorregnum.core.presentation.PresentationElement;
import vectorregnum.core.presentation.PresentationParticleStyle;
import vectorregnum.neoforge.presentation.ServerTraces;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Makes NeoForge visual checks reproducible without enabling them in normal play. */
public final class DevShowcaseController {
    private static final Map<UUID, Integer> PENDING = new HashMap<>();
    private static final Map<UUID, Integer> PENDING_PERSISTENT = new HashMap<>();
    private static final Map<UUID, Integer> PENDING_THERMAL = new HashMap<>();
    private static final Map<UUID, Integer> PENDING_PALETTE = new HashMap<>();
    private static final Map<UUID, Integer> PENDING_ADVANCED = new HashMap<>();
    private static final java.util.List<StagedBlock> STAGED_BLOCKS = new java.util.ArrayList<>();
    private static boolean registered;
    private static FieldFlowWitness fieldFlowWitness;

    private DevShowcaseController() {
    }

    public static void initialize() {
        if (!visualCheckRequested() || registered) {
            return;
        }
        // The private reciprocal lane must never fall through to the normal
        // showcase, which deliberately changes mana, terrain and time. An
        // explicit reservation without a valid owner/driver stays inert.
        var reciprocalProfile = System.getenv("VECTOR_REGNUM_RECIPROCAL_FINE_WAKE_CHECK");
        if (reciprocalProfile != null && !"0".equals(reciprocalProfile)) return;
        if (DevSettledImpactWitness.tryRegister()) return;
        if (DevFireballWitness.tryRegister()) return;
        if (DevManaGogglesWitness.tryRegister()) return;
        if (DevManaThermalCurrentWitness.tryRegister()) return;
        if (DevNaturalManaHearingWitness.tryRegister()) return;
        registered = true;
        NeoForge.EVENT_BUS.register(DevShowcaseController.class);
    }

    /** Queues one showcase run after the player's login has completed. */
    @SubscribeEvent
    public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            PENDING.put(player.getUUID(), 100);
        }
    }

    /** Drops a queued run when its player leaves before the one-shot delay expires. */
    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        PENDING.remove(event.getEntity().getUUID());
        PENDING_PERSISTENT.remove(event.getEntity().getUUID());
        PENDING_THERMAL.remove(event.getEntity().getUUID());
        PENDING_PALETTE.remove(event.getEntity().getUUID());
        PENDING_ADVANCED.remove(event.getEntity().getUUID());
        if (fieldFlowWitness != null && fieldFlowWitness.player == event.getEntity()) {
            finishFieldFlow("logout");
        }
    }

    /** Restores only blocks that this controller placed, before levels close. */
    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        finishFieldFlow("server stopped");
        for (StagedBlock staged : STAGED_BLOCKS) {
            if (staged.world.getBlockState(staged.pos).is(staged.expected)) {
                staged.world.setBlock(staged.pos, staged.previous, Block.UPDATE_ALL);
            }
        }
        STAGED_BLOCKS.clear();
        PENDING.clear();
        PENDING_PERSISTENT.clear();
        PENDING_PALETTE.clear();
        PENDING_ADVANCED.clear();
        PENDING_THERMAL.clear();
        registered = false;
    }

    /** Advances delayed post-join work on the authoritative server thread. */
    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        Iterator<Map.Entry<UUID, Integer>> iterator = PENDING.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<UUID, Integer> entry = iterator.next();
            int ticks = entry.getValue() - 1;
            if (ticks > 0) {
                entry.setValue(ticks);
                continue;
            }
            UUID playerId = entry.getKey();
            iterator.remove();
            ServerPlayer player = server.getPlayerList().getPlayer(playerId);
            if (player != null) {
                runShowcase(player);
            }
        }
        tickPersistentCheckpoint(server);
        tickPalette(server);
        tickThermal(server);
        tickAdvancedPreview(server);
        if (fieldFlowWitness != null) {
            try {
                if (!fieldFlowWitness.advance()) finishFieldFlow("complete");
            } catch (RuntimeException failure) {
                VectorRegnumMod.LOGGER.warn("FIELD_FLOW_PAID_ABORT {}", failure.getMessage());
                finishFieldFlow("aborted");
            }
        }
    }

    static boolean visualCheckRequested() {
        return Boolean.getBoolean("vectorregnum.visualCheck")
                || "1".equals(System.getenv("VECTOR_REGNUM_VISUAL_CHECK"));
    }

    private static void runShowcase(ServerPlayer player) {
        ManaData.setForTesting(player, 2_000.0, 2_000.0);
        player.serverLevel().setDayTime(6000L);
        CircleAuthoringService.loadStarter(player);
        var mediaCircle = CircleAuthoringService.session(player).current();
        var compilation = CircleAuthoringService.compile(player);
        if (compilation.hasErrors()) {
            throw new IllegalStateException("development starter circle failed compilation");
        }

        BlockPos sourcePos = player.blockPosition().relative(player.getDirection(), 3);
        ClaimLedger.ClaimKey showcaseClaim = MultiplayerLifecycleService.key(
                player.serverLevel(), sourcePos);
        var priorClaim = MultiplayerLifecycleService.claims(player.serverLevel()).at(showcaseClaim);
        String persistenceClaim;
        if (priorClaim.isPresent()) {
            if (!priorClaim.orElseThrow().owner().equals(player.getUUID())) {
                throw new IllegalStateException("visual-check chunk belongs to another claim owner");
            }
            persistenceClaim = "restored";
        } else {
            ClaimLedger.Change change = MultiplayerLifecycleService.claims(player.serverLevel())
                    .claim(showcaseClaim, player.getUUID(), "", ClaimLedger.Access.OWNER_ONLY);
            if (!change.accepted()) {
                throw new IllegalStateException("visual-check persistence claim was rejected");
            }
            ClaimSavedData.get(player.serverLevel()).replace(change.ledger());
            persistenceClaim = "created";
        }
        if (player.serverLevel().isEmptyBlock(sourcePos)) {
            BlockState previous = player.serverLevel().getBlockState(sourcePos);
            player.serverLevel().setBlock(sourcePos,
                    ProgressionContent.manaCrystalNode().defaultBlockState(), Block.UPDATE_ALL);
            STAGED_BLOCKS.add(new StagedBlock(player.serverLevel(), sourcePos.immutable(),
                    previous, ProgressionContent.manaCrystalNode()));
        }
        BlockPos conduitPos = sourcePos.relative(player.getDirection().getClockWise());
        BlockPos vialPos = conduitPos.relative(player.getDirection().getClockWise());
        BlockPos relayPos = sourcePos.relative(player.getDirection().getCounterClockWise());
        stageIfAir(player.serverLevel(), conduitPos, ProgressionContent.rawCrystalConduit());
        stageIfAir(player.serverLevel(), vialPos, ProgressionContent.crystalVial());
        stageIfAir(player.serverLevel(), relayPos, AutomationContent.automationRelay());
        // A second row exposes the remaining release-art families to the same
        // guarded showcase and its existing restore-on-stop cleanup.
        BlockPos gallery = sourcePos.relative(player.getDirection(), 2)
                .relative(player.getDirection().getCounterClockWise(), 2);
        Block[] galleryBlocks = {ProgressionContent.runedConduit(),
                ProgressionContent.resonantConduit(), ProgressionContent.runedManaCell(),
                ProgressionContent.resonantVault(), SpellMediaContent.engravedSpellCircle(),
                SpellMediaContent.carvedTablet()};
        for (int index = 0; index < galleryBlocks.length; index++) {
            stageIfAir(player.serverLevel(),
                    gallery.relative(player.getDirection().getClockWise(), index), galleryBlocks[index]);
        }
        if (player.serverLevel().getBlockEntity(relayPos)
                instanceof AutomationRelayBlockEntity relay) {
            relay.configure(player, mediaCircle,
                    vectorregnum.core.automation.AutomationRule.risingEdge());
            relay.requestRemote(player);
        }
        SemanticCreationExecutor.create(player, new CreationSpec(CreationMaterial.ARCANE_FORCE,
                CreationForm.BARRIER, 8, 600, false));
        BlockPos createProbePos = sourcePos
                .relative(player.getDirection().getClockWise(), 4);
        boolean createRendererProbe = stageOptionalBlock(player.serverLevel(), createProbePos,
                ResourceLocation.fromNamespaceAndPath("create", "mechanical_press"));
        createRendererProbe &= stageOptionalBlock(player.serverLevel(),
                createProbePos.relative(player.getDirection().getClockWise()),
                ResourceLocation.fromNamespaceAndPath("create", "large_cogwheel"));
        giveIfMissing(player, ProgressionContent.manaCrystalShard(),
                new ItemStack(ProgressionContent.manaCrystalShard(), 8));
        giveIfMissing(player, ProgressionContent.crystalVialItem(),
                new ItemStack(ProgressionContent.crystalVialItem()));
        giveIfMissing(player, ProgressionContent.rawCrystalConduitItem(),
                new ItemStack(ProgressionContent.rawCrystalConduitItem(), 8));
        giveIfMissing(player, AutomationContent.automationRelayItem(),
                new ItemStack(AutomationContent.automationRelayItem()));
        giveIfMissing(player, SpellMediaContent.spellScroll(),
                CircleAuthoringService.createArtifactStack(SpellArtifact.scroll("showcase-scroll", mediaCircle)));
        giveIfMissing(player, SpellMediaContent.spellBook(),
                CircleAuthoringService.createArtifactStack(SpellArtifact.book("showcase-book", mediaCircle)));
        giveIfMissing(player, SpellMediaContent.engravedSpellCircleItem(),
                CircleAuthoringService.createArtifactStack(
                        SpellArtifact.engraving("showcase-engraving", mediaCircle)));
        giveIfMissing(player, SpellMediaContent.carvedTabletItem(),
                CircleAuthoringService.createArtifactStack(SpellArtifact.tablet("showcase-tablet", mediaCircle)));
        for (vectorregnum.core.casting.ReagentKind kind
                : vectorregnum.core.casting.ReagentKind.values()) {
            giveIfMissing(player, CastingResourceService.reagentItem(kind),
                    new ItemStack(CastingResourceService.reagentItem(kind), 8));
        }
        giveIfMissing(player, CastingResourceService.offeringItem(),
                new ItemStack(CastingResourceService.offeringItem(), 8));
        if (!CastingResourceService.stageOffering(player, 1)
                || !CastingResourceService.stage(player,
                        vectorregnum.core.casting.ReagentKind.MANA, 1)) {
            throw new IllegalStateException("priority-22 ritual resource staging failed");
        }
        CircleAuthoringService.quote(player, vectorregnum.core.casting.CastingMethod.RITUAL);
        CastingResourceService.clearStaged(player);

        CircleAuthoringService.loadVmStarter(player);
        var circle = CircleAuthoringService.session(player).current();
        var typedCompilation = CircleAuthoringService.compile(player);
        if (typedCompilation.hasErrors()) {
            throw new IllegalStateException("typed authored circle visual preflight failed");
        }

        var probe = NeoForgeVmService.perceptionProbe(player, 16.0);
        if (probe.status() != vectorregnum.core.vm2.TickResult.Status.HALTED
                || ProgressionSpellLibrary.ALL.size() != 20) {
            throw new IllegalStateException("vm2/library automated visual preflight failed");
        }

        CastService.cast(player, SpellPresets.FIREBOLT, false);
        CastService.cast(player, SpellPresets.ICE_NOVA, false);
        if (!LibrarySpellService.castForShowcase(player, "stone_aegis")
                || !LibrarySpellService.castForShowcase(player, "featherfall")
                || !LibrarySpellService.castForShowcase(player, "redstone_oracle")) {
            throw new IllegalStateException("priority-23 persistent-effect visual preflight failed");
        }
        // The priority-24 proof launches from the delayed persistent checkpoint,
        // after the earlier invocation preludes have expired. Staging every cue
        // on one tick makes the test obscure its own truth telegraphs.
        PENDING_PERSISTENT.put(player.getUUID(), 60);
        // Let the bounded spell/circle cues finish before presenting the
        // canonical grid. This makes the automated visual proof repeatable.
        PENDING_PALETTE.put(player.getUUID(),
                SpellVisualManager.DEV_SHOWCASE_DURATION_TICKS + 40);
        player.sendSystemMessage(Component.literal("VECTOR-REGNUM • PRIORITY 23 PERSISTENT MAGIC CHECKPOINT")
                .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD), false);
        int playerSchema = player.getData(PlayerAttachmentContent.PLAYER_DATA_SCHEMA);
        if (playerSchema != PlayerDataMigration.CURRENT_SCHEMA) {
            throw new IllegalStateException("player attachment schema did not persist migration");
        }
        VectorRegnumMod.LOGGER.info(
                "VISUAL_CHECKPOINT_READY milestone=priority_23 player={} circle_sigils={} "
                        + "library_spells={} automation_relay={} vm_status={} vm_cost={} duration_ticks={} "
                        + "persistence_claim={} player_schema={} create_renderer_probe={} "
                        + "element_palette_count=14 affinity_matrix=100,75,50,25 opposed_floor=25 "
                        + "natural_element=server_authoritative channel_attunement={} "
                        + "casting_methods=6 reagent_kinds=4 ritual_offering=quartz field_manual=" + TutorialGuide.CURRENT_GUIDE_VERSION + " "
                        + "persistent_contracts=queued five_spell_expansion=5",
                player.getGameProfile().getName(),
                circle.sigils().size(),
                ProgressionSpellLibrary.ALL.size(),
                player.serverLevel().getBlockState(relayPos).is(AutomationContent.automationRelay()),
                probe.status(),
                probe.cost().total(),
                SpellVisualManager.DEV_SHOWCASE_DURATION_TICKS,
                persistenceClaim,
                playerSchema,
                createRendererProbe,
                ManaData.channelAffinity(player).getSerializedName());
    }

    private static void launchPriority24Showcase(ServerPlayer player) {
        if (!NeoForgeVmService.launchPriority24Demo(player, outcome -> {
            if (outcome != vectorregnum.core.casting.ResourceEscrow.Outcome.SUCCESS) {
                throw new IllegalStateException(
                        "priority-24 shared-control visual demo settled as " + outcome);
            }
            player.sendSystemMessage(Component.literal(
                            "VECTOR-REGNUM • PRIORITY 24 SHARED CONTROL CHECKPOINT")
                    .withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD), false);
            VectorRegnumMod.LOGGER.info(
                    "VISUAL_CHECKPOINT_READY milestone=priority_24 player={} "
                            + "shared_stack=atomic branch_order=stable_server_tick "
                            + "variables=64 iterators=16 iterator_steps=1024 "
                            + "active_branches=8 total_branches=32 signals=128 "
                            + "outputs=64 output_chars=256 field_manual=" + TutorialGuide.CURRENT_GUIDE_VERSION + " "
                            + "command=\"/vectorregnum vm control_demo\"",
                    player.getGameProfile().getName());
            launchPriority25Showcase(player);
        })) {
            throw new IllegalStateException("priority-24 shared-control visual preflight failed");
        }
    }

    private static void launchPriority25Showcase(ServerPlayer player) {
        player.sendSystemMessage(Component.literal(
                        "VECTOR-REGNUM • PRIORITY 25 COOPERATIVE RITUAL CONTRACT")
                .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD), false);
        player.sendSystemMessage(Component.literal(
                        "SPLIT / REPLICATE • exact approval per contributor • atomic escrow")
                .withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD), false);
        player.sendSystemMessage(Component.literal(
                        "Authored lesson • live multiplayer execution is proven by 5 production GameTests")
                .withStyle(ChatFormatting.GRAY), false);
        VectorRegnumMod.LOGGER.info(
                "VISUAL_CHECKPOINT_READY milestone=priority_25 player={} source=authored_contract "
                        + "minimum_participants=2 modes=split,replicate exact_terms=true "
                        + "atomic_escrow=true restart_safe=true prestart_refund=exactly_once "
                        + "multiplayer_execution_proof=5_gametests field_manual=" + TutorialGuide.CURRENT_GUIDE_VERSION + " "
                        + "command=\"/vectorregnum ritual status\"",
                player.getGameProfile().getName());
        launchPriority26Showcase(player);
    }

    private static void launchPriority26Showcase(ServerPlayer player) {
        player.sendSystemMessage(Component.literal(
                        "VECTOR-REGNUM • PRIORITY 26 RECOVERED-MECHANIC SAFETY")
                .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD), false);
        player.sendSystemMessage(Component.literal(
                        "RENDER-ONLY • DISRUPTION • ATTENTION • DETERMINISTIC WILD MAGIC")
                .withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD), false);
        player.sendSystemMessage(Component.literal(
                        "Truth telegraphs remain visible when optional sensory layers are reduced")
                .withStyle(ChatFormatting.GRAY), false);
        VectorRegnumMod.LOGGER.info(
                "VISUAL_CHECKPOINT_READY milestone=priority_26 player={} "
                        + "capabilities=render_only,spell_disruption,forced_attention,wild_magic "
                        + "range=32 duration_ticks=1200 targets=16 attention_ticks=40 "
                        + "disruption_window=10 deterministic=true truth_telegraph=true "
                        + "accessibility=local_versioned field_manual=" + TutorialGuide.CURRENT_GUIDE_VERSION + " "
                            + "gametest_proof=3 command=\"/vectorregnum ritual status\"",
                player.getGameProfile().getName());
        launchPriority27Showcase(player);
    }

    private static void launchPriority27Showcase(ServerPlayer player) {
        player.sendSystemMessage(Component.literal(
                        "VECTOR-REGNUM • PRIORITY 27 OPTIONAL SMP API V1")
                .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD), false);
        player.sendSystemMessage(Component.literal(
                        "ORIGINS • COMBAT • PROGRESSION • WORLD/STORY • ADMIN • MODPACK")
                .withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD), false);
        player.sendSystemMessage(Component.literal(
                        "No companion dependency • bounded snapshots, providers, queries, and events")
                .withStyle(ChatFormatting.GRAY), false);
        VectorRegnumMod.LOGGER.info(
                "VISUAL_CHECKPOINT_READY milestone=priority_27 player={} api_version=1 "
                        + "domains=6 optional=true companion_dependencies=0 providers=8 "
                        + "story_listeners=8 query_radius=64 query_entries=256 "
                        + "server_authoritative=true gametest_proof=6 field_manual=" + TutorialGuide.CURRENT_GUIDE_VERSION,
                player.getGameProfile().getName());
        launchPriority28Showcase(player);
    }

    private static void launchPriority28Showcase(ServerPlayer player) {
        player.sendSystemMessage(Component.literal(
                        "VECTOR-REGNUM • PRIORITY 28 BALANCE + HARDENING")
                .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD), false);
        player.sendSystemMessage(Component.literal(
                        "20 SPELLS • 4 AFFINITY BANDS • SERVER CONFIG • BOUNDED LOAD")
                .withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD), false);
        player.sendSystemMessage(Component.literal(
                        "Scripted survival/multiplayer proof + isolated target-pack gate")
                .withStyle(ChatFormatting.GRAY), false);
        vectorregnum.core.casting.CastingPolicy policy = CastingResourceService.policy();
        VectorRegnumMod.LOGGER.info(
                "VISUAL_CHECKPOINT_READY milestone=priority_28 player={} library_spells={} "
                        + "affinity_bands=100,75,50,25 config=server "
                        + "reagent_potency=5,4,1,0.15 floors={},{},{},{} "
                        + "survival_multiplayer=production_gametests abuse=bounded "
                        + "profile=deterministic target_pack=isolated_hermes release_priority=29",
                player.getGameProfile().getName(), ProgressionSpellLibrary.ALL.size(),
                policy.floors().mana(), policy.floors().castingTime(),
                policy.floors().upkeep(), policy.floors().instability());
        launchPriority29Showcase(player);
    }

    private static void launchPriority29Showcase(ServerPlayer player) {
        player.sendSystemMessage(Component.literal("VECTOR-REGNUM • NEOFORGE ALPHA")
                .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD), false);
        player.sendSystemMessage(Component.literal(
                        "20 SPELLS • SURVIVAL MANUAL • ORIGINAL ART • ENGLISH / ESPAÑOL")
                .withStyle(ChatFormatting.AQUA), false);
        player.sendSystemMessage(Component.literal(
                        "V: circle editor • K: Ponder • O: sensory settings • /vectorregnum guide")
                .withStyle(ChatFormatting.GRAY), false);
        VectorRegnumMod.LOGGER.info(
                "VISUAL_CHECKPOINT_READY milestone=priority_29 player={} "
                        + "library_spells={} field_manual=" + TutorialGuide.CURRENT_GUIDE_VERSION + " locales=en_us,es_es "
                        + "release_channel=beta survival=guided art=original",
                player.getGameProfile().getName(), ProgressionSpellLibrary.ALL.size());
    }

    private static void tickPersistentCheckpoint(MinecraftServer server) {
        Iterator<Map.Entry<UUID, Integer>> iterator = PENDING_PERSISTENT.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<UUID, Integer> entry = iterator.next();
            int ticks = entry.getValue() - 1;
            if (ticks > 0) {
                entry.setValue(ticks);
                continue;
            }
            iterator.remove();
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null) continue;
            var contracts = PersistentEffectService.ownedBy(player);
            if (contracts.isEmpty()) {
                throw new IllegalStateException(
                        "priority-23 showcase produced no durable persistent-effect contract");
            }
            double upkeep = contracts.stream()
                    .mapToDouble(vectorregnum.core.effect.PersistentEffectContract::prepaidUpkeep)
                    .sum();
            player.sendSystemMessage(Component.literal(String.format(java.util.Locale.ROOT,
                            "PERSISTENT MAGIC • %d active contract(s) • %.2f μ escrow left",
                            contracts.size(), upkeep))
                    .withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD), false);
            VectorRegnumMod.LOGGER.info(
                    "PERSISTENT_EFFECT_CHECKPOINT_READY player={} contracts={} upkeep_remaining={} "
                    + "saved_data={} field_manual=" + TutorialGuide.CURRENT_GUIDE_VERSION + " command=\"/vectorregnum effect status\"",
                    player.getGameProfile().getName(), contracts.size(), upkeep,
                    vectorregnum.neoforge.effect.PersistentEffectSavedData.FILE_ID);
            launchPriority24Showcase(player);
        }
    }

    private static void tickThermal(MinecraftServer server) {
        PENDING_THERMAL.replaceAll((id, ticks) -> ticks - 1);
        PENDING_THERMAL.forEach((id, ticks) -> {
            if (ticks > 320 || ticks % (ticks > 240 ? 10 : 20) != 0) return;
            var player = server.getPlayerList().getPlayer(id);
            if (player == null) return;
            if (ticks == 120) VectorRegnumMod.LOGGER.info("THERMAL_PREVIEW_READY duration_ticks=120");
            Vec3 forward = player.getViewVector(1).normalize();
            Vec3 right = forward.cross(new Vec3(0, 1, 0)).normalize();
            if (right.lengthSqr() < .5) right = new Vec3(1, 0, 0);
            Vec3 up = right.cross(forward).normalize();
            Vec3 center = player.getEyePosition().add(forward.scale(1.8));
            if (ticks > 240) {
                if (ticks == 320) VectorRegnumMod.LOGGER.info("MOTION_PREVIEW_READY");
                var rest = vectorregnum.core.vm2.Vector3.ZERO;
                var pair = new vectorregnum.core.physics.Motion.Frame(1, rest, 1.5, rest)
                        .push(new vectorregnum.core.vm2.Vector3(1, 0, 0), .52, 52);
                var axis = right.add(up.scale(.22)).normalize();
                ServerTraces.motion(player.serverLevel(), center, axis.scale(pair.velocity().x()), false);
                ServerTraces.motion(player.serverLevel(), center, axis.scale(pair.other().x()), false);
                ServerTraces.motion(player.serverLevel(), center.subtract(right.scale(.64)).subtract(up.scale(.5)),
                        right.scale(.46), true);
                return;
            }
            if (ticks > 180) {
                if (ticks == 240) VectorRegnumMod.LOGGER.info("THERMAL_DIAL_READY");
                ThermalEnvironment.frost(player.serverLevel(), ServerTraces.nextInstanceId(), center.add(0, -.56, 0), 64);
                var face = player.getNearestViewDirection().getOpposite();
                ServerTraces.thermalDial(player.serverLevel(), center.subtract(right.scale(.56)), face, 128);
                ServerTraces.thermalDial(player.serverLevel(), center.add(right.scale(.56)), face, 640);
                return;
            }
            if (ticks > 120) {
                if (ticks == 180) VectorRegnumMod.LOGGER.info("THERMAL_CONTACT_READY");
                ThermalContact.trace(player.serverLevel(), center.add(0, -.28, 0), 48);
                return;
            }
            // A physical link is exactly one cardinal block. The old camera-relative
            // 0.8-block sample failed that check and only exercised the decorative ribbon.
            Vec3 across = Vec3.atLowerCornerOf(player.getDirection().getClockWise().getNormal());
            Vec3 vertical = new Vec3(0, 1, 0);
            Vec3 junction = center.subtract(right.scale(.18)).add(up.scale(.16));
            if (ticks > 60) {
                ServerTraces.heatFlow(player.serverLevel(), junction, junction.subtract(across), vertical, 64, 0);
                ServerTraces.heatFlow(player.serverLevel(), junction, junction.add(across), vertical, 8, 0);
                ServerTraces.heatFlow(player.serverLevel(), junction, junction.subtract(vertical), across, -72, 0);
                return;
            }
            // Use real conduction math on temporary cells without modifying the development world.
            var path = Energy.apply(0, Energy.Cell.ambient(0), Energy.Material.COPPER,
                    link -> new Energy.Contact(Energy.Cell.ambient(0), Energy.Material.COPPER),
                    java.util.List.of(new Energy.Step(Energy.Op.HEAT, 256),
                            new Energy.Step(Energy.Op.SPAN, 3), new Energy.Step(Energy.Op.CONDUCT, 128)));
            if (ticks == 60) VectorRegnumMod.LOGGER.info("THERMAL_PATH_READY segments={}", path.flows().size());
            if (ticks == 0) PENDING_ADVANCED.put(id, 301);
            for (var entry : path.flows().entrySet()) {
                var link = entry.getKey();
                Vec3 start = junction.add(across.scale(-link.to().y() - 2.5));
                ServerTraces.heatFlow(player.serverLevel(), start, start.add(across), vertical,
                        entry.getValue(), path.upstream(link));
            }
        });
        PENDING_THERMAL.values().removeIf(ticks -> ticks <= 0);
    }

    /** Separate seven-second capture windows, after all the existing previews. */
    private static void tickAdvancedPreview(MinecraftServer server) {
        PENDING_ADVANCED.replaceAll((id, ticks) -> ticks - 1);
        PENDING_ADVANCED.forEach((id, ticks) -> {
            if (ticks > 280 || ticks % 5 != 0) return;
            var player = server.getPlayerList().getPlayer(id);
            if (player == null) return;
            if (ticks == 0) {
                FieldSight.preview(player, List.of());
                if ("1".equals(System.getenv("VECTOR_REGNUM_VISUAL_CHECK"))
                        && "1".equals(System.getenv("VECTOR_REGNUM_FIELD_FLOW_CHECK"))
                        && fieldFlowWitness == null && server.getPlayerList().getPlayerCount() == 1) {
                    startFieldFlow(player);
                }
                return;
            }
            Vec3 forward = player.getViewVector(1).normalize();
            Vec3 right = forward.cross(new Vec3(0, 1, 0)).normalize();
            if (right.lengthSqr() < .5) right = new Vec3(1, 0, 0);
            Vec3 up = right.cross(forward).normalize();
            // Use a short, camera-left plane before the staged blocks and
            // opposite the tutorial banner, even at the compact capture size.
            Vec3 center = player.getEyePosition().add(forward.scale(1.8))
                    .add(up.scale(.17)).subtract(right.scale(.40));
            if (ticks > 140) {
                // The last optical packet has expired by the time field sight starts.
                if (ticks < 160 || ticks % 10 != 0) return;
                var glass = Optics.trace(new Vector3(.15, .2, .5), new Vector3(1, .54, 0), 62,
                        (x, y, z) -> x >= 5 || x < 0 ? Optics.Material.OPAQUE
                                : x == 2 ? Optics.Material.GLASS : Optics.Material.AIR);
                var mirror = Optics.trace(new Vector3(.15, .2, .5), new Vector3(1, .42, 0), 62,
                        (x, y, z) -> x < 0 ? Optics.Material.OPAQUE
                                : x == 2 ? Optics.Material.MIRROR : Optics.Material.AIR);
                if (ticks == 280) {
                    VectorRegnumMod.LOGGER.info(
                            "OPTICS_PREVIEW_READY duration_ticks=140 glass_segments={} mirror_segments={}",
                            glass.segments().size(), mirror.segments().size());
                }
                drawOpticalSample(player.serverLevel(), glass, center.subtract(right.scale(.88))
                        .add(up.scale(.025)), right, up, forward);
                drawOpticalSample(player.serverLevel(), mirror, center.subtract(right.scale(.44))
                        .subtract(up.scale(.65)), right, up, forward);
                return;
            }
            if (ticks == 140) VectorRegnumMod.LOGGER.info("FIELD_SIGHT_PREVIEW_READY duration_ticks=140 synthetic=true");
            // Fabricated renderer illustration only: no runtime field or player skill.
            var first = new FieldSight.FieldView(center.subtract(right.scale(.33)),
                    right.add(up.scale(.22)).normalize(), .79, .25, -.54, .24, FieldGeometry.Falloff.LINEAR);
            var second = new FieldSight.FieldView(center.add(right.scale(.33)).add(up.scale(.08)),
                    right.scale(-1).add(up.scale(.16)).normalize(), .75, .22, -.41, .24, FieldGeometry.Falloff.QUADRATIC);
            FieldSight.preview(player, List.of(first, second));
        });
        PENDING_ADVANCED.values().removeIf(ticks -> ticks <= 0);
    }

    private static void startFieldFlow(ServerPlayer player) {
        try {
            fieldFlowWitness = new FieldFlowWitness(player);
            fieldFlowWitness.prepare();
        } catch (RuntimeException failure) {
            VectorRegnumMod.LOGGER.warn("FIELD_FLOW_PAID_ABORT {}", failure.getMessage());
            finishFieldFlow("aborted");
        }
    }

    private static void finishFieldFlow(String reason) {
        var witness = fieldFlowWitness;
        fieldFlowWitness = null;
        if (witness != null) witness.close(reason);
    }

    /** Paid bare casts feed the normal authority/LOS/subscription pipeline. No preview packet here. */
    private static final class FieldFlowWitness {
        private static final String PRACTICE = "vector_regnum.field_practice";
        private static final String TEACHING = "vector_regnum.teaching_v1";
        private static final int SIGHT_WAIT_END = 460;
        private static final int PHASE_TICKS = 175;
        private static final int RADIUS = 4;
        private static final int DURATION = 100;

        private final ServerPlayer player;
        private final ServerLevel world;
        private final GameType gameMode;
        private final Vec3 returnPos;
        private final float returnYaw, returnPitch;
        private final boolean returnGravity;
        private final double capacity, mana;
        private final long channelLock;
        private final boolean hadPersisted;
        private final Tag priorPractice;
        private final String label;
        private BlockPos anchor;
        private Pig body;
        private int age = -1;
        private int paid;
        private int phaseStartPaid;
        private int windupThrough = -1;
        private boolean started;

        FieldFlowWitness(ServerPlayer player) {
            this.player = player;
            world = player.serverLevel();
            gameMode = player.gameMode.getGameModeForPlayer();
            returnPos = player.position();
            returnYaw = player.getYRot();
            returnPitch = player.getXRot();
            returnGravity = player.isNoGravity();
            capacity = ManaData.capacity(player);
            mana = ManaData.available(player);
            channelLock = player.getData(PlayerAttachmentContent.CHANNEL_LOCK_UNTIL);
            var data = player.getPersistentData();
            hadPersisted = data.contains(Player.PERSISTED_NBT_TAG);
            var persisted = data.getCompound(Player.PERSISTED_NBT_TAG);
            var original = persisted.get(PRACTICE);
            priorPractice = original == null ? null : original.copy();
            label = "Disposable field-flow witness " + player.getUUID();
            // Do not publish lesson rewards or overwrite someone else's enrolled journal.
            require(!persisted.getCompound(TEACHING).getBoolean("enrolled"), "dev player enrolled in fieldwork");
        }

        void prepare() {
            Direction back = player.getDirection().getOpposite();
            BlockPos candidate = null;
            for (int step = 8; step <= 12 && candidate == null; step += 2) {
                var probe = player.blockPosition().relative(back, step).above(3);
                if (clearSite(probe)) candidate = probe;
            }
            require(candidate != null, "no permitted clear loaded test space");
            if (!world.setBlock(candidate, Blocks.AMETHYST_BLOCK.defaultBlockState(), Block.UPDATE_ALL)) {
                throw new IllegalStateException("could not place temporary anchor");
            }
            anchor = candidate;
            started = true;
            body = EntityType.PIG.create(world);
            require(body != null, "could not create temporary body");
            Vec3 rest = fieldCenter().add(0, .1, 0);
            body.moveTo(rest.x, rest.y, rest.z, 0, 0);
            body.setNoAi(true);
            body.setNoGravity(true);
            body.setSilent(true);
            require(world.addFreshEntity(body), "could not stage temporary body");
            player.setGameMode(GameType.SURVIVAL);
            player.setNoGravity(true);
            ManaData.setForTesting(player, 5000, 5000);
            pose(2.2, true);
            require(player.hasLineOfSight(body) && clearSight(fieldCenter()), "the actual field center or body is hidden");
            require(anchor.equals(actualFocus()), "loaded OUTLINE ray does not meet the temporary anchor before training");
            VectorRegnumMod.LOGGER.info("FIELD_FLOW_PAID_TRAINING native_paid_path=true");
        }

        private boolean clearSite(BlockPos probe) {
            if (world.isOutsideBuildHeight(probe.above(4))) return false;
            // Check only this small fixed passage; do not load or clear an arbitrary chunk.
            for (int x = -6; x <= 1; x++) {
                for (int y = 0; y <= 3; y++) {
                    var p = probe.offset(x, y, 0);
                    if (!world.hasChunkAt(p) || !world.getWorldBorder().isWithinBounds(p)) return false;
                    var state = world.getBlockState(p);
                    if (!state.isAir() || !SpellSecurityPolicy.canModifyBlock(player, p, state)) return false;
                }
            }
            return true;
        }

        private Vec3 fieldCenter() { return Vec3.atCenterOf(anchor).add(0, .5, 0); }

        private boolean clearSight(Vec3 target) {
            return world.clip(new ClipContext(player.getEyePosition(), target,
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player)).getType() == HitResult.Type.MISS;
        }

        private void pose(double distance, boolean aimAtAnchor) {
            Vec3 feet = fieldCenter().add(-distance, -.05, 0);
            player.setDeltaMovement(Vec3.ZERO);
            player.setKnownMovement(Vec3.ZERO);
            player.moveTo(feet.x, feet.y, feet.z, -90, 0);
            Vec3 target = aimAtAnchor ? Vec3.atCenterOf(anchor) : fieldCenter().add(.9, .45, 0);
            player.lookAt(EntityAnchorArgument.Anchor.EYES, target);
            player.connection.teleport(feet.x, feet.y, feet.z, player.getYRot(), player.getXRot());
        }

        boolean advance() {
            require(player.isAlive() && !player.isRemoved() && !player.isSpectator()
                    && player.serverLevel() == world && world.getServer().getPlayerList().getPlayerCount() == 1
                    && body != null && body.isAlive()
                    && world.getBlockState(anchor).is(Blocks.AMETHYST_BLOCK), "dev player or cast anchor changed");
            // Keep the proof camera's target body stationary. This witnesses truth geometry,
            // not measured body acceleration; the latter belongs to the physics GameTests.
            Vec3 rest = fieldCenter().add(0, .1, 0);
            body.setPos(rest.x, rest.y, rest.z);
            body.setDeltaMovement(Vec3.ZERO);

            age++;
            if (age <= windupThrough && !anchor.equals(actualFocus())) {
                // Re-pin only our own wind-up if a queued client movement packet changed the aim.
                pose(2.2, true);
            }
            if (age < SIGHT_WAIT_END) {
                if (age < 200 && age % 50 == 0 && !FieldSight.hasSkill(player)) {
                    cast(5, 1, 12);
                    cast(6, 1, 12);
                }
                if (age == 220) {
                    require(FieldSight.hasSkill(player), "normal paid settlement did not earn sight");
                    VectorRegnumMod.LOGGER.info("FIELD_FLOW_PAID_PRESS_J paid_training={} capture_starts_in_ticks=240", paid);
                    player.sendSystemMessage(Component.literal("Paid field-flow witness: press J to toggle your earned Field Sight."), true);
                }
                return true;
            }

            int phase = (age - SIGHT_WAIT_END) / PHASE_TICKS;
            int tick = (age - SIGHT_WAIT_END) % PHASE_TICKS;
            if (phase >= 4) return false;
            String name = switch (phase) {
                case 0 -> "linear_gradient";
                case 1 -> "tilted_linear_cross_quadratic";
                case 2 -> "matched_cancellation";
                case 3 -> "reversed_direction";
                default -> throw new IllegalStateException("invalid visual phase");
            };
            int expected = phase == 1 || phase == 2 ? 2 : 1;
            if (tick == 0) {
                pose(2.2, true);
                phaseStartPaid = paid;
                if (phase == 0 || phase == 1) cast(7, 1, DURATION);
                if (phase == 1) cast(3, 2, DURATION);
                if (phase == 2 || phase == 3) cast(5, 1, DURATION);
                if (phase == 2) cast(6, 1, DURATION);
            } else if (tick == 54) {
                pose(1.45, false);
            } else if (tick == 60) {
                require(paid - phaseStartPaid == expected, "not all rounds reached paid SUCCESS: " + name);
                witness(name, "inside", expected);
            } else if (tick == 81) {
                pose(4.1, false);
            } else if (tick == 87) {
                witness(name, "edge", expected);
            } else if (tick == 159) {
                witness(name, "quiet", 0);
            }
            return true;
        }

        private void witness(String phase, String viewpoint, int expected) {
            var views = FieldSight.visible(player).stream().filter(v -> v.center().equals(fieldCenter())).toList();
            require(views.size() == expected, "actual authorized sight differs at " + phase + "/" + viewpoint
                    + " (visible=" + views.size() + ", paid=" + paid + ")");
            VectorRegnumMod.LOGGER.info(
                    "FIELD_FLOW_PAID_READY phase={} viewpoint={} visible={} paid={} mana={} descriptors={}",
                    phase, viewpoint, views.size(), paid, ManaData.available(player), views);
        }

        private BlockPos actualFocus() {
            Vec3 eye = player.getEyePosition();
            return InstrumentSight.firstLoadedHit(eye, eye.add(player.getViewVector(1).scale(24)),
                            (x, z) -> world.getChunkSource().getChunkNow(x, z) != null,
                            (a, b) -> world.clip(new ClipContext(a, b,
                                    ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player)))
                    .filter(hit -> hit.getType() == HitResult.Type.BLOCK)
                    .map(hit -> hit.getBlockPos()).orElse(null);
        }

        private void probeMotionAdmission(int axis, int profile, int duration) {
            require(anchor.equals(actualFocus()), "wind-up is not aimed at the loaded fixture anchor: " + actualFocus());
            require(SemanticSpellExecutor.motionTarget(player, 3, anchor, null) == body, "unexpected BODY 3 target");
            require(world.getBlockState(anchor).isSolidRender(world, anchor)
                    && SpellSecurityPolicy.canModifyBlock(player, anchor, world.getBlockState(anchor)),
                    "anchor is not a permitted solid support");
            require(SpellSecurityPolicy.canAffectEntity(player, player)
                    && SpellSecurityPolicy.canAffectEntity(player, body, 24) && player.hasLineOfSight(body),
                    "fixed body or payer is not currently permitted");
            // A shaped motion object remains a pure prepared value until publish().
            var check = new MotionCast(player, anchor, null);
            for (var step : List.of(new Energy.Step(Energy.Op.BODY, 3), new Energy.Step(Energy.Op.ANCHOR, 1),
                    new Energy.Step(Energy.Op.FIELD_RADIUS, RADIUS), new Energy.Step(Energy.Op.FIELD_PROFILE, profile),
                    new Energy.Step(Energy.Op.AXIS, axis), new Energy.Step(Energy.Op.THRUST, duration))) {
                try {
                    check.apply(step, Energy.AMBIENT);
                } catch (Energy.InvalidRoute invalid) {
                    throw new IllegalStateException("dry motion admission " + step.op() + ": " + invalid.getMessage(), invalid);
                }
            }
            check.validate();
        }

        private void cast(int axis, int profile, int duration) {
            windupThrough = age + 45;
            probeMotionAdmission(axis, profile, duration);
            var sigils = new ArrayList<PlacedSigil>();
            sigil(sigils, "BODY", 3);
            sigil(sigils, "ANCHOR", 1);
            sigil(sigils, "FIELD_RADIUS", RADIUS);
            sigil(sigils, "FIELD_PROFILE", profile);
            sigil(sigils, "AXIS", axis);
            sigil(sigils, "THRUST", duration);
            sigils.add(new PlacedSigil(new CircleCoordinate(0, sigils.size()), "EXECUTE"));
            MagicCircle circle = new MagicCircle(1, "paid_flow_witness", label, 1, 8, sigils);
            require(CircleAuthoringService.activateCircleAt(player, circle, true, player.getEyePosition(),
                    CastingMethod.BARE, false, ItemStack.EMPTY, outcome -> {
                        if (outcome == ResourceEscrow.Outcome.SUCCESS) paid++;
                        else {
                            String diagnostic = "dry admission still valid";
                            try {
                                probeMotionAdmission(axis, profile, duration);
                            } catch (RuntimeException reason) {
                                diagnostic = reason.getMessage();
                            }
                            VectorRegnumMod.LOGGER.warn("FIELD_FLOW_PAID_TERMINAL outcome={} diagnostic={}",
                                    outcome, diagnostic);
                        }
                    }), "authored paid circle not admitted");
        }

        private static void sigil(List<PlacedSigil> sigils, String opcode, int value) {
            sigils.add(new PlacedSigil(new CircleCoordinate(0, sigils.size()), "VM_" + opcode,
                    List.of(new CircleValue.NumberValue(Integer.toString(value)))));
        }

        void close(String reason) {
            if (!started) return;
            NeoForgeVmService.cancelLabel(label, "finished disposable field-flow witness");
            if (body != null) body.discard();
            if (anchor != null && world.hasChunkAt(anchor) && world.getBlockState(anchor).is(Blocks.AMETHYST_BLOCK)) {
                world.removeBlock(anchor, false);
            }
            ManaData.setForTesting(player, capacity, mana);
            player.setData(PlayerAttachmentContent.CHANNEL_LOCK_UNTIL, channelLock);
            var data = player.getPersistentData();
            var persisted = data.getCompound(Player.PERSISTED_NBT_TAG);
            if (priorPractice == null) persisted.remove(PRACTICE);
            else persisted.put(PRACTICE, priorPractice);
            if (!hadPersisted && persisted.isEmpty()) data.remove(Player.PERSISTED_NBT_TAG);
            else data.put(Player.PERSISTED_NBT_TAG, persisted);
            player.setGameMode(gameMode);
            player.setNoGravity(returnGravity);
            player.setDeltaMovement(Vec3.ZERO);
            if (player.serverLevel() == world && !player.isRemoved()) {
                player.connection.teleport(returnPos.x, returnPos.y, returnPos.z, returnYaw, returnPitch);
            }
            VectorRegnumMod.LOGGER.info("FIELD_FLOW_PAID_CLEANUP reason={} paid={}", reason, paid);
        }

        private static void require(boolean valid, String reason) {
            if (!valid) throw new IllegalStateException(reason);
        }
    }

    /** Run real ray math in a temporary local material grid, then place its geometry in view. */
    private static void drawOpticalSample(ServerLevel level, Optics.Trace trace, Vec3 origin,
            Vec3 right, Vec3 up, Vec3 forward) {
        var display = trace.segments().stream().map(segment -> new Optics.Segment(
                opticalSamplePoint(segment.from(), origin, right, up, forward),
                opticalSamplePoint(segment.to(), origin, right, up, forward),
                segment.energy(), segment.material())).toList();
        ServerTraces.optical(level, new Optics.Trace(display, trace.x(), trace.y(), trace.z(),
                trace.remaining(), trace.lost(), trace.stop()));
    }

    private static Vector3 opticalSamplePoint(Vector3 point, Vec3 origin, Vec3 right, Vec3 up, Vec3 forward) {
        double scale = .31;
        Vec3 display = origin.add(right.scale(point.x() * scale)).add(up.scale(point.y() * scale))
                .add(forward.scale((point.z() - .5) * scale));
        return new Vector3(display.x, display.y, display.z);
    }

    private static void tickPalette(MinecraftServer server) {
        Iterator<Map.Entry<UUID, Integer>> iterator = PENDING_PALETTE.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<UUID, Integer> entry = iterator.next();
            int ticks = entry.getValue() - 1;
            if (ticks > 0) {
                entry.setValue(ticks);
                continue;
            }
            iterator.remove();
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player != null) {
                stageElementPalette(player);
                PENDING_THERMAL.put(player.getUUID(), SpellVisualManager.DEV_SHOWCASE_DURATION_TICKS + 340);
                VectorRegnumMod.LOGGER.info(
                        "ELEMENT_PALETTE_READY player={} count=14 duration_ticks={}",
                        player.getGameProfile().getName(),
                        SpellVisualManager.DEV_SHOWCASE_DURATION_TICKS);
            }
        }
    }

    /** Stages every canonical element through the authoritative trace choke point. */
    private static void stageElementPalette(ServerPlayer player) {
        ServerLevel world = player.serverLevel();
        Vec3 forward = player.getViewVector(1.0F).normalize();
        Vec3 right = forward.cross(new Vec3(0.0, 1.0, 0.0));
        if (right.lengthSqr() < 1.0e-6) right = new Vec3(1.0, 0.0, 0.0);
        else right = right.normalize();
        Vec3 up = right.cross(forward).normalize();
        // Keep the proof grid in front of the fixed showcase wall and inside a
        // normal field of view so all fourteen entries are inspectable at once.
        Vec3 center = player.getEyePosition().add(forward.scale(1.5)).add(up.scale(0.25));
        PresentationElement[] elements = {
                PresentationElement.ARCANE, PresentationElement.FIRE, PresentationElement.ICE,
                PresentationElement.VOID, PresentationElement.WATER, PresentationElement.AIR,
                PresentationElement.EARTH, PresentationElement.LIGHTNING, PresentationElement.TIME,
                PresentationElement.SPACE, PresentationElement.LIGHT, PresentationElement.DARK,
                PresentationElement.NATURE, PresentationElement.SOUND};
        for (int index = 0; index < elements.length; index++) {
            double horizontal = (index % 7 - 3) * 0.28;
            double vertical = index < 7 ? 0.22 : -0.22;
            Vec3 point = center.add(right.scale(horizontal)).add(up.scale(vertical));
            ServerTraces.motes(world, point, PresentationParticleStyle.MOTES,
                    elements[index], 0.12F, 0.70F,
                    SpellVisualManager.DEV_SHOWCASE_DURATION_TICKS);
        }
    }

    private static void giveIfMissing(ServerPlayer player, Item item, ItemStack stack) {
        if (!player.getInventory().contains(candidate -> candidate.is(item))) {
            player.getInventory().add(stack);
        }
    }

    private static void stageIfAir(ServerLevel world, BlockPos pos, Block block) {
        if (!world.isEmptyBlock(pos)) return;
        BlockState previous = world.getBlockState(pos);
        world.setBlock(pos, block.defaultBlockState(), Block.UPDATE_ALL);
        STAGED_BLOCKS.add(new StagedBlock(world, pos.immutable(), previous, block));
    }

    private static boolean stageOptionalBlock(ServerLevel world, BlockPos pos,
            ResourceLocation blockId) {
        Block block = BuiltInRegistries.BLOCK.getOptional(blockId).orElse(null);
        if (block == null) return false;
        stageIfAir(world, pos, block);
        return world.getBlockState(pos).is(block);
    }

    private record StagedBlock(ServerLevel world, BlockPos pos, BlockState previous,
            Block expected) {
    }

}
