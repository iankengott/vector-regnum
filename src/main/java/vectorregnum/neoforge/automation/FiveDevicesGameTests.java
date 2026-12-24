package vectorregnum.neoforge.automation;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.automation.AutomationRule;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.neoforge.CircleAuthoringService;
import vectorregnum.neoforge.LooseMana;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.PlayerAttachmentContent;
import vectorregnum.neoforge.TemporarySpellContent;
import vectorregnum.neoforge.ThermalStorage;
import vectorregnum.neoforge.progression.ManaCrystalNodeBlock;
import vectorregnum.neoforge.progression.ProgressionContent;

/**
 * One rig of the same placed blocks becomes a refrigerator, thermostat, furnace, lamp or lift by its
 * circle alone. A placed crystal pays for everything while the owner is offline.
 */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class FiveDevicesGameTests {
    private static final BlockPos RELAY = new BlockPos(3, 3, 3);
    private static final BlockPos CORE = RELAY.below();
    private static final BlockPos NODE = RELAY.south();
    private static final BlockPos POWER = RELAY.north();
    private static final double STEP = 1.0 / 256;

    @GameTest(template = "empty", timeoutTicks = 300, batch = "five_devices_refrigerator")
    public void refrigerator(GameTestHelper t) {
        run(t, "refrigerator", 30, 225, r -> {
            for (var face : List.of(Direction.NORTH, Direction.SOUTH, Direction.WEST))
                t.setBlock(RELAY.west().relative(face), Blocks.GLASS);
            t.setBlock(RELAY.west(), Blocks.WATER);
        }, r -> t.assertBlockPresent(Blocks.ICE, RELAY.west()),
                "LINK 6", "ABOVE 156", "PUMP 256", "LINK 5", "CONDUCT 48");
    }

    @GameTest(template = "empty", timeoutTicks = 160, batch = "five_devices_thermostat")
    public void thermostat(GameTestHelper t) {
        run(t, "thermostat", 24, 95, r -> { }, r -> {
            int heat = r.heat(CORE);
            t.assertTrue(heat > 288 && heat <= 300, "holds its temperature: " + heat);
        }, "BELOW 290", "HEAT 22");
    }

    @GameTest(template = "empty", timeoutTicks = 160, batch = "five_devices_furnace")
    public void furnace(GameTestHelper t) {
        var item = new ItemEntity[1];
        run(t, "furnace", 30, 95, r -> {
            var at = Vec3.atBottomCenterOf(t.absolutePos(RELAY.east()));
            item[0] = new ItemEntity(t.getLevel(), at.x, at.y, at.z, new ItemStack(Items.RAW_IRON), 0, 0, 0);
            item[0].setThrower(r.owner);
            item[0].setPickUpDelay(200);
            t.getLevel().addFreshEntity(item[0]);
        }, r -> {
            var now = item[0].getItem();
            item[0].discard();
            t.assertTrue(now.is(Items.IRON_INGOT), "the owner's raw iron is smelted: " + now);
        }, "HEAT 128", "LINK 6", "PUMP 128");
    }

    @GameTest(template = "empty", timeoutTicks = 160, batch = "five_devices_lamp")
    public void lamp(GameTestHelper t) {
        run(t, "lamp", 200, 60, r -> { },
                r -> t.assertBlockPresent(TemporarySpellContent.mageLight(), RELAY.above()), "HEAT 64", "RADIATE 40");
    }

    @GameTest(template = "empty", timeoutTicks = 160, batch = "five_devices_lift")
    public void lift(GameTestHelper t) {
        double[] rise = new double[2];
        run(t, "lift", 200, 60, r -> {
            var pig = t.spawnWithNoFreeWill(EntityType.PIG, RELAY.above());
            rise[0] = pig.getY();
            t.onEachTick(() -> rise[1] = Math.max(rise[1], pig.getY() - rise[0]));
        }, r -> t.assertTrue(rise[1] > .5, "the pig rose: " + rise[1]), "HEAT 32", "BODY 3", "AXIS 2", "DRIVE 16");
    }

    private static void run(GameTestHelper t, String name, int interval, int until, Consumer<Rig> load,
            Consumer<Rig> effect, String... steps) {
        var rig = new Rig(t);
        // Someone at home in the cold pays less for moving heat out.
        if (name.equals("refrigerator")) rig.owner.setData(PlayerAttachmentContent.NATURAL_ELEMENT, "ICE");
        rig.guard(() -> {
            var circle = circle(steps);
            t.assertTrue(CircleAuthoringService.session(rig.owner).replaceDraft(circle).changed(), "drawn in the editor");
            var quote = CircleAuthoringService.quote(rig.owner, CastingMethod.INSTALLED_CIRCLE).orElseThrow().finalCost();
            double price = quote.mana();
            t.assertTrue(rig.relay.configure(rig.owner, circle,
                    new AutomationRule(AutomationRule.TriggerMode.WHILE_HIGH, 1, interval)), "program accepted");
            rig.relay.adoptSupply(rig.owner, t.absolutePos(NODE));
            load.accept(rig);
            double purse = ManaData.available(rig.owner);
            rig.leave();
            double loose = LooseMana.get(t.getLevel()).accounted();
            t.setBlock(POWER, Blocks.REDSTONE_BLOCK);
            t.runAfterDelay(until, () -> rig.guard(() -> {
                t.setBlock(POWER, Blocks.AIR);
                String seen = rig.relay.lastOutcome();
                t.runAfterDelay(25, () -> rig.guard(() -> {
                    long casts = rig.relay.successfulActivations();
                    int drawn = (8 - rig.charge()) * ManaCrystalNodeBlock.MANA_PER_CHARGE;
                    double lost = LooseMana.get(t.getLevel()).accounted() - loose;
                    double spent = drawn - lost - rig.relay.heldMana();
                    LogUtils.getLogger().info("FIVE_DEVICES device={} casts={} price={}+{} drawn={} spent={} loose={} held={} heat={}/{}/{} outcome={}",
                            name, casts, price, quote.upkeep(), drawn, spent, lost, rig.relay.heldMana(),
                            rig.heat(CORE.west()), rig.heat(CORE), rig.heat(CORE.east()), seen);
                    effect.accept(rig);
                    t.assertTrue(casts > 0 && rig.relay.acceptedActivations() == casts, "every pulse settled: " + seen);
                    // Work that a pump had no use for is loose mana again.
                    t.assertTrue(spent + lost > casts * price - STEP && spent < casts * (price + quote.upkeep()) + STEP, "the crystal paid " + spent + " for " + casts + " at " + price + " + " + quote.upkeep());
                    t.assertValueEqual(ManaData.available(rig.owner), purse, "the offline owner paid nothing");
                    rig.close();
                    t.succeed();
                }));
            }));
        });
    }

    static MagicCircle circle(String... steps) {
        var sigils = new ArrayList<PlacedSigil>();
        for (var step : steps) {
            var parts = step.split(" ");
            sigils.add(new PlacedSigil(new CircleCoordinate(0, sigils.size()), "VM_" + parts[0],
                    List.of(CircleValue.number(Integer.parseInt(parts[1])))));
        }
        sigils.add(new PlacedSigil(new CircleCoordinate(0, sigils.size()), "EXECUTE"));
        return new MagicCircle(1, "device", "Device", 1, 8, sigils);
    }

    /** A connected survival player beside the rig. */
    static ServerPlayer join(GameTestHelper t) {
        var world = t.getLevel();
        var profile = new GameProfile(UUID.randomUUID(), "five" + Integer.toHexString(t.hashCode() & 0xFFFF));
        var cookie = CommonListenerCookie.createInitial(profile, false);
        var player = new ServerPlayer(world.getServer(), world, profile, cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        world.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        player.setNoGravity(true);
        var start = Vec3.atBottomCenterOf(t.absolutePos(new BlockPos(1, 3, 1)));
        player.moveTo(start.x, start.y, start.z, -45, 0);
        player.setData(PlayerAttachmentContent.NATURAL_ELEMENT, "FIRE");
        ManaData.setForTesting(player, 5000, 5000);
        return player;
    }

    static int heat(GameTestHelper t, BlockPos local) {
        var world = t.getLevel();
        var at = t.absolutePos(local);
        return ThermalStorage.get(world).read(at, world.getBlockState(at), world.getGameTime()).heat();
    }

    private static final class Rig {
        private final GameTestHelper t;
        private final ServerPlayer owner;
        private final AutomationRelayBlockEntity relay;

        private Rig(GameTestHelper t) {
            this.t = t;
            t.setBlock(CORE.below(), Blocks.OBSIDIAN);
            for (var plate : List.of(CORE.west(), CORE, CORE.east())) t.setBlock(plate, Blocks.COPPER_BLOCK);
            t.setBlock(NODE, ProgressionContent.manaCrystalNode());
            t.setBlock(RELAY, AutomationContent.automationRelay());
            relay = t.getBlockEntity(RELAY);
            t.assertValueEqual(charge(), 8, "a full crystal");
            owner = join(t);
        }

        private int charge() { return t.getBlockState(NODE).getValue(ManaCrystalNodeBlock.CHARGE); }

        private int heat(BlockPos local) { return FiveDevicesGameTests.heat(t, local); }

        private void leave() {
            var list = t.getLevel().getServer().getPlayerList();
            if (list.getPlayer(owner.getUUID()) == owner) list.remove(owner);
        }

        private void guard(Runnable step) {
            try {
                step.run();
            } catch (RuntimeException | AssertionError failure) {
                close();
                throw failure;
            }
        }

        private void close() {
            leave();
            t.setBlock(POWER, Blocks.AIR);
        }
    }
}
