package vectorregnum.neoforge;

import java.util.Optional;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.chat.Component;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.item.ItemStack;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.casting.ResourceEscrow;
import vectorregnum.core.circle.SpellArtifact;
import vectorregnum.core.circle.SpellArtifactPersistence;
import vectorregnum.core.circle.SpellMedium;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;

/** Server-persisted payload for an engraving or carved tablet. */
public final class SpellTabletBlockEntity extends BlockEntity {
    /** The circle carved here, or null when there is none to read. */
    vectorregnum.core.circle.MagicCircle inscription() {
        try {
            return payload.isBlank() ? null : SpellArtifactPersistence.decode(payload).circle();
        } catch (RuntimeException unreadable) {
            return null;
        }
    }

    static final String PAYLOAD_KEY = "vector_regnum_artifact";
    private String payload = "";
    private Object loadedGeneration = new Object();
    private static final String CARVED_KEY = "carved", BROKEN_KEY = "carved_broken";
    /** Radius at which the circle was cut into the ground around here, or 0. */
    private int carved;
    /** Where its grooves are gone. */
    private final java.util.Set<BlockPos> broken = new java.util.LinkedHashSet<>();
    private GreatCarvings.Shape shape;
    private final long pageId = vectorregnum.neoforge.presentation.ServerTraces.nextInstanceId();

    int carvedSize() { return carved; }
    long pageId() { return pageId; }
    java.util.Set<BlockPos> broken() { return broken; }

    GreatCarvings.Shape shape() {
        if (carved == 0) return null;
        if (shape == null) {
            var circle = inscription();
            if (circle != null) shape = GreatCarvings.Shape.of(worldPosition, carved, circle);
        }
        return shape;
    }

    void carve(int size) {
        carved = size;
        shape = null;
        broken.clear();
        setChanged();
    }

    void broke(BlockPos groove) { if (broken.add(groove.immutable())) setChanged(); }

    @Override public void onLoad() {
        super.onLoad();
        if (getLevel() instanceof ServerLevel) GreatCarvings.loaded(this);
    }

    @Override public void setRemoved() {
        super.setRemoved();
        GreatCarvings.unloaded(this);
    }

    public SpellTabletBlockEntity(BlockPos pos, BlockState state) {
        super(SpellMediaContent.tabletBlockEntity(), pos, state);
    }

    /** Authoritative permission for this exact placed block entity, including reach and world permission. */
    public boolean mayActivate(ServerPlayer player) {
        return maySustainFor(player) && player.canInteractWithBlock(worldPosition, 0);
    }

    private boolean maySustainFor(ServerPlayer player) {
        if (player == null || !(getLevel() instanceof ServerLevel world)
                || !world.getServer().isSameThread() || player.serverLevel() != world
                || !player.isAlive() || player.isRemoved() || player.isSpectator() || player.hasDisconnected()
                || world.getServer().getPlayerList().getPlayer(player.getUUID()) != player
                || !world.getWorldBorder().isWithinBounds(worldPosition)) return false;
        var state = currentTabletState(world);
        return state != null && SpellSecurityPolicy.canModifyBlock(player, worldPosition, state);
    }

    /** Process-local authority for the exact physical carving of a settled field. */
    static final class LiveInstallation {
        private final SpellTabletBlockEntity source;
        private final Object generation;
        private final UUID payer;

        private LiveInstallation(SpellTabletBlockEntity source, UUID payer) {
            this.source = source;
            generation = source.loadedGeneration;
            this.payer = payer;
        }

        boolean mayContinue(ServerPlayer player) {
            return player != null && payer.equals(player.getUUID()) && generation == source.loadedGeneration
                    && source.maySustainFor(player);
        }
    }

