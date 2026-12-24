package vectorregnum.neoforge;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.Element;
import vectorregnum.core.circle.CirclePersistence;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.neoforge.FreshSurvivalFieldworkGameTests.Fieldwork;
import vectorregnum.neoforge.multiplayer.ClaimLedger;
import vectorregnum.neoforge.multiplayer.ClaimSavedData;
import vectorregnum.neoforge.multiplayer.MultiplayerLifecycleService;
import vectorregnum.neoforge.multiplayer.PlayerDataMigration;
import vectorregnum.neoforge.progression.ManaAffinity;

/** Two isolated GameTest servers share only the trial ID and the saved world. */
@EventBusSubscriber(modid = VectorRegnumMod.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
@PrefixGameTestTemplate(false)
public final class MultiplayerRestartGameTests {
    private static final String NS = "vector_regnum_multiplayer_restart_trial";

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        if (NS.equals(System.getProperty("neoforge.enabledGameTestNamespaces")))
            event.register(MultiplayerRestartGameTests.class);
    }

    @GameTest(templateNamespace = NS, template = "empty", timeoutTicks = 80)
    public static void migrateTwoProfilesAndClaim(GameTestHelper test) throws IOException {
        var id = UUID.fromString(System.getenv("VR_MULTIPLAYER_ID"));
        var visitor = UUID.nameUUIDFromBytes(("visitor/" + id).getBytes(StandardCharsets.UTF_8));
        var dir = test.getLevel().getServer().getWorldPath(LevelResource.PLAYER_DATA_DIR);
        var a = dir.resolve(id + ".dat");
        var b = dir.resolve(visitor + ".dat");
        switch (System.getenv("VR_MULTIPLAYER_PHASE")) {
            case "write" -> {
                test.assertTrue(Files.notExists(a) && Files.notExists(b), "fresh disposable profiles");
                var site = test.absolutePos(new BlockPos(3, 2, 3));
                try (var owner = new Fieldwork(test, id); var guest = new Fieldwork(test, visitor)) {
                    owner.seedLegacy(1, "FIRE", "FROST", 137.25, 12);
                    guest.seedLegacy(2, "FROST", "WATER", 61.5, 16);
                    var feet = Vec3.atBottomCenterOf(site);
                    owner.player.moveTo(feet.x, feet.y, feet.z, 0, 0);
                    owner.expect(1, "security claim private");
                }
                checkDisk(test, a, 1, true);
                checkDisk(test, b, 2, false);
                test.getLevel().getDataStorage().save();
                VectorRegnumMod.LOGGER.info("MULTIPLAYER_WRITTEN id={}", id);
            }
            case "read" -> {
                var draftA = checkDisk(test, a, 1, true);
                var draftB = checkDisk(test, b, 2, false);
                var data = ClaimSavedData.get(test.getLevel());
                var ledger = data.ledger();
                var claims = ledger.claims().stream().filter(c -> c.owner().equals(id)).toList();
                test.assertValueEqual(claims.size(), 1, "exactly one restored owner claim");
                var key = claims.getFirst().key();
                test.assertTrue(claims.getFirst().access() == ClaimLedger.Access.OWNER_ONLY,
                        "claim kept its stored form");
                try (var guest = new Fieldwork(test, visitor); var owner = new Fieldwork(test, id)) {
                    guest.checkMigrated(Element.ICE, ManaAffinity.WATER, 61.5, draftB);
                    owner.checkMigrated(Element.FIRE, ManaAffinity.ICE, 137.25, draftA);
                    test.assertValueEqual(MultiplayerLifecycleService.key(test.getLevel(), owner.player.blockPosition()),
                            key, "owner returned to the claimed chunk");
                    test.assertFalse(ledger.release(key, visitor, false).accepted(), "visitor cannot release claim");
                    owner.expect(1, "security release");
                    test.assertTrue(data.ledger().at(key).isEmpty(), "owner released only the trial claim");
                }
                test.assertValueEqual(checkDisk(test, a, PlayerDataMigration.CURRENT_SCHEMA, true),
                        draftA, "complete owner draft survives migration");
                test.assertValueEqual(checkDisk(test, b, PlayerDataMigration.CURRENT_SCHEMA, false),
                        draftB, "complete visitor draft survives migration");
                VectorRegnumMod.LOGGER.info("MULTIPLAYER_RESTORED id={}", id);
            }
            default -> throw new IllegalArgumentException("Expected write or read");
        }
        test.succeed();
    }

    private static String checkDisk(GameTestHelper test, Path file, int schema, boolean owner) throws IOException {
        var tags = NbtIo.readCompressed(file, NbtAccounter.create(1_048_576))
                .getCompound(AttachmentHolder.ATTACHMENTS_NBT_KEY);
        test.assertValueEqual(tags.getInt("vector_regnum:player_data_schema"), schema, "on-disk schema");
        int heat = owner ? 12 : 16;
        String ice = schema == PlayerDataMigration.CURRENT_SCHEMA ? "ICE" : "FROST";
        test.assertValueEqual(tags.getString("vector_regnum:natural_element"), owner ? "FIRE" : ice,
                "saved natural element");
        test.assertValueEqual(tags.getString("vector_regnum:mana_affinity"), owner ? ice : "WATER",
                "saved channel");
        test.assertValueEqual(tags.getDouble("vector_regnum:mana"), owner ? 137.25 : 61.5, "saved mana");
        test.assertValueEqual(tags.getDouble("vector_regnum:mana_capacity"), schema == PlayerDataMigration.CURRENT_SCHEMA ? 600.0 : 200.0, "saved capacity");
        var draft = tags.getString("vector_regnum:authored_circle");
        var circle = CirclePersistence.decode(draft);
        test.assertValueEqual(circle.id(), "shared-name", "same circle name");
        var sigil = circle.sigils().getFirst();
        test.assertValueEqual(sigil.type(), "VM_HEAT", "heat design");
        test.assertValueEqual(((CircleValue.NumberValue) sigil.parameters().getFirst()).value().intValueExact(),
                heat, "player-specific heat setting");
        return draft;
    }
}
