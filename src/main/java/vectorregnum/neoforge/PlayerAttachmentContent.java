package vectorregnum.neoforge;

import com.mojang.serialization.Codec;
import java.util.EnumSet;
import java.util.List;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import vectorregnum.neoforge.progression.ProgressionState;
import vectorregnum.neoforge.progression.ProgressionUnlock;

/**
 * The persistent per-player state owned by Vector-Regnum.
 *
 * <p>NeoForge attachments are registered objects, rather than Fabric's
 * class-initialization registry entries.  Keeping every player value in one
 * registry makes the registration boundary explicit and lets Entity's
 * built-in attachment serializer handle player NBT and respawn copies.</p>
 */
public final class PlayerAttachmentContent {
    public static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, VectorRegnumMod.MOD_ID);

    public static final DeferredHolder<AttachmentType<?>, AttachmentType<Double>> MANA =
            ATTACHMENTS.register("mana", () -> AttachmentType.<Double>builder(() -> ManaData.STARTING_MANA)
                    .serialize(Codec.DOUBLE)
                    .copyOnDeath()
                    .build());

    public static final DeferredHolder<AttachmentType<?>, AttachmentType<Double>> MANA_CAPACITY =
            ATTACHMENTS.register("mana_capacity", () -> AttachmentType.<Double>builder(() -> ManaData.STARTING_CAPACITY)
                    .serialize(Codec.DOUBLE)
                    .copyOnDeath()
                    .build());

    /** How much of the capacity came from iron shards. */
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<Double>> IRON_CAPACITY =
            ATTACHMENTS.register("iron_capacity", () -> AttachmentType.<Double>builder(() -> 0.0)
                    .serialize(Codec.DOUBLE)
                    .copyOnDeath()
                    .build());

    public static final DeferredHolder<AttachmentType<?>, AttachmentType<String>> MANA_AFFINITY =
            ATTACHMENTS.register("mana_affinity", () -> AttachmentType.<String>builder(
                            () -> vectorregnum.neoforge.progression.ManaAffinity.ARCANE.name())
                    .serialize(Codec.STRING)
                    .copyOnDeath()
                    .build());

    /** How the player casts and what they wear for it. Synced, because others see it. */
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<vectorregnum.neoforge.channel.Channel>> CHANNEL =
            ATTACHMENTS.register("channel", () -> AttachmentType.<vectorregnum.neoforge.channel.Channel>builder(() -> vectorregnum.neoforge.channel.Channel.NONE)
                    .serialize(vectorregnum.neoforge.channel.Channel.CODEC)
                    .sync((holder, to) -> to.connection.hasChannel(net.neoforged.neoforge.network.payload.SyncAttachmentsPayload.TYPE),
                            vectorregnum.neoforge.channel.Channel.STREAM_CODEC)
                    .copyOnDeath().build());

    /** What is left of the mana that paid for the barrier around a player. */
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<Double>> BARRIER =
            ATTACHMENTS.register("barrier", () -> AttachmentType.<Double>builder(() -> 0.0).serialize(Codec.DOUBLE).build());

    /** How hot plain ingots on the ground are, or those that a player picked up. */
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<HotMetal.Warmth>> INGOT_WARMTH =
            ATTACHMENTS.register("ingot_warmth", () -> AttachmentType.<HotMetal.Warmth>builder(() -> HotMetal.Warmth.NONE)
                    .serialize(HotMetal.Warmth.CODEC).build());

    /** The character's permanent natural element; an empty value is migrated once. */
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<String>> NATURAL_ELEMENT =
            ATTACHMENTS.register("natural_element", () -> AttachmentType.<String>builder(() -> "")
                    .serialize(Codec.STRING)
                    .copyOnDeath()
                    .build());

    public static final DeferredHolder<AttachmentType<?>, AttachmentType<Long>> ATTUNED_SOURCE =
            ATTACHMENTS.register("attuned_source", () -> AttachmentType.<Long>builder(() -> Long.MIN_VALUE)
                    .serialize(Codec.LONG)
                    .copyOnDeath()
                    .build());

    public static final DeferredHolder<AttachmentType<?>, AttachmentType<String>> ATTUNED_DIMENSION =
            ATTACHMENTS.register("attuned_dimension", () -> AttachmentType.<String>builder(() -> "")
                    .serialize(Codec.STRING)
                    .copyOnDeath()
                    .build());

    public static final DeferredHolder<AttachmentType<?>, AttachmentType<Long>> CHANNEL_LOCK_UNTIL =
            ATTACHMENTS.register("channel_lock_until", () -> AttachmentType.<Long>builder(() -> 0L)
                    .serialize(Codec.LONG)
                    .copyOnDeath()
                    .build());

    public static final DeferredHolder<AttachmentType<?>, AttachmentType<String>> AUTHORED_CIRCLE =
            ATTACHMENTS.register("authored_circle", () -> AttachmentType.<String>builder(
                            () -> vectorregnum.core.circle.CirclePersistence.encode(
                                    CircleAuthoringService.starterCircle()))
                    .serialize(Codec.STRING)
                    .copyOnDeath()
                    .build());

    /** Vanilla-backed reagent units removed from inventory and staged for the next accepted cast. */
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<String>> STAGED_REAGENTS =
            ATTACHMENTS.register("staged_reagents", () -> AttachmentType.<String>builder(() -> "")
                    .serialize(Codec.STRING)
                    .copyOnDeath()
                    .build());

    /** Mana and items held by unfinished casts. Death settles every cast, so this is never copied. */
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<HeldCasts>> HELD_CASTS =
            ATTACHMENTS.register("held_casts", () -> AttachmentType.<HeldCasts>builder(() -> HeldCasts.NONE)
                    .serialize(HeldCasts.CODEC, held -> !held.isEmpty())
                    .build());

    /** Checksummed, bounded cooperative-ritual reservations saved atomically with player mana. */
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<String>> RITUAL_ESCROWS =
            ATTACHMENTS.register("ritual_escrows", () -> AttachmentType.<String>builder(() -> "")
                    .serialize(Codec.STRING)
                    .copyOnDeath()
                    .build());

    public static final DeferredHolder<AttachmentType<?>, AttachmentType<Boolean>> RECEIVED_TUTORIAL_GUIDE =
            ATTACHMENTS.register("received_tutorial_guide", () -> AttachmentType.<Boolean>builder(() -> false)
                    .serialize(Codec.BOOL)
                    .copyOnDeath()
                    .build());

    public static final DeferredHolder<AttachmentType<?>, AttachmentType<Integer>> TUTORIAL_GUIDE_VERSION =
            ATTACHMENTS.register("tutorial_guide_version", () -> AttachmentType.<Integer>builder(() -> 0)
                    .serialize(Codec.INT)
                    .copyOnDeath()
                    .build());

    public static final DeferredHolder<AttachmentType<?>, AttachmentType<Integer>> PLAYER_DATA_SCHEMA =
            ATTACHMENTS.register("player_data_schema", () -> AttachmentType.<Integer>builder(() -> 0)
                    .serialize(Codec.INT)
                    .copyOnDeath()
                    .build());

    private static final Codec<ProgressionState> PROGRESSION_CODEC = Codec.STRING.listOf().xmap(
            PlayerAttachmentContent::readLegacyProgression,
            ProgressionState::ids);

    // Obsolete research IDs from another revision must not fail the player's save.
    // Keep decoding string-list format strict and retain every known legacy flag.
    private static ProgressionState readLegacyProgression(List<String> ids) {
        var known = EnumSet.noneOf(ProgressionUnlock.class);
        for (ProgressionUnlock unlock : ProgressionUnlock.values()) {
            if (ids.contains(unlock.id())) known.add(unlock);
        }
        return known.isEmpty() ? ProgressionState.EMPTY : new ProgressionState(known);
    }

    public static final DeferredHolder<AttachmentType<?>, AttachmentType<ProgressionState>> PROGRESSION_UNLOCKS =
            ATTACHMENTS.register("progression_unlocks", () -> AttachmentType.<ProgressionState>builder(
                            () -> ProgressionState.EMPTY)
                    .serialize(PROGRESSION_CODEC)
                    .copyOnDeath()
                    .build());

    private PlayerAttachmentContent() {
    }

    /** Registers all player attachments on the NeoForge mod event bus. */
    public static void register(IEventBus modBus) {
        ATTACHMENTS.register(modBus);
    }
}
