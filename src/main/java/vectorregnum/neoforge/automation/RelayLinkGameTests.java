package vectorregnum.neoforge.automation;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.automation.AutomationRule;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.core.circle.SpellArtifact;
import vectorregnum.core.physics.Energy;
import vectorregnum.neoforge.CastingResourceService;
import vectorregnum.neoforge.CircleAuthoringService;
import vectorregnum.neoforge.LooseMana;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.PlayerAttachmentContent;
import vectorregnum.neoforge.SpellCasters;
import vectorregnum.neoforge.ThermalStorage;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;
import vectorregnum.neoforge.progression.ManaCrystalNodeBlock;
import vectorregnum.neoforge.progression.ProgressionContent;

/** A relay with its own mana source works without its owner, and casts a spell kept somewhere else. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class RelayLinkGameTests {
    private static final BlockPos RELAY = new BlockPos(5, 3, 3);
    private static final BlockPos CORE = RELAY.below();
    private static final BlockPos POWER = RELAY.north();
    private static final BlockPos NODE = RELAY.south();
    private static final BlockPos CHEST = RELAY.east();
    private static final double MANA = 5_000;
    private static final int HEAT = 24;
    private static final double STEP = 1.0 / 256;

    @GameTest(template = "empty", batch = "relay_link_offline", timeoutTicks = 120)
    public void linkedCrystalPaysWhileTheOwnerIsOffline(GameTestHelper t) {
        run(t, f -> {
            f.program(circle("offline_heat", "VM_HEAT", HEAT));
            f.linkByHand(NODE);
            t.assertValueEqual(f.relay().supply().orElseThrow(), t.absolutePos(NODE), "two clicks link the crystal");
            f.leave();
            double loose = LooseMana.get(t.getLevel()).accounted();
            f.pulse();
            t.runAfterDelay(45, () -> f.guard(() -> {
                t.assertValueEqual(f.relay().successfulActivations(), 1L, "cast settled: " + f.relay().lastOutcome());
                t.assertValueEqual(f.heat(), Energy.AMBIENT + HEAT, "the spell really ran");
                t.assertValueEqual(ManaData.available(f.owner), MANA, "the offline owner paid nothing");
                int drawn = (8 - f.charge()) * ManaCrystalNodeBlock.MANA_PER_CHARGE;
                double held = f.relay().heldMana();
                double lost = LooseMana.get(t.getLevel()).accounted() - loose;
                t.assertTrue(drawn > 0 && held > 0 && held < drawn, "drawn=" + drawn + " held=" + held);
                f.off();
                f.pulse();
                t.runAfterDelay(45, () -> f.finish(() -> {
                    t.assertValueEqual(f.relay().successfulActivations(), 2L, "a second pulse also runs");
                    int total = (8 - f.charge()) * ManaCrystalNodeBlock.MANA_PER_CHARGE;
                    double price = drawn - held - lost;
                    double loss = LooseMana.get(t.getLevel()).accounted() - loose;
                    t.assertTrue(Math.abs(total - loss - 2 * price - f.relay().heldMana()) < STEP,
                            "every unit is spent, loose or still held: total=" + total + " price=" + price
                                    + " loss=" + loss + " held=" + f.relay().heldMana());
                    t.assertValueEqual(CastingResourceService.reservedMana(
                            RelayOperator.id(t.getLevel(), t.absolutePos(RELAY))), 0.0, "no stale hold");
                }));
            }));
        });
    }

    @GameTest(template = "empty", batch = "relay_link_chest", timeoutTicks = 200)
    public void spellbookInAChestIsReadInPlace(GameTestHelper t) {
        run(t, f -> {
            t.setBlock(CHEST, Blocks.CHEST);
            ChestBlockEntity chest = t.getBlockEntity(CHEST);
            chest.setItem(4, book("chest-spell", HEAT));
            chest.setItem(2, new ItemStack(net.minecraft.world.item.Items.BOOK));
            f.linkByHand(CHEST);
            f.linkByHand(NODE);
            t.assertTrue(f.owner.containerMenu == f.owner.inventoryMenu, "linking does not open the chest");
            t.assertTrue(f.relay().configured(), "the linked book is this relay's program");
            f.leave();
            f.pulse();
            t.runAfterDelay(45, () -> f.guard(() -> {
                t.assertValueEqual(f.heat(), Energy.AMBIENT + HEAT, "the book's spell ran: " + f.relay().lastOutcome());
                t.assertTrue(CircleAuthoringService.readReadyBook(chest.getItem(4)).isPresent(), "the book stays in the chest");
                var taken = chest.removeItemNoUpdate(4);
                chest.setItem(7, book("another-spell", 64));
                int charge = f.charge();
                double held = f.relay().heldMana();
                f.off();
                f.pulse();
                t.runAfterDelay(45, () -> f.guard(() -> {
                    t.assertValueEqual(f.relay().successfulActivations(), 1L, "a different book does not run");
                    t.assertTrue(f.relay().lastOutcome().contains("no longer"), f.relay().lastOutcome());
                    t.assertTrue(f.charge() == charge && f.relay().heldMana() == held, "a missing spell costs nothing");
                    chest.setItem(11, taken);
                    f.off();
                    f.pulse();
                    t.runAfterDelay(45, () -> f.finish(() -> t.assertValueEqual(f.relay().successfulActivations(), 2L,
                            "the same book works from another slot: " + f.relay().lastOutcome())));
                }));
            }));
        });
    }

    @GameTest(template = "empty", batch = "relay_link_carried", timeoutTicks = 150)
    public void carriedSpellNeedsItsOwnerButNotTheirMana(GameTestHelper t) {
        run(t, f -> {
            f.linkByHand(NODE);
            f.owner.setItemInHand(InteractionHand.MAIN_HAND, book("carried-spell", HEAT));
            f.click(RELAY);
            var held = f.owner.getMainHandItem().copy();
            f.owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            f.owner.getInventory().setItem(20, held);
            f.pulse();
            t.runAfterDelay(45, () -> f.guard(() -> {
                t.assertValueEqual(f.relay().successfulActivations(), 1L, "works from any slot: " + f.relay().lastOutcome());
                t.assertValueEqual(ManaData.available(f.owner), MANA, "the linked crystal pays even with the owner here");
                f.leave();
                f.off();
                f.pulse();
                t.runAfterDelay(45, () -> f.finish(() -> {
                    t.assertValueEqual(f.relay().successfulActivations(), 1L, "the book left with its owner");
                    t.assertTrue(f.relay().lastOutcome().contains("offline"), f.relay().lastOutcome());
                }));
            }));
        });
    }

    @GameTest(template = "empty", batch = "relay_link_refusals", timeoutTicks = 150)
    public void spellsOnTheCasterAndEmptySourcesAreRefusedUnpaid(GameTestHelper t) {
        run(t, f -> {
            f.program(new MagicCircle(1, "relay_lift", "Relay lift", 1, 8, List.of(
                    sigil(0, "VM_INSULATE", 100), sigil(1, "VM_HEAT", 60), sigil(2, "VM_LIFT", 20),
                    new PlacedSigil(new CircleCoordinate(0, 3), "EXECUTE"))));
            f.linkByHand(NODE);
            f.leave();
            f.pulse();
            t.runAfterDelay(30, () -> f.guard(() -> {
                t.assertValueEqual(f.relay().successfulActivations(), 0L, "nobody is there to lift");
                t.assertTrue(f.relay().lastOutcome().contains("caster"), f.relay().lastOutcome());
                t.assertValueEqual(f.charge(), 8, "the crystal was not drawn");
                f.rejoin();
                f.program(circle("empty_heat", "VM_HEAT", HEAT));
                t.setBlock(NODE, ProgressionContent.manaCrystalNode().defaultBlockState()
                        .setValue(ManaCrystalNodeBlock.CHARGE, 0));
                f.leave();
                f.off();
                f.pulse();
                t.runAfterDelay(45, () -> f.finish(() -> {
                    t.assertTrue(f.relay().lastOutcome().contains("too low"), f.relay().lastOutcome());
                    t.assertValueEqual(f.heat(), Energy.AMBIENT, "an unpaid spell does nothing");
                    t.assertValueEqual(f.relay().heldMana(), 0.0, "nothing was drawn");
                }));
            }));
        });
    }

    @GameTest(template = "empty", batch = "relay_link_broken", timeoutTicks = 100)
    public void brokenRelaySpillsEverythingItHeldAndACrashWouldReturnIt(GameTestHelper t) {
        run(t, f -> {
            f.program(circle("broken_heat", "VM_HEAT", HEAT));
            f.linkByHand(NODE);
            f.leave();
            var world = t.getLevel();
            double loose = LooseMana.get(world).accounted();
            f.pulse();
            t.runAfterDelay(6, () -> f.guard(() -> {
                var id = RelayOperator.id(world, t.absolutePos(RELAY));
                t.assertTrue(CastingResourceService.reservedMana(id) > 0, "the cast is holding mana");
                int drawn = (8 - f.charge()) * ManaCrystalNodeBlock.MANA_PER_CHARGE;
                double lost = LooseMana.get(world).accounted() - loose;
                var saved = RelayPurses.get(world).save(new CompoundTag(), world.registryAccess());
                double recorded = saved.getList("purses", Tag.TAG_COMPOUND).stream().map(CompoundTag.class::cast)
                        .filter(row -> row.getLong("pos") == t.absolutePos(RELAY).asLong())
                        .mapToDouble(row -> row.getDouble("mana")).sum();
                t.assertTrue(Math.abs(recorded + lost - drawn) < STEP,
                        "a save during the cast records its hold: " + recorded + " of " + drawn);
                t.setBlock(RELAY, Blocks.AIR);
                t.runAfterDelay(10, () -> f.finish(() -> {
                    t.assertValueEqual(f.heat(), Energy.AMBIENT, "the interrupted spell did nothing");
                    t.assertValueEqual(CastingResourceService.reservedMana(id), 0.0, "the hold was released");
                    double spilled = LooseMana.get(world).accounted() - loose;
                    t.assertTrue(Math.abs(spilled - drawn) < STEP, "all " + drawn + " drawn is loose: " + spilled);
                    t.assertTrue(SpellCasters.find(world.getServer(), id) == null, "a broken relay has no operator");
                }));
            }));
        });
    }

    @GameTest(template = "empty", batch = "relay_link_permissions", timeoutTicks = 60)
    public void operatorActsWithItsOwnersPermissions(GameTestHelper t) {
        run(t, f -> {
            f.program(circle("policy_heat", "VM_HEAT", HEAT));
            f.linkByHand(NODE);
            var other = f.join("other", 5);
            t.runAfterDelay(3, () -> f.finish(() -> {
                var server = t.getLevel().getServer();
                var operator = SpellCasters.find(server, RelayOperator.id(t.getLevel(), t.absolutePos(RELAY)));
                t.assertTrue(operator instanceof RelayOperator && SpellCasters.isCurrent(operator), "a loaded linked relay has an operator");
                t.assertValueEqual(RelayOperator.principal(operator), f.owner.getUUID(), "it answers for its owner");
                t.assertTrue(server.getPlayerList().getPlayer(operator.getUUID()) == null
                        && t.getLevel().getEntity(operator.getUUID()) == null, "it is not a player in the world");
                boolean pvp = server.isPvpAllowed();
                var board = server.getScoreboard();
                var team = board.addPlayerTeam("relay_link_team");
                try {
                    server.setPvpAllowed(false);
                    t.assertTrue(!SpellSecurityPolicy.canAffectEntity(operator, other), "PvP off protects players from relays");
                    server.setPvpAllowed(true);
                    t.assertTrue(SpellSecurityPolicy.canAffectEntity(operator, other), "PvP on allows them");
                    team.setAllowFriendlyFire(false);
                    board.addPlayerToTeam(f.owner.getScoreboardName(), team);
                    board.addPlayerToTeam(other.getScoreboardName(), team);
                    t.assertTrue(!SpellSecurityPolicy.canAffectEntity(operator, other), "the owner's team is protected");
                } finally {
                    board.removePlayerTeam(team);
                    server.setPvpAllowed(pvp);
                }
                t.assertTrue(!f.relay().mayLink(other), "another player cannot relink it");
            }));
        });
    }

    @GameTest(template = "empty", batch = "relay_link_reload", timeoutTicks = 60)
    public void linksSurviveAReload(GameTestHelper t) {
        run(t, f -> {
            t.setBlock(CHEST, Blocks.CHEST);
            ChestBlockEntity chest = t.getBlockEntity(CHEST);
            chest.setItem(0, book("reload-spell", HEAT));
            f.linkByHand(NODE);
            f.linkByHand(CHEST);
            var registries = t.getLevel().registryAccess();
            var saved = f.relay().saveWithFullMetadata(registries);
            f.leave();
            f.relay().loadWithComponents(saved.copy(), registries);
            t.assertValueEqual(f.relay().saveWithFullMetadata(registries), saved, "links and owner are saved exactly");
            f.pulse();
            t.runAfterDelay(45, () -> f.finish(() -> t.assertValueEqual(f.heat(), Energy.AMBIENT + HEAT,
                    "a reloaded relay still casts for an offline owner: " + f.relay().lastOutcome())));
        });
    }

    // --------------------------------------------------------------- helpers

    private static PlacedSigil sigil(int slot, String type, int amount) {
        return new PlacedSigil(new CircleCoordinate(0, slot), type, List.of(CircleValue.number(amount)));
    }

    private static MagicCircle circle(String id, String type, int amount) {
        return new MagicCircle(1, id, "Relay link trial", 1, 8, List.of(sigil(0, type, amount),
                new PlacedSigil(new CircleCoordinate(0, 1), "VM_INSULATE", List.of(CircleValue.number(200))),
                new PlacedSigil(new CircleCoordinate(0, 2), "EXECUTE")));
    }

    private static ItemStack book(String id, int heat) {
        return CircleAuthoringService.createArtifactStack(SpellArtifact.book(id, circle(id.replace('-', '_'), "VM_HEAT", heat)));
    }

    private static void run(GameTestHelper t, java.util.function.Consumer<Fixture> body) {
        var f = new Fixture(t);
        f.guard(() -> body.accept(f));
    }

    private static final class Fixture {
        private final GameTestHelper t;
        private final List<ServerPlayer> players = new ArrayList<>();
        private ServerPlayer owner;

        private Fixture(GameTestHelper t) {
            this.t = t;
            t.setBlock(CORE, Blocks.COPPER_BLOCK);
            t.setBlock(CORE.below(), Blocks.OBSIDIAN);
            t.setBlock(NODE, ProgressionContent.manaCrystalNode());
            t.setBlock(RELAY, AutomationContent.automationRelay());
            owner = join("owner", 3);
        }

        private AutomationRelayBlockEntity relay() { return t.getBlockEntity(RELAY); }
        private int charge() { return t.getBlockState(NODE).getValue(ManaCrystalNodeBlock.CHARGE); }
        private void pulse() { t.setBlock(POWER, Blocks.REDSTONE_BLOCK); }

        /** Removes power and lets the relay see it, so the next pulse is a fresh rising edge. */
        private void off() {
            t.setBlock(POWER, Blocks.AIR);
            AutomationRelayBlockEntity.tick(t.getLevel(), t.absolutePos(RELAY), t.getBlockState(RELAY), relay());
        }

        private int heat() {
            var world = t.getLevel();
            var at = t.absolutePos(CORE);
            return ThermalStorage.get(world).read(at, world.getBlockState(at), world.getGameTime()).heat();
        }

        private void program(MagicCircle circle) {
            t.assertTrue(relay().configure(owner, circle, AutomationRule.risingEdge()), "owner programs the relay");
        }

        /** The survival gesture: crouch and use the relay with empty hands, then use the target. */
        private void linkByHand(BlockPos target) {
            owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            owner.setShiftKeyDown(true);
            click(RELAY);
            owner.setShiftKeyDown(false);
            int charge = charge();
            click(target);
            t.assertValueEqual(charge(), charge, "linking a crystal does not draw from it");
        }

        private void click(BlockPos local) {
            var pos = t.absolutePos(local);
            var hit = Vec3.atCenterOf(pos).add(-.5, 0, 0);
            owner.gameMode.useItemOn(owner, t.getLevel(), owner.getMainHandItem(), InteractionHand.MAIN_HAND,
                    new BlockHitResult(hit, Direction.WEST, pos, false));
        }

        private ServerPlayer join(String name, int z) {
            return join(new GameProfile(UUID.randomUUID(), "rl" + name + Integer.toHexString(t.hashCode() & 0xFFFF)), z);
        }

        private ServerPlayer join(GameProfile profile, int z) {
            var world = t.getLevel();
            var cookie = CommonListenerCookie.createInitial(profile, false);
            var p = new ServerPlayer(world.getServer(), world, profile, cookie.clientInformation());
            var connection = new Connection(PacketFlow.SERVERBOUND);
            new EmbeddedChannel(connection);
            world.getServer().getPlayerList().placeNewPlayer(connection, p, cookie);
            players.add(p);
            p.setGameMode(GameType.SURVIVAL);
            p.setNoGravity(true);
            var start = Vec3.atBottomCenterOf(t.absolutePos(new BlockPos(3, 2, z)));
            p.moveTo(start.x, start.y, start.z, -90, 0);
            p.setData(PlayerAttachmentContent.NATURAL_ELEMENT, "FIRE");
            ManaData.setForTesting(p, MANA, MANA);
            return p;
        }

        private void leave() { t.getLevel().getServer().getPlayerList().remove(owner); }
        private void rejoin() { owner = join(owner.getGameProfile(), 3); }

        private void guard(Runnable step) {
            try {
                step.run();
            } catch (RuntimeException | AssertionError failure) {
                close();
                throw failure;
            }
        }

        private void finish(Runnable step) {
            guard(step);
            close();
            t.succeed();
        }

        private void close() {
            var list = t.getLevel().getServer().getPlayerList();
            for (var p : players) if (list.getPlayer(p.getUUID()) == p) list.remove(p);
            t.setBlock(POWER, Blocks.AIR);
        }
    }
}
