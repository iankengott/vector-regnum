package vectorregnum.neoforge;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.casting.CastCost;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CirclePersistence;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.core.circle.SpellArtifact;
import vectorregnum.core.circle.SpellArtifactPersistence;
import vectorregnum.core.physics.Energy;
import vectorregnum.neoforge.FreshSurvivalFieldworkGameTests.Fieldwork;
import vectorregnum.neoforge.multiplayer.ClaimSavedData;
import vectorregnum.neoforge.multiplayer.MultiplayerLifecycleService;

/**
 * Priority 31/33: installed carved tablets cross a graceful GameTest server stop, including
 * replacement before and after the restart. Two JVMs share only the saved world and a receipt
 * the runner copies from the first log.
 *
 * <p>The tablet keeps no owner. Authorization is per activator through claims and
 * {@code SpellSecurityPolicy}, and the activating player pays. With no claim on the site a
 * non-owner may therefore activate it and pays from the visitor's own wallet. This trial asserts
 * exactly that observed policy and nothing about claims beyond the absence of a claim.
 *
 * <p>Write phase: a survival owner places a real tablet item at the primary site, activates it
 * once (installing it), and waits for the paid cast to settle. At a second site in the same
 * structure, the owner also installs and settles a stale tablet, removes it through the server
 * block-removal path (carved tablets have bedrock hardness in survival), places and settles a
 * replacement tablet with a distinct program, then logs out.
 *
 * <p>Read phase: a visitor loads both sites, nothing may replay, then the visitor activates the
 * primary tablet once and pays once while the owner's saved wallet stays untouched. The owner
 * returns and pays exactly one more write-equal debit on the primary tablet with no duplicate
 * payment, then logs out. With the owner offline, a non-owner replacer activates the pre-restart
 * replacement at the second site and replaces the restored primary tablet with a new program,
 * proving neither replacement can execute the stale program or charge the offline owner.
 */
