package vectorregnum.neoforge;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.casting.CastCost;
import vectorregnum.core.effect.PersistentEffectContract;
import vectorregnum.neoforge.FreshSurvivalFieldworkGameTests.Fieldwork;
import vectorregnum.neoforge.effect.PersistentEffectSavedData;

/**
 * Priority 31: one persistent effect crosses a graceful GameTest server stop.
 * Two JVMs share only the saved world and a receipt the runner copies from the
 * first log. Scenarios: {@code paid} (real paid beam lamp, natural endpoint),
 * {@code replaced} (same cast, a different block replaces the lamp after the
 * restart), {@code same_type} (before the stop an unmanaged, identical Mage Light
 * replaces the leased one; the old lease's cleanup must leave it alone) and
 * {@code unpaid} (a synthetic underfunded record, owner offline).
 */
@EventBusSubscriber(modid = VectorRegnumMod.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
@PrefixGameTestTemplate(false)
public final class EffectRestartGameTests {
    private static final String NS = "vector_regnum_effect_restart_trial";
    private static final BlockPos FEET = new BlockPos(1, 2, 3);
    private static final BlockPos LAMP = new BlockPos(5, 3, 3);
    private static final BlockPos BACKSTOP = LAMP.east();
    private static final int BEAM = 60;
    private static final int INTERVAL = 20;
    private static final double FIXTURE_MANA = 5_000.0;
    private static final double EPS = 1.0e-6;
    /** Unpaid record: an installment falls due this long after the write. */
    private static final int UNPAID_DUE = 200;
    private static final double UNPAID_INSTALLMENT = 0.5;

    private EffectRestartGameTests() {
    }

    /** Both crash scenarios reuse the synthetic unpaid record with an offline owner. */
    private static boolean unpaid(String scenario) {
        return scenario.equals("unpaid") || scenario.startsWith("crash_");
    }

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        if (NS.equals(System.getProperty("neoforge.enabledGameTestNamespaces")))
            event.register(EffectRestartGameTests.class);
    }

    @GameTest(templateNamespace = NS, template = "empty", timeoutTicks = 2_000)
    public static void activeEffectCrossesGracefulRestart(GameTestHelper test) throws IOException {
        var id = UUID.fromString(System.getenv("VR_EFFECT_ID"));
        var scenario = System.getenv().getOrDefault("VR_EFFECT_SCENARIO", "paid");
        if (!List.of("paid", "replaced", "same_type", "unpaid", "crash_collapsed", "crash_emitted").contains(scenario))
            throw new IllegalArgumentException(
                    "Expected paid, replaced, same_type, unpaid, crash_collapsed or crash_emitted");
        var owner = UUID.nameUUIDFromBytes(("effect-owner/" + id).getBytes(StandardCharsets.UTF_8));
        switch (System.getenv("VR_EFFECT_PHASE")) {
            case "write" -> new Write(test, id, scenario, owner).start();
            case "read" -> new Read(test, id, scenario, owner, receipt(id)).start();
            default -> throw new IllegalArgumentException("Expected write or read");
        }
    }

    // ------------------------------------------------------------------ write

    private record Write(GameTestHelper test, UUID id, String scenario, UUID owner) {
        void start() throws IOException {
            var level = test.getLevel();
            test.assertTrue(Files.notExists(playerFile(level, owner)), "fresh disposable owner profile");
            test.assertTrue(ownedBy(level, owner).isEmpty(), "no earlier contract for this owner");
            var f = new Fieldwork(test, owner);
            guard(f, () -> {
                f.player.setGameMode(GameType.SURVIVAL);
                f.player.setNoGravity(true);
                test.setBlock(BACKSTOP, Blocks.SNOW_BLOCK.defaultBlockState());
                for (int x = 2; x <= LAMP.getX(); x++) test.setBlock(new BlockPos(x, 3, 3), Blocks.AIR.defaultBlockState());
                aimEast(test, f.player);
                if (unpaid(scenario)) writeUnpaid(f);
                else castBeam(f);
            });
        }

        private void castBeam(Fieldwork f) {
            // Fixture funding: the owner receives a test balance. This trial measures
            // restart behaviour, not survival supply, so the balance is not balance evidence.
            ManaData.setForTesting(f.player, FIXTURE_MANA, FIXTURE_MANA);
            for (String command : List.of("circle new restart-lamp", "circle place 0 0 VM_BEAM",
                    "circle parameter 0 0 " + BEAM, "circle place 0 1 EXECUTE", "circle compile"))
                f.expect(1, command);
            CastCost quote = f.quote();
            f.expect(1, "circle cast");
            test.assertValueEqual(CastingResourceService.activeCount(owner), 1, "one admitted paid escrow");
            f.balance(FIXTURE_MANA - quote.mana() - quote.upkeep(), "quoted price and upkeep reserved");
            awaitSettlement(f, quote, 200);
        }

        private void awaitSettlement(Fieldwork f, CastCost quote, int ticks) {
            var level = test.getLevel();
            boolean settled = CastingResourceService.activeCount(owner) == 0
                    && !NeoForgeVmService.hasActiveSpell(owner) && ownedBy(level, owner).size() == 1;
            if (!settled) {
                test.assertTrue(ticks > 0, "paid beam settled and registered one contract; escrow="
                        + CastingResourceService.activeCount(owner) + " contracts=" + ownedBy(level, owner));
                test.runAfterDelay(1, () -> guard(f, () -> awaitSettlement(f, quote, ticks - 1)));
                return;
            }
            var contract = ownedBy(level, owner).getFirst();
            var site = test.absolutePos(LAMP);
            test.assertBlockPresent(TemporarySpellContent.mageLight(), LAMP);
            test.assertValueEqual(contract.handles().size(), 1, "one leased lamp handle");
            test.assertTrue(contract.handles().getFirst().startsWith(handlePrefix(site)), "handle is the lamp cell");
            test.assertValueEqual(contract.state(), PersistentEffectContract.State.ACTIVE, "settled contract active");
            long lifetime = contract.naturalDeadlineTick() - contract.startTick();
            // The unmanaged lamp of same_type schedules its own expiry 1200 ticks after
            // placement, so the old lease must end strictly before that could collide.
            test.assertTrue(lifetime >= 300 && lifetime <= (scenario.equals("same_type") ? 1_199 : 1_200),
                    "lamp lifetime spans the restart: " + lifetime);
            double wallet = ManaData.available(f.player);
            f.balance(FIXTURE_MANA - quote.mana() - quote.upkeep(), "settled at the quoted price");
            double committed = contract.upkeepPerInterval() * installments(contract);
            test.assertTrue(Math.abs(committed - quote.upkeep()) < EPS,
                    "committed upkeep equals the quote: " + committed + " vs " + quote.upkeep());
            checkSchedule(test, contract, committed, level.getGameTime(), "after settlement");
            finish(f, contract, committed, wallet);
        }

        private void writeUnpaid(Fieldwork f) {
            // Synthetic failure record. A real cast always prepays its full schedule,
            // so an unpaid installment needs a deliberately underfunded contract.
            var level = test.getLevel();
            ManaData.setForTesting(f.player, 200.0, 61.5);
            var site = test.absolutePos(LAMP);
            test.setBlock(LAMP, TemporarySpellContent.mageLight().defaultBlockState());
            long now = level.getGameTime();
            long natural = now + 600;
            var effectId = UUID.nameUUIDFromBytes(("effect-unpaid/" + id).getBytes(StandardCharsets.UTF_8));
            var contract = new PersistentEffectContract(PersistentEffectContract.CURRENT_SCHEMA, effectId, owner,
                    "synthetic-unpaid-restart", level.dimension().location().toString(), 0L, now, natural,
                    now + 1_200, INTERVAL, now + UNPAID_DUE, UNPAID_INSTALLMENT, 0.0, id.getLeastSignificantBits(),
                    PersistentEffectContract.State.ACTIVE, List.of(handlePrefix(site) + natural));
            var data = PersistentEffectSavedData.get(level);
            test.assertTrue(data.replace(data.ledger().register(contract).ledger()), "synthetic record registered");
            level.getDataStorage().save();
            finish(f, contract, 0.0, ManaData.available(f.player));
        }

        private void finish(Fieldwork f, PersistentEffectContract settled, double committed, double wallet) {
            var level = test.getLevel();
            var site = test.absolutePos(LAMP);
            if (scenario.equals("same_type")) {
                // Remove the leased lamp, then place an unmanaged identical one through the server API.
                var lamp = level.getBlockState(site);
                test.assertTrue(lamp.is(TemporarySpellContent.mageLight()), "leased lamp before the swap: " + lamp);
                level.setBlock(site, Blocks.AIR.defaultBlockState(), 3);
                level.setBlock(site, lamp, 3);
                test.assertTrue(level.getBlockState(site) == lamp, "unmanaged identical lamp placed");
                VectorRegnumMod.LOGGER.info("EFFECT_SAME_TYPE id={} tick={}", id, level.getGameTime());
            }
            f.close();
            test.runAfterDelay(2, () -> {
                try {
                    test.assertTrue(level.getServer().getPlayerList().getPlayer(owner) == null, "owner logged out");
                    var live = PersistentEffectSavedData.get(level).ledger().get(settled.effectId());
                    test.assertTrue(live != null && live.state() == PersistentEffectContract.State.ACTIVE,
                            "logout left the contract active: " + live);
                    test.assertBlockPresent(TemporarySpellContent.mageLight(), LAMP);
                    level.getDataStorage().save();
                    var disk = diskContract(level, settled.effectId());
                    test.assertTrue(disk != null && disk.state() == PersistentEffectContract.State.ACTIVE,
                            "an active contract reached disk before shutdown: " + disk);
                    test.assertTrue(Math.abs(diskMana(level, owner) - wallet) < EPS, "logout saved the settled wallet");
                    var r = new LinkedHashMap<String, String>();
                    r.put("effect", settled.effectId().toString());
                    r.put("owner", owner.toString());
                    r.put("x", Integer.toString(site.getX()));
                    r.put("y", Integer.toString(site.getY()));
                    r.put("z", Integer.toString(site.getZ()));
                    r.put("start", Long.toString(live.startTick()));
                    r.put("natural", Long.toString(live.naturalDeadlineTick()));
                    r.put("hard", Long.toString(live.hardDeadlineTick()));
                    r.put("revision", Long.toString(live.revision()));
                    r.put("next", Long.toString(live.nextUpkeepTick()));
                    r.put("per", Double.toString(live.upkeepPerInterval()));
                    r.put("prepaid", Double.toString(live.prepaidUpkeep()));
                    r.put("committed", Double.toString(committed));
                    r.put("wallet", Double.toString(wallet));
                    r.put("tick", Long.toString(level.getGameTime()));
                    var line = new StringBuilder(id.toString());
                    r.forEach((k, v) -> line.append(';').append(k).append('=').append(v));
                    VectorRegnumMod.LOGGER.info("EFFECT_RECEIPT={}", line);
                    VectorRegnumMod.LOGGER.info("EFFECT_WRITTEN id={} scenario={}", id, scenario);
                    if (scenario.startsWith("crash_")) awaitCrash(settled.effectId(), false, UNPAID_DUE + 200);
                    else test.succeed();
                } catch (IOException exception) {
                    throw new IllegalStateException(exception);
                }
            });
        }

        /**
         * Crash trials. The owner is offline and the site stays loaded, so the
         * record collapses at its due tick. Collapse is durable before emission:
         * save the whole server at COLLAPSED. crash_collapsed then halts before the
         * next reconciliation can emit. crash_emitted waits for the in-memory
         * emission and halts before anything records it on disk. Halting skips
         * every shutdown save, like a power cut.
         */
        private void awaitCrash(UUID effectId, boolean saved, int ticks) {
            test.runAfterDelay(1, () -> {
                try {
                    var level = test.getLevel();
                    var live = PersistentEffectSavedData.get(level).ledger().get(effectId);
                    test.assertTrue(live != null && ticks > 0, "record collapsed in time: " + live);
                    var state = live.state();
                    if (!saved && state == PersistentEffectContract.State.ACTIVE) {
                        awaitCrash(effectId, false, ticks - 1);
                        return;
                    }
                    if (!saved) {
                        test.assertTrue(state == PersistentEffectContract.State.COLLAPSED,
                                "collapse is observed before emission: " + live);
                        test.assertValueEqual(live.prepaidUpkeep(), 0.0, "collapse takes no partial debit");
                        level.getServer().saveEverything(true, true, true);
                        var disk = diskContract(level, effectId);
                        test.assertTrue(disk != null && disk.state() == PersistentEffectContract.State.COLLAPSED,
                                "collapsed state reached disk: " + disk);
                        VectorRegnumMod.LOGGER.info("EFFECT_CRASH_SAVED id={} state={} revision={} tick={}",
                                effectId, disk.state(), disk.revision(), level.getGameTime());
                        if (scenario.equals("crash_collapsed")) halt(effectId, disk, level.getGameTime());
                        else awaitCrash(effectId, true, ticks - 1);
                        return;
                    }
                    if (state == PersistentEffectContract.State.COLLAPSED) {
                        awaitCrash(effectId, true, ticks - 1);
                        return;
                    }
                    test.assertTrue(state == PersistentEffectContract.State.COLLAPSE_EMITTED,
                            "emission is recorded in memory: " + live);
                    var disk = diskContract(level, effectId);
                    test.assertTrue(disk != null && disk.state() == PersistentEffectContract.State.COLLAPSED,
                            "emission never reached disk before the crash: " + disk);
                    halt(effectId, disk, level.getGameTime());
                } catch (IOException exception) {
                    throw new IllegalStateException(exception);
                }
            });
        }

        private void halt(UUID effectId, PersistentEffectContract disk, long tick) {
            String line = "EFFECT_CRASH id=" + id + " scenario=" + scenario + " effect=" + effectId
                    + " disk=" + disk.state() + " revision=" + disk.revision() + " tick=" + tick;
            VectorRegnumMod.LOGGER.info(line);
            System.out.println(line);
            System.out.flush();
            System.err.flush();
            Runtime.getRuntime().halt(CRASH_EXIT);
        }
    }

    /** Exit status of a deliberate crash; the runner accepts only this one. */
    private static final int CRASH_EXIT = 86;

    // ------------------------------------------------------------------- read

    private static final class Read {
        private final GameTestHelper test;
        private final UUID id;
        private final String scenario;
        private final UUID owner;
        private final Map<String, String> receipt;
        private final UUID effectId;
        private final BlockPos site;
        private final double wallet;
        private Fieldwork returning;
        private PersistentEffectContract last;
        private String transitions = "";
        private int loadedPolls;

        Read(GameTestHelper test, UUID id, String scenario, UUID owner, Map<String, String> receipt) {
            this.test = test;
            this.id = id;
            this.scenario = scenario;
            this.owner = owner;
            this.receipt = receipt;
            this.effectId = UUID.fromString(receipt.get("effect"));
            this.site = new BlockPos(Integer.parseInt(receipt.get("x")), Integer.parseInt(receipt.get("y")),
                    Integer.parseInt(receipt.get("z")));
            this.wallet = Double.parseDouble(receipt.get("wallet"));
            test.assertValueEqual(UUID.fromString(receipt.get("owner")), owner, "receipt names this trial's owner");
        }

        void start() throws IOException {
            var level = test.getLevel();
            restoreSavedClock(level);
            test.assertTrue(level.getServer().getPlayerList().getPlayer(owner) == null, "owner is offline at start");
            test.assertTrue(Math.abs(diskMana(level, owner) - wallet) < EPS, "saved owner wallet before login");
            var disk = diskContract(level, effectId);
            test.assertTrue(disk != null, "shutdown file holds the contract by ID");
            sameIdentity(disk, "shutdown file");
            if (scenario.startsWith("crash_")) test.assertTrue(disk.state() == PersistentEffectContract.State.COLLAPSED,
                    "the crash left the durable collapsed state: " + disk);
            test.assertTrue(disk.revision() >= revision() && disk.prepaidUpkeep() <= prepaid() + EPS
                    && disk.nextUpkeepTick() >= next(), "shutdown file is not older than the receipt: " + disk);
            if (!unpaid(scenario)) checkSchedule(test, disk, committed(), disk.nextUpkeepTick() - 1, "shutdown file");
            boolean loaded = level.getChunkSource().getChunkNow(site.getX() >> 4, site.getZ() >> 4) != null;
            var live = ledgerContract(level);
            if (!loaded) test.assertValueEqual(live, disk, "unloaded site: no reconciliation before return");
            VectorRegnumMod.LOGGER.info("EFFECT_DISK id={} state={} revision={} next={} prepaid={} tick={} siteLoaded={}",
                    effectId, disk.state(), disk.revision(), disk.nextUpkeepTick(), disk.prepaidUpkeep(),
                    level.getGameTime(), loaded);
            last = live;
            if (unpaid(scenario)) {
                // The owner stays offline. A visitor walks to the site and loads it normally.
                returning = visitor(test, site.west(4));
                if (scenario.startsWith("crash_")) {
                    VectorRegnumMod.LOGGER.info("EFFECT_CRASH_RECOVERY id={} live={} tick={}", effectId,
                            live == null ? "REMOVED" : live.state(), level.getGameTime());
                    awaitEnd(1_000);
                    return;
                }
            } else {
                returning = new Fieldwork(test, owner);
                test.assertTrue(returning.player.blockPosition().closerThan(site, 6),
                        "owner returned to the saved site: " + returning.player.blockPosition());
                test.assertTrue(Math.abs(ManaData.available(returning.player) - wallet) < EPS,
                        "login restored the settled wallet");
            }
            awaitLoaded(400);
        }

        /**
         * GameTestServer builds fresh level data on every launch, so its clock
         * restarts while chunks and data files persist. A dedicated server loads
         * level.dat instead. Restore that saved clock before any check, exactly
         * once, and only forward. The site is still unloaded at this point.
         */
        private void restoreSavedClock(ServerLevel level) throws IOException {
            var file = level.getServer().getWorldPath(LevelResource.LEVEL_DATA_FILE);
            long saved = NbtIo.readCompressed(file, NbtAccounter.create(16_777_216)).getCompound("Data").getLong("Time");
            long harness = level.getGameTime();
            long written = Long.parseLong(receipt.get("tick"));
            test.assertTrue(saved >= written, "level.dat holds the first server's final clock: " + saved + " < " + written);
            // A halted server never unforces the GameTest chunk, so after a crash the
            // site may already be ticking. Its record needs no clock to emit or clean.
            if (!scenario.startsWith("crash_"))
                test.assertTrue(level.getChunkSource().getChunkNow(site.getX() >> 4, site.getZ() >> 4) == null,
                        "effect site not yet loaded when the clock is restored");
            if (saved > harness) level.getServer().getWorldData().overworldData().setGameTime(saved);
            VectorRegnumMod.LOGGER.info("EFFECT_CLOCK id={} saved={} harness={} restored={}", effectId, saved, harness,
                    level.getGameTime());
        }

        private void awaitLoaded(int ticks) {
            guard(returning, () -> {
                var level = test.getLevel();
                if (level.hasChunkAt(site)) loadedPolls++;
                observe();
                if (loadedPolls < 2) {
                    test.assertTrue(ticks > 0, "site loaded after a normal return");
                    test.runAfterDelay(1, () -> awaitLoaded(ticks - 1));
                    return;
                }
                firstLoaded();
            });
        }

        private void firstLoaded() {
            var level = test.getLevel();
            long now = level.getGameTime();
            var current = ledgerContract(level);
            test.assertTrue(current != null, "contract survived until its site loaded");
            sameIdentity(current, "first loaded decision");
            test.assertValueEqual(ledgerOwned(level).size(), 1, "no second effect for this owner");
            test.assertValueEqual(CastingResourceService.activeCount(owner), 0, "no outstanding holds");
            test.assertFalse(NeoForgeVmService.hasActiveSpell(owner), "no new or replayed spell");
            if (unpaid(scenario)) {
                test.assertTrue(level.getServer().getPlayerList().getPlayer(owner) == null, "owner still offline");
                test.assertValueEqual(current.prepaidUpkeep(), 0.0, "no free refill of the unpaid record");
                VectorRegnumMod.LOGGER.info("EFFECT_RECONCILED id={} state={} revision={} tick={} due={}",
                        effectId, current.state(), current.revision(), now, current.nextUpkeepTick());
                awaitEnd(1_000);
                return;
            }
            test.assertTrue(now < current.naturalDeadlineTick() && current.state() == PersistentEffectContract.State.ACTIVE,
                    "lamp still active on return (lifetime too short?): tick=" + now + " " + current);
            test.assertTrue(level.getBlockState(site).is(TemporarySpellContent.mageLight()),
                    "saved lamp present on return: " + level.getBlockState(site));
            long paid = checkSchedule(test, current, committed(), now, "first loaded decision");
            // Post listeners last ran at now - 1. A loaded active lease is caught up
            // to exactly the installments due by then: no skipped or repeated interval.
            test.assertValueEqual(paid, (now - 1 - startTick()) / INTERVAL + 1, "caught up to the due installments");
            long beforeRestart = (next() - startTick()) / INTERVAL;
            VectorRegnumMod.LOGGER.info("EFFECT_RECONCILED id={} revision={} tick={} installments={} receiptInstallments={} "
                            + "prepaid={} wallet={}", effectId, current.revision(), now, paid, beforeRestart,
                    current.prepaidUpkeep(), ManaData.available(returning.player));
            returning.balance(wallet, "upkeep never charged the wallet after restart");
            if (scenario.equals("replaced")) {
                // Operator-style fixture replacement: the lamp is unbreakable in survival.
                level.setBlock(site, Blocks.GLOWSTONE.defaultBlockState(), 3);
                VectorRegnumMod.LOGGER.info("EFFECT_REPLACED id={} tick={} block=minecraft:glowstone", effectId, now);
            }
            awaitEnd((int) (current.naturalDeadlineTick() - now) + 60);
        }

        private void awaitEnd(int ticks) {
            guard(returning, () -> {
                var level = test.getLevel();
                observe();
                var current = ledgerContract(level);
                if (current != null) {
                    test.assertTrue(ticks > 0, "effect ended in time; last=" + current + " transitions=" + transitions);
                    if (!unpaid(scenario)) {
                        checkSchedule(test, current, committed(), level.getGameTime(), "while active");
                        returning.balance(wallet, "wallet unchanged while the lease runs");
                    } else {
                        test.assertValueEqual(current.prepaidUpkeep(), 0.0, "collapse takes no partial debit");
                    }
                    test.runAfterDelay(1, () -> awaitEnd(ticks - 1));
                    return;
                }
                long ended = level.getGameTime();
                if (unpaid(scenario)) {
                    // After a crash the durable record may finish before this test starts;
                    // the runner then counts its single emission in the server log.
                    test.assertTrue(scenario.startsWith("crash_") || transitions.contains("COLLAPSED")
                                    || transitions.contains("COLLAPSE_EMITTED"),
                            "unpaid record collapsed: " + transitions);
                    test.assertTrue(ended >= Long.parseLong(receipt.get("next")), "collapse waited for the due tick");
                } else {
                    test.assertTrue(ended >= Long.parseLong(receipt.get("natural")), "ended at the natural endpoint");
                    test.assertTrue(!transitions.contains("COLLAPSE"), "natural endpoint, no collapse: " + transitions);
                }
                VectorRegnumMod.LOGGER.info("EFFECT_ENDED id={} tick={} transitions={}", effectId, ended, transitions);
                // same_type is observed only through the original endpoint: the unmanaged
                // lamp's own scheduled expiry is later, but the check stays clear of it.
                settle(scenario.equals("same_type") ? 0 : 40);
            });
        }

        private void settle(int ticks) {
            guard(returning, () -> {
                var level = test.getLevel();
                test.assertTrue(ledgerContract(level) == null && ledgerOwned(level).isEmpty(), "cleanup is idempotent");
                var expected = scenario.equals("replaced") ? Blocks.GLOWSTONE
                        : scenario.equals("same_type") ? TemporarySpellContent.mageLight() : Blocks.AIR;
                test.assertTrue(level.getBlockState(site).is(expected),
                        "site holds " + expected + " but has " + level.getBlockState(site));
                test.assertValueEqual(CastingResourceService.activeCount(owner), 0, "no holds after cleanup");
                if (ticks > 0) {
                    test.runAfterDelay(1, () -> settle(ticks - 1));
                    return;
                }
                if (!unpaid(scenario)) returning.balance(wallet, "final wallet equals the settled wallet");
                returning.close();
                try {
                    test.assertTrue(Math.abs(diskMana(level, owner) - wallet) < EPS, "final saved wallet unchanged");
                } catch (IOException exception) {
                    throw new IllegalStateException(exception);
                }
                VectorRegnumMod.LOGGER.info("EFFECT_RESTORED id={} scenario={}", id, scenario);
                test.succeed();
            });
        }

        private void observe() {
            var current = ledgerContract(test.getLevel());
            String state = current == null ? "REMOVED" : current.state().name();
            if (last == null ? current != null : current == null || current.revision() != last.revision()) {
                transitions += (transitions.isEmpty() ? "" : ">") + state + "@" + test.getLevel().getGameTime();
                VectorRegnumMod.LOGGER.info("EFFECT_TRANSITION id={} state={} revision={} prepaid={} tick={}", effectId,
                        state, current == null ? -1 : current.revision(), current == null ? 0 : current.prepaidUpkeep(),
                        test.getLevel().getGameTime());
            }
            last = current;
        }

        private void sameIdentity(PersistentEffectContract c, String stage) {
            test.assertTrue(c.effectId().equals(effectId) && c.ownerId().equals(owner)
                            && c.startTick() == startTick() && c.naturalDeadlineTick() == Long.parseLong(receipt.get("natural"))
                            && c.hardDeadlineTick() == Long.parseLong(receipt.get("hard"))
                            && c.handles().size() == 1 && c.handles().getFirst().startsWith(handlePrefix(site))
                            && Math.abs(c.upkeepPerInterval() - Double.parseDouble(receipt.get("per"))) < EPS,
                    stage + " kept owner, deadlines, handle and rate: " + c);
        }

        private PersistentEffectContract ledgerContract(ServerLevel level) {
            return PersistentEffectSavedData.get(level).ledger().get(effectId);
        }

        private List<PersistentEffectContract> ledgerOwned(ServerLevel level) {
            return ownedBy(level, owner);
        }

        private long startTick() { return Long.parseLong(receipt.get("start")); }
        private long next() { return Long.parseLong(receipt.get("next")); }
        private long revision() { return Long.parseLong(receipt.get("revision")); }
        private double prepaid() { return Double.parseDouble(receipt.get("prepaid")); }
        private double committed() { return Double.parseDouble(receipt.get("committed")); }

        private void guard(Fieldwork f, Runnable step) {
            EffectRestartGameTests.guard(f, step);
        }
    }

    // ---------------------------------------------------------------- helpers

    /**
     * For a contract that has only ever been settled on schedule, the number of
     * paid installments is fixed by its next due tick. Each one costs the same
     * rate, so the balance must equal the committed total minus that many
     * installments. Returns the installment count.
     */
    private static long checkSchedule(GameTestHelper test, PersistentEffectContract c, double committed,
            long observedTick, String stage) {
        long span = c.nextUpkeepTick() - c.startTick();
        test.assertTrue(span % INTERVAL == 0 || c.nextUpkeepTick() == c.hardDeadlineTick(),
                stage + ": next due tick stays on the original cadence " + c);
        long paid = span / INTERVAL;
        test.assertTrue(paid <= installments(c), stage + ": never more installments than scheduled " + c);
        test.assertTrue(paid <= (observedTick - c.startTick()) / INTERVAL + 1,
                stage + ": no installment paid ahead of time " + c + " at " + observedTick);
        double expected = committed - c.upkeepPerInterval() * paid;
        test.assertTrue(Math.abs(c.prepaidUpkeep() - expected) < EPS,
                stage + ": balance " + c.prepaidUpkeep() + " matches " + paid + " installments (" + expected + ")");
        return paid;
    }

    private static long installments(PersistentEffectContract c) {
        long span = Math.max(1L, c.effectiveDeadlineTick() - c.startTick());
        return Math.max(1L, (span + c.upkeepIntervalTicks() - 1L) / c.upkeepIntervalTicks());
    }

    private static String handlePrefix(BlockPos pos) {
        return "b|" + pos.getX() + '|' + pos.getY() + '|' + pos.getZ() + "|vector_regnum:mage_light|";
    }

    private static List<PersistentEffectContract> ownedBy(ServerLevel level, UUID owner) {
        return PersistentEffectSavedData.get(level).ledger().forOwner(owner);
    }

    private static void aimEast(GameTestHelper test, ServerPlayer player) {
        var feet = Vec3.atBottomCenterOf(test.absolutePos(FEET));
        player.moveTo(feet.x, feet.y, feet.z, 0, 0);
        player.lookAt(EntityAnchorArgument.Anchor.EYES, player.getEyePosition().add(1, 0, 0));
        player.connection.teleport(feet.x, feet.y, feet.z, player.getYRot(), player.getXRot());
        player.setDeltaMovement(Vec3.ZERO);
        player.setKnownMovement(Vec3.ZERO);
        test.assertValueEqual(BlockPos.containing(player.getEyePosition()), test.absolutePos(new BlockPos(1, 3, 3)),
                "eyes on the lamp row");
    }

    /** A logged-in nonoperator who travels to the site through ordinary player tracking. */
    private static Fieldwork visitor(GameTestHelper test, BlockPos target) {
        var id = UUID.randomUUID();
        var f = new Fieldwork(test, id);
        f.player.setGameMode(GameType.SURVIVAL);
        f.player.setNoGravity(true);
        var feet = Vec3.atBottomCenterOf(target);
        f.player.moveTo(feet.x, feet.y, feet.z, 0, 0);
        f.player.connection.teleport(feet.x, feet.y, feet.z, 0, 0);
        f.player.setDeltaMovement(Vec3.ZERO);
        test.getLevel().getChunkSource().move(f.player);
        return f;
    }

    private static void guard(Fieldwork f, Runnable step) {
        try {
            step.run();
        } catch (RuntimeException | Error failure) {
            if (f != null) f.close();
            throw failure;
        }
    }

    private static Map<String, String> receipt(UUID id) {
        var raw = System.getenv("VR_EFFECT_RECEIPT");
        if (raw == null || !raw.startsWith(id + ";")) throw new IllegalArgumentException("receipt for another trial");
        var map = new LinkedHashMap<String, String>();
        for (String token : raw.substring(id.toString().length() + 1).split(";")) {
            int eq = token.indexOf('=');
            if (eq < 1 || map.put(token.substring(0, eq), token.substring(eq + 1)) != null)
                throw new IllegalArgumentException("malformed receipt token " + token);
        }
        for (String key : List.of("effect", "owner", "x", "y", "z", "start", "natural", "hard", "revision", "next",
                "per", "prepaid", "committed", "wallet"))
            if (!map.containsKey(key)) throw new IllegalArgumentException("receipt lacks " + key);
        return map;
    }

    private static Path playerFile(ServerLevel level, UUID player) {
        return level.getServer().getWorldPath(LevelResource.PLAYER_DATA_DIR).resolve(player + ".dat");
    }

    private static double diskMana(ServerLevel level, UUID player) throws IOException {
        var tags = NbtIo.readCompressed(playerFile(level, player), NbtAccounter.create(1_048_576))
                .getCompound(AttachmentHolder.ATTACHMENTS_NBT_KEY);
        return tags.getDouble("vector_regnum:mana");
    }

    /** Reads the overworld effect file directly, independent of the live SavedData. */
    private static PersistentEffectContract diskContract(ServerLevel level, UUID effectId) throws IOException {
        var file = level.getServer().getWorldPath(LevelResource.ROOT).resolve("data")
                .resolve(PersistentEffectSavedData.FILE_ID + ".dat");
        var root = NbtIo.readCompressed(file, NbtAccounter.create(4_194_304));
        var data = PersistentEffectSavedData.load(root.getCompound("data"), level.registryAccess());
        return data.ledger().get(effectId);
    }
}