    /** Validate installed payload geometry once, without repeatedly decoding it on the live tick. */
    static LiveInstallation captureInstalled(ServerPlayer player, BlockPos anchor) {
        var world = player.serverLevel();
        if (!world.getServer().isSameThread()) return null;
        var chunk = world.getChunkSource().getChunkNow(anchor.getX() >> 4, anchor.getZ() >> 4);
        if (chunk == null || !(chunk.getBlockEntity(anchor) instanceof SpellTabletBlockEntity source)
                || !source.mayActivate(player)) return null;
        try {
            var artifact = SpellArtifactPersistence.decode(source.payload);
            if (artifact.state() != SpellArtifact.State.INSTALLED) return null;
            BlockState state = chunk.getBlockState(anchor);
            boolean rightMedium = artifact.medium() == SpellMedium.TABLET && state.is(SpellMediaContent.carvedTablet())
                    || artifact.medium() == SpellMedium.ENGRAVING && state.is(SpellMediaContent.engravedSpellCircle());
            var address = new SpellArtifact.WorldAnchor(world.dimension().location().toString(),
                    anchor.getX(), anchor.getY(), anchor.getZ());
            return rightMedium && artifact.installedAt().filter(address::equals).isPresent()
                    ? new LiveInstallation(source, player.getUUID()) : null;
        } catch (IllegalArgumentException malformed) {
            return null;
        }
    }

    private BlockState currentTabletState(ServerLevel world) {
        var chunk = world.getChunkSource().getChunkNow(worldPosition.getX() >> 4, worldPosition.getZ() >> 4);
        if (chunk == null || isRemoved()) return null;
        var state = chunk.getBlockState(worldPosition);
        if ((!state.is(SpellMediaContent.carvedTablet()) && !state.is(SpellMediaContent.engravedSpellCircle()))
                || chunk.getBlockEntity(worldPosition) != this) return null;
        return state;
    }

    /** The readable spell carved here, whether or not it has been cast yet. */
    public Optional<SpellArtifact> placedSpell() {
        if (payload.isBlank()) return Optional.empty();
        try {
            var spell = SpellArtifactPersistence.decode(payload);
            boolean rightMedium = spell.medium() == SpellMedium.TABLET && getBlockState().is(SpellMediaContent.carvedTablet())
                    || spell.medium() == SpellMedium.ENGRAVING && getBlockState().is(SpellMediaContent.engravedSpellCircle());
            return rightMedium && spell.state() != SpellArtifact.State.DAMAGED ? Optional.of(spell) : Optional.empty();
        } catch (IllegalArgumentException malformed) {
            return Optional.empty();
        }
    }

    /** The item left by breaking this carving. Blank or unreadable tablets have no spell to keep. */
    ItemStack brokenDrop() {
        if (!payload.isBlank()) {
            try {
                var artifact = SpellArtifactPersistence.decode(payload);
                if (artifact.medium() == SpellMedium.TABLET) {
                    return CircleAuthoringService.createArtifactStack(artifact.damaged());
                }
            } catch (RuntimeException corrupt) {
                VectorRegnumMod.LOGGER.warn("Dropped a blank tablet for an unreadable carving at {}", worldPosition);
            }
        }
        return new ItemStack(SpellMediaContent.carvedTabletItem());
    }