@EventBusSubscriber(modid = VectorRegnumMod.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
@PrefixGameTestTemplate(false)
public final class TabletRestartGameTests {
    private static final String NS = "vector_regnum_tablet_restart_trial";
    private static final BlockPos TABLET = new BlockPos(5, 3, 3);
    private static final BlockPos OWNER_FEET = new BlockPos(2, 4, 3);
    private static final BlockPos REPLACED_TABLET = new BlockPos(5, 3, 6);
    private static final BlockPos REPLACED_FEET = new BlockPos(3, 4, 6);
    private static final String PROGRAM_NAME = "tablet-carving";
    private static final String REPLACEMENT_PROGRAM_NAME = "tablet-replacement";
    private static final String PAYLOAD_KEY = "vector_regnum_artifact";
    private static final InteractionHand HAND = InteractionHand.MAIN_HAND;
    private static final int HEAT = 32;
    private static final int REPLACEMENT_HEAT = 16;
    /** Whole-second thermal decay may shift one reading by a unit or two between sample and cast. */
    private static final int HEAT_SLACK = 3;
    private static final double FIXTURE_MANA = 5_000.0;
    private static final double EPS = 1.0e-6;
    private static final int OBSERVE_TICKS = 20;
    private static final int QUIET_TICKS = 40;

    private TabletRestartGameTests() {
    }

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        if (NS.equals(System.getProperty("neoforge.enabledGameTestNamespaces")))
            event.register(TabletRestartGameTests.class);
    }

    @GameTest(templateNamespace = NS, template = "empty", timeoutTicks = 1_800)
    public static void tabletCrossesGracefulRestart(GameTestHelper test) throws IOException {
        var rawId = System.getenv("VR_TABLET_ID");
        var phase = System.getenv("VR_TABLET_PHASE");
        if (rawId == null || phase == null) throw new IllegalArgumentException("VR_TABLET_ID and VR_TABLET_PHASE required");
        var id = UUID.fromString(rawId);
        var owner = UUID.nameUUIDFromBytes(("tablet-owner/" + id).getBytes(StandardCharsets.UTF_8));
        switch (phase) {
            case "write" -> new Write(test, id, owner).start();
            case "read" -> new Read(test, id, owner, receipt(id)).start();
            default -> throw new IllegalArgumentException("Expected write or read");
        }
    }

    // ------------------------------------------------------------------ write

    private static final class Write {
        private final GameTestHelper test;
        private final UUID id;
        private final UUID owner;
        private final BlockPos site;
        private final BlockPos site2;
        private final String artifactId;
        private final String staleArtifactId;
        private final String preReplacementArtifactId;
        private Fieldwork f;
        private CastCost quote;
        private CastCost replacementQuote;
        private double wallet0;
        private double wallet1;
        private double walletFinal;
        private double debit;
        private double repDebit;
        private int heat0;
        private int heat1;
        private int repHeatDelta;

        Write(GameTestHelper test, UUID id, UUID owner) {
            this.test = test;
            this.id = id;
            this.owner = owner;
            this.site = test.absolutePos(TABLET);
            this.site2 = test.absolutePos(REPLACED_TABLET);
            this.artifactId = "tablet-restart-" + id;
            this.staleArtifactId = "tablet-stale-" + id;
            this.preReplacementArtifactId = "tablet-pre-replacement-" + id;
        }

        void start() {
            var level = test.getLevel();
            test.assertTrue(Files.notExists(playerFile(level, owner)), "fresh disposable owner profile");
            f = new Fieldwork(test, owner);
            guard(f::close, this::setup);
        }

        private void setup() {
            var level = test.getLevel();
            f.player.setGameMode(GameType.SURVIVAL);
            f.player.setNoGravity(true);
            test.assertTrue(!f.player.hasPermissions(2) && !f.player.isCreative(), "ordinary survival owner");
            // One permanent natural element so the cost does not depend on a random first-join roll.
            f.player.setData(PlayerAttachmentContent.NATURAL_ELEMENT, "FIRE");
            stowHands(test, f.player);
            // Same physical layout as TabletReplacementGameTests: amethyst support over obsidian.
            test.setBlock(TABLET.below(), Blocks.AMETHYST_BLOCK);
            test.setBlock(TABLET.below().below(), Blocks.OBSIDIAN);
            test.setBlock(TABLET, Blocks.AIR);
            test.setBlock(REPLACED_TABLET.below(), Blocks.AMETHYST_BLOCK);
            test.setBlock(REPLACED_TABLET.below().below(), Blocks.OBSIDIAN);
            test.setBlock(REPLACED_TABLET, Blocks.AIR);
            // The saved position of the owner is next to the tablet, so a later login reloads the site.
            moveTo(level, f.player, test.absolutePos(OWNER_FEET));
            // Fixture funding: the owner receives a test balance. This trial measures restart
            // behaviour, not survival supply, so the balance is not balance evidence.
            ManaData.setForTesting(f.player, FIXTURE_MANA, FIXTURE_MANA);
            quote = bestEffortQuote(f, id, PROGRAM_NAME, HEAT);
            var ready = SpellArtifact.tablet(artifactId, circle(PROGRAM_NAME, HEAT));
            f.player.setItemInHand(HAND, CircleAuthoringService.createArtifactStack(ready));
            // Real player path: place the carved tablet item against the top of the support block.
            test.assertTrue(click(level, f.player, site.below(), Direction.UP).consumesAction(),
                    "ordinary item placement creates the carving");
            test.assertTrue(f.player.getMainHandItem().isEmpty(), "placement consumed the actual tablet item");
            var tablet = tablet(level, site);
            test.assertTrue(tablet != null && level.getBlockState(site).is(SpellMediaContent.carvedTablet()),
                    "carved tablet block entity placed at " + site.toShortString());
            test.assertValueEqual(artifact(level, tablet), ready, "physical placement installed the complete ready item data");
            test.assertTrue(tablet.mayActivate(f.player), "live survival owner may use this carving");
            heat0 = heat(level, site.below());
            test.assertTrue(heat0 >= Energy.AMBIENT, "thermal plate readable: " + heat0);
            wallet0 = ManaData.available(f.player);
            test.assertTrue(Math.abs(wallet0 - FIXTURE_MANA) < EPS, "fixture wallet: " + wallet0);
            step(id, "write_placed", "owner=" + owner + " site=" + site.toShortString() + " heat=" + heat0
                    + " wallet=" + wallet0 + " quote=" + (quote == null ? "unavailable" : quote.mana()));
            test.assertTrue(click(level, f.player, site, Direction.WEST).consumesAction(),
                    "ordinary block click starts the first casting");
            test.assertTrue(ManaData.available(f.player) < wallet0, "activation reserved real mana");
            await(test, f::close, () -> {
                var t = tablet(level, site);
                return t != null && artifact(level, t).successfulActivations() == 1L
                        && CastingResourceService.activeCount(owner) == 0 && !NeoForgeVmService.hasActiveSpell(owner);
            }, 200, () -> "first paid activation to settle: " + describe(level),
                    () -> test.runAfterDelay(2, () -> guard(f::close, this::settled)));
        }

        private void settled() {
            var level = test.getLevel();
            var tablet = tablet(level, site);
            var a = artifact(level, tablet);
            wallet1 = ManaData.available(f.player);
            debit = wallet0 - wallet1;
            heat1 = heat(level, site.below());
            test.assertValueEqual(a.successfulActivations(), 1L, "one successful activation");
            test.assertValueEqual(a.state(), SpellArtifact.State.INSTALLED, "first activation installed the tablet");
            test.assertValueEqual(a.medium(), vectorregnum.core.circle.SpellMedium.TABLET, "tablet medium");
            var anchor = a.installedAt().orElseThrow();
            test.assertTrue(anchor.dimension().equals(level.dimension().location().toString())
                    && anchor.x() == site.getX() && anchor.y() == site.getY() && anchor.z() == site.getZ(),
                    "anchor is the physical site: " + anchor);
            int delta = heat1 - heat0;
            test.assertTrue(delta >= HEAT - HEAT_SLACK && delta <= HEAT,
                    "paid thermal plan warmed the plate by its heat parameter: " + delta + " (" + heat0 + " -> " + heat1 + ")");
            test.assertTrue(debit > 0.0, "one real debit: " + debit);
            if (quote != null) test.assertTrue(Math.abs(debit - quote.mana()) < EPS,
                    "debit equals the quoted mana: debit=" + debit + " quote=" + quote.mana());
            test.assertValueEqual(CastingResourceService.activeCount(owner), 0, "no outstanding hold");
            test.assertFalse(NeoForgeVmService.hasActiveSpell(owner), "no running spell");
            step(id, "write_paid", "debit=" + debit + " quote=" + (quote == null ? "unavailable" : quote.mana())
                    + " heat0=" + heat0 + " heat1=" + heat1 + " wallet=" + wallet1 + " " + brief(a));
            installStaleForReplacement();
        }

        /**
         * Installs and settles a stale tablet at {@code site2}, then replaces it with a distinct
         * program before shutdown so the replacement itself crosses the two-process restart.
         */
        private void installStaleForReplacement() {
            var level = test.getLevel();
            moveTo(level, f.player, test.absolutePos(REPLACED_FEET));
            var staleReady = SpellArtifact.tablet(staleArtifactId, circle(PROGRAM_NAME, HEAT));
            f.player.setItemInHand(HAND, CircleAuthoringService.createArtifactStack(staleReady));
            test.assertTrue(click(level, f.player, site2.below(), Direction.UP).consumesAction(),
                    "ordinary item placement creates the stale carving at site2");
            test.assertTrue(f.player.getMainHandItem().isEmpty(), "placement consumed the stale tablet item");
            var stale = tablet(level, site2);
            test.assertTrue(stale != null && level.getBlockState(site2).is(SpellMediaContent.carvedTablet()),
                    "stale carved tablet placed at " + site2.toShortString());
            test.assertValueEqual(artifact(level, stale), staleReady, "stale tablet installed ready data");
            double staleWallet0 = ManaData.available(f.player);
            int staleHeat0 = heat(level, site2.below());
            test.assertTrue(click(level, f.player, site2, Direction.WEST).consumesAction(),
                    "ordinary block click activates the stale tablet at site2");
            test.assertTrue(ManaData.available(f.player) < staleWallet0, "stale tablet activation reserved mana");
            await(test, f::close, () -> {
                var t = tablet(level, site2);
                return t != null && artifact(level, t).successfulActivations() == 1L
                        && CastingResourceService.activeCount(owner) == 0 && !NeoForgeVmService.hasActiveSpell(owner);
            }, 200, () -> "stale site2 activation to settle: " + describe(level),
                    () -> test.runAfterDelay(2, () -> guard(f::close,
                            () -> replaceStaleBeforeRestart(stale, staleWallet0, staleHeat0))));
        }

        private void replaceStaleBeforeRestart(SpellTabletBlockEntity stale, double staleWallet0, int staleHeat0) {
            var level = test.getLevel();
            double staleDebit = staleWallet0 - ManaData.available(f.player);
            int staleHeatDelta = heat(level, site2.below()) - staleHeat0;
            test.assertTrue(Math.abs(staleDebit - debit) < EPS,
                    "stale site2 debit equals primary write debit: " + staleDebit + " vs " + debit);
            test.assertTrue(staleHeatDelta >= HEAT - HEAT_SLACK && staleHeatDelta <= HEAT,
                    "stale site2 warmed by HEAT: " + staleHeatDelta);
            // Carved tablets have bedrock hardness in survival, so removal uses the server block-removal path.
            test.assertTrue(level.removeBlock(site2, false), "server removed stale tablet at site2");
            test.assertTrue(level.getBlockState(site2).isAir() && tablet(level, site2) == null, "site2 cleared");
            test.assertTrue(stale.isRemoved() && !stale.mayActivate(f.player),
                    "removed stale tablet can no longer authorize");
            replacementQuote = bestEffortQuote(f, id, REPLACEMENT_PROGRAM_NAME, REPLACEMENT_HEAT);
            var replacementReady = SpellArtifact.tablet(preReplacementArtifactId,
                    circle(REPLACEMENT_PROGRAM_NAME, REPLACEMENT_HEAT));
            f.player.setItemInHand(HAND, CircleAuthoringService.createArtifactStack(replacementReady));
            test.assertTrue(click(level, f.player, site2.below(), Direction.UP).consumesAction(),
                    "ordinary item placement creates the pre-restart replacement at site2");
            test.assertTrue(f.player.getMainHandItem().isEmpty(), "placement consumed the pre-restart replacement item");
            var replacement = tablet(level, site2);
            test.assertTrue(replacement != null && replacement != stale
                    && level.getBlockState(site2).is(SpellMediaContent.carvedTablet()),
                    "new carved tablet block entity placed at " + site2.toShortString());
            test.assertValueEqual(artifact(level, replacement), replacementReady,
                    "pre-restart replacement installed ready data");
            test.assertFalse(stale.mayActivate(f.player), "detached stale tablet still cannot authorize");
            test.assertTrue(replacement.mayActivate(f.player), "owner may activate pre-restart replacement");
            double repWallet0 = ManaData.available(f.player);
            int repHeat0 = heat(level, site2.below());
            test.assertTrue(click(level, f.player, site2, Direction.WEST).consumesAction(),
                    "ordinary block click activates the pre-restart replacement at site2");
            test.assertTrue(ManaData.available(f.player) < repWallet0, "pre-restart replacement reserved mana");
            await(test, f::close, () -> {
                var t = tablet(level, site2);
                return t != null && artifact(level, t).successfulActivations() == 1L
                        && CastingResourceService.activeCount(owner) == 0 && !NeoForgeVmService.hasActiveSpell(owner);
            }, 200, () -> "pre-restart replacement to settle: " + describe(level),
                    () -> test.runAfterDelay(2, () -> guard(f::close,
                            () -> replacementSettledBeforeRestart(repWallet0, repHeat0))));
        }

        private void replacementSettledBeforeRestart(double repWallet0, int repHeat0) {
            var level = test.getLevel();
            var t2 = tablet(level, site2);
            test.assertTrue(t2 != null, "pre-restart replacement still loaded");
            var a2 = artifact(level, t2);
            walletFinal = ManaData.available(f.player);
            repDebit = repWallet0 - walletFinal;
            repHeatDelta = heat(level, site2.below()) - repHeat0;
            test.assertValueEqual(a2.id(), preReplacementArtifactId, "pre-restart replacement artifact id");
            test.assertValueEqual(a2.state(), SpellArtifact.State.INSTALLED, "pre-restart replacement installed");
            test.assertValueEqual(a2.successfulActivations(), 1L, "pre-restart replacement settled once");
            test.assertTrue(repHeatDelta >= REPLACEMENT_HEAT - HEAT_SLACK && repHeatDelta <= REPLACEMENT_HEAT,
                    "pre-restart replacement warmed by REPLACEMENT_HEAT: " + repHeatDelta);
            test.assertTrue(repDebit > 0.0 && repDebit < debit,
                    "pre-restart replacement cost less than stale program: " + repDebit + " vs " + debit);
            if (replacementQuote != null) test.assertTrue(Math.abs(repDebit - replacementQuote.mana()) < EPS,
                    "pre-restart replacement debit equals quote: " + repDebit + " vs " + replacementQuote.mana());
            test.assertValueEqual(CastingResourceService.activeCount(owner), 0, "no outstanding hold after replacement");
            test.assertFalse(NeoForgeVmService.hasActiveSpell(owner), "no running spell after replacement");
            step(id, "write_replaced", "site2=" + site2.toShortString() + " debit=" + repDebit
                    + " heat_delta=" + repHeatDelta + " wallet=" + walletFinal + " " + brief(a2));
            // Return owner to the primary site before logout so Read-phase login restores them at site.
            moveTo(level, f.player, test.absolutePos(OWNER_FEET));
            // Owner logs out. PlayerList.remove saves the player file with the settled wallet.
            f.close();
            test.runAfterDelay(2, () -> guard(f::close, this::loggedOut));
        }

        private void loggedOut() {
            var level = test.getLevel();
            test.assertTrue(level.getServer().getPlayerList().getPlayer(owner) == null, "owner logged out");
            double disk = diskMana(level, owner);
            test.assertTrue(Math.abs(disk - walletFinal) < EPS,
                    "logout saved the settled wallet: " + disk + " vs " + walletFinal);
            step(id, "write_logged_out", "disk_wallet=" + disk);
            test.runAfterDelay(3, () -> guard(f::close, this::finish));
        }

        private void finish() {
            var level = test.getLevel();
            var tablet = tablet(level, site);
            var tablet2 = tablet(level, site2);
            test.assertTrue(tablet != null && tablet2 != null, "both tablets still loaded at shutdown");
            var a = artifact(level, tablet);
            var a2 = artifact(level, tablet2);
            test.assertValueEqual(a.successfulActivations(), 1L, "one success at shutdown");
            test.assertValueEqual(a2.successfulActivations(), 1L, "one replacement success at shutdown");
            test.assertValueEqual(CastingResourceService.activeCount(owner), 0, "no hold at shutdown");
            test.assertFalse(NeoForgeVmService.hasActiveSpell(owner), "no running spell at shutdown");
            level.getDataStorage().save();
            double disk = diskMana(level, owner);
            test.assertTrue(Math.abs(disk - walletFinal) < EPS, "wallet on disk is the settled wallet");
            var anchor = a.installedAt().orElseThrow();
            var r = new LinkedHashMap<String, String>();
            r.put("owner", owner.toString());
            r.put("x", Integer.toString(site.getX()));
            r.put("y", Integer.toString(site.getY()));
            r.put("z", Integer.toString(site.getZ()));
            r.put("artifact", a.id());
            r.put("medium", a.medium().name());
            r.put("state", a.state().name());
            r.put("anchor_dim", anchor.dimension());
            r.put("successful", Long.toString(a.successfulActivations()));
            r.put("program", programHash(a));
            r.put("wallet", Double.toString(disk));
            r.put("debit", Double.toString(debit));
            r.put("heat_delta", Integer.toString(heat1 - heat0));
            r.put("tick", Long.toString(level.getGameTime()));
            r.put("rep_x", Integer.toString(site2.getX()));
            r.put("rep_y", Integer.toString(site2.getY()));
            r.put("rep_z", Integer.toString(site2.getZ()));
            r.put("rep_artifact", a2.id());
            r.put("rep_stale_artifact", staleArtifactId);
            r.put("rep_program", programHash(a2));
            r.put("rep_debit", Double.toString(repDebit));
            r.put("rep_heat_delta", Integer.toString(repHeatDelta));
            var line = new StringBuilder(id.toString());
            r.forEach((k, v) -> line.append(';').append(k).append('=').append(v));
            step(id, "write_saved", brief(a));
            VectorRegnumMod.LOGGER.info("TABLET_RECEIPT={}", line);
            VectorRegnumMod.LOGGER.info("TABLET_WRITTEN id={}", id);
            test.succeed();
        }

        private String describe(ServerLevel level) {
            var t = tablet(level, site);
            var t2 = tablet(level, site2);
            return (t == null ? "tablet unloaded" : brief(artifact(level, t)))
                    + " | site2=" + (t2 == null ? "unloaded" : brief(artifact(level, t2)))
                    + " tick=" + level.getGameTime()
                    + " heat=" + heat(level, site.below()) + "/" + heat(level, site2.below())
                    + " wallet=" + ManaData.available(f.player)
                    + " escrow=" + CastingResourceService.activeCount(owner);
        }
    }

    // ------------------------------------------------------------------- read

    private static final class Read {
        private final GameTestHelper test;
        private final UUID id;
        private final UUID owner;
        private final Map<String, String> receipt;
        private final BlockPos site;
        private final BlockPos site2;
        private final double wallet;
        private final long successful;
        private final String program;
        private final String repArtifact;
        private final String repStaleArtifact;
        private final String repProgram;
        private final double debit;
        private final double repDebit;
        private final int heatDelta;
        private Fieldwork visitor;
        private Fieldwork returning;
        private Fieldwork replacer;
        private UUID visitorId;
        private UUID replacerId;
        private int loadedPolls;
        private int heatStart;
        private int site2HeatStart;
        private String payloadStart;
        private String site2PayloadStart;
        private double visitorWallet0;
        private double visitorWallet1;
        private double walletAfter;
        private double finalWallet;
        private String payloadAfter;
        private String postReplacementArtifactId;
        private String postReplacementProgram;

        Read(GameTestHelper test, UUID id, UUID owner, Map<String, String> receipt) {
            this.test = test;
            this.id = id;
            this.owner = owner;
            this.receipt = receipt;
            this.site = new BlockPos(Integer.parseInt(receipt.get("x")), Integer.parseInt(receipt.get("y")),
                    Integer.parseInt(receipt.get("z")));
            this.site2 = new BlockPos(Integer.parseInt(receipt.get("rep_x")), Integer.parseInt(receipt.get("rep_y")),
                    Integer.parseInt(receipt.get("rep_z")));
            this.wallet = Double.parseDouble(receipt.get("wallet"));
            this.successful = Long.parseLong(receipt.get("successful"));
            this.program = receipt.get("program");
            this.repArtifact = receipt.get("rep_artifact");
            this.repStaleArtifact = receipt.get("rep_stale_artifact");
            this.repProgram = receipt.get("rep_program");
            this.debit = Double.parseDouble(receipt.get("debit"));
            this.repDebit = Double.parseDouble(receipt.get("rep_debit"));
            this.heatDelta = Integer.parseInt(receipt.get("heat_delta"));
            this.postReplacementArtifactId = "tablet-post-replacement-" + id;
            test.assertValueEqual(UUID.fromString(receipt.get("owner")), owner, "receipt names this trial's owner");
            test.assertFalse(repProgram.equals(program), "receipt records distinct replacement program");
        }

        private void cleanup() {
            if (visitor != null) visitor.close();
            if (returning != null) returning.close();
            if (replacer != null) replacer.close();
        }

        void start() throws IOException {
            var level = test.getLevel();
            restoreSavedClock(level);
            test.assertTrue(level.getServer().getPlayerList().getPlayer(owner) == null, "owner is offline at start");
            test.assertValueEqual(CastingResourceService.activeCount(owner), 0, "no hold for the offline owner");
            test.assertFalse(NeoForgeVmService.hasActiveSpell(owner), "no replayed spell for the offline owner");
            double disk = diskMana(level, owner);
            test.assertTrue(Math.abs(disk - wallet) < EPS, "saved owner wallet before any load: " + disk + " vs " + wallet);
            step(id, "read_start", "clock=" + level.getGameTime() + " disk_wallet=" + disk + " site=" + site.toShortString());
            // The owner stays offline. A visitor walks to the site and loads it through normal tracking.
            visitor = visitor(test, site.west(3).above());
            visitorId = visitor.player.getUUID();
            visitorWallet0 = ManaData.available(visitor.player);
            await(test, this::cleanup, () -> {
                if (tablet(level, site) != null && tablet(level, site2) != null) loadedPolls++;
                return loadedPolls >= 2;
            }, 400, () -> "tablet chunks loaded by the visitor", this::restored);
        }

        /**
         * GameTestServer builds fresh level data on every launch, so its clock restarts while chunks
         * and data files persist. A dedicated server loads level.dat instead. Restore that saved
         * clock before the tablet chunk loads, only forward, so thermal decay is measured on the
         * clock the first server left.
         */
        private void restoreSavedClock(ServerLevel level) throws IOException {
            var file = level.getServer().getWorldPath(LevelResource.LEVEL_DATA_FILE);
            long saved = NbtIo.readCompressed(file, NbtAccounter.create(16_777_216)).getCompound("Data").getLong("Time");
            long harness = level.getGameTime();
            long written = Long.parseLong(receipt.get("tick"));
            test.assertTrue(saved >= written, "level.dat holds the first server's final clock: " + saved + " < " + written);
            test.assertTrue(level.getChunkSource().getChunkNow(site.getX() >> 4, site.getZ() >> 4) == null
                    && level.getChunkSource().getChunkNow(site2.getX() >> 4, site2.getZ() >> 4) == null,
                    "tablet sites not yet loaded when the clock is restored");
            if (saved > harness) level.getServer().getWorldData().overworldData().setGameTime(saved);
            VectorRegnumMod.LOGGER.info("TABLET_CLOCK id={} saved={} harness={} restored={}", id, saved, harness,
                    level.getGameTime());
        }

        private void restored() {
            var level = test.getLevel();
            var tablet = tablet(level, site);
            var tablet2 = tablet(level, site2);
            var a = artifact(level, tablet);
            var a2 = artifact(level, tablet2);
            test.assertTrue(level.getBlockState(site).is(SpellMediaContent.carvedTablet()), "carved tablet block restored");
            test.assertTrue(level.getBlockState(site2).is(SpellMediaContent.carvedTablet()), "replaced tablet block restored");
            checkIdentity(level, a, successful, "restored");
            checkPreReplacementIdentity(a2, 1L, "restored site2");
            payloadStart = payload(level, tablet);
            site2PayloadStart = payload(level, tablet2);
            heatStart = heat(level, site.below());
            site2HeatStart = heat(level, site2.below());
            test.assertTrue(heatStart >= Energy.AMBIENT, "thermal plate readable after reload: " + heatStart);
            test.assertTrue(site2HeatStart >= Energy.AMBIENT, "site2 thermal plate readable after reload: " + site2HeatStart);
            step(id, "read_restored", "heat=" + heatStart + " site2_heat=" + site2HeatStart
                    + " tick=" + level.getGameTime() + " " + brief(a) + " | site2 " + brief(a2));
            observe(OBSERVE_TICKS);
        }

        private void checkPreReplacementIdentity(SpellArtifact a, long expectedSuccessful, String what) {
            test.assertValueEqual(a.id(), repArtifact, what + " artifact id");
            test.assertFalse(a.id().equals(repStaleArtifact), what + " does not revert to stale artifact id");
            test.assertValueEqual(a.medium().name(), receipt.get("medium"), what + " medium");
            test.assertValueEqual(a.state().name(), receipt.get("state"), what + " state");
            var anchor = a.installedAt().orElseThrow();
            test.assertValueEqual(anchor.dimension(), receipt.get("anchor_dim"), what + " anchor dimension");
            test.assertTrue(anchor.x() == site2.getX() && anchor.y() == site2.getY() && anchor.z() == site2.getZ(),
                    what + " anchor coordinates: " + anchor);
            test.assertValueEqual(a.successfulActivations(), expectedSuccessful, what + " successful counter");
            test.assertValueEqual(programHash(a), repProgram, what + " program equals replacement program");
            test.assertFalse(programHash(a).equals(program), what + " does not revert to stale program");
        }

        /** Everything the receipt names must survive the restart unchanged. */
        private void checkIdentity(ServerLevel level, SpellArtifact a, long expectedSuccessful, String what) {
            test.assertValueEqual(a.id(), receipt.get("artifact"), what + " artifact id");
            test.assertValueEqual(a.medium().name(), receipt.get("medium"), what + " medium");
            test.assertValueEqual(a.state().name(), receipt.get("state"), what + " state");
            var anchor = a.installedAt().orElseThrow();
            test.assertValueEqual(anchor.dimension(), receipt.get("anchor_dim"), what + " anchor dimension");
            test.assertTrue(anchor.x() == site.getX() && anchor.y() == site.getY() && anchor.z() == site.getZ(),
                    what + " anchor coordinates: " + anchor);
            test.assertValueEqual(a.successfulActivations(), expectedSuccessful, what + " successful counter");
            test.assertValueEqual(programHash(a), program, what + " program equals the written program");
        }

        /** Nothing may replay while the owner is away: no payload change, heat, payment or running spell. */
        private void observe(int left) {
            guard(this::cleanup, () -> {
                var level = test.getLevel();
                var tablet = tablet(level, site);
                var tablet2 = tablet(level, site2);
                test.assertValueEqual(payload(level, tablet), payloadStart, "no replayed activation (payload unchanged)");
                test.assertValueEqual(payload(level, tablet2), site2PayloadStart,
                        "no replayed activation on site2 (payload unchanged)");
                test.assertValueEqual(CastingResourceService.activeCount(owner), 0, "no hold for the offline owner");
                test.assertValueEqual(CastingResourceService.activeCount(visitorId), 0, "no hold for the visitor");
                test.assertFalse(NeoForgeVmService.hasActiveSpell(owner), "no running spell for the owner");
                test.assertFalse(NeoForgeVmService.hasActiveSpell(visitorId), "no running spell for the visitor");
                test.assertTrue(heat(level, site.below()) <= heatStart, "no heat gained from a replay");
                test.assertTrue(heat(level, site2.below()) <= site2HeatStart, "no heat gained from a site2 replay");
                test.assertTrue(Math.abs(ManaData.available(visitor.player) - visitorWallet0) < EPS, "visitor paid nothing");
                if (left > 0) {
                    test.runAfterDelay(1, () -> observe(left - 1));
                    return;
                }
                test.assertTrue(Math.abs(diskMana(level, owner) - wallet) < EPS, "offline wallet unchanged on disk");
                step(id, "visitor_unchanged", "ticks=" + OBSERVE_TICKS + " heat=" + heat(level, site.below())
                        + " " + brief(artifact(level, tablet)));
                visitorActivates();
            });
        }

        /**
         * Observed policy: the tablet has no owner. {@code mayActivate} needs only a live reachable
         * player and {@code SpellSecurityPolicy.canModifyBlock}, which admits every nonoperator when
         * no claim covers the site. The activator pays, so a non-owner visitor is allowed and pays.
         */
        private void visitorActivates() {
            var level = test.getLevel();
            var tablet = tablet(level, site);
            var key = MultiplayerLifecycleService.key(level, site);
            test.assertTrue(ClaimSavedData.get(level).ledger().at(key).isEmpty(), "no claim covers the tablet site");
            test.assertTrue(!visitor.player.hasPermissions(2) && !visitor.player.isCreative(), "visitor is an ordinary player");
            test.assertTrue(tablet.mayActivate(visitor.player), "unclaimed tablet admits a nonoperator visitor in reach");
            int heatBefore = heat(level, site.below());
            double ownerDisk = diskMana(level, owner);
            visitorWallet0 = ManaData.available(visitor.player);
            test.assertTrue(click(level, visitor.player, site, Direction.WEST).consumesAction(),
                    "visitor's ordinary block click starts a casting");
            test.assertTrue(ManaData.available(visitor.player) < visitorWallet0, "visitor's own mana was reserved");
            await(test, this::cleanup, () -> {
                var t = tablet(level, site);
                return t != null && artifact(level, t).successfulActivations() == successful + 1
                        && CastingResourceService.activeCount(visitorId) == 0 && !NeoForgeVmService.hasActiveSpell(visitorId);
            }, 200, () -> "visitor activation to settle: " + describe(level), () -> test.runAfterDelay(2, () -> guard(this::cleanup, () -> {
                var after = artifact(level, tablet(level, site));
                visitorWallet1 = ManaData.available(visitor.player);
                double spent = visitorWallet0 - visitorWallet1;
                int heatAfter = heat(level, site.below());
                int delta = heatAfter - heatBefore;
                checkIdentity(level, after, successful + 1, "after visitor");
                test.assertTrue(spent > 0.0 && spent < FIXTURE_MANA, "visitor paid once from their own wallet: " + spent);
                test.assertTrue(delta >= heatDelta - HEAT_SLACK && delta <= heatDelta,
                        "visitor activation heated like the write phase: " + delta + " vs " + heatDelta
                                + " (" + heatBefore + " -> " + heatAfter + ")");
                test.assertTrue(Math.abs(diskMana(level, owner) - ownerDisk) < EPS && Math.abs(ownerDisk - wallet) < EPS,
                        "owner's saved wallet unchanged by the visitor's cast");
                test.assertValueEqual(CastingResourceService.activeCount(visitorId), 0, "no outstanding visitor hold");
                test.assertValueEqual(CastingResourceService.activeCount(owner), 0, "no hold for the offline owner");
                step(id, "visitor_activated", "allowed=true debit=" + spent + " write_debit=" + debit + " heat=" + heatBefore
                        + "->" + heatAfter + " visitor_wallet=" + visitorWallet1 + " " + brief(after));
                visitor.close();
                visitor = null;
                test.runAfterDelay(2, () -> guard(this::cleanup, this::ownerReturns));
            })));
        }

        private void ownerReturns() {
            var level = test.getLevel();
            step(id, "visitor_left", "online=" + (level.getServer().getPlayerList().getPlayer(visitorId) != null));
            test.assertTrue(level.getServer().getPlayerList().getPlayer(visitorId) == null, "visitor left");
            returning = new Fieldwork(test, owner);
            stowHands(test, returning.player);
            test.assertTrue(!returning.player.hasPermissions(2) && !returning.player.isCreative(),
                    "returning owner is an ordinary player");
            test.assertTrue(returning.player.blockPosition().closerThan(site, 8),
                    "owner returned to the saved site: " + returning.player.blockPosition());
            returning.balance(wallet, "login restored the settled wallet");
            step(id, "owner_returned", "pos=" + returning.player.blockPosition().toShortString()
                    + " wallet=" + ManaData.available(returning.player));
            await(test, this::cleanup, settled(level, site), 200,
                    () -> "tablet loaded for the returning owner", this::ownerActivates);
        }

        private void ownerActivates() {
            var level = test.getLevel();
            var tablet = tablet(level, site);
            long before = artifact(level, tablet).successfulActivations();
            double walletBefore = ManaData.available(returning.player);
            int heatBefore = heat(level, site.below());
            test.assertValueEqual(before, successful + 1, "counter before the owner's cast counts the visitor's cast");
            test.assertTrue(Math.abs(walletBefore - wallet) < EPS, "wallet before the activation: " + walletBefore);
            test.assertTrue(tablet.mayActivate(returning.player), "returning owner may use the carving");
            test.assertTrue(click(level, returning.player, site, Direction.WEST).consumesAction(),
                    "owner's ordinary block click starts a casting");
            test.assertTrue(ManaData.available(returning.player) < walletBefore, "owner's mana was reserved");
            await(test, this::cleanup, () -> {
                var t = tablet(level, site);
                return t != null && artifact(level, t).successfulActivations() == before + 1
                        && CastingResourceService.activeCount(owner) == 0 && !NeoForgeVmService.hasActiveSpell(owner);
            }, 200, () -> "owner activation to settle: " + describe(level), () -> test.runAfterDelay(2, () -> guard(this::cleanup, () -> {
                var t = tablet(level, site);
                var a = artifact(level, t);
                checkIdentity(level, a, before + 1, "after owner");
                walletAfter = ManaData.available(returning.player);
                double spent = walletBefore - walletAfter;
                test.assertTrue(Math.abs(spent - debit) < EPS,
                        "one debit equal to the write-phase debit: spent=" + spent + " write=" + debit);
                int heatAfter = heat(level, site.below());
                int delta = heatAfter - heatBefore;
                test.assertTrue(delta >= heatDelta - HEAT_SLACK && delta <= heatDelta,
                        "heat delta like the write phase: " + delta + " vs " + heatDelta + " (" + heatBefore + " -> " + heatAfter + ")");
                test.assertValueEqual(CastingResourceService.activeCount(owner), 0, "no outstanding hold");
                payloadAfter = payload(level, t);
                step(id, "owner_settled", "debit=" + spent + " heat=" + heatBefore + "->" + heatAfter + " wallet=" + walletAfter
                        + " " + brief(a));
                quiet(QUIET_TICKS, heatAfter);
            })));
        }

        /** No second payment or activation follows the single settlement. */
        private void quiet(int left, int heatAfter) {
            guard(this::cleanup, () -> {
                var level = test.getLevel();
                var t = tablet(level, site);
                test.assertValueEqual(payload(level, t), payloadAfter, "no further activation (payload unchanged)");
                returning.balance(walletAfter, "no duplicate payment");
                test.assertValueEqual(CastingResourceService.activeCount(owner), 0, "no hold");
                test.assertFalse(NeoForgeVmService.hasActiveSpell(owner), "no running spell");
                test.assertTrue(heat(level, site.below()) <= heatAfter, "no further heat");
                if (left > 0) {
                    test.runAfterDelay(1, () -> quiet(left - 1, heatAfter));
                    return;
                }
                step(id, "no_duplicate", "ticks=" + QUIET_TICKS + " wallet=" + walletAfter + " " + brief(artifact(level, t)));
                finalWallet = ManaData.available(returning.player);
                returning.close();
                returning = null;
                test.assertTrue(Math.abs(diskMana(level, owner) - finalWallet) < EPS,
                        "saved wallet equals the final in-game wallet");
                test.runAfterDelay(2, () -> guard(this::cleanup, this::verifyReplacementsOfflineOwner));
            });
        }

        /**
         * With the original owner offline, a non-owner replacer exercises both replacement paths:
         * first activating the pre-restart replacement at {@code site2}, then replacing the restored
         * primary tablet at {@code site} with a distinct program and activating it. Neither path may
         * execute the stale pre-restart program or charge the offline owner.
         */
        private void verifyReplacementsOfflineOwner() {
            var level = test.getLevel();
            test.assertTrue(level.getServer().getPlayerList().getPlayer(owner) == null,
                    "owner logged out before replacement checks");
            test.assertValueEqual(CastingResourceService.activeCount(owner), 0, "no owner hold before replacement");
            test.assertFalse(NeoForgeVmService.hasActiveSpell(owner), "no owner spell before replacement");
            test.assertTrue(Math.abs(diskMana(level, owner) - finalWallet) < EPS,
                    "owner saved wallet intact before replacement");
            replacer = visitor(test, site2.west(2).above());
            replacerId = replacer.player.getUUID();
            await(test, this::cleanup, settled(level, site, site2), 200,
                    () -> "both tablet sites loaded for replacer", this::activatePreRestartReplacement);
        }

        private void activatePreRestartReplacement() {
            var level = test.getLevel();
            var t2 = tablet(level, site2);
            checkPreReplacementIdentity(artifact(level, t2), 1L, "before replacer activates site2");
            test.assertTrue(ClaimSavedData.get(level).ledger().at(MultiplayerLifecycleService.key(level, site2)).isEmpty(),
                    "no claim covers site2");
            test.assertTrue(!replacer.player.hasPermissions(2) && !replacer.player.isCreative(),
                    "replacer is an ordinary survival player");
            test.assertTrue(t2.mayActivate(replacer.player), "replacer may activate pre-restart replacement");
            int heatBefore = heat(level, site2.below());
            double replacerWallet0 = ManaData.available(replacer.player);
            test.assertTrue(click(level, replacer.player, site2, Direction.WEST).consumesAction(),
                    "replacer ordinary block click activates pre-restart replacement");
            test.assertTrue(ManaData.available(replacer.player) < replacerWallet0,
                    "replacer mana reserved for pre-restart replacement");
            test.assertValueEqual(CastingResourceService.activeCount(owner), 0,
                    "pre-restart replacement created no hold for offline owner");
            test.assertFalse(NeoForgeVmService.hasActiveSpell(owner),
                    "pre-restart replacement started no spell for offline owner");
            await(test, this::cleanup, () -> {
                var t = tablet(level, site2);
                return t != null && artifact(level, t).successfulActivations() == 2L
                        && CastingResourceService.activeCount(replacerId) == 0
                        && !NeoForgeVmService.hasActiveSpell(replacerId);
            }, 200, () -> "pre-restart replacement activation to settle: " + describe(level),
                    () -> test.runAfterDelay(2, () -> guard(this::cleanup, () -> {
                        var t = tablet(level, site2);
                        var after = artifact(level, t);
                        checkPreReplacementIdentity(after, 2L, "after replacer activates site2");
                        double replacerWallet1 = ManaData.available(replacer.player);
                        double spent = replacerWallet0 - replacerWallet1;
                        int heatAfter = heat(level, site2.below());
                        int delta = heatAfter - heatBefore;
                        test.assertTrue(delta >= REPLACEMENT_HEAT - HEAT_SLACK && delta <= REPLACEMENT_HEAT,
                                "pre-restart replacement ran REPLACEMENT_HEAT, not stale HEAT: " + delta
                                        + " (" + heatBefore + " -> " + heatAfter + ")");
                        test.assertTrue(spent > 0.0 && spent < debit,
                                "pre-restart replacement cost less than stale program: " + spent + " vs " + debit);
                        test.assertTrue(Math.abs(spent - repDebit) < EPS,
                                "pre-restart replacement debit equals write-phase replacement debit: "
                                        + spent + " vs " + repDebit);
                        test.assertTrue(Math.abs(diskMana(level, owner) - finalWallet) < EPS,
                                "owner saved wallet untouched by pre-restart replacement");
                        test.assertValueEqual(CastingResourceService.activeCount(owner), 0,
                                "no owner hold after pre-restart replacement");
                        step(id, "pre_replacement_activated", "debit=" + spent + " heat=" + heatBefore
                                + "->" + heatAfter + " replacer_wallet=" + replacerWallet1 + " " + brief(after));
                        replaceRestoredPrimaryTablet(payload(level, t), heatAfter);
                    })));
        }

        private void replaceRestoredPrimaryTablet(String site2PayloadSettled, int site2HeatSettled) {
            var level = test.getLevel();
            moveTo(level, replacer.player, site.west(2).above());
            var staleRestored = tablet(level, site);
            test.assertTrue(staleRestored != null, "restored primary tablet loaded before post-restart replacement");
            checkIdentity(level, artifact(level, staleRestored), successful + 2, "before post-restart replacement");
            // Carved tablets have bedrock hardness in survival, so removal uses the server block-removal path.
            test.assertTrue(level.removeBlock(site, false), "server removed restored primary tablet");
            test.assertTrue(level.getBlockState(site).isAir() && tablet(level, site) == null, "primary site cleared");
            test.assertTrue(staleRestored.isRemoved() && !staleRestored.mayActivate(replacer.player),
                    "detached restored tablet can no longer authorize");
            var replacementQuote = bestEffortQuote(replacer, id, REPLACEMENT_PROGRAM_NAME, REPLACEMENT_HEAT);
            var replacementReady = SpellArtifact.tablet(postReplacementArtifactId,
                    circle(REPLACEMENT_PROGRAM_NAME, REPLACEMENT_HEAT));
            postReplacementProgram = programHash(replacementReady);
            test.assertFalse(postReplacementProgram.equals(program),
                    "post-restart replacement program differs from stale program");
            replacer.player.setItemInHand(HAND, CircleAuthoringService.createArtifactStack(replacementReady));
            test.assertTrue(click(level, replacer.player, site.below(), Direction.UP).consumesAction(),
                    "replacer survival item placement creates the post-restart replacement");
            test.assertTrue(replacer.player.getMainHandItem().isEmpty(),
                    "placement consumed the post-restart replacement tablet item");
            var replacement = tablet(level, site);
            test.assertTrue(replacement != null && replacement != staleRestored
                    && level.getBlockState(site).is(SpellMediaContent.carvedTablet()),
                    "new carved tablet block entity placed at primary site " + site.toShortString());
            test.assertValueEqual(artifact(level, replacement), replacementReady,
                    "post-restart replacement placement installed fresh ready item data");
            test.assertFalse(staleRestored.mayActivate(replacer.player),
                    "detached restored tablet still cannot authorize");
            test.assertTrue(replacement.mayActivate(replacer.player),
                    "replacer may activate post-restart replacement");
            test.assertTrue(Math.abs(diskMana(level, owner) - finalWallet) < EPS,
                    "owner saved wallet untouched by post-restart replacement placement");
            step(id, "post_tablet_replaced", "replacer=" + replacerId + " old_artifact=" + receipt.get("artifact")
                    + " new_artifact=" + postReplacementArtifactId + " old_program=" + program
                    + " new_program=" + postReplacementProgram);
            int heatBefore = heat(level, site.below());
            double replacerWallet0 = ManaData.available(replacer.player);
            test.assertTrue(click(level, replacer.player, site, Direction.WEST).consumesAction(),
                    "replacer ordinary block click activates post-restart replacement");
            test.assertTrue(ManaData.available(replacer.player) < replacerWallet0,
                    "replacer mana reserved for post-restart replacement");
            test.assertValueEqual(CastingResourceService.activeCount(owner), 0,
                    "post-restart replacement created no hold for offline owner");
            test.assertFalse(NeoForgeVmService.hasActiveSpell(owner),
                    "post-restart replacement started no spell for offline owner");
            await(test, this::cleanup, () -> {
                var t = tablet(level, site);
                return t != null && artifact(level, t).successfulActivations() == 1L
                        && CastingResourceService.activeCount(replacerId) == 0
                        && !NeoForgeVmService.hasActiveSpell(replacerId);
            }, 200, () -> "post-restart replacement activation to settle: " + describe(level),
                    () -> test.runAfterDelay(2, () -> guard(this::cleanup, () -> {
                        var t = tablet(level, site);
                        var after = artifact(level, t);
                        test.assertValueEqual(after.id(), postReplacementArtifactId, "post-restart replacement id");
                        test.assertFalse(after.id().equals(receipt.get("artifact")),
                                "post-restart replacement does not reuse stale artifact id");
                        test.assertValueEqual(after.medium(), vectorregnum.core.circle.SpellMedium.TABLET,
                                "post-restart replacement medium");
                        test.assertValueEqual(after.state(), SpellArtifact.State.INSTALLED,
                                "post-restart replacement installed");
                        var anchor = after.installedAt().orElseThrow();
                        test.assertTrue(anchor.dimension().equals(receipt.get("anchor_dim"))
                                && anchor.x() == site.getX() && anchor.y() == site.getY() && anchor.z() == site.getZ(),
                                "post-restart replacement anchor: " + anchor);
                        test.assertValueEqual(after.successfulActivations(), 1L,
                                "post-restart replacement starts a fresh success counter");
                        test.assertValueEqual(programHash(after), postReplacementProgram,
                                "post-restart replacement kept its own program");
                        test.assertFalse(programHash(after).equals(program),
                                "post-restart replacement did not use stale program");
                        double replacerWallet1 = ManaData.available(replacer.player);
                        double spent = replacerWallet0 - replacerWallet1;
                        int heatAfter = heat(level, site.below());
                        int delta = heatAfter - heatBefore;
                        test.assertTrue(delta >= REPLACEMENT_HEAT - HEAT_SLACK && delta <= REPLACEMENT_HEAT,
                                "post-restart replacement warmed by REPLACEMENT_HEAT, not stale HEAT: " + delta
                                        + " (" + heatBefore + " -> " + heatAfter + ")");
                        test.assertTrue(spent > 0.0 && spent < debit,
                                "post-restart replacement cost less than stale program: " + spent + " vs " + debit);
                        if (replacementQuote != null)
                            test.assertTrue(Math.abs(spent - replacementQuote.mana()) < EPS,
                                    "post-restart replacement debit equals quote: " + spent + " vs " + replacementQuote.mana());
                        test.assertTrue(Math.abs(spent - repDebit) < EPS,
                                "post-restart replacement debit equals write-phase replacement debit: "
                                        + spent + " vs " + repDebit);
                        test.assertTrue(Math.abs(diskMana(level, owner) - finalWallet) < EPS,
                                "owner saved wallet untouched by post-restart replacement");
                        test.assertValueEqual(CastingResourceService.activeCount(owner), 0,
                                "no owner hold after post-restart replacement");
                        test.assertFalse(NeoForgeVmService.hasActiveSpell(owner),
                                "no owner spell after post-restart replacement");
                        String sitePayloadSettled = payload(level, t);
                        step(id, "post_replacement_settled", "debit=" + spent + " heat=" + heatBefore
                                + "->" + heatAfter + " replacer_wallet=" + replacerWallet1 + " " + brief(after));
                        replacementQuiet(OBSERVE_TICKS, heatAfter, site2HeatSettled, replacerWallet1,
                                sitePayloadSettled, site2PayloadSettled);
                    })));
        }

        private void replacementQuiet(int left, int siteHeatAfter, int site2HeatAfter, double replacerWalletAfter,
                String sitePayloadSettled, String site2PayloadSettled) {
            guard(this::cleanup, () -> {
                var level = test.getLevel();
                var t = tablet(level, site);
                var t2 = tablet(level, site2);
                test.assertValueEqual(payload(level, t), sitePayloadSettled,
                        "no further post-restart replacement activation");
                test.assertValueEqual(payload(level, t2), site2PayloadSettled,
                        "no further pre-restart replacement activation");
                replacer.balance(replacerWalletAfter, "no duplicate replacer payment");
                test.assertValueEqual(CastingResourceService.activeCount(replacerId), 0, "no replacer hold");
                test.assertFalse(NeoForgeVmService.hasActiveSpell(replacerId), "no running replacer spell");
                test.assertValueEqual(CastingResourceService.activeCount(owner), 0, "no offline owner hold");
                test.assertFalse(NeoForgeVmService.hasActiveSpell(owner), "no running offline owner spell");
                test.assertTrue(heat(level, site.below()) <= siteHeatAfter, "no further heat on primary site");
                test.assertTrue(heat(level, site2.below()) <= site2HeatAfter, "no further heat on site2");
                if (left > 0) {
                    test.runAfterDelay(1, () -> replacementQuiet(left - 1, siteHeatAfter, site2HeatAfter,
                            replacerWalletAfter, sitePayloadSettled, site2PayloadSettled));
                    return;
                }
                test.assertTrue(Math.abs(diskMana(level, owner) - finalWallet) < EPS,
                        "owner saved wallet still untouched after replacement quiet window");
                step(id, "replacement_verified", "ticks=" + OBSERVE_TICKS + " replacer_wallet=" + replacerWalletAfter
                        + " owner_disk_wallet=" + diskMana(level, owner));
                replacer.close();
                replacer = null;
                test.assertTrue(level.getServer().getPlayerList().getPlayer(replacerId) == null, "replacer left");
                test.assertTrue(Math.abs(diskMana(level, owner) - finalWallet) < EPS,
                        "owner saved wallet equals final in-game wallet after replacement checks");
                VectorRegnumMod.LOGGER.info("TABLET_RESTORED id={}", id);
                test.succeed();
            });
        }

        /**
         * True once the same loaded carvings have stayed for 20 checks. When one player leaves and
         * another arrives, the chunk can still be loaded by the leaver's expiring ticket. It may then
         * unload before the arrival's own ticket holds it, which rightly refunds a cast in progress.
         */
        private BooleanSupplier settled(ServerLevel level, BlockPos... sites) {
            var seen = new SpellTabletBlockEntity[sites.length];
            int[] steady = {0};
            return () -> {
                boolean same = true;
                for (int i = 0; i < sites.length; i++) {
                    var now = tablet(level, sites[i]);
                    if (now == null || now != seen[i]) {
                        if (seen[i] != null) step(id, "chunk_dropped", "after=" + steady[0]
                                + " checks, now=" + (now == null ? "unloaded" : "reloaded"));
                        same = false;
                    }
                    seen[i] = now;
                }
                steady[0] = same ? steady[0] + 1 : 0;
                return steady[0] >= 20;
            };
        }

        private String describe(ServerLevel level) {
            var t = tablet(level, site);
            var t2 = tablet(level, site2);
            return (t == null ? "tablet unloaded" : brief(artifact(level, t)))
                    + " | site2=" + (t2 == null ? "unloaded" : brief(artifact(level, t2)))
                    + " tick=" + level.getGameTime()
                    + " heat=" + heat(level, site.below()) + "/" + heat(level, site2.below())
                    + " escrow(owner/visitor/replacer)="
                    + CastingResourceService.activeCount(owner) + "/"
                    + (visitorId == null ? 0 : CastingResourceService.activeCount(visitorId)) + "/"
                    + (replacerId == null ? 0 : CastingResourceService.activeCount(replacerId));
        }
    }

    // ---------------------------------------------------------------- helpers

    /** Loaded tablet or null. Never forces a chunk to load. */
    private static SpellTabletBlockEntity tablet(ServerLevel level, BlockPos site) {
        var chunk = level.getChunkSource().getChunkNow(site.getX() >> 4, site.getZ() >> 4);
        return chunk != null && chunk.getBlockEntity(site) instanceof SpellTabletBlockEntity tablet ? tablet : null;
    }

    /** Persisted payload as the block entity's own save path writes it. */
    private static String payload(ServerLevel level, SpellTabletBlockEntity tablet) {
        return tablet.saveWithFullMetadata(level.registryAccess()).getString(PAYLOAD_KEY);
    }

    private static SpellArtifact artifact(ServerLevel level, SpellTabletBlockEntity tablet) {
        return SpellArtifactPersistence.decode(payload(level, tablet));
    }

    private static String programHash(SpellArtifact artifact) {
        return sha256(CirclePersistence.encode(artifact.circle()));
    }

    private static String brief(SpellArtifact a) {
        return "artifact=" + a.id() + " medium=" + a.medium() + " state=" + a.state()
                + " successful=" + a.successfulActivations() + " anchor=" + a.installedAt().map(Object::toString).orElse("-");
    }

    /** Absolute coordinates only: the site comes from the receipt, never from a test origin. */
    private static InteractionResult click(ServerLevel level, ServerPlayer player, BlockPos pos, Direction side) {
        var hit = Vec3.atCenterOf(pos).add(Vec3.atLowerCornerOf(side.getNormal()).scale(.5));
        return player.gameMode.useItemOn(player, level, player.getItemInHand(HAND), HAND,
                new BlockHitResult(hit, side, pos, false));
    }

    private static int heat(ServerLevel level, BlockPos focus) {
        return ThermalStorage.get(level).read(focus, level.getBlockState(focus), level.getGameTime()).heat();
    }

    /**
     * Best effort only: the quote comes from the player's editor session. Compilation or command
     * failures here must not hide the restart behaviour, so they leave the quote unknown.
     */
    private static CastCost bestEffortQuote(Fieldwork actor, UUID id, String programName, int heat) {
        try {
            for (String command : List.of("circle new " + programName,
                    "circle place 0 0 VM_HEAT", "circle parameter 0 0 " + heat,
                    "circle place 0 1 EXECUTE"))
                actor.expect(1, command);
            return CircleAuthoringService.quote(actor.player, CastingMethod.INSTALLED_CIRCLE)
                    .map(q -> q.finalCost()).orElse(null);
        } catch (RuntimeException failure) {
            VectorRegnumMod.LOGGER.warn("TABLET_STEP id={} stage=quote_unavailable program={} reason={}",
                    id, programName, failure.toString());
            return null;
        }
    }

    private static MagicCircle circle(String name, int heat) {
        List<PlacedSigil> steps = new ArrayList<>();
        steps.add(new PlacedSigil(new CircleCoordinate(0, 0), "VM_HEAT",
                List.of(new CircleValue.NumberValue(Integer.toString(heat)))));
        steps.add(new PlacedSigil(new CircleCoordinate(0, 1), "EXECUTE"));
        return new MagicCircle(MagicCircle.CURRENT_SCHEMA_VERSION, name, name, 1, 8, steps);
    }

    private static void moveTo(ServerLevel level, ServerPlayer player, BlockPos feetBlock) {
        var feet = Vec3.atBottomCenterOf(feetBlock);
        player.moveTo(feet.x, feet.y, feet.z, 0, 0);
        player.connection.teleport(feet.x, feet.y, feet.z, 0, 0);
        player.setDeltaMovement(Vec3.ZERO);
        player.setKnownMovement(Vec3.ZERO);
        level.getChunkSource().move(player);
    }

    /** Moves held items to free slots, preserving any first-join materials, so the hand is free. */
    private static void stowHands(GameTestHelper test, ServerPlayer player) {
        for (var hand : InteractionHand.values()) {
            ItemStack held = player.getItemInHand(hand);
            if (held.isEmpty()) continue;
            int free = player.getInventory().getFreeSlot();
            test.assertTrue(free >= 0, "free inventory slot for the held item");
            player.getInventory().setItem(free, held);
            player.setItemInHand(hand, ItemStack.EMPTY);
        }
    }

    /** A logged-in nonoperator with its own fixture funding who travels to the site through ordinary tracking. */
    private static Fieldwork visitor(GameTestHelper test, BlockPos target) {
        var f = new Fieldwork(test, UUID.randomUUID());
        f.player.setGameMode(GameType.SURVIVAL);
        f.player.setNoGravity(true);
        f.player.setData(PlayerAttachmentContent.NATURAL_ELEMENT, "FIRE");
        stowHands(test, f.player);
        // Fixture funding for the visitor: not balance evidence.
        ManaData.setForTesting(f.player, FIXTURE_MANA, FIXTURE_MANA);
        var feet = Vec3.atBottomCenterOf(target);
        f.player.moveTo(feet.x, feet.y, feet.z, 0, 0);
        f.player.connection.teleport(feet.x, feet.y, feet.z, 0, 0);
        f.player.setDeltaMovement(Vec3.ZERO);
        test.getLevel().getChunkSource().move(f.player);
        return f;
    }

    private static void guard(Runnable cleanup, Runnable step) {
        try {
            step.run();
        } catch (RuntimeException | Error failure) {
            cleanup.run();
            throw failure;
        }
    }

    /** Bounded per-tick polling. The failure message names what was awaited and the last observed state. */
    private static void await(GameTestHelper test, Runnable cleanup, BooleanSupplier ready, int ticks,
            Supplier<String> what, Runnable then) {
        guard(cleanup, () -> {
            if (ready.getAsBoolean()) {
                then.run();
                return;
            }
            test.assertTrue(ticks > 0, "timed out waiting for " + what.get());
            test.runAfterDelay(1, () -> await(test, cleanup, ready, ticks - 1, what, then));
        });
    }

    private static void step(UUID id, String stage, String details) {
        VectorRegnumMod.LOGGER.info("TABLET_STEP id={} stage={} {}", id, stage, details);
    }

    private static Map<String, String> receipt(UUID id) {
        var raw = System.getenv("VR_TABLET_RECEIPT");
        if (raw == null || !raw.startsWith(id + ";")) throw new IllegalArgumentException("receipt for another trial");
        var map = new LinkedHashMap<String, String>();
        for (String token : raw.substring(id.toString().length() + 1).split(";")) {
            int eq = token.indexOf('=');
            if (eq < 1 || map.put(token.substring(0, eq), token.substring(eq + 1)) != null)
                throw new IllegalArgumentException("malformed receipt token " + token);
        }
        for (String key : List.of("owner", "x", "y", "z", "artifact", "medium", "state", "anchor_dim", "successful",
                "program", "wallet", "debit", "heat_delta", "tick",
                "rep_x", "rep_y", "rep_z", "rep_artifact", "rep_stale_artifact", "rep_program",
                "rep_debit", "rep_heat_delta"))
            if (!map.containsKey(key)) throw new IllegalArgumentException("receipt lacks " + key);
        return map;
    }

    private static String sha256(String text) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static Path playerFile(ServerLevel level, UUID player) {
        return level.getServer().getWorldPath(LevelResource.PLAYER_DATA_DIR).resolve(player + ".dat");
    }

    private static double diskMana(ServerLevel level, UUID player) {
        try {
            var tags = NbtIo.readCompressed(playerFile(level, player), NbtAccounter.create(1_048_576))
                    .getCompound(AttachmentHolder.ATTACHMENTS_NBT_KEY);
            return tags.getDouble("vector_regnum:mana");
        } catch (IOException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
