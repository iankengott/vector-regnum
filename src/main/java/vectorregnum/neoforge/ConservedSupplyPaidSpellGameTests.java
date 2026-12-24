package vectorregnum.neoforge;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.Element;
import vectorregnum.core.NaturalElementSelector;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.casting.ResourceEscrow;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.core.physics.Energy;
import vectorregnum.neoforge.multiplayer.ClaimLedger;
import vectorregnum.neoforge.multiplayer.SpellGroundTrial;
import vectorregnum.neoforge.multiplayer.MultiplayerLifecycleService;
import vectorregnum.neoforge.progression.ManaCrystalNodeBlock;
import vectorregnum.neoforge.progression.ManaReservoirBlockEntity;
import vectorregnum.neoforge.progression.ProgressionContent;

/**
 * Follow one finite supply into a real paid spell and account for every unit in every store:
 * node charge, the receiver's in-flight buffer, its cell, the caster's purse and the open escrow.
 * Losses are read from the stores each tick, then compared with the separately stated prices.
 */
@GameTestHolder(VectorRegnumMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ConservedSupplyPaidSpellGameTests {
    private static final BlockPos CELL = new BlockPos(3, 2, 3);
    private static final BlockPos CONDUIT = CELL.east();
    private static final BlockPos NODE = CELL.east(2);
    private static final BlockPos FOCUS = new BlockPos(4, 2, 5);
    private static final int CHARGE = ManaCrystalNodeBlock.MANA_PER_CHARGE;
    private static final double EPS = 1e-8;

    // Its claim covers a whole chunk, so it must not share a batch with a neighbouring cast.
    @GameTest(template = "empty", timeoutTicks = 260, batch = "conserved_supply_paid_spell")
    public void aRejectedCastReturnsEveryUnitAndAPaidCastSpendsOnlyItsQuote(GameTestHelper test) {
        var rig = new Rig(test, test.absolutePos(BlockPos.ZERO));
        rig.guard(() -> {
            rig.spare = 6;
            rig.build(ProgressionContent.crystalVial(), 2);
            rig.shard();
            rig.set(CONDUIT, ProgressionContent.rawCrystalConduit().defaultBlockState());
            var ledger = new Ledger(rig, "paid", 2 * CHARGE, 25, 20);
            test.onEachTick(() -> rig.guard(ledger::observe));
            test.runAfterDelay(50, () -> rig.guard(() -> {
                ledger.expect("supplied", 0, 0, 160, 0, 0, 40, 0);
                // A drained vial would take a third charge.
                rig.set(CONDUIT, Blocks.AIR.defaultBlockState());
                ledger.transfer(() -> test.assertTrue(rig.draw(), "ordinary sneak draw"));
                ledger.expect("before_reservation", 0, 0, 60, 100, 0, 40, 0);

                var rejected = new AtomicReference<ResourceEscrow.Outcome>();
                ledger.transfer(() -> test.assertTrue(rig.cast(rejected::set), "affordable cast is admitted"));
                ledger.expect("reserved", 0, 0, 60, 100 - rig.held(), rig.held(), 40, 0);
                // Permission changes after payment, while the circle is still winding up.
                var restore = rig.foreignClaim(FOCUS);
                test.runAfterDelay(46, () -> rig.guard(() -> {
                    restore.run();
                    test.assertTrue(rejected.get() != null && !rejected.get().consumesResources(),
                            "a claim during wind-up refuses without consuming: " + rejected.get());
                    ledger.observe();
                    ledger.expect("after_rejection", 0, 0, 60, 100, 0, 40, 0);
                    rig.assertHeat(false);

                    var paid = new AtomicReference<ResourceEscrow.Outcome>();
                    ledger.transfer(() -> test.assertTrue(rig.cast(paid::set), "returned mana pays for a second try"));
                    ledger.expect("reserved_again", 0, 0, 60, 100 - rig.held(), rig.held(), 40, 0);
                    test.runAfterDelay(46, () -> rig.guard(() -> {
                        test.assertValueEqual(paid.get(), ResourceEscrow.Outcome.SUCCESS, "permitted cast settles");
                        ledger.observe();
                        ledger.expect("after_settlement", 0, 0, 60, 100 - rig.mana, 0, 40, rig.mana);
                        rig.assertHeat(true);
                        rig.close();
                        test.succeed();
                    }));
                }));
            }));
        });
    }

    @GameTest(template = "empty", timeoutTicks = 260, batch = "conserved_supply_cut_route")
    public void aCutRouteLeavesTheUnsentChargeInItsNode(GameTestHelper test) {
        var rig = new Rig(test, test.absolutePos(BlockPos.ZERO));
        rig.guard(() -> {
            rig.stage = 0;
            rig.build(ProgressionContent.crystalVial(), 2);
            rig.shard();
            rig.shard();
            rig.set(CONDUIT, ProgressionContent.rawCrystalConduit().defaultBlockState());
            var ledger = new Ledger(rig, "cut", 2 * CHARGE, 25, 20);
            test.onEachTick(() -> rig.guard(() -> {
                ledger.observe();
                // Cut the only link while the first charge is still arriving.
                if (!rig.cut && rig.pending() > 0) {
                    test.assertValueEqual(rig.charges(), 1, "one charge left the node");
                    rig.set(CONDUIT, Blocks.AIR.defaultBlockState());
                    rig.cut = true;
                }
            }));
            test.runAfterDelay(50, () -> rig.guard(() -> {
                test.assertTrue(rig.cut, "the link was cut in flight");
                // The buffered charge already belongs to the receiver. The other one never moved.
                ledger.expect("cut", CHARGE, 0, 80, 0, 0, 20, 0);
                // A conduit of another tier fills the gap without joining this network.
                rig.set(CONDUIT, ProgressionContent.runedConduit().defaultBlockState());
                test.runAfterDelay(10, () -> rig.guard(() -> {
                    ledger.expect("wrong_tier", CHARGE, 0, 80, 0, 0, 20, 0);
                    ledger.transfer(() -> test.assertTrue(rig.draw(), "draw what did arrive"));
                    ledger.expect("before_refusal", CHARGE, 0, 0, 80, 0, 20, 0);
                    var refused = new AtomicReference<ResourceEscrow.Outcome>();
                    ledger.transfer(() -> test.assertFalse(rig.cast(refused::set), "80 cannot cover the quote"));
                    test.assertTrue(refused.get() == null, "nothing was admitted");
                    ledger.expect("after_refusal", CHARGE, 0, 0, 80, 0, 20, 0);
                    rig.assertHeat(false);
                    rig.set(CONDUIT, ProgressionContent.rawCrystalConduit().defaultBlockState());
                    test.runAfterDelay(35, () -> rig.guard(() -> {
                        ledger.expect("reconnected", 0, 0, 80, 80, 0, 40, 0);
                        ledger.transfer(() -> test.assertTrue(rig.draw(), "draw the late charge"));
                        var paid = new AtomicReference<ResourceEscrow.Outcome>();
                        ledger.transfer(() -> test.assertTrue(rig.cast(paid::set), "both charges cover the quote"));
                        ledger.expect("reserved", 0, 0, 0, 160 - rig.held(), rig.held(), 40, 0);
                        test.runAfterDelay(46, () -> rig.guard(() -> {
                            test.assertValueEqual(paid.get(), ResourceEscrow.Outcome.SUCCESS, "cast settles");
                            ledger.observe();
                            ledger.expect("after_settlement", 0, 0, 0, 160 - rig.mana, 0, 40, rig.mana);
                            rig.assertHeat(true);
                            rig.close();
                            test.succeed();
                        }));
                    }));
                }));
            }));
        });
    }

    /**
     * A loaded cell keeps two chunks around it loaded, so only the 64-block tier can reach an
     * unloaded endpoint in play. The site is far from the test grid and owns all of its tickets.
     */
    @GameTest(template = "empty", timeoutTicks = 900, batch = "conserved_supply_unloaded_isolated")
    public void anUnloadedSourceNeitherSendsNorLosesItsCharges(GameTestHelper test) {
        var world = test.getLevel();
        var origin = test.absolutePos(BlockPos.ZERO);
        var near = new ChunkPos((origin.getX() >> 4) - 96, origin.getZ() >> 4);
        // CELL.x + corner.x lands on the last column of the near chunk.
        var corner = new BlockPos(near.getMaxBlockX() - CELL.getX(), 150, near.getMinBlockZ() + 4);
        var rig = new Rig(test, corner);
        rig.node = CELL.east(33);
        var watching = new AtomicReference<Ledger>();
        var far = new ChunkPos(corner.offset(rig.node));
        rig.guard(() -> {
            // Register before the test starts ticking. Adding hundreds of callbacks from inside one
            // rehashes GameTest's schedule and can run the current callback twice.
            test.onEachTick(() -> rig.guard(() -> {
                if (watching.get() != null) watching.get().observe();
            }));
            test.assertValueEqual(far.x - near.x, 3, "endpoint is beyond the receiver's loaded margin");
            rig.force(near);
            rig.force(far);
            rig.build(ProgressionContent.resonantVault(), 2);
            for (int i = 2; i <= 32; i++)
                rig.set(CELL.east(i), ProgressionContent.resonantConduit().defaultBlockState());
            rig.shard();
            // The saved logout position must not be what loads the source at the next login.
            rig.move(CELL.west(2), CELL);
            rig.leave();
            rig.release(far);
            rig.awaitUnload(far, 600, () -> {
                // Complete the route only now, so the first search already meets the missing chunk.
                rig.set(CONDUIT, ProgressionContent.resonantConduit().defaultBlockState());
                test.runAfterDelay(20, () -> rig.guard(() -> {
                    test.assertValueEqual(rig.cell().stored() + rig.pending(), 0, "nothing arrived");
                    test.assertTrue(rig.missing(far), "searching did not load the source");
                    // Join, try and leave inside one tick: a lingering player could load the source.
                    rig.join();
                    test.assertFalse(rig.draw(), "an empty vault credits nobody");
                    var refused = new AtomicReference<ResourceEscrow.Outcome>();
                    test.assertFalse(rig.cast(refused::set), "no supply, no spell");
                    test.assertTrue(refused.get() == null && ManaData.available(rig.player) == 0
                            && CastingResourceService.activeCount(rig.player.getUUID()) == 0, "no debt or escrow");
                    rig.leave();
                    test.assertTrue(rig.missing(far), "refusal did not load the source");
                    LogUtils.getLogger().info("CONSERVED_SUPPLY case=unloaded stage=refused cell=0 pending=0 purse=0.0");

                    rig.force(far);
                    test.assertValueEqual(rig.charges(), 2, "both charges survived the unload");
                    rig.join();
                    var ledger = new Ledger(rig, "unloaded", 2 * CHARGE, 100, 100);
                    watching.set(ledger);
                    test.runAfterDelay(12, () -> rig.guard(() -> {
                        ledger.expect("reloaded", 0, 0, 200, 0, 0, 0, 0);
                        ledger.transfer(() -> test.assertTrue(rig.draw(), "draw from the vault"));
                        var paid = new AtomicReference<ResourceEscrow.Outcome>();
                        ledger.transfer(() -> test.assertTrue(rig.cast(paid::set), "delivered supply pays"));
                        ledger.expect("reserved", 0, 0, 100, 100 - rig.held(), rig.held(), 0, 0);
                        test.runAfterDelay(46, () -> rig.guard(() -> {
                            test.assertValueEqual(paid.get(), ResourceEscrow.Outcome.SUCCESS, "cast settles");
                            ledger.observe();
                            ledger.expect("after_settlement", 0, 0, 100, 100 - rig.mana, 0, 0, rig.mana);
                            rig.assertHeat(true);
                            rig.close();
                            test.succeed();
                        }));
                    }));
                }));
            });
        });
    }

    /**
     * One supply through every kind of store in turn: crystal, conduit, vial, the vial as an item, the
     * open air, a caster, a cast and the air again. Only the conduit and the spell may keep any of it.
     */
    @GameTest(template = "empty", timeoutTicks = 420, batch = "conserved_supply_round")
    public void oneSupplyIsCountedThroughEveryStoreInTurn(GameTestHelper test) {
        var rig = new Rig(test, test.absolutePos(BlockPos.ZERO));
        rig.guard(() -> {
            rig.spare = 6;
            rig.build(ProgressionContent.crystalVial(), 2);
            rig.shard();
            rig.set(CONDUIT, ProgressionContent.rawCrystalConduit().defaultBlockState());
            var round = new Round(rig, 2 * CHARGE);
            test.onEachTick(() -> rig.guard(round::neverGrows));
            test.runAfterDelay(50, () -> rig.guard(() -> {
                round.expect("in the vial", 40);
                test.assertValueEqual(rig.cell().stored(), 160, "both charges arrived");
                var crossed = rig.at(CONDUIT);
                int warmed = ThermalStorage.get(rig.world).read(crossed, rig.world.getBlockState(crossed),
                        rig.world.getGameTime()).heat() - vectorregnum.core.physics.Energy.AMBIENT;
                test.assertTrue(warmed <= 40 && warmed >= 36, "the 40 lost warmed the conduit: " + warmed);
                rig.player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_PICKAXE));
                rig.move(CELL.west(2), CELL);
                test.assertTrue(rig.player.gameMode.destroyBlock(rig.at(CELL)), "the vial is taken");
                rig.player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                var dropped = filledDrop(test, rig);
                test.assertValueEqual(Round.held(dropped), 160, "the item carries it");
                round.expect("in the item", 40);
                // What a chest, a restart or another player would read back.
                var registries = rig.world.registryAccess();
                dropped.setItem(ItemStack.parse(registries, dropped.getItem().save(registries)).orElseThrow());
                round.expect("in the saved item", 40);
                dropped.hurt(rig.world.damageSources().lava(), 100);
                test.assertTrue(dropped.isRemoved(), "lava destroys the vial");
                round.expect("in the air", 40);
                rig.move(CELL, CELL.below());
                gatherThenCast(test, rig, round, 200);
            }));
        });
    }

    private static ItemEntity filledDrop(GameTestHelper test, Rig rig) {
        var drops = rig.world.getEntitiesOfClass(ItemEntity.class, new AABB(rig.at(CELL)).inflate(2),
                e -> e.getItem().has(ProgressionContent.STORED_MANA));
        test.assertValueEqual(drops.size(), 1, "one filled vial dropped");
        return drops.getFirst();
    }

    /** The caster breathes in what the broken vial left, then spends it. */
    private static void gatherThenCast(GameTestHelper test, Rig rig, Round round, int attempts) {
        test.runAfterDelay(1, () -> rig.guard(() -> {
            if (ManaData.available(rig.player) < rig.held()) {
                test.assertTrue(attempts > 0, "loose mana never filled the caster: " + ManaData.available(rig.player));
                LooseMana.gather(rig.player);
                gatherThenCast(test, rig, round, attempts - 1);
                return;
            }
            round.expect("in the caster", 40);
            var paid = new AtomicReference<ResourceEscrow.Outcome>();
            test.assertTrue(rig.cast(paid::set), "gathered mana pays for a spell");
            round.expect("held by the cast", 40);
            test.runAfterDelay(46, () -> rig.guard(() -> {
                test.assertValueEqual(paid.get(), ResourceEscrow.Outcome.SUCCESS, "cast settles");
                rig.assertHeat(true);
                double kept = round.missing() - 40;
                int unmade = rig.heat - rig.gained();
                // Heat the current could not make goes back to the air, one mana each.
                test.assertTrue(kept <= rig.mana + Round.STEP && kept >= rig.mana - unmade - Round.STEP,
                        "the spell kept its price less what it could not convert: " + kept + " of " + rig.mana);
                LogUtils.getLogger().info("CONSERVED_SUPPLY case=round issued={} conduit=40 price={} kept={} returned={}",
                        round.issued, rig.mana, kept, rig.mana - kept);
                rig.close();
                test.succeed();
            }));
        }));
    }

    /** Everything in every store, loose mana and burned mana included. */
    private static final class Round {
        static final double STEP = 1.0 / 256;
        private final Rig rig;
        private final double issued, airBefore;
        private double last;

        Round(Rig rig, double issued) {
            this.rig = rig;
            this.issued = issued;
            airBefore = air();
            last = issued;
        }

        static int held(ItemEntity item) {
            var held = item.getItem().get(ProgressionContent.STORED_MANA);
            return held == null ? 0 : held.mana() * item.getItem().getCount();
        }

        private double air() {
            var loose = LooseMana.get(rig.world);
            return loose.total() + loose.burned();
        }

        double missing() {
            boolean placed = rig.world.getBlockEntity(rig.at(CELL)) instanceof ManaReservoirBlockEntity;
            double network = rig.charges() * CHARGE + (placed ? rig.pending() + rig.cell().stored() : 0);
            double items = rig.world.getEntitiesOfClass(ItemEntity.class, new AABB(rig.at(CELL)).inflate(4),
                    e -> e.isAlive()).stream().mapToInt(Round::held).sum();
            double caster = ManaData.available(rig.player) + CastingResourceService.reservedMana(rig.player.getUUID());
            return issued - network - items - caster - (air() - airBefore);
        }

        void neverGrows() {
            if (rig.closed) return;
            double now = issued - missing();
            rig.test.assertTrue(now <= last + STEP, "no store makes mana: " + last + " became " + now);
            last = now;
        }

        void expect(String stage, double lost) {
            rig.test.assertTrue(Math.abs(missing() - lost) < STEP, stage + ": " + lost + " gone, got " + missing());
        }
    }

    private record Stores(int node, int pending, int cell, double purse, double escrow) {
        int network() { return node + pending + cell; }
        double caster() { return purse + escrow; }
    }

    /** Attributes each observed decrease to the route or the caster. Neither side may ever grow alone. */
    private static final class Ledger {
        private final Rig rig;
        private final String name;
        private final int issued, pulledPerStep, deliveredPerStep; // at most, from a full source
        private Stores last;
        private int routeLoss;
        private double spent;

        Ledger(Rig rig, String name, int issued, int pulledPerStep, int deliveredPerStep) {
            this.rig = rig;
            this.name = name;
            this.issued = issued;
            this.pulledPerStep = pulledPerStep;
            this.deliveredPerStep = deliveredPerStep;
            last = rig.stores();
        }

        /** At most one server tick separates two observations. */
        void observe() {
            if (rig.closed) return;
            var now = rig.stores();
            int pulled = last.node + last.pending - now.node - now.pending;
            int delivered = now.cell - last.cell;
            // A nearly empty source pushes slower, never faster, and rounding is over the whole charge.
            rig.test.assertTrue(pulled >= 0 && pulled <= pulledPerStep && delivered <= pulled
                    && Math.abs(delivered - pulled * deliveredPerStep / (double) pulledPerStep) < 1,
                    "one bounded route step: pulled " + pulled + ", delivered " + delivered);
            double debit = last.caster() - now.caster();
            rig.test.assertTrue(debit >= -EPS, "the caster's stores never grow by themselves: " + debit);
            routeLoss += pulled - delivered;
            spent += debit;
            last = now;
        }

        /** A draw or a cast may move mana between stores in this tick, never change the total. */
        void transfer(Runnable action) {
            observe();
            double before = last.network() + last.caster();
            action.run();
            last = rig.stores();
            rig.near(last.network() + last.caster(), before, "same total across the transfer");
        }

        void expect(String stage, int node, int pending, int cell, double purse, double escrow,
                int expectedLoss, double expectedSpend) {
            var now = rig.stores();
            double total = now.network() + now.caster() + routeLoss + spent;
            LogUtils.getLogger().info("CONSERVED_SUPPLY case={} stage={} node={} pending={} cell={} purse={} escrow={}"
                    + " routeLoss={} spent={} total={}", name, stage, now.node, now.pending, now.cell, now.purse,
                    now.escrow, routeLoss, spent, total);
            rig.test.assertValueEqual(List.of(now.node, now.pending, now.cell, routeLoss),
                    List.of(node, pending, cell, expectedLoss), stage + ": node, in flight, cell, route loss");
            rig.near(now.purse, purse, stage + ": purse");
            rig.near(now.escrow, escrow, stage + ": escrow");
            rig.near(spent, expectedSpend, stage + ": spent");
            rig.near(total, issued, stage + ": every issued unit");
        }
    }

    /** Positions are relative to {@code corner}, which may be outside the test structure. */
    private static final class Rig {
        private final GameTestHelper test;
        private final ServerLevel world;
        private final BlockPos corner;
        private final UUID id;
        private final List<ChunkPos> tickets = new ArrayList<>();
        private final List<BlockPos> placed = new ArrayList<>();
        private final List<Runnable> claims = new ArrayList<>();
        private BlockPos node = NODE;
        private ServerPlayer player;
        private MagicCircle design;
        private int heat;
        /** Charges that stay in the crystal. A vial fills to 160 only from a crystal that stays fuller than that. */
        private int spare;
        private int stage = 3;
        private double mana, upkeep;
        private boolean cut, closed;

        Rig(GameTestHelper test, BlockPos corner) {
            this.test = test;
            this.corner = corner;
            world = test.getLevel();
            UUID aligned;
            do aligned = UUID.randomUUID(); while (NaturalElementSelector.select(aligned) != Element.FIRE);
            id = aligned;
        }

        void build(Block cell, int charges) {
            set(CONDUIT, Blocks.AIR.defaultBlockState());
            set(CELL, cell.defaultBlockState());
            set(node, ProgressionContent.manaCrystalNode().defaultBlockState()
                    .setValue(ManaCrystalNodeBlock.GROWTH_STAGE, stage).setValue(ManaCrystalNodeBlock.CHARGE, charges + spare));
            set(FOCUS, Blocks.COPPER_BLOCK.defaultBlockState());
            set(FOCUS.east(), Blocks.COPPER_BLOCK.defaultBlockState());
            join();
            // Pick a heat whose whole commitment needs more than one lossy charge but fits one full draw.
            for (heat = 1; heat <= Energy.Op.HEAT.max; heat++) {
                design = new MagicCircle(1, "conserved_supply", "Conserved supply trial", 1, 8, List.of(
                        sigil(0, "MANA_COUPLING", 1), sigil(1, "HEAT", heat), sigil(2, "LINK", 6),
                        sigil(3, "CONDUCT", 32), new PlacedSigil(new CircleCoordinate(0, 4), "EXECUTE")));
                CircleAuthoringService.session(player).replaceDraft(design);
                var cost = CircleAuthoringService.quote(player, CastingMethod.BARE).orElseThrow().finalCost();
                mana = cost.mana();
                upkeep = cost.upkeep();
                if (held() > 80 + EPS) break;
            }
            test.assertTrue(held() > 80 && held() <= CHARGE, "quote fits between 80 and 100: " + held());
            test.assertTrue(!player.hasPermissions(2) && ManaData.available(player) == 0
                    && ManaData.capacity(player) == 0, "fresh survival caster without mana");
        }

        double held() { return mana + upkeep; }

        void join() {
            var profile = new GameProfile(id, "ledger" + id.toString().substring(0, 8));
            var cookie = CommonListenerCookie.createInitial(profile, false);
            player = new ServerPlayer(world.getServer(), world, profile, cookie.clientInformation());
            var link = new Connection(PacketFlow.SERVERBOUND);
            new EmbeddedChannel(link);
            world.getServer().getPlayerList().placeNewPlayer(link, player, cookie);
            player.setGameMode(GameType.SURVIVAL);
            player.setNoGravity(true);
            // Starter items go to the pack so both hands stay empty for draws.
            for (var hand : InteractionHand.values()) {
                var held = player.getItemInHand(hand);
                if (held.isEmpty()) continue;
                player.getInventory().setItem(hand == InteractionHand.MAIN_HAND ? 10 : 11, held);
                player.setItemInHand(hand, ItemStack.EMPTY);
            }
        }

        void leave() {
            if (player == null) return;
            world.getServer().getPlayerList().remove(player);
            player = null;
        }

        void shard() {
            double before = ManaData.capacity(player);
            var shard = new ItemStack(ProgressionContent.manaCrystalShard());
            player.setItemInHand(InteractionHand.MAIN_HAND, shard);
            move(node.north(2), node);
            test.assertTrue(click(node, Direction.NORTH) && shard.isEmpty(), "ordinary shard use");
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            near(ManaData.capacity(player), before + vectorregnum.neoforge.progression.ManaDrawRules.CAPACITY_PER_SHARD, "a shard adds capacity");
            near(ManaData.available(player), 0, "a shard adds no mana");
        }

        boolean draw() {
            move(CELL.west(2), CELL);
            player.setShiftKeyDown(true);
            try {
                return click(CELL, Direction.WEST);
            } finally {
                player.setShiftKeyDown(false);
            }
        }

        boolean cast(java.util.function.Consumer<ResourceEscrow.Outcome> terminal) {
            move(FOCUS.west(3), FOCUS);
            return CircleAuthoringService.activateCircleAt(player, design, true, player.getEyePosition(),
                    CastingMethod.BARE, true, ItemStack.EMPTY, terminal);
        }

        Runnable foreignClaim(BlockPos local) {
            var data = SpellGroundTrial.get(world);
            var key = MultiplayerLifecycleService.key(world, at(local));
            var stranger = UUID.randomUUID();
            var claim = data.ledger().claim(key, stranger, "", ClaimLedger.Access.OWNER_ONLY);
            test.assertTrue(claim.accepted(), "site starts unclaimed");
            data.replace(claim.ledger());
            Runnable restore = () -> data.replace(data.ledger().release(key, stranger, false).ledger());
            claims.add(restore);
            return () -> {
                if (claims.remove(restore)) restore.run();
            };
        }

        Stores stores() {
            return new Stores(charges() * CHARGE, pending(), cell().stored(), ManaData.available(player),
                    CastingResourceService.reservedMana(player.getUUID()));
        }

        /** The buffer is private, so read the value the block would save. */
        int pending() {
            return cell().saveWithoutMetadata(world.registryAccess()).getInt("pending_input");
        }

        int charges() { return world.getBlockState(at(node)).getValue(ManaCrystalNodeBlock.CHARGE) - spare; }

        ManaReservoirBlockEntity cell() { return (ManaReservoirBlockEntity) world.getBlockEntity(at(CELL)); }

        void assertHeat(boolean paid) {
            int gained = gained();
            test.assertTrue(paid ? gained > 0 && gained <= heat : gained == 0,
                    (paid ? "paid heat arrived within its declared " + heat : "nothing was heated") + ": " + gained);
            if (paid) LogUtils.getLogger().info("CONSERVED_SUPPLY declaredHeat={} deliveredHeat={} conversionWaste={}",
                    heat, gained, heat - gained);
        }

        int gained() { return heat(FOCUS) + heat(FOCUS.east()) - 2 * Energy.AMBIENT; }

        private int heat(BlockPos local) {
            return ThermalStorage.get(world).read(at(local), world.getBlockState(at(local)), world.getGameTime()).heat();
        }

        void force(ChunkPos chunk) {
            if (world.setChunkForced(chunk.x, chunk.z, true)) tickets.add(chunk);
            world.getChunk(chunk.x, chunk.z);
        }

        void release(ChunkPos chunk) {
            if (tickets.remove(chunk)) world.setChunkForced(chunk.x, chunk.z, false);
        }

        boolean missing(ChunkPos chunk) { return world.getChunkSource().getChunkNow(chunk.x, chunk.z) == null; }

        void awaitUnload(ChunkPos chunk, int attempts, Runnable next) {
            test.runAfterDelay(1, () -> guard(() -> {
                test.assertTrue(attempts > 0, "the released source chunk never unloaded");
                if (missing(chunk)) next.run();
                else awaitUnload(chunk, attempts - 1, next);
            }));
        }

        void set(BlockPos local, BlockState state) {
            placed.add(local);
            world.setBlock(at(local), state, Block.UPDATE_ALL);
        }

        void near(double actual, double expected, String what) {
            test.assertTrue(Math.abs(actual - expected) <= EPS, what + ": expected " + expected + ", got " + actual);
        }

        private BlockPos at(BlockPos local) { return corner.offset(local); }

        private void move(BlockPos local, BlockPos aim) {
            var feet = Vec3.atBottomCenterOf(at(local));
            player.moveTo(feet.x, feet.y, feet.z, 0, 0);
            player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(at(aim)));
            player.connection.teleport(feet.x, feet.y, feet.z, player.getYRot(), player.getXRot());
            player.setDeltaMovement(Vec3.ZERO);
            player.setKnownMovement(Vec3.ZERO);
        }

        private boolean click(BlockPos local, Direction face) {
            var pos = at(local);
            var hit = new BlockHitResult(Vec3.atCenterOf(pos).add(Vec3.atLowerCornerOf(face.getNormal()).scale(.5)),
                    face, pos, false);
            return player.gameMode.useItemOn(player, world, player.getMainHandItem(),
                    InteractionHand.MAIN_HAND, hit).consumesAction();
        }

        void guard(Runnable action) {
            if (closed) return;
            try {
                action.run();
            } catch (RuntimeException | Error failure) {
                close();
                throw failure;
            }
        }

        void close() {
            if (closed) return;
            closed = true;
            List.copyOf(claims).forEach(Runnable::run);
            leave();
            placed.forEach(local -> world.setBlock(at(local), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL));
            List.copyOf(tickets).forEach(this::release);
        }
    }

    private static PlacedSigil sigil(int slot, String op, int amount) {
        return new PlacedSigil(new CircleCoordinate(0, slot), "VM_" + op, List.of(CircleValue.number(amount)));
    }
}
