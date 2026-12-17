package vectorregnum.neoforge;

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

/** Server-persisted payload for an engraving or permanent carved tablet. */
public final class SpellTabletBlockEntity extends BlockEntity {
    static final String PAYLOAD_KEY = "vector_regnum_artifact";
    private String payload = "";
    private Object loadedGeneration = new Object();

    public SpellTabletBlockEntity(BlockPos pos, BlockState state) {
        super(SpellMediaContent.tabletBlockEntity(), pos, state);
    }

    /** Authoritative permission for this exact placed block entity, including its current claim and reach. */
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

    public void activate(ServerPlayer player) {
        if (!mayActivate(player)) {
            if (player != null && player.connection != null && player.serverLevel().getServer().isSameThread()) {
                player.sendSystemMessage(Component.literal("You cannot activate this carving here")
                        .withStyle(ChatFormatting.RED), true);
            }
            return;
        }
        if (payload.isBlank()) {
            player.sendSystemMessage(Component.literal("This tablet has no carved spell")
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
                player.sendSystemMessage(Component.literal("Installed medium and carving do not match")
                        .withStyle(ChatFormatting.DARK_RED), true);
                return;
            }
            if (artifact.state() != SpellArtifact.State.INSTALLED) {
                String dimension = player.serverLevel().dimension().location().toString();
                SpellArtifact.Transition installation = artifact.install(new SpellArtifact.WorldAnchor(
                        dimension, worldPosition.getX(), worldPosition.getY(), worldPosition.getZ()));
                if (!installation.accepted()) {
                    player.sendSystemMessage(Component.literal(installation.message()).withStyle(ChatFormatting.RED), true);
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
                player.sendSystemMessage(Component.literal("Tablet anchor mismatch; activation refused")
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
            player.sendSystemMessage(Component.literal("The tablet's carving is corrupt")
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
            player.sendSystemMessage(Component.literal((updated.medium().permanentInstallation()
                            ? "Permanent circle" : "Engraving") + " activated • "
                            + updated.successfulActivations() + " successful casts")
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
    }

    @Override
    protected void saveAdditional(CompoundTag nbt, HolderLookup.Provider registries) {
        super.saveAdditional(nbt, registries);
        if (!payload.isBlank()) {
            nbt.putString(PAYLOAD_KEY, payload);
        }
    }
}
