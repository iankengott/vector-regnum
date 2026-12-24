package vectorregnum.neoforge;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.item.Items;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;
import vectorregnum.neoforge.presentation.ServerTraces;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import vectorregnum.neoforge.progression.ProgressionSync;
import vectorregnum.neoforge.multiplayer.SpellDisruptionService;

/** Common game-bus integration that preserves the Fabric alpha's item behavior. */
public final class VectorRegnumGameplayEvents {
    private VectorRegnumGameplayEvents() {
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            ProgressionSync.send(player);
        }
    }

    @SubscribeEvent
    public static void onProbe(PlayerInteractEvent.RightClickBlock event) {
        var player = event.getEntity();
        if (!player.isShiftKeyDown() || !event.getItemStack().is(Items.AMETHYST_SHARD)
                || event.getFace() == null || player.isSpectator()) return;
        if (player instanceof ServerPlayer server) {
            var world = server.serverLevel();
            var pos = event.getPos();
            if (!world.hasChunkAt(pos) || !server.canInteractWithBlock(pos, 0)
                    || server.getCooldowns().isOnCooldown(event.getItemStack().getItem())) return;
            var state = world.getBlockState(pos);
            if (!SpellSecurityPolicy.canModifyBlock(server, pos, state)) return;
            var value = ThermalStorage.get(world).read(pos, state, world.getGameTime());
            var normal = Vec3.atLowerCornerOf(event.getFace().getNormal());
            var point = Vec3.atCenterOf(pos).add(normal.scale(.525));
            ServerTraces.thermalDial(world, point, event.getFace(), value.heat());
            server.getCooldowns().addCooldown(event.getItemStack().getItem(), 8);
        }
        event.setCancellationResult(InteractionResult.sidedSuccess(event.getLevel().isClientSide()));
        event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        ItemStack stack = event.getItemStack();
        if (stack.is(Items.AMETHYST_SHARD) && event.getEntity().isShiftKeyDown()
                && !event.getEntity().isSpectator()) {
            if (event.getEntity() instanceof ServerPlayer player && !player.getCooldowns().isOnCooldown(stack.getItem())) {
                var world = player.serverLevel();
                var eye = player.getEyePosition();
                var pos = BlockPos.containing(eye);
                var state = world.getBlockState(pos);
                if (ManaGlowBlock.empty(state) && SpellSecurityPolicy.canModifyBlock(player, pos, state)) {
                    var air = ThermalStorage.get(world).read(pos, state, world.getGameTime());
                    var point = eye.add(player.getViewVector(1).scale(1.4));
                    var face = player.getNearestViewDirection().getOpposite();
                    ServerTraces.thermalDial(world, point, face, air.heat());
                    player.getCooldowns().addCooldown(stack.getItem(), 8);
                }
            }
            finish(event, InteractionResult.sidedSuccess(event.getLevel().isClientSide));
            return;
        }
        if (stack.is(VectorRegnumContent.SIGIL_TOME.get())) {
            if (event.getEntity().getCooldowns().isOnCooldown(stack.getItem())) {
                finish(event, InteractionResult.FAIL);
                return;
            }
            if (!event.getLevel().isClientSide && event.getEntity() instanceof ServerPlayer player) {
                CastService.cast(player, SpellPresets.FIREBOLT, true);
                player.getCooldowns().addCooldown(stack.getItem(), 20);
            }
            finish(event, InteractionResult.sidedSuccess(event.getLevel().isClientSide));
            return;
        }

        InteractionResultHolder<ItemStack> artifact = CircleAuthoringService.useHandheldArtifact(
                event.getEntity(), event.getLevel(), event.getHand());
        if (artifact.getResult() != InteractionResult.PASS) {
            finish(event, artifact.getResult());
        }
    }

    /** Enchanted crouch attacks provide the narrow built-in disruption proof. */
    @SubscribeEvent
    public static void onAttack(AttackEntityEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer attacker)
                || !(event.getTarget() instanceof ServerPlayer target)
                || attacker.level().isClientSide()) return;
        SpellDisruptionService.tryDisrupt(attacker, target,
                attacker.getMainHandItem(), 0);
    }

    private static void finish(PlayerInteractEvent.RightClickItem event, InteractionResult result) {
        event.setCancellationResult(result);
        event.setCanceled(true);
    }
}
