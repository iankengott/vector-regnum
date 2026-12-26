package vectorregnum.neoforge;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import vectorregnum.neoforge.automation.RelayOperator;
import vectorregnum.neoforge.progression.ManaAffinity;
import vectorregnum.neoforge.progression.ManaCrystalNodeBlock;
import vectorregnum.neoforge.progression.ManaDrawRules;
import vectorregnum.neoforge.progression.ManaDeviceAccess;
import vectorregnum.neoforge.multiplayer.PlayerDataMigration;
import vectorregnum.core.Element;
import vectorregnum.core.ElementalAffinityMatrix;
import vectorregnum.core.NaturalElementSelector;

/** Server-authoritative, persistent mana. It intentionally has no regeneration. */
public final class ManaData {
    public static final double STARTING_MANA = 0.0;
    public static final double STARTING_CAPACITY = 0.0;
    /** Only a damaged save holds more than this. What a body can really keep follows from {@link vectorregnum.core.physics.HeldMana}. */
    public static final double MAX_CAPACITY = 1.0e9;

    private ManaData() {
    }

    public static void initialize() {
        // Registration is owned by PlayerAttachmentContent and the mod bus.
    }

    public static double available(ServerPlayer player) {
        double value = player.getData(PlayerAttachmentContent.MANA);
        double capacity = capacity(player);
        if (!Double.isFinite(value) || value < 0.0 || value > capacity) {
            value = Math.clamp(Double.isFinite(value) ? value : 0.0, 0.0, capacity);
            player.setData(PlayerAttachmentContent.MANA, value);
        }
        return value;
    }

    public static double capacity(ServerPlayer player) {
        double value = player.getData(PlayerAttachmentContent.MANA_CAPACITY);
        if (!Double.isFinite(value) || value < 0.0 || value > MAX_CAPACITY) {
            value = Math.clamp(Double.isFinite(value) ? value : 0.0, 0.0, MAX_CAPACITY);
            player.setData(PlayerAttachmentContent.MANA_CAPACITY, value);
        }
        return value;
    }

    public static boolean tryCreditExact(ServerPlayer player, double amount) {
        if (!Double.isFinite(amount) || amount < 0.0) {
            throw new IllegalArgumentException("Mana credit must be finite and non-negative");
        }
        double current = available(player);
        double capacity = capacity(player);
        double heldForRefund = CastingResourceService.reservedMana(player.getUUID())
                + CastingResourceService.reservedRitualMana(player);
        if (current + amount + heldForRefund > capacity + 1.0e-9) {
            return false;
        }
        player.setData(PlayerAttachmentContent.MANA, Math.min(capacity, current + amount));
        return true;
    }

    /** Free capacity after every pending refund has its place. */
    static double room(ServerPlayer player) {
        return Math.max(0, capacity(player) - available(player) - CastingResourceService.reservedMana(player.getUUID())
                - CastingResourceService.reservedRitualMana(player));
    }

    /**
     * Gives back mana a cast was holding. What no longer fits, because the player was refilled or lost
     * capacity meanwhile, spills where they stand. Returns the spilled part.
     */
    static double refund(ServerPlayer player, double amount) {
        if (tryCreditExact(player, amount)) return 0;
        double fits = Math.min(amount, room(player));
        player.setData(PlayerAttachmentContent.MANA, available(player) + fits);
        LooseMana.get(player.serverLevel()).spill(player.position(), amount - fits);
        // Less than one mana spills too, but is not worth a line in the chat.
        if (amount - fits >= 1) player.sendSystemMessage(Component.translatable("message.vector_regnum.refund_spilled",
                LooseMana.amount(amount - fits)).withStyle(ChatFormatting.YELLOW), false);
        return amount - fits;
    }

    public static boolean growCapacity(ServerPlayer player, double amount) {
        if (!Double.isFinite(amount) || amount <= 0.0) {
            throw new IllegalArgumentException("Capacity growth must be finite and positive");
        }
        double current = capacity(player);
        if (current >= MAX_CAPACITY) {
            return false;
        }
        player.setData(PlayerAttachmentContent.MANA_CAPACITY, Math.min(MAX_CAPACITY, current + amount));
        return true;
    }

