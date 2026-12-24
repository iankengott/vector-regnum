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
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.automation.AutomationRule;
import vectorregnum.core.casting.CastCost;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.core.physics.Energy;
import vectorregnum.neoforge.FreshSurvivalFieldworkGameTests.Fieldwork;
import vectorregnum.neoforge.automation.AutomationContent;
import vectorregnum.neoforge.automation.AutomationRelayBlockEntity;
import vectorregnum.neoforge.automation.AutomationService;

/**
 * Priority 31/33: installed automation relays cross a graceful GameTest server stop, including
 * replacement before and after the restart. Two JVMs share only the saved world and a receipt
 * the runner copies from the first log.
 *
 * <p>Write phase: a survival owner programs a primary relay and a second relay at a saved site,
 * one paid pulse settles on the primary relay, the owner logs out, and two more pulses arrive
 * while the owner is offline. While the owner stays offline, a second survival player replaces
 * the second relay with a distinct program and settles one paid pulse on it. Read phase: a
 * visitor loads both sites with both owners offline, nothing may replay or be paid, the primary
 * owner returns and settles one new paid activation with no duplicate payment, then logs out.
 * The replacer then returns to activate the pre-restart replacement and replace the restored
 * primary relay, proving neither replacement can execute a stale program or bill the old owner.
 */
