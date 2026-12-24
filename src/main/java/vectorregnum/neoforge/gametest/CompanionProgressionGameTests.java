package vectorregnum.neoforge.gametest;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.commands.CommandSource;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import vectorregnum.api.v1.VectorRegnumApiV1;
import vectorregnum.core.casting.CastCost;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.neoforge.CastingResourceService;
import vectorregnum.neoforge.CircleAuthoringService;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.VectorRegnumMod;

/**
 * Priority 34: the released Regnum Progression JAR against this build. Vector-Regnum has no
 * compile-time link to it, so the trial uses its command and the entry points its own screens use.
 */
@EventBusSubscriber(modid = VectorRegnumMod.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
@PrefixGameTestTemplate(false)
public final class CompanionProgressionGameTests {
    private static final String NS = "vector_regnum_companion_trial";
    private static final String MAGE = "dev.iank.regnumprogression.ability.mage.MageSignatureAbility";
    private static final String SUMMONER = "dev.iank.regnumprogression.ability.summoner.SummonerManaHelper";

    private static final int OUT = 256;

    private CompanionProgressionGameTests() {}

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        if (NS.equals(System.getProperty("neoforge.enabledGameTestNamespaces")))
            event.register(CompanionProgressionGameTests.class);
    }

    @GameTest(templateNamespace = NS, template = "empty", timeoutTicks = 400)
    public static void aMageLearnsFromAPaidSpellAndCastsItCheaper(GameTestHelper t) {
        t.assertTrue(ModList.get().isLoaded("regnum_progression"), "the companion JAR is loaded");
        t.assertTrue(VectorRegnumApiV1.registry().castModifierProviderCount() == 1
                && VectorRegnumApiV1.registry().storyListenerCount() == 1, "the companion linked to API v1");
        var player = join(t);
        t.setBlock(new BlockPos(6, 3, 6), Blocks.SNOW_BLOCK);

        var plain = quote(player, "Lamp Beam");
        run(t, player, "setclass", "mage");
        close(t, 1, quote(player, "Lamp Beam").mana() / plain.mana(), "a new mage pays full mana");
        double heat = quote(player, "Warm Stone", "VM_HEAT").mana();
        run(t, player, "setclass", "mage scribe ember_throne");
        close(t, discounted(.95, heat), quote(player, "Warm Stone", "VM_HEAT").mana() / heat, "a faith favours its own element");
        close(t, 1, quote(player, "Lamp Beam").mana() / plain.mana(), "and no other");
        run(t, player, "setclass", "mage evoker");
        var evoker = quote(player, "Lamp Beam");
        close(t, .85, evoker.instability() / plain.instability(), "an evoker is steadier");
        run(t, player, "setclass", "mage");
        close(t, ManaData.capacity(player), capacity(player), "a summoner reads real mana capacity");

        quote(player, "Lamp Beam");
        double before = ManaData.available(player);
        t.assertTrue(CircleAuthoringService.cast(player), "first cast admitted");
        // A sequence runs on after a failed step and reports only the last one, so stop it here.
        var learned = new boolean[1];
        t.startSequence().thenWaitUntil(() -> settled(t, player)).thenExecute(() -> {
            double paid = before - ManaData.available(player);
            var info = run(t, player, "info", "");
            // 25 for the spell and 15 for the tutorial advancement a first paid circle earns.
            t.assertTrue(info.contains("XP: 40/"), "one paid success teaches a mage: " + info);
            prepareLast(player);
            info = run(t, player, "info", "");
            t.assertTrue(info.contains("Prepared Spells: vector_regnum:lamp_beam"), "the cast spell can be prepared: " + info);

            close(t, 1, quote(player, "Other Beam").mana() / plain.mana(), "another spell stays at full mana");
            // The first cast warmed the hands, and hot hands are slow.
            vectorregnum.neoforge.BodyHeat.rest(player);
            var prepared = quote(player, "Lamp Beam");
            close(t, discounted(.85, plain.mana()), prepared.mana() / plain.mana(), "the prepared spell needs less mana");
            close(t, .85, prepared.instability() / plain.instability(), "the prepared spell is steadier");
            t.assertTrue(prepared.castingTime() < plain.castingTime(), "the prepared spell starts sooner");
            LogUtils.getLogger().info("COMPANION_PROGRESSION plain={} prepared={} first_paid={}", plain, prepared, paid);
            ManaData.setForTesting(player, 5000, 5000);
            t.assertTrue(CircleAuthoringService.cast(player), "second cast admitted");
            learned[0] = true;
        }).thenWaitUntil(() -> {
            if (learned[0]) settled(t, player);
        }).thenExecute(() -> {
            if (!learned[0]) return;
            secondCast(t, player, plain);
        }).thenSucceed();
    }

    private static void secondCast(GameTestHelper t, ServerPlayer player, CastCost plain) {
        double paid = 5000 - ManaData.available(player);
        close(t, discounted(.85, plain.mana()), paid / plain.mana(), "the discount is really paid");
        var info = run(t, player, "info", "");
        t.assertTrue(info.contains("XP: 65/"), "each paid success counts once: " + info);
        LogUtils.getLogger().info("COMPANION_PROGRESSION_OK second_paid={}", paid);
        t.getLevel().getServer().getPlayerList().remove(player);
    }

    private static void settled(GameTestHelper t, ServerPlayer player) {
        t.assertTrue(CastingResourceService.activeCount(player.getUUID()) == 0, "cast still running");
    }

    private static CastCost quote(ServerPlayer player, String name) { return quote(player, name, "VM_BEAM"); }

    private static CastCost quote(ServerPlayer player, String name, String sigil) {
        var sigils = List.of(
                new PlacedSigil(new CircleCoordinate(0, 0), sigil, List.of(CircleValue.number(OUT))),
                new PlacedSigil(new CircleCoordinate(0, 1), "EXECUTE"));
        CircleAuthoringService.session(player).replaceDraft(new MagicCircle(1, "page", name, 1, 8, sigils));
        return CircleAuthoringService.quote(player, CastingMethod.BARE).orElseThrow().finalCost();
    }

    /** The share of a price that is left. A companion makes the working cheaper, never the heat or light that comes out. */
    private static double discounted(double factor, double price) { return (OUT + factor * (price - OUT)) / price; }

    private static void close(GameTestHelper t, double wanted, double got, String what) {
        t.assertTrue(Math.abs(wanted - got) <= Math.max(1, Math.abs(wanted)) * .002, what + ": " + got + ", wanted " + wanted);
    }

    /** Runs one operator command and returns everything it said. */
    private static String run(GameTestHelper t, ServerPlayer player, String verb, String rest) {
        var said = new ArrayList<String>();
        var server = t.getLevel().getServer();
        var source = server.createCommandSourceStack().withSource(new CommandSource() {
            @Override public void sendSystemMessage(Component message) { said.add(message.getString()); }
            @Override public boolean acceptsSuccess() { return true; }
            @Override public boolean acceptsFailure() { return true; }
            @Override public boolean shouldInformAdmins() { return false; }
        });
        server.getCommands().performPrefixedCommand(source,
                ("progression " + verb + " " + player.getScoreboardName() + " " + rest).trim());
        var answer = String.join("\n", said);
        t.assertTrue(answer.contains(player.getScoreboardName()), "the companion carried out " + verb + ": " + answer);
        return answer;
    }

    /** What the companion's own "prepare last spell" button sends. */
    private static void prepareLast(ServerPlayer player) {
        try {
            Class.forName(MAGE).getMethod("handleManagePrepared", ServerPlayer.class, String.class, String.class)
                    .invoke(null, player, "prepare_last", "");
        } catch (ReflectiveOperationException changed) {
            throw new IllegalStateException("the companion no longer prepares spells this way", changed);
        }
    }

    private static double capacity(ServerPlayer player) {
        try {
            var read = Class.forName(SUMMONER).getDeclaredMethod("readManaCapacity", ServerPlayer.class);
            read.setAccessible(true);
            return ((java.util.OptionalDouble) read.invoke(null, player)).orElse(-1);
        } catch (ReflectiveOperationException changed) {
            throw new IllegalStateException("the companion no longer reads capacity this way", changed);
        }
    }

    private static ServerPlayer join(GameTestHelper t) {
        var world = t.getLevel();
        var profile = new GameProfile(UUID.randomUUID(), "companion" + Integer.toHexString(t.hashCode() & 0xFFFF));
        var cookie = CommonListenerCookie.createInitial(profile, false);
        var player = new ServerPlayer(world.getServer(), world, profile, cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        // Unlike this mod's own payloads, the companion's are required on the client.
        NetworkRegistry.configureMockConnection(connection);
        world.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        player.setNoGravity(true);
        var start = Vec3.atBottomCenterOf(t.absolutePos(new BlockPos(1, 3, 1)));
        player.moveTo(start.x, start.y, start.z, -45, 0);
        ManaData.setForTesting(player, 5000, 5000);
        return player;
    }
}