    /** Room from an iron shard. The body remembers it, and holds mana less quietly for it. */
    public static boolean growIron(ServerPlayer player, double amount) {
        double before = capacity(player);
        if (!growCapacity(player, amount)) return false;
        player.setData(PlayerAttachmentContent.IRON_CAPACITY, ironCapacity(player) + capacity(player) - before);
        return true;
    }

    /** Room that iron gave. Reading it stores nothing on a player who never used iron. */
    public static double ironCapacity(ServerPlayer player) {
        double value = player.getExistingData(PlayerAttachmentContent.IRON_CAPACITY).orElse(0.0);
        return value > 0 ? Math.min(value, MAX_CAPACITY) : 0;
    }

    /** See {@link vectorregnum.core.physics.HeldMana#quality}. */
    public static double quality(ServerPlayer player) {
        return vectorregnum.core.physics.HeldMana.quality(capacity(player), ironCapacity(player));
    }

    public static ManaAffinity channelAffinity(ServerPlayer player) {
        String value = player.getData(PlayerAttachmentContent.MANA_AFFINITY);
        ManaAffinity parsed = ManaAffinity.fromId(value).orElse(null);
        if (parsed == null) {
            player.setData(PlayerAttachmentContent.MANA_AFFINITY, ManaAffinity.ARCANE.name());
            return ManaAffinity.ARCANE;
        }
        if (!parsed.name().equals(value)) {
            player.setData(PlayerAttachmentContent.MANA_AFFINITY, parsed.name());
        }
        return parsed;
    }

    public static void setChannelAffinity(ServerPlayer player, ManaAffinity affinity) {
        player.setData(PlayerAttachmentContent.MANA_AFFINITY, affinity.name());
    }

    /** Applies the permanent natural-to-spell affinity cost adjustment. */
    public static double adjustedCost(ServerPlayer player, double base, Element spellElement) {
        Element spell = spellElement == null ? Element.ARCANE : spellElement;
        return ElementalAffinityMatrix.canonical().adjustedCost(
                base, naturalElement(player), spell);
    }

    public static double adjustedUpkeep(ServerPlayer player, double base, Element spellElement) {
        Element spell = spellElement == null ? Element.ARCANE : spellElement;
        return ElementalAffinityMatrix.canonical().upkeepCost(base, naturalElement(player), spell);
    }

    /**
     * What part of a price comes back to a caster whose nature does not match the spell.
     *
     * @param price adjusted price at once, with the delivered energy still in it
     */
    static vectorregnum.core.casting.Reflected reflected(ServerPlayer player, double price, double delivered, double upkeep, Element spellElement) {
        return vectorregnum.core.casting.Reflected.of(price, delivered, ElementalAffinityMatrix.canonical().efficiency(
                naturalElement(player), spellElement == null ? Element.ARCANE : spellElement), upkeep > 0);
    }

    /** Affinity-derived instability units: 1.0 for the same element, up to 4.0 at the 0.25 floor. */
    public static double instability(ServerPlayer player, Element spellElement) {
        Element spell = spellElement == null ? Element.ARCANE : spellElement;
        return 1.0 / ElementalAffinityMatrix.canonical().stabilityEfficiency(
                naturalElement(player), spell);
    }

    /** Scales a genuine fault's channel lock using the same deterministic stability band. */
    public static long stabilityLockTicks(ServerPlayer player, long baseTicks, Element spellElement) {
        if (baseTicks < 0L) throw new IllegalArgumentException("Lock duration cannot be negative");
        Element spell = spellElement == null ? Element.ARCANE : spellElement;
        double efficiency = ElementalAffinityMatrix.canonical().stabilityEfficiency(
                naturalElement(player), spell);
        return (long) Math.ceil(baseTicks / efficiency);
    }

    /** Applies the bounded final instability value already shown in the priority-22 quote. */
    public static long stabilityLockTicks(long baseTicks, double quotedInstability) {
        if (baseTicks < 0L || !Double.isFinite(quotedInstability) || quotedInstability < 0.0) {
            throw new IllegalArgumentException("Invalid quoted stability lock input");
        }
        return (long) Math.ceil(baseTicks * quotedInstability);
    }

