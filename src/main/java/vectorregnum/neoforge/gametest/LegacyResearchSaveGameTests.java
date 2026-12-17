package vectorregnum.neoforge.gametest;

import com.mojang.authlib.GameProfile;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CirclePersistence;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.core.circle.SpellArtifact;
import vectorregnum.neoforge.CircleAuthoringService;
import vectorregnum.neoforge.PlayerAttachmentContent;
import vectorregnum.neoforge.progression.ProgressionData;

@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class LegacyResearchSaveGameTests {
    private static final String RESEARCH = "vector_regnum:progression_unlocks";

    @GameTest(template = "empty")
    public void staleResearchIdsDoNotBreakPlayerSaveOrBorrowedBook(GameTestHelper test) throws IOException {
        var uuid = UUID.randomUUID();
        var original = player(test, uuid);
        var draft = design("legacy-draft", 24);
        var book = SpellArtifact.book("borrowed-optics-notes", design("borrowed-heat", 40));
        original.setData(PlayerAttachmentContent.MANA, 278.0);
        original.setData(PlayerAttachmentContent.MANA_CAPACITY, 513.0);
        original.setData(PlayerAttachmentContent.MANA_AFFINITY, "ICE");
        original.setData(PlayerAttachmentContent.NATURAL_ELEMENT, "water");
        original.setData(PlayerAttachmentContent.AUTHORED_CIRCLE, CirclePersistence.encode(draft));
        original.getInventory().setItem(0, CircleAuthoringService.createArtifactStack(book));
        var persisted = new CompoundTag();
        persisted.putInt("vector_regnum.field_practice", 3);
        original.getPersistentData().put(Player.PERSISTED_NBT_TAG, persisted);

        // Use the actual pre-retirement NeoForge attachment tag and list shape.
        // One save can contain canonical IDs and a stale ID from another revision.
        var old = original.saveWithoutId(new CompoundTag());
        var attachments = old.getCompound(AttachmentHolder.ATTACHMENTS_NBT_KEY);
        var flags = new ListTag();
        flags.add(StringTag.valueOf("crystal_harvest"));
        flags.add(StringTag.valueOf("removed_revision_school"));
        flags.add(StringTag.valueOf("automation_weaving"));
        attachments.put(RESEARCH, flags);
        old.put(AttachmentHolder.ATTACHMENTS_NBT_KEY, attachments);

        var restored = player(test, uuid);
        restored.load(compressed(old));
        var expected = List.of("automation_weaving", "crystal_harvest");
        test.assertValueEqual(expected, ProgressionData.get(restored).ids(),
                "only known obsolete flags are retained");
        test.assertValueEqual(278.0, restored.getData(PlayerAttachmentContent.MANA), "mana");
        test.assertValueEqual(513.0, restored.getData(PlayerAttachmentContent.MANA_CAPACITY), "capacity");
        test.assertValueEqual("ICE", restored.getData(PlayerAttachmentContent.MANA_AFFINITY), "channel affinity");
        test.assertValueEqual("water", restored.getData(PlayerAttachmentContent.NATURAL_ELEMENT), "natural identity");
        test.assertValueEqual(CirclePersistence.encode(draft), restored.getData(PlayerAttachmentContent.AUTHORED_CIRCLE),
                "authored draft");
        test.assertValueEqual(Optional.of(book), CircleAuthoringService.readArtifact(restored.getInventory().getItem(0)),
                "borrowed spellbook item and checksummed design");
        test.assertValueEqual(3, restored.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG)
                .getInt("vector_regnum.field_practice"), "unrelated persisted player data");

        var nextSave = compressed(restored.saveWithoutId(new CompoundTag()));
        var nextFlags = nextSave.getCompound(AttachmentHolder.ATTACHMENTS_NBT_KEY).getList(RESEARCH, Tag.TAG_STRING);
        test.assertValueEqual(expected, nextFlags.stream().map(Tag::getAsString).toList(),
                "next save writes the recognized identifiers in canonical form");
        var nextLoad = player(test, uuid);
        nextLoad.load(nextSave);
        test.assertValueEqual(expected, ProgressionData.get(nextLoad).ids(), "second load is stable");
        test.assertValueEqual(Optional.of(book), CircleAuthoringService.readArtifact(nextLoad.getInventory().getItem(0)),
                "second load still retains the borrowed spellbook");
        test.succeed();
    }

    private static CompoundTag compressed(CompoundTag data) throws IOException {
        var bytes = new ByteArrayOutputStream();
        NbtIo.writeCompressed(data, bytes);
        return NbtIo.readCompressed(new ByteArrayInputStream(bytes.toByteArray()), NbtAccounter.create(1_048_576));
    }

    private static ServerPlayer player(GameTestHelper test, UUID uuid) {
        var level = test.getLevel();
        return new ServerPlayer(level.getServer(), level, new GameProfile(uuid, "vr-legacy-restore"),
                ClientInformation.createDefault());
    }

    private static MagicCircle design(String id, int amount) {
        return new MagicCircle(1, id, "Old heat study", 1, 8, List.of(
                new PlacedSigil(new CircleCoordinate(0, 0), "VM_HEAT",
                        List.of(new CircleValue.NumberValue(Integer.toString(amount)))),
                new PlacedSigil(new CircleCoordinate(0, 1), "EXECUTE")));
    }
}
