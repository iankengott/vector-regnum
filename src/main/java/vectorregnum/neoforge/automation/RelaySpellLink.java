package vectorregnum.neoforge.automation;

import java.util.Optional;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.capabilities.Capabilities;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.SpellArtifact;
import vectorregnum.core.vm2.Program;
import vectorregnum.core.vm2.RuntimeValue;
import vectorregnum.core.physics.Energy;
import vectorregnum.core.semantic.SemanticInstruction;
import vectorregnum.core.semantic.SemanticOpcode;
import vectorregnum.core.semantic.SemanticSchema;
import vectorregnum.neoforge.CircleAuthoringService;
import vectorregnum.neoforge.SpellTabletBlockEntity;

/**
 * Points a relay at one particular spell without copying it. The spell is read when the relay
 * fires, so taking the book away stops the next activation.
 */
record RelaySpellLink(Kind kind, BlockPos pos, String artifactId, String name) {
    /** Where the spell is kept: on the owner, in a container, or carved into a placed tablet. */
    enum Kind { CARRIED, STORED, PLACED }

    /** Largest container a relay will search. */
    private static final int MAX_SLOTS = 256;

    record Found(MagicCircle circle, String problem) {
        static Found missing(String problem) { return new Found(null, problem); }
    }

    static RelaySpellLink carried(SpellArtifact spell) {
        return new RelaySpellLink(Kind.CARRIED, BlockPos.ZERO, spell.id(), spell.circle().name());
    }

    /** The first ready spellbook in a container, or the carving at that position. */
    static Optional<RelaySpellLink> at(ServerLevel world, BlockPos pos) {
        var carving = carving(world, pos);
        if (carving.isPresent()) return carving.map(spell ->
                new RelaySpellLink(Kind.PLACED, pos.immutable(), spell.id(), spell.circle().name()));
        return contents(world, pos).map(CircleAuthoringService::readReadyBook).flatMap(Optional::stream).findFirst()
                .map(spell -> new RelaySpellLink(Kind.STORED, pos.immutable(), spell.id(), spell.circle().name()));
    }

    Found resolve(ServerLevel world, ServerPlayer owner) {
        Optional<SpellArtifact> spell;
        if (kind == Kind.CARRIED) {
            if (owner == null) return Found.missing("linked spell is carried by its offline owner");
            var bag = owner.getInventory();
            spell = match(IntStream.range(0, bag.getContainerSize()).mapToObj(bag::getItem));
            if (spell.isEmpty()) return Found.missing("owner is not carrying the linked spell");
        } else {
            if (!world.hasChunkAt(pos)) return Found.missing("linked spell is in an unloaded area");
            spell = kind == Kind.PLACED ? carving(world, pos).filter(found -> found.id().equals(artifactId))
                    : match(contents(world, pos));
            if (spell.isEmpty()) return Found.missing("linked spell is no longer at " + pos.toShortString());
        }
        return new Found(spell.get().circle(), "");
    }

    private Optional<SpellArtifact> match(Stream<ItemStack> stacks) {
        return stacks.map(CircleAuthoringService::readReadyBook).flatMap(Optional::stream)
                .filter(found -> found.id().equals(artifactId)).findFirst();
    }

    private static Optional<SpellArtifact> carving(ServerLevel world, BlockPos pos) {
        return world.getBlockEntity(pos) instanceof SpellTabletBlockEntity tablet ? tablet.placedSpell() : Optional.empty();
    }

    private static Stream<ItemStack> contents(ServerLevel world, BlockPos pos) {
        var items = world.getCapability(Capabilities.ItemHandler.BLOCK, pos, null);
        return items == null ? Stream.empty()
                : IntStream.range(0, Math.min(MAX_SLOTS, items.getSlots())).mapToObj(items::getStackInSlot);
    }

    /** True when a spell acts on its caster's own body, which only a present player has. */
    static boolean needsCaster(Program program, String casterId) {
        var steps = program.instructions().stream().map(i -> i.semantic()).filter(java.util.Objects::nonNull).toList();
        if (program.instructions().stream().anyMatch(i -> i.literal() instanceof RuntimeValue.EntityValue entity
                && entity.id().equals(casterId)) || steps.stream().anyMatch(RelaySpellLink::movesOrWardsCaster)) return true;
        var energy = steps.stream().filter(step -> step.opcode() == SemanticOpcode.ENERGY).map(Energy.Step::read).toList();
        boolean otherBody = energy.stream().anyMatch(step -> step.op() == Energy.Op.BODY && step.amount() != 1);
        return energy.stream().anyMatch(step -> step.op() == Energy.Op.LIFT || step.op().motion() && !otherBody);
    }

    private static boolean movesOrWardsCaster(SemanticInstruction step) {
        return switch (step.opcode()) {
            case TELEPORT_CASTER, SHAPE_BARRIER, APPLY_FEATHERFALL, FORCE_ATTENTION -> true;
            case APPLY_IMPULSE -> step.operands().keySet().stream()
                    .anyMatch(key -> SemanticSchema.text(step.operands(), key).equals("caster"));
            default -> false;
        };
    }

    CompoundTag save() {
        var tag = new CompoundTag();
        tag.putString("kind", kind.name());
        tag.putLong("pos", pos.asLong());
        tag.putString("artifact", artifactId);
        tag.putString("name", name);
        return tag;
    }

    static RelaySpellLink load(CompoundTag tag) {
        try {
            var link = new RelaySpellLink(Kind.valueOf(tag.getString("kind")), BlockPos.of(tag.getLong("pos")),
                    tag.getString("artifact"), tag.getString("name"));
            return link.artifactId.isBlank() ? null : link;
        } catch (IllegalArgumentException unreadable) {
            return null;
        }
    }
}
