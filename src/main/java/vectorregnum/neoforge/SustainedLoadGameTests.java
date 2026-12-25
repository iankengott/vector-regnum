package vectorregnum.neoforge;

import com.mojang.logging.LogUtils;
import io.netty.channel.embedded.EmbeddedChannel;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.effect.PersistentEffectContract;
import vectorregnum.core.physics.LooseManaPockets;
import vectorregnum.neoforge.effect.PersistentEffectSavedData;
import vectorregnum.neoforge.progression.ManaCrystalNodeBlock;
import vectorregnum.neoforge.progression.ManaCrystalNodeBlockEntity;
import vectorregnum.neoforge.progression.ManaSourceGrowthRules;
import vectorregnum.neoforge.progression.ProgressionContent;

/**
 * What whole server ticks cost over half a minute or more of each load, and of all of them together. It takes minutes, so it
 * runs only with -Pvector_regnum_load_test=true. Mock players have no client: packets are made, but never encoded, and
 * Mana Goggles and Field Sight send nothing. Look for SUSTAINED_LOAD in the log.
 */
@EventBusSubscriber(modid = VectorRegnumMod.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
@PrefixGameTestTemplate(false)
public final class SustainedLoadGameTests {
    private static final String NS = "vector_regnum_load_trial";
    private static final String WARMTH_IN_TESTS = "vector_regnum.leyWarmthInTests";
    private static final int TIMEOUT = 200_000, WARMUP = 200, POLL = 20;
    /** Half a minute, or as long as -Pvector_regnum_load_ticks says, up to the life of the lasting forces. */
    private static final int MEASURED = Math.clamp(Integer.getInteger("vector_regnum.loadTicks", 600), 600, 18_000);
    private static final int PLAYERS = 20, APART = 256, VIEW = 7;
    private static final int STORES_EACH = 5, FORCES_EACH = 5, PULLS = 4, PULL_HEIGHT = 24;
    /** Players that hold time fields. None of them is one of those who pull, since they stand too high up. */
    private static final int KEEPERS = TimeField.MAX_PER_WORLD / TimeField.MAX_PER_OWNER, SHEET = 16, STORM = 100;
    private static final double MANA = 5_000, FORCE_ENERGY = 1e6;
    /** Settling ends after this long at the latest. */
    private static final long SETTLE_NANOS = TimeUnit.SECONDS.toNanos(180);
    private static final int SETTLE_TICKS = 100;

    private static boolean listening;
    private static Trial running;

    private SustainedLoadGameTests() {}

    private enum Phase {
        IDLE_LEY_OFF(1, false, false, false, false, false, false),
        IDLE_LEY_ON(1, true, false, false, false, false, false),
        PLAYERS_20(PLAYERS, true, false, false, false, false, false),
        STORES(PLAYERS, true, true, false, false, false, false),
        FORCES(PLAYERS, true, false, true, false, false, false),
        POCKETS(PLAYERS, true, false, false, true, false, false),
        PULLING(PLAYERS, true, false, false, false, true, false),
        LAWS(PLAYERS, true, false, false, false, false, true),
        TOGETHER(PLAYERS, true, true, true, true, true, true);

        final int players;
        final boolean warms, stores, forces, pockets, pulls, laws;

        Phase(int players, boolean warms, boolean stores, boolean forces, boolean pockets, boolean pulls, boolean laws) {
            this.players = players;
            this.warms = warms;
            this.stores = stores;
            this.forces = forces;
            this.pockets = pockets;
            this.pulls = pulls;
            this.laws = laws;
        }
    }

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        if (!NS.equals(System.getProperty("neoforge.enabledGameTestNamespaces"))) return;
        event.register(SustainedLoadGameTests.class);
        if (listening) return;
        listening = true;
        // Around everything else that listens, since the server's own tick times leave out the work after the tick.
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, SustainedLoadGameTests::before);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, SustainedLoadGameTests::after);
    }

    @GameTest(templateNamespace = NS, template = "empty", timeoutTicks = TIMEOUT, batch = "load_1_idle_ley_off")
    public static void idleWithoutLeyWarmth(GameTestHelper t) { run(t, Phase.IDLE_LEY_OFF); }

    @GameTest(templateNamespace = NS, template = "empty", timeoutTicks = TIMEOUT, batch = "load_2_idle_ley_on")
    public static void idleWithLeyWarmth(GameTestHelper t) { run(t, Phase.IDLE_LEY_ON); }

    @GameTest(templateNamespace = NS, template = "empty", timeoutTicks = TIMEOUT, batch = "load_3_players")
    public static void twentyPlayers(GameTestHelper t) { run(t, Phase.PLAYERS_20); }

    @GameTest(templateNamespace = NS, template = "empty", timeoutTicks = TIMEOUT, batch = "load_4_stores")
    public static void aHundredLevelStores(GameTestHelper t) { run(t, Phase.STORES); }

    @GameTest(templateNamespace = NS, template = "empty", timeoutTicks = TIMEOUT, batch = "load_5_forces")
    public static void aHundredLastingForces(GameTestHelper t) { run(t, Phase.FORCES); }

    @GameTest(templateNamespace = NS, template = "empty", timeoutTicks = TIMEOUT, batch = "load_6_pockets")
    public static void everyPocketOfLooseMana(GameTestHelper t) { run(t, Phase.POCKETS); }

    @GameTest(templateNamespace = NS, template = "empty", timeoutTicks = TIMEOUT, batch = "load_7_pulls")
    public static void fourPulls(GameTestHelper t) { run(t, Phase.PULLING); }

    @GameTest(templateNamespace = NS, template = "empty", timeoutTicks = TIMEOUT, batch = "load_9_laws")
    public static void currentTimeAndStrain(GameTestHelper t) { run(t, Phase.LAWS); }

    @GameTest(templateNamespace = NS, template = "empty", timeoutTicks = TIMEOUT, batch = "load_8_together")
    public static void everythingTogether(GameTestHelper t) { run(t, Phase.TOGETHER); }

    private static void run(GameTestHelper t, Phase phase) {
        // One that timed out never cleaned up.
        if (running != null) running.close();
        running = new Trial(t, phase);
        try {
            running.open();
        } catch (RuntimeException | Error problem) {
            running.close();
            running = null;
            throw problem;
        }
        poll(t, running);
    }

    /** The trial runs in the listeners. The test only waits for it, and is where it may fail without a crash. */
    private static void poll(GameTestHelper t, Trial trial) {
        t.runAfterDelay(POLL, () -> {
            if (!trial.done) {
                poll(t, trial);
                return;
            }
            running = null;
            if (trial.problem != null) throw new IllegalStateException(trial.phase + ": " + trial.problem, trial.problem);
            t.succeed();
        });
    }

    private static void before(ServerTickEvent.Pre event) {
        if (running != null && !running.done) running.guard(running::before);
    }

    private static void after(ServerTickEvent.Post event) {
        long now = System.nanoTime();
        if (running != null && !running.done) running.guard(() -> running.after(now));
    }

    private static ModConfigSpec.BooleanValue warmingSwitch() {
        return CastingConfig.SPEC.getValues().get("world.ley_warms_ground");
    }

    private record Store(BlockPos cell, BlockPos node) {}

    private static final class Trial {
        final GameTestHelper t;
        final Phase phase;
        final ServerLevel world;
        final LooseMana loose;
        final List<ServerPlayer> players = new ArrayList<>();
        /** Where each player stands, and the ground there. Only the casters stand above it. */
        final List<Vec3> feet = new ArrayList<>();
        final List<BlockPos> grounds = new ArrayList<>();
        final List<BlockPos> placed = new ArrayList<>();
        final List<Store> stores = new ArrayList<>();
        final List<UUID> effects = new ArrayList<>();
        final List<Pig> bodies = new ArrayList<>();
        final List<BlockPos> anchors = new ArrayList<>();
        final long[] whole = new long[MEASURED], unseen = new long[MEASURED], seconds = new long[MEASURED / 20 + 1];

        boolean opened, done, settled, switchBefore;
        String inTestsBefore;
        int viewBefore, simulationBefore;
        Throwable problem;

        int settling, tick = Integer.MIN_VALUE, secondTicks;
        long settleStart, tickStart, heapMost, gcCount, gcMillis, heldBefore;
        double looseBefore, energyBefore, storedBefore, leftBefore;
        int over, overInARow, overMost;
        int pocketsBefore, casts, refused, fieldsMost;
        long fieldsSum;
        int timedMost, currents, presses;
        double through;

        Trial(GameTestHelper t, Phase phase) {
            this.t = t;
            this.phase = phase;
            world = t.getLevel();
            loose = LooseMana.get(world);
        }

        void guard(Runnable work) {
            try {
                work.run();
            } catch (RuntimeException | Error thrown) {
                problem = thrown;
                LogUtils.getLogger().error("SUSTAINED_LOAD phase={} failed", phase, thrown);
                close();
            }
        }

        void open() {
            var list = world.getServer().getPlayerList();
            switchBefore = warmingSwitch().get();
            inTestsBefore = System.getProperty(WARMTH_IN_TESTS);
            viewBefore = list.getViewDistance();
            simulationBefore = list.getSimulationDistance();
            opened = true;
            warmingSwitch().set(phase.warms);
            System.setProperty(WARMTH_IN_TESTS, "true");
            list.setViewDistance(VIEW);
            list.setSimulationDistance(VIEW);
            loose.emptyForTesting();
            var base = t.absolutePos(BlockPos.ZERO);
            for (int i = 0; i < phase.players; i++) {
                // Each idle phase has ground of its own, so that no warmth is left there from another one.
                int x = base.getX() + APART * (1 + i % 5);
                int z = base.getZ() + (phase.players == 1 ? -APART * (1 + phase.ordinal()) : APART * (1 + i / 5));
                // Only a loaded chunk knows how high its ground is.
                world.getChunk(x >> 4, z >> 4);
                var ground = new BlockPos(x, world.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z), z);
                grounds.add(ground);
                boolean caster = phase.pulls && i < PULLS;
                // The whole reach of a pull is above the ground.
                var at = caster ? ground.above(PULL_HEIGHT) : ground;
                if (caster) place(at.below(), Blocks.AMETHYST_BLOCK.defaultBlockState());
                feet.add(Vec3.atBottomCenterOf(at));
                var player = t.makeMockServerPlayerInLevel();
                players.add(player);
                loose.catchForTesting(player);
                player.setGameMode(GameType.SURVIVAL);
                player.setInvulnerable(true);
                player.setNoGravity(true);
                ManaData.setForTesting(player, MANA, MANA);
                player.connection.teleport(at.getX() + .5, at.getY(), at.getZ() + .5, 0, 90);
                world.getChunkSource().move(player);
            }
            settleStart = System.nanoTime();
        }

        void before() {
            tickStart = System.nanoTime();
            if (tick < 0) return;
            if (phase.pulls) pull();
            if (phase.laws) laws();
            for (int i = 0; i < players.size(); i++) {
                var player = players.get(i);
                // The server ticks a player with its connection, which a mock one does not have.
                player.doTick();
                player.setPos(feet.get(i));
                player.setKnownMovement(Vec3.ZERO);
                player.setDeltaMovement(Vec3.ZERO);
            }
        }

        /** A field lasts some five seconds, so its caster casts it again. */
        private void pull() {
            var acting = MotionCast.manaForces(world);
            for (int i = 0; i < PULLS; i++) {
                var player = players.get(i);
                if (acting.stream().anyMatch(field -> field.caster() == player) || NeoForgeVmService.hasActiveSpell(player.getUUID())
                        || (tick + i) % 5 != 0) continue;
                ManaData.setForTesting(player, MANA, MANA);
                if (CircleAuthoringService.activateCircleAt(player,
                        ManaFocusGameTests.circle("ANCHOR 1", "FIELD_RADIUS 8", "FIELD_PROFILE 3", "AXIS 8", "THRUST 100"),
                        true, player.getEyePosition())) casts++;
                else refused++;
            }
        }

        private BlockPos sheet(int player) { return grounds.get(player).offset(-SHEET - 2, 0, -SHEET / 2); }

        private BlockPos pressed(int player) { return grounds.get(player).offset(0, 0, 14); }

        /** As many time fields as there may be, each with its share of the bodies and furnaces that may have their own time. */
        private void lawful() {
            for (int i = 0; i < grounds.size(); i++) {
                for (int x = 0; x < SHEET; x++) for (int z = 0; z < SHEET; z++) place(sheet(i).offset(x, 0, z), Blocks.COPPER_BLOCK.defaultBlockState());
                // The way out of the sheet.
                place(sheet(i).below(), Blocks.DIRT.defaultBlockState());
                place(pressed(i), Blocks.OBSIDIAN.defaultBlockState());
            }
            for (int i = 0; i < KEEPERS; i++) for (int k = 0; k < TimeField.MAX_PER_OWNER; k++) {
                // Within reach of whoever holds it.
                var anchor = grounds.get(PULLS + i).offset(k % 2 == 0 ? 10 : 4, 0, (k < 2 ? -1 : 1) * (k % 2 == 0 ? 8 : 20));
                place(anchor, Blocks.STONE.defaultBlockState());
                anchors.add(anchor);
                for (int n = 0; n < TimeField.MAX_BLOCKS / TimeField.MAX_PER_WORLD; n++) {
                    var at = anchor.offset(n % 4 - 2, 1, n < 4 ? -2 : 2);
                    place(at, Blocks.FURNACE.defaultBlockState());
                    var furnace = (net.minecraft.world.level.block.entity.FurnaceBlockEntity) world.getBlockEntity(at);
                    furnace.setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.RAW_IRON, 64));
                    furnace.setItem(1, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COAL_BLOCK, 64));
                }
                for (int n = 0; n < TimeField.MAX_BODIES / TimeField.MAX_PER_WORLD; n++) {
                    var pig = new Pig(EntityType.PIG, world);
                    pig.setPersistenceRequired();
                    pig.setInvulnerable(true);
                    pig.moveTo(anchor.getX() + n % 4 - 1.5, anchor.getY() + 1, anchor.getZ() + (n < 4 ? -.5 : 1.5), 0, 0);
                    world.addFreshEntity(pig);
                    bodies.add(pig);
                }
            }
        }

        /** Every player sends a current and presses a block once a second, and now and then all currents of a tick come at once. */
        private void laws() {
            for (int n = 0; n < anchors.size(); n++) {
                var keeper = players.get(PULLS + n / TimeField.MAX_PER_OWNER);
                if (tick % vectorregnum.core.physics.LocalTime.MAX_TICKS != 0) break;
                if (n % TimeField.MAX_PER_OWNER == 0) TimeField.cancel(keeper.getUUID());
                var field = TimeField.prepare(keeper, anchors.get(n), null, vectorregnum.core.physics.LocalTime.MAX_RADIUS,
                        vectorregnum.core.physics.LocalTime.FASTEST_PERCENT, vectorregnum.core.physics.LocalTime.MAX_TICKS);
                field.publish();
                field.paid();
            }
            timedMost = Math.max(timedMost, TimeField.fields(world).size());
            boolean storm = tick % STORM == 0;
            for (int i = 0; i < players.size(); i++) {
                if (storm ? i < ElectricCurrent.MAX_A_TICK : (tick + i) % 20 == 0) {
                    through += ElectricCurrent.current(players.get(i), sheet(i).offset(SHEET / 2, 0, SHEET / 2), 20).flowed() ? 1 : 0;
                    currents++;
                }
                if ((tick + i) % 20 == 10) {
                    BlockStrain.press(players.get(i), pressed(i), 20);
                    presses++;
                }
            }
        }

        void after(long now) {
            for (var player : players)
                if (player.connection.getConnection().channel() instanceof EmbeddedChannel channel) channel.releaseOutbound();
            if (tick < 0) {
                settle();
                return;
            }
            int at = tick++ - WARMUP;
            if (at < 0) return;
            if (at == 0) {
                gcCount = collections();
                gcMillis = collecting();
            }
            var server = world.getServer();
            long[] seen = server.getTickTimesNanos();
            whole[at] = now - tickStart;
            unseen[at] = Math.max(0, whole[at] - seen[server.getTickCount() % seen.length]);
            overInARow = whole[at] > 50_000_000 ? overInARow + 1 : 0;
            if (overInARow > 0) over++;
            overMost = Math.max(overMost, overInARow);
            if (world.getGameTime() % 20 == 0) seconds[secondTicks++] = whole[at];
            heapMost = Math.max(heapMost, heap());
            int fields = MotionCast.manaForces(world).size();
            fieldsSum += fields;
            fieldsMost = Math.max(fieldsMost, fields);
            if (at == MEASURED - 1) finish();
        }

        /** Until the ground around everybody is there and has been looked at. */
        private void settle() {
            settling++;
            boolean ready = settling >= SETTLE_TICKS && GlowingBlocks.waiting(world) == 0 && players.stream().allMatch(this::surrounded);
            if (!ready && System.nanoTime() - settleStart < SETTLE_NANOS) {
                // This server does not wait between ticks, and loading chunks takes time.
                LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(5));
                return;
            }
            settled = ready;
            if (phase.stores) stores();
            if (phase.forces) forces();
            if (phase.pulls) pullable();
            if (phase.laws) lawful();
            if (phase.pockets) pockets();
            // What was put there, against which nothing may be lost or made.
            looseBefore = loose.accounted();
            storedBefore = stored();
            leftBefore = left();
            energyBefore = energy();
            pocketsBefore = pocketCount();
            heldBefore = held();
            tick = 0;
        }

        private boolean surrounded(ServerPlayer player) {
            var middle = player.chunkPosition();
            for (int x = -VIEW + 1; x < VIEW; x++) for (int z = -VIEW + 1; z < VIEW; z++)
                if (!world.hasChunk(middle.x + x, middle.z + z)) return false;
            return true;
        }

        /** Each as full as its source, so nothing moves. Half have a short line to it and half a mesh of conduits. */
        private void stores() {
            var conduit = ProgressionContent.runedConduit().defaultBlockState();
            var half = new CompoundTag();
            half.putInt("stored_mana", 500);
            for (int i = 0; i < grounds.size(); i++) for (int k = 0; k < STORES_EACH; k++) {
                var cell = grounds.get(i).offset(12, 1, 12 * (k - STORES_EACH / 2));
                var node = cell.east(7);
                place(cell, ProgressionContent.runedManaCell().defaultBlockState());
                world.getBlockEntity(cell).loadCustomOnly(half, world.registryAccess());
                place(node, ProgressionContent.manaCrystalNode().defaultBlockState().setValue(ManaCrystalNodeBlock.CHARGE, 4));
                int up = (i + k) % 2 == 0 ? 6 : 1, wide = up == 1 ? 1 : 5;
                for (int x = 1; x <= 6; x++) for (int y = 0; y < up; y++) for (int z = 0; z < wide; z++)
                    place(cell.offset(x, y, z), conduit);
                stores.add(new Store(cell, node));
            }
        }

        /** Each holds a pig up in the air, which takes energy every tick. */
        private void forces() {
            var data = PersistentEffectSavedData.get(world);
            var ledger = data.ledger();
            long now = world.getGameTime(), end = now + 20_000;
            for (int i = 0; i < players.size(); i++) for (int k = 0; k < FORCES_EACH; k++) {
                // Out of reach of the owner's pull.
                var place = feet.get(i).add(-14, 3, 4 * (k - FORCES_EACH / 2));
                var pig = new Pig(EntityType.PIG, world);
                pig.goalSelector.removeAllGoals(goal -> true);
                pig.setPersistenceRequired();
                pig.setInvulnerable(true);
                pig.moveTo(place.x, place.y, place.z, 0, 0);
                world.addFreshEntity(pig);
                bodies.add(pig);
                var at = pig.blockPosition();
                var id = UUID.randomUUID();
                // As PersistentEffectService writes a paid force of "move toward".
                String handle = "p|move_toward|" + pig.getUUID() + "|-|0|" + at.getX() + "|" + at.getY() + "|" + at.getZ() + "|" + end
                        + "|0|" + FORCE_ENERGY + "|" + place.x + "|" + place.y + "|" + place.z + "|0.2";
                ledger = ledger.register(PersistentEffectContract.active(id, players.get(i).getUUID(), "load-test",
                        world.dimension().location().toString(), now, end, end, 20, 1_000, 1, List.of(handle))).ledger();
                effects.add(id);
            }
            data.replace(ledger);
        }

        private void pullable() {
            for (int i = 0; i < PULLS; i++)
                for (int x = -2; x <= 2; x++) for (int y = -2; y <= 2; y++) for (int z = -2; z <= 2; z++)
                    loose.spill(feet.get(i).add(8 * x, 8 * y, 8 * z), 200);
        }

        /** As many pockets as there may be, nearly all of them thin, in the open air around everybody. */
        private void pockets() {
            int count = pocketCount();
            for (int n = 0; n < 8 * 8 * 5; n++) for (var ground : grounds) {
                if (count >= LooseManaPockets.MAX_POCKETS) return;
                var at = Vec3.atCenterOf(ground).add(8 * (n % 8 - 4), 8 + 8 * (n / 64), 8 * (n / 8 % 8 - 4));
                if (loose.at(at) > 0) continue;
                loose.spill(at, count % 12 == 0 ? 100 + count % 5 * 100 : 5 + count % 36);
                count++;
            }
        }

        private void finish() {
            long collections = collections() - gcCount, collecting = collecting() - gcMillis, heapNow = heap();
            long heldNow = held();
            double looseGone = looseBefore - loose.accounted(), energyNow = energy();
            double storedNow = stored(), leftNow = left() - leftBefore, storesOff = storedNow - storedBefore + leftNow;
            int active = active(), pocketsNow = pocketCount();
            double[] all = summary(whole), second = summary(Arrays.copyOf(seconds, secondTicks)), late = summary(unseen);
            LogUtils.getLogger().info("SUSTAINED_LOAD phase={} players={} settled={} ticks={} {} | every20th n={} {} | after_tick_events {}"
                            + " | heap_mb now={} most={} of={} gc={}x{}ms held={}->{} | chunks={} glow_queue={} pockets={}->{} loose={} stores={} effects={} fields avg={} most={} casts={} refused={}"
                            + " | over_50ms={} in_a_row={} | loose_missing={} stored_change={} left_stores={} energy_spent={}",
                    phase, players.size(), settled, MEASURED, text(all), secondTicks, text(second), text(late),
                    heapNow >> 20, heapMost >> 20, Runtime.getRuntime().maxMemory() >> 20, collections, collecting,
                    heldBefore >> 20, heldNow >> 20,
                    world.getChunkSource().getLoadedChunksCount(), GlowingBlocks.waiting(world), pocketsBefore, pocketsNow,
                    text(loose.total()), stores.size(), active, text(fieldsSum / (double) MEASURED), fieldsMost, casts, refused,
                    over, overMost, looseGone, text(storedNow - storedBefore), text(leftNow), text(energyBefore - energyNow));
            if (phase == Phase.TOGETHER) LogUtils.getLogger().info("SUSTAINED_LOAD save_per_lasting_cast {}", text(summary(saves())));
            check(Math.abs(looseGone) < .01, "loose mana lost or made: " + looseGone);
            check(Math.abs(storesOff) < .5, "level stores and what left them are off by " + storesOff);
            check(active == effects.size(), "lasting forces still acting: " + active + " of " + effects.size());
            check(energyNow <= energyBefore && (effects.isEmpty() || energyNow < energyBefore), "energy of the forces: " + energyBefore + " -> " + energyNow);
            check(pocketsNow <= LooseManaPockets.MAX_POCKETS + vectorregnum.core.physics.FineMana.MAX_CUBES, "loose mana pockets: " + pocketsNow);
            check(!phase.pulls || fieldsMost == PULLS, "pulls at once: " + fieldsMost);
            if (phase.laws) LogUtils.getLogger().info("SUSTAINED_LOAD laws phase={} time_fields={} bodies={} currents={} flowed={} presses={}",
                    phase, timedMost, bodies.size(), currents, (int) through, presses);
            check(!phase.laws || timedMost == TimeField.MAX_PER_WORLD, "time fields at once: " + timedMost);
            check(!phase.laws || through == currents, "currents that flowed: " + (int) through + " of " + currents);
            check(phase != Phase.LAWS || all[1] <= 25 && overMost <= 1, "p95 with the beta laws: " + all[1] + " ms, slow ticks in a row: " + overMost);
            check(phase != Phase.TOGETHER || all[1] <= 50, "p95 with everything together: " + all[1] + " ms");
            check(phase != Phase.TOGETHER || overMost <= 1, "slow ticks in a row: " + overMost);
            close();
        }

        private static void check(boolean holds, String otherwise) {
            if (!holds) throw new IllegalStateException(otherwise);
        }

        /** Exact mana in the stores, on its way into them, and in their sources with the charge they have begun. */
        private double stored() {
            double sum = 0;
            for (var store : stores) {
                var tag = world.getBlockEntity(store.cell).saveWithoutMetadata(world.registryAccess());
                var source = world.getBlockState(store.node);
                sum += tag.getInt("stored_mana") + tag.getInt("pending_input")
                        // No other crystal is near enough to slow this one down.
                        + ManaSourceGrowthRules.mana(((ManaCrystalNodeBlockEntity) world.getBlockEntity(store.node)).sourceState(source),
                                new ManaSourceGrowthRules.Environment(true, true, 0, 1));
            }
            return sum;
        }

        /** What stores have leaked, shone away and lost in conduits, less what the ley gave them. */
        private double left() {
            return ThermalStorage.get(world).fromConduits() + loose.leaked() + loose.shone() - loose.shoneFromBodies() - loose.fromLey();
        }

        /** What a lasting cast waits for: everything that changed in its world, made ready to be written. */
        private long[] saves() {
            var times = new long[20];
            for (int i = 0; i < times.length; i++) {
                loose.setDirty();
                PersistentEffectSavedData.get(world).setDirty();
                long start = System.nanoTime();
                world.getDataStorage().save();
                times[i] = System.nanoTime() - start;
            }
            return times;
        }

        private int active() {
            var ledger = PersistentEffectSavedData.get(world).ledger();
            return (int) effects.stream().map(ledger::get)
                    .filter(effect -> effect != null && effect.state() == PersistentEffectContract.State.ACTIVE).count();
        }

        private double energy() {
            var ledger = PersistentEffectSavedData.get(world).ledger();
            double sum = 0;
            for (var id : effects) {
                var effect = ledger.get(id);
                if (effect != null) for (var handle : effect.handles()) sum += Double.parseDouble(handle.split("\\|", -1)[10]);
            }
            return sum;
        }

        private int pocketCount() {
            return loose.save(new CompoundTag(), world.registryAccess()).getLongArray("pockets").length / 2;
        }

        private void place(BlockPos pos, BlockState state) {
            world.setBlock(pos, state, Block.UPDATE_ALL);
            placed.add(pos);
        }

        void close() {
            if (done) return;
            done = true;
            if (!opened) return;
            var data = PersistentEffectSavedData.get(world);
            var ledger = data.ledger();
            for (var id : effects) ledger = ledger.completeCleanup(id).ledger().removeCleaned(id).ledger();
            data.replace(ledger);
            bodies.forEach(Pig::discard);
            for (var player : players) TimeField.cancel(player.getUUID());
            for (var player : players) world.getServer().getPlayerList().remove(player);
            for (var pos : placed) world.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
            // The stores spilled what they held.
            loose.emptyForTesting();
            var list = world.getServer().getPlayerList();
            list.setViewDistance(viewBefore);
            list.setSimulationDistance(simulationBefore);
            warmingSwitch().set(switchBefore);
            if (inTestsBefore == null) System.clearProperty(WARMTH_IN_TESTS);
            else System.setProperty(WARMTH_IN_TESTS, inTestsBefore);
        }
    }

    private static long heap() { return Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory(); }

    /** What is still in use after a full collection. Only called between measured ticks. */
    private static long held() {
        System.gc();
        return heap();
    }

    private static long collections() {
        return ManagementFactory.getGarbageCollectorMXBeans().stream().mapToLong(GarbageCollectorMXBean::getCollectionCount).sum();
    }

    private static long collecting() {
        return ManagementFactory.getGarbageCollectorMXBeans().stream().mapToLong(GarbageCollectorMXBean::getCollectionTime).sum();
    }

    /** Median, 95th and 99th percentile and worst, in milliseconds. */
    private static double[] summary(long[] nanos) {
        var sorted = nanos.clone();
        Arrays.sort(sorted);
        int n = sorted.length;
        return new double[] {sorted[n / 2] / 1e6, sorted[Math.min(n - 1, n * 95 / 100)] / 1e6,
                sorted[Math.min(n - 1, n * 99 / 100)] / 1e6, sorted[n - 1] / 1e6};
    }

    private static String text(double[] ms) {
        return String.format(Locale.ROOT, "median=%.3fms p95=%.3fms p99=%.3fms worst=%.3fms", ms[0], ms[1], ms[2], ms[3]);
    }

    private static String text(double value) { return String.format(Locale.ROOT, "%.2f", value); }
}