    /** Compatibility aliases for the pre-priority-21 channel API. */
    @Deprecated(forRemoval = false)
    public static ManaAffinity affinity(ServerPlayer player) {
        return channelAffinity(player);
    }

    @Deprecated(forRemoval = false)
    public static void setAffinity(ServerPlayer player, ManaAffinity affinity) {
        setChannelAffinity(player, affinity);
    }

    /** Returns the one permanent natural element, repairing legacy/corrupt state once. */
    public static Element naturalElement(ServerPlayer player) {
        String stored = player.getData(PlayerAttachmentContent.NATURAL_ELEMENT);
        Element parsed = Element.fromId(stored).filter(Element::isNatural).orElse(null);
        if (parsed != null) return parsed;
        Element selected = NaturalElementSelector.select(player.getUUID());
        player.setData(PlayerAttachmentContent.NATURAL_ELEMENT,
                selected.id().toUpperCase(java.util.Locale.ROOT));
        return selected;
    }

    /** Only for whoever runs the server. Nothing in play changes it. */
    static void setNaturalElement(ServerPlayer player, Element element) {
        if (!element.isNatural()) throw new IllegalArgumentException("Nobody is born with " + element.id());
        player.setData(PlayerAttachmentContent.NATURAL_ELEMENT, element.id().toUpperCase(java.util.Locale.ROOT));
    }

    public static void recordAttunedSource(ServerPlayer player, BlockPos source) {
        player.setData(PlayerAttachmentContent.ATTUNED_SOURCE, source.asLong());
        player.setData(PlayerAttachmentContent.ATTUNED_DIMENSION,
                player.serverLevel().dimension().location().toString());
    }

    public static BlockPos attunedSource(ServerPlayer player) {
        long encoded = player.getData(PlayerAttachmentContent.ATTUNED_SOURCE);
        return encoded == Long.MIN_VALUE ? null : BlockPos.of(encoded);
    }

    public static String attunedDimension(ServerPlayer player) {
        return player.getData(PlayerAttachmentContent.ATTUNED_DIMENSION);
    }

    /** Pulls finite charges from the loaded, same-dimension attuned node when needed. */
    public static boolean ensureAvailable(ServerPlayer player, double required) {
        if (!Double.isFinite(required) || required < 0.0) {
            throw new IllegalArgumentException("Required mana must be finite and non-negative");
        }
        if (player instanceof RelayOperator operator) return operator.fund(required);
        double current = available(player);
        if (current + 1.0e-9 >= required) return true;
        double capacity = capacity(player);
        if (capacity + 1.0e-9 < required) return false;
        var linked = ManaDeviceAccess.linkedSource(player);
        if (linked.isEmpty()) return false;
        var world = player.serverLevel();
        BlockPos source = linked.get().position();
        BlockState state = linked.get().state();
        int charges = state.getValue(ManaCrystalNodeBlock.CHARGE);
        if (charges <= 0) return false;
        double distance = player.position().distanceTo(Vec3.atCenterOf(source));
        int offered = ManaDrawRules.offeredMana(ManaCrystalNodeBlock.MANA_PER_CHARGE,
                distance, state.getValue(ManaCrystalNodeBlock.AFFINITY), channelAffinity(player));
        if (offered <= 0) return false;
        // Validate durable refund accounting before mutating the source block. The
        // subsequent credit runs on the same authoritative tick thread.
        CastingResourceService.reservedRitualMana(player);
        int chargesNeeded = (int) Math.ceil((required - current - 1.0e-9) / offered);
        if (chargesNeeded <= 0 || chargesNeeded > charges) return false;
        double accepted = Math.min((double) offered * chargesNeeded, capacity - current);
        if (current + accepted + 1.0e-9 < required) return false;

        BlockState depleted = state.setValue(ManaCrystalNodeBlock.CHARGE, charges - chargesNeeded);
        if (!world.setBlock(source, depleted, Block.UPDATE_ALL)) return false;
        if (!tryCreditExact(player, accepted)) {
            world.setBlock(source, state, Block.UPDATE_ALL);
            return false;
        }
        LooseMana.loseDraw(world, source, player.position(), (double) ManaCrystalNodeBlock.MANA_PER_CHARGE * chargesNeeded,
                ManaDrawRules.compatibility(state.getValue(ManaCrystalNodeBlock.AFFINITY), channelAffinity(player)),
                distance, (double) offered * chargesNeeded, accepted);
        return true;
    }