@EventBusSubscriber(modid = VectorRegnumMod.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
@PrefixGameTestTemplate(false)
public final class DeviceRestartGameTests {
    private static final String NS = "vector_regnum_device_restart_trial";
    private static final BlockPos RELAY = new BlockPos(5, 3, 3);
    private static final BlockPos OWNER_FEET = new BlockPos(2, 4, 3);
    private static final BlockPos RELAY_2 = new BlockPos(5, 3, 6);
    private static final BlockPos REPLACED_FEET = new BlockPos(2, 4, 6);
    private static final String PROGRAM_NAME = "device-relay";
    private static final String REPLACEMENT_PROGRAM_NAME = "device-relay-replacement";
    private static final int INSULATE = 150;
    private static final int HEAT = 16;
    private static final int REPLACEMENT_HEAT = 32;
    /** Whole-second thermal decay may shift one reading by a unit or two between sample and cast. */
    private static final int HEAT_SLACK = 2;
    private static final double FIXTURE_MANA = 5_000.0;
    private static final double EPS = 1.0e-6;
    private static final int OBSERVE_TICKS = 20;
    private static final int QUIET_TICKS = 40;

    private DeviceRestartGameTests() {
    }

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        if (NS.equals(System.getProperty("neoforge.enabledGameTestNamespaces")))
            event.register(DeviceRestartGameTests.class);
    }

    @GameTest(templateNamespace = NS, template = "empty", timeoutTicks = 1_800)
    public static void relayCrossesGracefulRestart(GameTestHelper test) throws IOException {
        var rawId = System.getenv("VR_DEVICE_ID");
        var phase = System.getenv("VR_DEVICE_PHASE");
        if (rawId == null || phase == null) throw new IllegalArgumentException("VR_DEVICE_ID and VR_DEVICE_PHASE required");
        var id = UUID.fromString(rawId);
        var owner = UUID.nameUUIDFromBytes(("device-owner/" + id).getBytes(StandardCharsets.UTF_8));
        var repOwner = UUID.nameUUIDFromBytes(("device-replacer/" + id).getBytes(StandardCharsets.UTF_8));
        switch (phase) {
            case "write" -> new Write(test, id, owner, repOwner).start();
            case "read" -> new Read(test, id, owner, repOwner, receipt(id)).start();
            default -> throw new IllegalArgumentException("Expected write or read");
        }
    }

    // ------------------------------------------------------------------ write

    private static final class Write {
        private final GameTestHelper test;
        private final UUID id;
        private final UUID owner;
        private final UUID repOwner;
        private final BlockPos site;
        private final BlockPos site2;
        private Fieldwork f;
        private Fieldwork replacer;
        private CastCost quote;
        private String primaryProgram;
        private double wallet0;
        private double wallet1;
        private double debit;
        private int heat0;
        private int heat1;
        private double repWallet1;
        private double repDebit;
        private int repHeat0;
        private int repHeat1;

        Write(GameTestHelper test, UUID id, UUID owner, UUID repOwner) {
            this.test = test;
            this.id = id;
            this.owner = owner;
            this.repOwner = repOwner;
            this.site = test.absolutePos(RELAY);
            this.site2 = test.absolutePos(RELAY_2);
        }

        private void cleanup() {
            if (f != null) {
                f.close();
                f = null;
            }
            if (replacer != null) {
                replacer.close();
                replacer = null;
            }
        }

        void start() {
            var level = test.getLevel();
            test.assertTrue(Files.notExists(playerFile(level, owner)), "fresh disposable owner profile");
            test.assertTrue(Files.notExists(playerFile(level, repOwner)), "fresh disposable replacer profile");
            f = new Fieldwork(test, owner);
            guard(this::cleanup, this::setup);
        }

        private void setup() {
            var level = test.getLevel();
            f.player.setGameMode(GameType.SURVIVAL);
            f.player.setNoGravity(true);
            test.assertTrue(!f.player.hasPermissions(2) && !f.player.isCreative(), "ordinary survival owner");
            // Same physical layout as RelayLiveProgramGameTests: copper focus under each relay,
            // a redstone block north of each relay for rising edges.
            setupSite(test, RELAY);
            setupSite(test, RELAY_2);
            // The saved position of the owner is next to the relay, so a later login reloads the site.
            placeAt(level, f.player, test.absolutePos(OWNER_FEET));
            // Fixture funding: the owner receives a test balance. This trial measures restart
            // behaviour, not survival supply, so the balance is not balance evidence.
            ManaData.setForTesting(f.player, FIXTURE_MANA, FIXTURE_MANA);
            quote = bestEffortQuote();
            var relay = relay(level, site);
            var relay2 = relay(level, site2);
            test.assertTrue(relay != null && relay2 != null, "relay block entities placed");
            test.assertTrue(relay.configure(f.player, circle(PROGRAM_NAME, HEAT), AutomationRule.risingEdge()),
                    "ordinary survivor programmed the real relay");
            test.assertTrue(relay2.configure(f.player, circle(PROGRAM_NAME, HEAT), AutomationRule.risingEdge()),
                    "ordinary survivor programmed the stale relay at site2");
            var snap = Snap.of(level, relay);
            var snap2 = Snap.of(level, relay2);
            primaryProgram = snap.programHash;
            test.assertTrue(snap.owner.equals(owner.toString()) && snap.accepted == 0 && snap.successful == 0,
                    "fresh programmed relay: " + snap);
            test.assertTrue(snap2.owner.equals(owner.toString()) && snap2.programHash.equals(primaryProgram)
                    && snap2.accepted == 0 && snap2.successful == 0, "fresh stale relay at site2: " + snap2);
            heat0 = heat(level, site.below());
            test.assertValueEqual(heat0, Energy.AMBIENT, "no early heat");
            test.assertValueEqual(heat(level, site2.below()), Energy.AMBIENT, "no early heat at site2");
            wallet0 = ManaData.available(f.player);
            test.assertTrue(Math.abs(wallet0 - FIXTURE_MANA) < EPS, "fixture wallet: " + wallet0);
            step(id, "write_programmed", "owner=" + owner + " site=" + site.toShortString() + " heat=" + heat0
                    + " wallet=" + wallet0 + " quote=" + (quote == null ? "unavailable" : quote.mana()));
            power(level, site, true);
            await(test, this::cleanup, () -> {
                var r = relay(level, site);
                return r != null && r.successfulActivations() == 1L
                        && CastingResourceService.activeCount(owner) == 0 && !NeoForgeVmService.hasActiveSpell(owner);
            }, 160, () -> "first paid pulse to settle: " + describe(level), this::settled);
        }

        /**
         * Best effort only: the quote comes from the owner's editor session. Compilation or command
         * failures here must not hide the restart behaviour, so they leave the quote unknown.
         */
        private CastCost bestEffortQuote() {
            try {
                for (String command : List.of("circle new " + PROGRAM_NAME,
                        "circle place 0 0 VM_INSULATE", "circle parameter 0 0 " + INSULATE,
                        "circle place 0 1 VM_HEAT", "circle parameter 0 1 " + HEAT,
                        "circle place 0 2 EXECUTE"))
                    f.expect(1, command);
                return CircleAuthoringService.quote(f.player, CastingMethod.INSTALLED_CIRCLE)
                        .map(q -> q.finalCost()).orElse(null);
            } catch (RuntimeException failure) {
                VectorRegnumMod.LOGGER.warn("DEVICE_STEP id={} stage=quote_unavailable reason={}", id, failure.toString());
                return null;
            }
        }

        private void settled() {
            var level = test.getLevel();
            var snap = Snap.of(level, relay(level, site));
            wallet1 = ManaData.available(f.player);
            debit = wallet0 - wallet1;
            heat1 = heat(level, site.below());
            test.assertValueEqual(snap.accepted, 1L, "one accepted activation");
            test.assertValueEqual(snap.successful, 1L, "one successful activation");
            test.assertTrue(snap.outcome.contains("settled success"), "settled success outcome: " + snap.outcome);
            test.assertValueEqual(heat1 - heat0, HEAT, "paid thermal plan warmed the plate by its heat parameter");
            test.assertTrue(debit > 0.0, "one real debit: " + debit);
            if (quote != null) test.assertTrue(Math.abs(debit - quote.mana()) < EPS,
                    "debit equals the quoted mana: debit=" + debit + " quote=" + quote.mana());
            test.assertValueEqual(CastingResourceService.activeCount(owner), 0, "no outstanding hold");
            power(level, site, false);
            step(id, "write_paid", "debit=" + debit + " quote=" + (quote == null ? "unavailable" : quote.mana())
                    + " heat0=" + heat0 + " heat1=" + heat1 + " wallet=" + wallet1 + " " + snap);
            // Owner logs out. PlayerList.remove saves the player file with the settled wallet.
            f.close();
            f = null;
            test.runAfterDelay(2, () -> guard(this::cleanup, this::loggedOut));
        }

        private void loggedOut() {
            var level = test.getLevel();
            test.assertTrue(level.getServer().getPlayerList().getPlayer(owner) == null, "owner logged out");
            double disk = diskMana(level, owner);
            test.assertTrue(Math.abs(disk - wallet1) < EPS, "logout saved the settled wallet: " + disk + " vs " + wallet1);
            step(id, "write_logged_out", "disk_wallet=" + disk);
            offlinePulse(2, () -> offlinePulse(3, this::replaceSecondSite));
        }

        /** One rising edge while the owner is offline: counted as accepted, dropped, never paid. */
        private void offlinePulse(long expectedAccepted, Runnable then) {
            var level = test.getLevel();
            await(test, this::cleanup, () -> cooldownReady(level, site), 200,
                    () -> "cooldown and low input before pulse " + expectedAccepted + ": " + describe(level), () -> {
                        var before = Snap.of(level, relay(level, site));
                        int heatBefore = heat(level, site.below());
                        power(level, site, true);
                        await(test, this::cleanup, () -> {
                            var r = relay(level, site);
                            return r != null && Snap.of(level, r).accepted == expectedAccepted
                                    && Snap.of(level, r).outcome.contains("owner offline")
                                    // Accepted rises at submit; wait for the end-of-tick drain too.
                                    && AutomationService.pendingCount() == 0;
                        }, 60, () -> "offline pulse " + expectedAccepted + " to be dropped: " + describe(level), () -> {
                            var after = Snap.of(level, relay(level, site));
                            test.assertValueEqual(after.successful, before.successful, "offline frame never succeeds");
                            test.assertTrue(after.outcome.contains("owner offline"), "dropped for the offline owner: " + after.outcome);
                            test.assertValueEqual(AutomationService.pendingCount(), 0, "no frame left queued locally");
                            test.assertValueEqual(CastingResourceService.activeCount(owner), 0, "no hold from an offline frame");
                            int heatAfter = heat(level, site.below());
                            test.assertTrue(heatAfter <= heatBefore, "offline frame added no heat: " + heatBefore + " -> " + heatAfter);
                            test.assertTrue(Math.abs(diskMana(level, owner) - wallet1) < EPS, "saved wallet unchanged");
                            power(level, site, false);
                            // Local redstone frames are queued during the block-entity tick and drained in the
                            // same server tick (ServerTickEvent.Post), so a local frame cannot still be queued
                            // when the server stops; it is accepted and then dropped immediately.
                            step(id, "write_offline_" + expectedAccepted, "dropped heat=" + heatBefore + "->" + heatAfter
                                    + " pending=" + AutomationService.pendingCount() + " " + after);
                            then.run();
                        });
                    });
        }

        /** Pre-restart replacement at site2 while the original owner is offline. */
        private void replaceSecondSite() {
            var level = test.getLevel();
            replacer = new Fieldwork(test, repOwner);
            replacer.player.setGameMode(GameType.SURVIVAL);
            replacer.player.setNoGravity(true);
            test.assertTrue(!replacer.player.hasPermissions(2) && !replacer.player.isCreative(),
                    "ordinary survival replacer");
            placeAt(level, replacer.player, test.absolutePos(REPLACED_FEET));
            ManaData.setForTesting(replacer.player, FIXTURE_MANA, FIXTURE_MANA);
            var stale = relay(level, site2);
            var replacement = replaceRelay(test, level, site2, stale, replacer.player,
                    circle(REPLACEMENT_PROGRAM_NAME, REPLACEMENT_HEAT));
            var repSnap = Snap.of(level, replacement);
            test.assertTrue(repSnap.owner.equals(repOwner.toString()) && !repSnap.programHash.equals(primaryProgram)
                    && repSnap.accepted == 0 && repSnap.successful == 0, "pre-restart replacement configured: " + repSnap);
            repHeat0 = heat(level, site2.below());
            test.assertValueEqual(repHeat0, Energy.AMBIENT, "no early heat before pre-restart replacement pulse");
            power(level, site2, true);
            await(test, this::cleanup, () -> {
                var r = relay(level, site2);
                return r != null && r.successfulActivations() == 1L
                        && CastingResourceService.activeCount(repOwner) == 0 && !NeoForgeVmService.hasActiveSpell(repOwner);
            }, 160, () -> "pre-restart replacement pulse to settle: " + describe(level), this::replacementSettled);
        }

        private void replacementSettled() {
            var level = test.getLevel();
            var snap = Snap.of(level, relay(level, site2));
            repWallet1 = ManaData.available(replacer.player);
            repDebit = FIXTURE_MANA - repWallet1;
            repHeat1 = heat(level, site2.below());
            test.assertValueEqual(snap.accepted, 1L, "one accepted pre-restart replacement activation");
            test.assertValueEqual(snap.successful, 1L, "one successful pre-restart replacement activation");
            test.assertTrue(snap.outcome.contains("settled success"), "pre-restart replacement settled: " + snap.outcome);
            test.assertValueEqual(repHeat1 - repHeat0, REPLACEMENT_HEAT,
                    "pre-restart replacement warmed plate by REPLACEMENT_HEAT, not stale HEAT");
            test.assertTrue(repDebit > 0.0, "replacer paid real mana: " + repDebit);
            test.assertValueEqual(CastingResourceService.activeCount(repOwner), 0, "no replacer hold");
            test.assertValueEqual(CastingResourceService.activeCount(owner), 0, "no offline owner hold");
            test.assertFalse(NeoForgeVmService.hasActiveSpell(owner), "no offline owner spell");
            test.assertTrue(Math.abs(diskMana(level, owner) - wallet1) < EPS,
                    "offline owner wallet untouched by pre-restart replacement");
            power(level, site2, false);
            step(id, "write_replaced", "rep_owner=" + repOwner + " debit=" + repDebit
                    + " heat=" + repHeat0 + "->" + repHeat1 + " wallet=" + repWallet1 + " " + snap);
            finish();
        }

        private void finish() {
            var level = test.getLevel();
            await(test, this::cleanup, () -> {
                var r = relay(level, site);
                var r2 = relay(level, site2);
                return r != null && r2 != null && Snap.of(level, r).observed == 0 && Snap.of(level, r2).observed == 0;
            }, 60, () -> "inputs to read zero: " + describe(level), () -> {
                replacer.close();
                replacer = null;
                test.runAfterDelay(3, () -> guard(this::cleanup, () -> {
                    var relay = relay(level, site);
                    var relay2 = relay(level, site2);
                    var snap = Snap.of(level, relay);
                    var snap2 = Snap.of(level, relay2);
                    test.assertValueEqual(snap.accepted, 3L, "three accepted activations in total");
                    test.assertValueEqual(snap.successful, 1L, "only the owner-present pulse succeeded");
                    test.assertValueEqual(snap.observed, 0, "input low before shutdown");
                    test.assertValueEqual(snap2.accepted, 1L, "one accepted pre-restart replacement activation");
                    test.assertValueEqual(snap2.successful, 1L, "one successful pre-restart replacement activation");
                    test.assertValueEqual(snap2.observed, 0, "site2 input low before shutdown");
                    test.assertValueEqual(AutomationService.pendingCount(), 0, "nothing queued at shutdown");
                    test.assertValueEqual(CastingResourceService.activeCount(owner), 0, "no hold at shutdown");
                    test.assertValueEqual(CastingResourceService.activeCount(repOwner), 0, "no replacer hold at shutdown");
                    level.getDataStorage().save();
                    double disk = diskMana(level, owner);
                    double repDisk = diskMana(level, repOwner);
                    test.assertTrue(Math.abs(disk - wallet1) < EPS, "wallet on disk is the settled wallet");
                    test.assertTrue(Math.abs(repDisk - repWallet1) < EPS, "replacer wallet on disk is the settled wallet");
                    var r = new LinkedHashMap<String, String>();
                    r.put("owner", owner.toString());
                    r.put("x", Integer.toString(site.getX()));
                    r.put("y", Integer.toString(site.getY()));
                    r.put("z", Integer.toString(site.getZ()));
                    r.put("accepted", Long.toString(snap.accepted));
                    r.put("successful", Long.toString(snap.successful));
                    r.put("wallet", Double.toString(disk));
                    r.put("debit", Double.toString(debit));
                    r.put("heat_delta", Integer.toString(heat1 - heat0));
                    r.put("cooldown", Integer.toString(relay.rule().cooldownTicks()));
                    r.put("last_tick", Long.toString(snap.lastTick));
                    r.put("program", snap.programHash);
                    r.put("tick", Long.toString(level.getGameTime()));
                    r.put("rep_owner", repOwner.toString());
                    r.put("rep_x", Integer.toString(site2.getX()));
                    r.put("rep_y", Integer.toString(site2.getY()));
                    r.put("rep_z", Integer.toString(site2.getZ()));
                    r.put("rep_accepted", Long.toString(snap2.accepted));
                    r.put("rep_successful", Long.toString(snap2.successful));
                    r.put("rep_wallet", Double.toString(repDisk));
                    r.put("rep_debit", Double.toString(repDebit));
                    r.put("rep_heat_delta", Integer.toString(repHeat1 - repHeat0));
                    r.put("rep_last_tick", Long.toString(snap2.lastTick));
                    r.put("rep_program", snap2.programHash);
                    var line = new StringBuilder(id.toString());
                    r.forEach((k, v) -> line.append(';').append(k).append('=').append(v));
                    VectorRegnumMod.LOGGER.info("DEVICE_RECEIPT={}", line);
                    VectorRegnumMod.LOGGER.info("DEVICE_WRITTEN id={}", id);
                    test.succeed();
                }));
            });
        }

        private String describe(ServerLevel level) {
            var r = relay(level, site);
            var r2 = relay(level, site2);
            return (r == null ? "relay unloaded" : Snap.of(level, r))
                    + " | site2=" + (r2 == null ? "unloaded" : Snap.of(level, r2))
                    + " tick=" + level.getGameTime()
                    + " heat=" + heat(level, site.below()) + "/" + heat(level, site2.below());
        }
    }

    // ------------------------------------------------------------------- read

    private static final class Read {
        private final GameTestHelper test;
        private final UUID id;
        private final UUID owner;
        private final UUID repOwner;
        private final Map<String, String> receipt;
        private final BlockPos site;
        private final BlockPos site2;
        private final double wallet;
        private final long accepted;
        private final long successful;
        private final long lastTick;
        private final String program;
        private final double debit;
        private final int heatDelta;
        private final double repWallet;
        private final long repAccepted;
        private final long repSuccessful;
        private final long repLastTick;
        private final String repProgram;
        private final double repDebit;
        private final int repHeatDelta;
        private Fieldwork visitor;
        private Fieldwork returning;
        private Fieldwork replacer;
        private int loadedPolls;
        private int heatStart;
        private int repHeatStart;
        private String outcomeStart;
        private String repOutcomeStart;
        private double walletAfter;
        private double finalWallet;
        private long acceptedAfter;
        private long successfulAfter;
        private int site2HeatSettled;

        Read(GameTestHelper test, UUID id, UUID owner, UUID repOwner, Map<String, String> receipt) {
            this.test = test;
            this.id = id;
            this.owner = owner;
            this.repOwner = repOwner;
            this.receipt = receipt;
            this.site = new BlockPos(Integer.parseInt(receipt.get("x")), Integer.parseInt(receipt.get("y")),
                    Integer.parseInt(receipt.get("z")));
            this.site2 = new BlockPos(Integer.parseInt(receipt.get("rep_x")), Integer.parseInt(receipt.get("rep_y")),
                    Integer.parseInt(receipt.get("rep_z")));
            this.wallet = Double.parseDouble(receipt.get("wallet"));
            this.accepted = Long.parseLong(receipt.get("accepted"));
            this.successful = Long.parseLong(receipt.get("successful"));
            this.lastTick = Long.parseLong(receipt.get("last_tick"));
            this.program = receipt.get("program");
            this.debit = Double.parseDouble(receipt.get("debit"));
            this.heatDelta = Integer.parseInt(receipt.get("heat_delta"));
            this.repWallet = Double.parseDouble(receipt.get("rep_wallet"));
            this.repAccepted = Long.parseLong(receipt.get("rep_accepted"));
            this.repSuccessful = Long.parseLong(receipt.get("rep_successful"));
            this.repLastTick = Long.parseLong(receipt.get("rep_last_tick"));
            this.repProgram = receipt.get("rep_program");
            this.repDebit = Double.parseDouble(receipt.get("rep_debit"));
            this.repHeatDelta = Integer.parseInt(receipt.get("rep_heat_delta"));
            test.assertValueEqual(UUID.fromString(receipt.get("owner")), owner, "receipt names this trial's owner");
            test.assertValueEqual(UUID.fromString(receipt.get("rep_owner")), repOwner, "receipt names this trial's replacer");
            test.assertFalse(repProgram.equals(program), "replacement program differs from stale program");
        }

        private void cleanup() {
            if (visitor != null) {
                visitor.close();
                visitor = null;
            }
            if (returning != null) {
                returning.close();
                returning = null;
            }
            if (replacer != null) {
                replacer.close();
                replacer = null;
            }
        }

        void start() throws IOException {
            var level = test.getLevel();
            restoreSavedClock(level);
            test.assertTrue(level.getServer().getPlayerList().getPlayer(owner) == null, "owner is offline at start");
            test.assertTrue(level.getServer().getPlayerList().getPlayer(repOwner) == null, "replacer is offline at start");
            test.assertValueEqual(AutomationService.pendingCount(), 0, "no automation frame pending after restart");
            test.assertValueEqual(CastingResourceService.activeCount(owner), 0, "no hold for the offline owner");
            test.assertValueEqual(CastingResourceService.activeCount(repOwner), 0, "no hold for the offline replacer");
            test.assertFalse(NeoForgeVmService.hasActiveSpell(owner), "no replayed spell for the offline owner");
            test.assertFalse(NeoForgeVmService.hasActiveSpell(repOwner), "no replayed spell for the offline replacer");
            double disk = diskMana(level, owner);
            double repDisk = diskMana(level, repOwner);
            test.assertTrue(Math.abs(disk - wallet) < EPS, "saved owner wallet before any load: " + disk + " vs " + wallet);
            test.assertTrue(Math.abs(repDisk - repWallet) < EPS,
                    "saved replacer wallet before any load: " + repDisk + " vs " + repWallet);
            step(id, "read_start", "clock=" + level.getGameTime() + " disk_wallet=" + disk + " site=" + site.toShortString());
            // Both owners stay offline. A visitor walks to the sites and loads them through normal tracking.
            visitor = visitor(test, site.west(3).above());
            await(test, this::cleanup, () -> {
                if (relay(level, site) != null && relay(level, site2) != null) loadedPolls++;
                return loadedPolls >= 2;
            }, 400, () -> "relay chunks loaded by the visitor", this::restored);
        }

        /**
         * GameTestServer builds fresh level data on every launch, so its clock restarts while chunks
         * and data files persist. A dedicated server loads level.dat instead. Restore that saved
         * clock before the relay chunk loads, only forward. The relay cooldown compares the game
         * clock with the saved last accepted tick, so a rewound clock would block the relay.
         */
        private void restoreSavedClock(ServerLevel level) throws IOException {
            var file = level.getServer().getWorldPath(LevelResource.LEVEL_DATA_FILE);
            long saved = NbtIo.readCompressed(file, NbtAccounter.create(16_777_216)).getCompound("Data").getLong("Time");
            long harness = level.getGameTime();
            long written = Long.parseLong(receipt.get("tick"));
            test.assertTrue(saved >= written, "level.dat holds the first server's final clock: " + saved + " < " + written);
            test.assertTrue(level.getChunkSource().getChunkNow(site.getX() >> 4, site.getZ() >> 4) == null,
                    "relay site not yet loaded when the clock is restored");
            test.assertTrue(level.getChunkSource().getChunkNow(site2.getX() >> 4, site2.getZ() >> 4) == null,
                    "replacement relay site not yet loaded when the clock is restored");
            if (saved > harness) level.getServer().getWorldData().overworldData().setGameTime(saved);
            VectorRegnumMod.LOGGER.info("DEVICE_CLOCK id={} saved={} harness={} restored={}", id, saved, harness,
                    level.getGameTime());
        }

        private void restored() {
            var level = test.getLevel();
            var relay = relay(level, site);
            var relay2 = relay(level, site2);
            var snap = Snap.of(level, relay);
            var snap2 = Snap.of(level, relay2);
            test.assertTrue(relay.configured() && relay.owner().filter(owner::equals).isPresent(),
                    "restored relay is configured for the same owner: " + snap);
            test.assertValueEqual(snap.programHash, program, "restored program equals the written program");
            test.assertValueEqual(snap.accepted, accepted, "accepted counter restored");
            test.assertValueEqual(snap.successful, successful, "successful counter restored");
            test.assertValueEqual(snap.lastTick, lastTick, "last accepted tick restored");
            test.assertValueEqual(snap.observed, 0, "input restored low");
            test.assertTrue(snap.outcome.contains("owner offline"), "last outcome is the dropped frame: " + snap.outcome);
            test.assertTrue(relay2.configured() && relay2.owner().filter(repOwner::equals).isPresent(),
                    "pre-restart replacement kept replacer owner, not stale owner: " + snap2);
            test.assertValueEqual(snap2.programHash, repProgram, "pre-restart replacement kept its own program");
            test.assertValueEqual(snap2.accepted, repAccepted, "site2 accepted counter restored");
            test.assertValueEqual(snap2.successful, repSuccessful, "site2 successful counter restored");
            test.assertValueEqual(snap2.lastTick, repLastTick, "site2 last accepted tick restored");
            test.assertValueEqual(snap2.observed, 0, "site2 input restored low");
            outcomeStart = snap.outcome;
            repOutcomeStart = snap2.outcome;
            heatStart = heat(level, site.below());
            repHeatStart = heat(level, site2.below());
            test.assertTrue(heatStart >= Energy.AMBIENT, "thermal plate readable after reload: " + heatStart);
            test.assertTrue(repHeatStart >= Energy.AMBIENT, "site2 thermal plate readable after reload: " + repHeatStart);
            step(id, "read_restored", "heat=" + heatStart + " tick=" + level.getGameTime() + " " + snap);
            observe(OBSERVE_TICKS);
        }

        /** Nothing queued before the shutdown may replay: no counter, heat, payment or outcome change. */
        private void observe(int left) {
            guard(this::cleanup, () -> {
                var level = test.getLevel();
                var snap = Snap.of(level, relay(level, site));
                var snap2 = Snap.of(level, relay(level, site2));
                test.assertValueEqual(snap.accepted, accepted, "no replayed activation (accepted)");
                test.assertValueEqual(snap.successful, successful, "no replayed activation (successful)");
                test.assertValueEqual(snap.outcome, outcomeStart, "no replayed outcome");
                test.assertValueEqual(snap2.accepted, repAccepted, "no replayed site2 activation (accepted)");
                test.assertValueEqual(snap2.successful, repSuccessful, "no replayed site2 activation (successful)");
                test.assertValueEqual(snap2.outcome, repOutcomeStart, "no replayed site2 outcome");
                test.assertValueEqual(AutomationService.pendingCount(), 0, "nothing queued after reload");
                test.assertValueEqual(CastingResourceService.activeCount(owner), 0, "no hold for the offline owner");
                test.assertValueEqual(CastingResourceService.activeCount(repOwner), 0, "no hold for the offline replacer");
                test.assertTrue(heat(level, site.below()) <= heatStart, "no heat gained from a replay");
                test.assertTrue(heat(level, site2.below()) <= repHeatStart, "no site2 heat gained from a replay");
                if (left > 0) {
                    test.runAfterDelay(1, () -> observe(left - 1));
                    return;
                }
                test.assertTrue(Math.abs(diskMana(level, owner) - wallet) < EPS, "offline wallet unchanged on disk");
                test.assertTrue(Math.abs(diskMana(level, repOwner) - repWallet) < EPS,
                        "offline replacer wallet unchanged on disk");
                step(id, "visitor_unchanged", "ticks=" + OBSERVE_TICKS + " heat=" + heat(level, site.below()) + " " + snap);
                offlinePulse();
            });
        }

        private void offlinePulse() {
            var level = test.getLevel();
            await(test, this::cleanup, () -> cooldownReady(level, site), 200,
                    () -> "cooldown before the offline pulse: " + describe(level), () -> {
                        int heatBefore = heat(level, site.below());
                        power(level, site, true);
                        await(test, this::cleanup, () -> {
                            var r = relay(level, site);
                            return r != null && Snap.of(level, r).accepted == accepted + 1
                                    && Snap.of(level, r).outcome.contains("owner offline")
                                    // Accepted rises at submit; wait for the end-of-tick drain too.
                                    && AutomationService.pendingCount() == 0;
                        }, 60, () -> "offline pulse to be dropped: " + describe(level), () -> {
                            var snap = Snap.of(level, relay(level, site));
                            test.assertValueEqual(snap.successful, successful, "offline frame did not succeed");
                            test.assertValueEqual(AutomationService.pendingCount(), 0, "no frame left queued");
                            test.assertValueEqual(CastingResourceService.activeCount(owner), 0, "no hold from the offline frame");
                            int heatAfter = heat(level, site.below());
                            test.assertTrue(heatAfter <= heatBefore, "offline frame added no heat: " + heatBefore + " -> " + heatAfter);
                            test.assertTrue(Math.abs(diskMana(level, owner) - wallet) < EPS, "saved wallet unchanged");
                            power(level, site, false);
                            step(id, "offline_dropped", "heat=" + heatBefore + "->" + heatAfter + " " + snap);
                            ownerReturns();
                        });
                    });
        }

        private void ownerReturns() {
            var level = test.getLevel();
            visitor.close();
            visitor = null;
            returning = new Fieldwork(test, owner);
            test.assertTrue(!returning.player.hasPermissions(2) && !returning.player.isCreative(),
                    "returning owner is an ordinary player");
            test.assertTrue(returning.player.blockPosition().closerThan(site, 8),
                    "owner returned to the saved site: " + returning.player.blockPosition());
            returning.balance(wallet, "login restored the settled wallet");
            step(id, "owner_returned", "pos=" + returning.player.blockPosition().toShortString()
                    + " wallet=" + ManaData.available(returning.player));
            await(test, this::cleanup, () -> relay(level, site) != null && cooldownReady(level, site), 200,
                    () -> "cooldown before the owner's pulse: " + describe(level), this::ownerPulse);
        }

        private void ownerPulse() {
            var level = test.getLevel();
            var before = Snap.of(level, relay(level, site));
            double walletBefore = ManaData.available(returning.player);
            int heatBefore = heat(level, site.below());
            test.assertTrue(Math.abs(walletBefore - wallet) < EPS, "wallet before the pulse: " + walletBefore);
            power(level, site, true);
            await(test, this::cleanup, () -> {
                var r = relay(level, site);
                return r != null && r.successfulActivations() == before.successful + 1
                        && CastingResourceService.activeCount(owner) == 0 && !NeoForgeVmService.hasActiveSpell(owner);
            }, 160, () -> "owner pulse to settle: " + describe(level), () -> {
                var snap = Snap.of(level, relay(level, site));
                test.assertValueEqual(snap.accepted, before.accepted + 1, "exactly one new accepted activation");
                test.assertValueEqual(snap.successful, before.successful + 1, "exactly one new success");
                test.assertTrue(snap.outcome.contains("settled success"), "settled success outcome: " + snap.outcome);
                walletAfter = ManaData.available(returning.player);
                double spent = walletBefore - walletAfter;
                test.assertTrue(Math.abs(spent - debit) < EPS,
                        "one debit equal to the write-phase debit: spent=" + spent + " write=" + debit);
                int heatAfter = heat(level, site.below());
                int delta = heatAfter - heatBefore;
                test.assertTrue(delta >= heatDelta - HEAT_SLACK && delta <= heatDelta,
                        "heat delta like the write phase: " + delta + " vs " + heatDelta + " (" + heatBefore + " -> " + heatAfter + ")");
                test.assertValueEqual(CastingResourceService.activeCount(owner), 0, "no outstanding hold");
                acceptedAfter = snap.accepted;
                successfulAfter = snap.successful;
                power(level, site, false);
                step(id, "owner_settled", "debit=" + spent + " heat=" + heatBefore + "->" + heatAfter + " wallet=" + walletAfter
                        + " " + snap);
                quiet(QUIET_TICKS, heatAfter);
            });
        }

        /** No second payment or activation follows the single settlement. */
        private void quiet(int left, int heatAfter) {
            guard(this::cleanup, () -> {
                var level = test.getLevel();
                var snap = Snap.of(level, relay(level, site));
                test.assertValueEqual(snap.accepted, acceptedAfter, "no further accepted activation");
                test.assertValueEqual(snap.successful, successfulAfter, "no further success");
                returning.balance(walletAfter, "no duplicate payment");
                test.assertValueEqual(CastingResourceService.activeCount(owner), 0, "no hold");
                test.assertTrue(heat(level, site.below()) <= heatAfter, "no further heat");
                test.assertValueEqual(AutomationService.pendingCount(), 0, "nothing queued");
                if (left > 0) {
                    test.runAfterDelay(1, () -> quiet(left - 1, heatAfter));
                    return;
                }
                step(id, "no_duplicate", "ticks=" + QUIET_TICKS + " wallet=" + walletAfter + " " + snap);
                finalWallet = ManaData.available(returning.player);
                returning.close();
                returning = null;
                test.assertTrue(Math.abs(diskMana(level, owner) - finalWallet) < EPS,
                        "saved wallet equals the final in-game wallet");
                test.runAfterDelay(2, () -> guard(this::cleanup, this::verifyReplacements));
            });
        }

        /**
         * With the original owner offline, the replacer returns to pulse the pre-restart
         * replacement at {@code site2}, then replaces the restored primary relay at {@code site}
         * with a distinct program and pulses it. Neither path may run the stale program or bill
         * the offline owner.
         */
        private void verifyReplacements() {
            var level = test.getLevel();
            test.assertTrue(level.getServer().getPlayerList().getPlayer(owner) == null,
                    "owner logged out before replacement checks");
            test.assertValueEqual(CastingResourceService.activeCount(owner), 0, "no owner hold before replacement");
            test.assertFalse(NeoForgeVmService.hasActiveSpell(owner), "no owner spell before replacement");
            test.assertTrue(Math.abs(diskMana(level, owner) - finalWallet) < EPS,
                    "owner saved wallet intact before replacement");
            replacer = new Fieldwork(test, repOwner);
            test.assertTrue(!replacer.player.hasPermissions(2) && !replacer.player.isCreative(),
                    "returning replacer is an ordinary player");
            test.assertTrue(replacer.player.blockPosition().closerThan(site2, 8),
                    "replacer returned to the saved site2: " + replacer.player.blockPosition());
            replacer.balance(repWallet, "login restored the replacer's settled wallet");
            await(test, this::cleanup, () -> relay(level, site) != null && relay(level, site2) != null
                    && cooldownReady(level, site2), 200,
                    () -> "cooldown before pre-restart replacement pulse: " + describe(level),
                    this::pulsePreRestartReplacement);
        }

        private void pulsePreRestartReplacement() {
            var level = test.getLevel();
            var before = Snap.of(level, relay(level, site2));
            double walletBefore = ManaData.available(replacer.player);
            int heatBefore = heat(level, site2.below());
            test.assertTrue(Math.abs(walletBefore - repWallet) < EPS, "replacer wallet before site2 pulse: " + walletBefore);
            power(level, site2, true);
            await(test, this::cleanup, () -> {
                var r = relay(level, site2);
                return r != null && r.successfulActivations() == before.successful + 1
                        && CastingResourceService.activeCount(repOwner) == 0
                        && !NeoForgeVmService.hasActiveSpell(repOwner);
            }, 160, () -> "pre-restart replacement pulse to settle: " + describe(level), () -> {
                var snap = Snap.of(level, relay(level, site2));
                test.assertValueEqual(snap.owner, repOwner.toString(), "site2 still owned by replacer");
                test.assertValueEqual(snap.programHash, repProgram, "site2 still holds replacement program");
                test.assertValueEqual(snap.accepted, before.accepted + 1, "one new accepted activation at site2");
                test.assertValueEqual(snap.successful, before.successful + 1, "one new success at site2");
                test.assertTrue(snap.outcome.contains("settled success"), "site2 settled success: " + snap.outcome);
                double walletNow = ManaData.available(replacer.player);
                double spent = walletBefore - walletNow;
                test.assertTrue(Math.abs(spent - repDebit) < EPS,
                        "site2 debit equals write-phase replacement debit: spent=" + spent + " write=" + repDebit);
                int heatAfter = heat(level, site2.below());
                int delta = heatAfter - heatBefore;
                test.assertTrue(delta >= repHeatDelta - HEAT_SLACK && delta <= repHeatDelta,
                        "site2 warmed by REPLACEMENT_HEAT, not stale HEAT: " + delta + " vs " + repHeatDelta);
                test.assertTrue(Math.abs(diskMana(level, owner) - finalWallet) < EPS,
                        "offline owner wallet untouched by pre-restart replacement");
                test.assertValueEqual(CastingResourceService.activeCount(owner), 0, "no owner hold after site2");
                test.assertFalse(NeoForgeVmService.hasActiveSpell(owner), "no owner spell after site2");
                site2HeatSettled = heatAfter;
                power(level, site2, false);
                step(id, "pre_replacement_settled", "debit=" + spent + " heat=" + heatBefore + "->" + heatAfter
                        + " replacer_wallet=" + walletNow + " " + snap);
                replaceRestoredPrimaryRelay(walletNow, snap.accepted, snap.successful);
            });
        }

        private void replaceRestoredPrimaryRelay(double replacerWalletBefore, long site2Accepted, long site2Successful) {
            var level = test.getLevel();
            var stale = relay(level, site);
            var staleSnap = Snap.of(level, stale);
            test.assertValueEqual(staleSnap.owner, owner.toString(), "restored primary still owned by old owner before swap");
            test.assertValueEqual(staleSnap.programHash, program, "restored primary still holds stale program before swap");
            test.assertValueEqual(staleSnap.accepted, acceptedAfter, "restored primary accepted count before swap");
            test.assertValueEqual(staleSnap.successful, successfulAfter, "restored primary successful count before swap");
            var replacement = replaceRelay(test, level, site, stale, replacer.player,
                    circle(REPLACEMENT_PROGRAM_NAME, REPLACEMENT_HEAT));
            var repSnap = Snap.of(level, replacement);
            test.assertValueEqual(repSnap.owner, repOwner.toString(), "post-restart replacement owned by replacer");
            test.assertValueEqual(repSnap.programHash, repProgram, "post-restart replacement holds replacement program");
            test.assertValueEqual(repSnap.accepted, 0L, "post-restart replacement resets accepted count");
            test.assertValueEqual(repSnap.successful, 0L, "post-restart replacement resets successful count");
            test.assertTrue(Math.abs(diskMana(level, owner) - finalWallet) < EPS,
                    "offline owner wallet untouched by post-restart replacement");
            step(id, "post_relay_replaced", "old_owner=" + owner + " new_owner=" + repOwner + " " + repSnap);
            int heatBefore = heat(level, site.below());
            power(level, site, true);
            await(test, this::cleanup, () -> {
                var r = relay(level, site);
                return r != null && r.successfulActivations() == 1L
                        && CastingResourceService.activeCount(repOwner) == 0
                        && !NeoForgeVmService.hasActiveSpell(repOwner);
            }, 160, () -> "post-restart replacement pulse to settle: " + describe(level), () -> {
                var snap = Snap.of(level, relay(level, site));
                test.assertValueEqual(snap.owner, repOwner.toString(), "post-restart relay kept replacer owner");
                test.assertValueEqual(snap.programHash, repProgram, "post-restart relay kept replacement program");
                test.assertValueEqual(snap.accepted, 1L, "one accepted activation on post-restart replacement");
                test.assertValueEqual(snap.successful, 1L, "one success on post-restart replacement");
                test.assertTrue(snap.outcome.contains("settled success"), "post-restart settled: " + snap.outcome);
                double walletNow = ManaData.available(replacer.player);
                double spent = replacerWalletBefore - walletNow;
                test.assertTrue(Math.abs(spent - repDebit) < EPS,
                        "post-restart debit equals replacement debit: spent=" + spent + " write=" + repDebit);
                int heatAfter = heat(level, site.below());
                int delta = heatAfter - heatBefore;
                test.assertTrue(delta >= repHeatDelta - HEAT_SLACK && delta <= repHeatDelta,
                        "post-restart replacement warmed by REPLACEMENT_HEAT, not stale HEAT: "
                                + delta + " vs " + repHeatDelta);
                test.assertTrue(Math.abs(diskMana(level, owner) - finalWallet) < EPS,
                        "offline owner wallet untouched by post-restart replacement activation");
                test.assertValueEqual(CastingResourceService.activeCount(owner), 0, "no owner hold after swap");
                test.assertFalse(NeoForgeVmService.hasActiveSpell(owner), "no owner spell after swap");
                power(level, site, false);
                step(id, "post_replacement_settled", "debit=" + spent + " heat=" + heatBefore + "->" + heatAfter
                        + " replacer_wallet=" + walletNow + " " + snap);
                replacementQuiet(OBSERVE_TICKS, heatAfter, walletNow, site2Accepted, site2Successful);
            });
        }

        private void replacementQuiet(int left, int siteHeatAfter, double replacerWalletAfter,
                long site2Accepted, long site2Successful) {
            guard(this::cleanup, () -> {
                var level = test.getLevel();
                var snap = Snap.of(level, relay(level, site));
                var snap2 = Snap.of(level, relay(level, site2));
                test.assertValueEqual(snap.accepted, 1L, "no further post-restart replacement activation");
                test.assertValueEqual(snap.successful, 1L, "no further post-restart replacement success");
                test.assertValueEqual(snap2.accepted, site2Accepted, "no further pre-restart replacement activation");
                test.assertValueEqual(snap2.successful, site2Successful, "no further pre-restart replacement success");
                replacer.balance(replacerWalletAfter, "no duplicate replacer payment");
                test.assertValueEqual(CastingResourceService.activeCount(repOwner), 0, "no replacer hold");
                test.assertFalse(NeoForgeVmService.hasActiveSpell(repOwner), "no running replacer spell");
                test.assertValueEqual(CastingResourceService.activeCount(owner), 0, "no offline owner hold");
                test.assertFalse(NeoForgeVmService.hasActiveSpell(owner), "no running offline owner spell");
                test.assertTrue(heat(level, site.below()) <= siteHeatAfter, "no further heat at primary site");
                test.assertTrue(heat(level, site2.below()) <= site2HeatSettled, "no further heat at site2");
                test.assertValueEqual(AutomationService.pendingCount(), 0, "nothing queued after replacement");
                if (left > 0) {
                    test.runAfterDelay(1, () -> replacementQuiet(left - 1, siteHeatAfter, replacerWalletAfter,
                            site2Accepted, site2Successful));
                    return;
                }
                step(id, "replacement_verified", "ticks=" + OBSERVE_TICKS + " replacer_wallet=" + replacerWalletAfter
                        + " owner_disk_wallet=" + diskMana(level, owner));
                double repFinal = ManaData.available(replacer.player);
                replacer.close();
                replacer = null;
                test.assertTrue(Math.abs(diskMana(level, repOwner) - repFinal) < EPS,
                        "saved replacer wallet equals final in-game wallet");
                test.assertTrue(Math.abs(diskMana(level, owner) - finalWallet) < EPS,
                        "saved owner wallet still equals final in-game wallet after replacement");
                VectorRegnumMod.LOGGER.info("DEVICE_RESTORED id={}", id);
                test.succeed();
            });
        }

        private String describe(ServerLevel level) {
            var r = relay(level, site);
            var r2 = relay(level, site2);
            return (r == null ? "relay unloaded" : Snap.of(level, r))
                    + " | site2=" + (r2 == null ? "unloaded" : Snap.of(level, r2))
                    + " tick=" + level.getGameTime();
        }
    }

    // ---------------------------------------------------------------- helpers

    /** Relay status as persisted, read through the block entity's own save path. */
    private record Snap(String owner, String programHash, long accepted, long successful, long lastTick,
            String outcome, int observed) {
        static Snap of(ServerLevel level, AutomationRelayBlockEntity relay) {
            var tag = relay.saveWithFullMetadata(level.registryAccess());
            return new Snap(tag.getString("owner"), sha256(tag.getString("program")),
                    tag.getLong("accepted_activations"), tag.getLong("successful_activations"),
                    tag.getLong("last_accepted_tick"), tag.getString("last_outcome"), tag.getInt("observed_power"));
        }
    }

    /** Loaded relay or null. Never forces a chunk to load. */
    private static AutomationRelayBlockEntity relay(ServerLevel level, BlockPos site) {
        var chunk = level.getChunkSource().getChunkNow(site.getX() >> 4, site.getZ() >> 4);
        return chunk != null && chunk.getBlockEntity(site) instanceof AutomationRelayBlockEntity relay ? relay : null;
    }

    /** True once the rule's cooldown has elapsed on the game clock and the relay has seen input low. */
    private static boolean cooldownReady(ServerLevel level, BlockPos site) {
        var relay = relay(level, site);
        if (relay == null) return false;
        var snap = Snap.of(level, relay);
        return snap.observed == 0 && (snap.lastTick < 0 || level.getGameTime() - snap.lastTick >= relay.rule().cooldownTicks());
    }

    /** Absolute coordinates only: the site comes from the receipt, never from a test origin. */
    private static void power(ServerLevel level, BlockPos site, boolean on) {
        level.setBlock(site.north(), (on ? Blocks.REDSTONE_BLOCK : Blocks.AIR).defaultBlockState(), 3);
    }

    private static int heat(ServerLevel level, BlockPos focus) {
        return ThermalStorage.get(level).read(focus, level.getBlockState(focus), level.getGameTime()).heat();
    }

    private static void setupSite(GameTestHelper test, BlockPos pos) {
        test.setBlock(pos.below(), Blocks.COPPER_BLOCK);
        test.setBlock(pos, AutomationContent.automationRelay());
        test.setBlock(pos.above(), Blocks.AIR);
        test.setBlock(pos.north(), Blocks.AIR);
    }

    private static void placeAt(ServerLevel level, net.minecraft.server.level.ServerPlayer player, BlockPos target) {
        var feet = Vec3.atBottomCenterOf(target);
        player.moveTo(feet.x, feet.y, feet.z, 0, 0);
        player.connection.teleport(feet.x, feet.y, feet.z, 0, 0);
        player.setDeltaMovement(Vec3.ZERO);
        player.setKnownMovement(Vec3.ZERO);
        level.getChunkSource().move(player);
    }

    /** Removes a live relay at {@code site}, places a fresh relay block, and configures it for {@code replacer}. */
    private static AutomationRelayBlockEntity replaceRelay(GameTestHelper test, ServerLevel level, BlockPos site,
            AutomationRelayBlockEntity stale, net.minecraft.server.level.ServerPlayer replacer, MagicCircle program) {
        test.assertTrue(stale != null && stale.configured(), "stale relay present before replacement");
        test.assertFalse(stale.configure(replacer, program, AutomationRule.risingEdge()),
                "non-owner cannot overwrite another owner's live relay");
        test.assertTrue(level.removeBlock(site, false), "removed stale relay block");
        test.assertTrue(stale.isRemoved() && relay(level, site) == null, "stale relay detached from site");
        level.setBlock(site, AutomationContent.automationRelay().defaultBlockState(), 3);
        var fresh = relay(level, site);
        test.assertTrue(fresh != null && fresh != stale && !fresh.configured() && fresh.owner().isEmpty()
                && fresh.acceptedActivations() == 0L && fresh.successfulActivations() == 0L,
                "fresh unprogrammed replacement relay at " + site.toShortString());
        test.assertFalse(stale.configure(replacer, program, AutomationRule.risingEdge()),
                "detached stale relay rejects configure");
        test.assertFalse(stale.requestRemote(replacer), "detached stale relay rejects remote request");
        test.assertTrue(fresh.configure(replacer, program, AutomationRule.risingEdge()),
                "replacer programmed fresh replacement relay");
        return fresh;
    }

    private static MagicCircle circle(String name, int heat) {
        List<PlacedSigil> steps = new ArrayList<>();
        for (String word : List.of("INSULATE " + INSULATE, "HEAT " + heat)) {
            var split = word.split(" ");
            steps.add(new PlacedSigil(new CircleCoordinate(0, steps.size()), "VM_" + split[0],
                    List.of(new CircleValue.NumberValue(split[1]))));
        }
        steps.add(new PlacedSigil(new CircleCoordinate(0, steps.size()), "EXECUTE"));
        return new MagicCircle(MagicCircle.CURRENT_SCHEMA_VERSION, name, name, 1, 8, steps);
    }

    /** A logged-in nonoperator who travels to the site through ordinary player tracking. */
    private static Fieldwork visitor(GameTestHelper test, BlockPos target) {
        var f = new Fieldwork(test, UUID.randomUUID());
        f.player.setGameMode(GameType.SURVIVAL);
        f.player.setNoGravity(true);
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
        VectorRegnumMod.LOGGER.info("DEVICE_STEP id={} stage={} {}", id, stage, details);
    }

    private static Map<String, String> receipt(UUID id) {
        var raw = System.getenv("VR_DEVICE_RECEIPT");
        if (raw == null || !raw.startsWith(id + ";")) throw new IllegalArgumentException("receipt for another trial");
        var map = new LinkedHashMap<String, String>();
        for (String token : raw.substring(id.toString().length() + 1).split(";")) {
            int eq = token.indexOf('=');
            if (eq < 1 || map.put(token.substring(0, eq), token.substring(eq + 1)) != null)
                throw new IllegalArgumentException("malformed receipt token " + token);
        }
        for (String key : List.of("owner", "x", "y", "z", "accepted", "successful", "wallet", "debit", "heat_delta",
                "cooldown", "last_tick", "program", "tick",
                "rep_owner", "rep_x", "rep_y", "rep_z", "rep_accepted", "rep_successful", "rep_wallet",
                "rep_debit", "rep_heat_delta", "rep_last_tick", "rep_program"))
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