    public void activate(ServerPlayer player) {
        if (!mayActivate(player)) {
            if (player != null && player.connection != null && player.serverLevel().getServer().isSameThread()) {
                player.sendSystemMessage(Component.translatable("message.vector_regnum.tablet.cannot_activate")
                        .withStyle(ChatFormatting.RED), true);
            }
            return;
        }
        if (payload.isBlank()) {
            player.sendSystemMessage(Component.translatable("message.vector_regnum.tablet.empty")
                    .withStyle(ChatFormatting.RED), true);
            return;
        }
        try {
            SpellArtifact artifact = SpellArtifactPersistence.decode(payload);
            boolean expectedBlock = artifact.medium() == vectorregnum.core.circle.SpellMedium.ENGRAVING
                    ? getBlockState().is(SpellMediaContent.engravedSpellCircle())
                    : artifact.medium() == vectorregnum.core.circle.SpellMedium.TABLET
                            && getBlockState().is(SpellMediaContent.carvedTablet());
            if (!expectedBlock) {
                player.sendSystemMessage(Component.translatable("message.vector_regnum.tablet.mismatch")
                        .withStyle(ChatFormatting.DARK_RED), true);
                return;
            }
            if (artifact.state() != SpellArtifact.State.INSTALLED) {
                String dimension = player.serverLevel().dimension().location().toString();
                SpellArtifact.Transition installation = artifact.install(new SpellArtifact.WorldAnchor(
                        dimension, worldPosition.getX(), worldPosition.getY(), worldPosition.getZ()));
                if (!installation.accepted()) {
                    player.sendSystemMessage(PlayerText.of(installation.message()).copy().withStyle(ChatFormatting.RED), true);
                    return;
                }
                artifact = installation.artifact();
                payload = SpellArtifactPersistence.encode(artifact);
                setChanged();
            }
            SpellArtifact.WorldAnchor anchor = artifact.installedAt().orElseThrow();
            String dimension = player.serverLevel().dimension().location().toString();
            if (!anchor.dimension().equals(dimension) || anchor.x() != worldPosition.getX()
                    || anchor.y() != worldPosition.getY() || anchor.z() != worldPosition.getZ()) {
                player.sendSystemMessage(Component.translatable("message.vector_regnum.tablet.anchor_mismatch")
                        .withStyle(ChatFormatting.DARK_RED), true);
                return;
            }
            Vec3 origin = Vec3.atCenterOf(worldPosition).add(0.0, 0.45, 0.0);
            CastingMethod method = artifact.medium().permanentInstallation()
                    ? CastingMethod.INSTALLED_CIRCLE : CastingMethod.ENGRAVING;
            SpellArtifact admitted = artifact;
            CircleAuthoringService.activateCircleAt(player, admitted.circle(), true, origin,
                    method, true, ItemStack.EMPTY,
                    outcome -> completeActivation(player, admitted, outcome));
        } catch (RuntimeException exception) {
            VectorRegnumMod.LOGGER.error("Rejected malformed carved tablet at {}", worldPosition, exception);
            player.sendSystemMessage(Component.translatable("message.vector_regnum.tablet.corrupt")
                    .withStyle(ChatFormatting.DARK_RED), true);
        }
    }

    private void completeActivation(ServerPlayer player, SpellArtifact admitted, ResourceEscrow.Outcome outcome) {
        if (outcome != ResourceEscrow.Outcome.SUCCESS || !(getLevel() instanceof ServerLevel world)
                || currentTabletState(world) == null) return;
        try {
            SpellArtifact current = SpellArtifactPersistence.decode(payload);
            if (!current.id().equals(admitted.id()) || current.medium() != admitted.medium()
                    || !current.circle().equals(admitted.circle()) || !current.installedAt().equals(admitted.installedAt())) return;
            var transition = current.recordSuccessfulActivation();
            if (!transition.accepted()) return;
            SpellArtifact updated = transition.artifact();
            payload = SpellArtifactPersistence.encode(updated);
            setChanged();
            player.sendSystemMessage(Component.translatable(updated.medium().permanentInstallation()
                            ? "message.vector_regnum.tablet.permanent_activated"
                            : "message.vector_regnum.tablet.engraving_activated", updated.successfulActivations())
                    .withStyle(ChatFormatting.GOLD), false);
        } catch (RuntimeException exception) {
            VectorRegnumMod.LOGGER.error("Could not persist completed installed cast at {}",
                    worldPosition, exception);
        }
    }

    @Override
    protected void loadAdditional(CompoundTag nbt, HolderLookup.Provider registries) {
        super.loadAdditional(nbt, registries);
        String next = nbt.getString(PAYLOAD_KEY);
        if (!next.equals(payload)) loadedGeneration = new Object();
        payload = next;
        shape = null;
        carved = Math.clamp(nbt.getInt(CARVED_KEY), 0, vectorregnum.core.casting.Carving.MOST);
        broken.clear();
        for (long at : nbt.getLongArray(BROKEN_KEY)) broken.add(BlockPos.of(at));
    }

    @Override
    protected void saveAdditional(CompoundTag nbt, HolderLookup.Provider registries) {
        super.saveAdditional(nbt, registries);
        if (!payload.isBlank()) {
            nbt.putString(PAYLOAD_KEY, payload);
        }
        if (carved > 0) {
            nbt.putInt(CARVED_KEY, carved);
            nbt.putLongArray(BROKEN_KEY, broken.stream().mapToLong(BlockPos::asLong).toArray());
        }
    }
}