    public static void setForTesting(ServerPlayer player, double capacity, double mana) {
        if (!Double.isFinite(capacity) || !Double.isFinite(mana)
                || capacity < 0.0 || capacity > MAX_CAPACITY || mana < 0.0 || mana > capacity) {
            throw new IllegalArgumentException("Invalid test mana state");
        }
        player.setData(PlayerAttachmentContent.MANA_CAPACITY, capacity);
        player.setData(PlayerAttachmentContent.MANA, mana);
        player.setData(PlayerAttachmentContent.CHANNEL_LOCK_UNTIL, 0L);
    }

    public static boolean trySpend(ServerPlayer player, double cost) {
        if (!Double.isFinite(cost) || cost < 0.0) {
            throw new IllegalArgumentException("Mana cost must be finite and non-negative");
        }
        double current = available(player);
        if (current + 1.0e-9 < cost) {
            return false;
        }
        player.setData(PlayerAttachmentContent.MANA, Math.max(0.0, current - cost));
        return true;
    }

    public static void drain(ServerPlayer player) {
        player.setData(PlayerAttachmentContent.MANA, 0.0);
    }

    public static void refill(ServerPlayer player) {
        double devCapacity = Math.max(500.0, capacity(player));
        setForTesting(player, devCapacity, devCapacity);
    }

    public static boolean isChannelLocked(ServerPlayer player) {
        return player.serverLevel().getGameTime()
                < player.getData(PlayerAttachmentContent.CHANNEL_LOCK_UNTIL);
    }

    public static long remainingLockTicks(ServerPlayer player) {
        return Math.max(0L,
                player.getData(PlayerAttachmentContent.CHANNEL_LOCK_UNTIL)
                        - player.serverLevel().getGameTime());
    }

    public static void lockChannel(ServerPlayer player, long ticks) {
        if (ticks < 0L) {
            throw new IllegalArgumentException("Lock duration cannot be negative");
        }
        long target = player.serverLevel().getGameTime() + ticks;
        long current = player.getData(PlayerAttachmentContent.CHANNEL_LOCK_UNTIL);
        player.setData(PlayerAttachmentContent.CHANNEL_LOCK_UNTIL, Math.max(current, target));
    }

    /** Repairs legacy/corrupt fields and clears death-only transient channel state. */
    public static void migrateAndSanitize(ServerPlayer player, boolean deathCopy, int schema) {
        PlayerDataMigration.Snapshot migrated = PlayerDataMigration.migrate(
                new PlayerDataMigration.Snapshot(schema,
                        player.getData(PlayerAttachmentContent.MANA),
                        player.getData(PlayerAttachmentContent.MANA_CAPACITY),
                        player.getData(PlayerAttachmentContent.MANA_AFFINITY),
                        player.getData(PlayerAttachmentContent.NATURAL_ELEMENT),
                        player.getData(PlayerAttachmentContent.ATTUNED_SOURCE),
                        player.getData(PlayerAttachmentContent.ATTUNED_DIMENSION),
                        player.getData(PlayerAttachmentContent.CHANNEL_LOCK_UNTIL)),
                deathCopy, MAX_CAPACITY, player.getUUID());
        player.setData(PlayerAttachmentContent.MANA_CAPACITY, migrated.capacity());
        player.setData(PlayerAttachmentContent.MANA, migrated.mana());
        player.setData(PlayerAttachmentContent.MANA_AFFINITY, migrated.affinity());
        player.setData(PlayerAttachmentContent.NATURAL_ELEMENT, migrated.naturalElement());
        player.setData(PlayerAttachmentContent.ATTUNED_SOURCE, migrated.sourcePosition());
        player.setData(PlayerAttachmentContent.ATTUNED_DIMENSION, migrated.sourceDimension());
        player.setData(PlayerAttachmentContent.CHANNEL_LOCK_UNTIL, migrated.channelLockUntil());
    }
}
