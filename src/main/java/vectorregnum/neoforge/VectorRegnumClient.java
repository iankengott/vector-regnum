package vectorregnum.neoforge;

import java.util.Set;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.WrittenBookContent;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import org.lwjgl.glfw.GLFW;
import vectorregnum.neoforge.progression.SmithContent;
import vectorregnum.neoforge.wardrobe.StaffPose;
import vectorregnum.neoforge.wardrobe.WardrobeContent;
import vectorregnum.neoforge.wardrobe.WizardRobeClient;
import vectorregnum.neoforge.editor.CircleEditorClientNetworking;
import vectorregnum.neoforge.guide.FieldManualClientApi;
import vectorregnum.neoforge.ponder.PonderTraceClientNetworking;
import vectorregnum.neoforge.progression.ProgressionSync;
import vectorregnum.neoforge.presentation.ClientAmbientManaSight;
import vectorregnum.neoforge.presentation.ClientFieldSight;
import vectorregnum.neoforge.presentation.ClientNaturalManaHearing;
import vectorregnum.neoforge.presentation.ClientPresentationRuntime;
import vectorregnum.neoforge.presentation.PresentationAccessibilityScreen;

/** Client-only presentation entrypoint; it never decides gameplay outcomes. */
public final class VectorRegnumClient {
    private static final Runnable OPEN_MANUAL = FieldManualClientApi.minecraftOpener(
            Set::of,
            () -> PonderTraceClientNetworking.requestLatest("manual"));

    private static KeyMapping ponderKey;
    private static KeyMapping editorKey;
    private static KeyMapping presentationQualityKey;
    private static KeyMapping fieldSightKey;
    private static KeyMapping manaGogglesKey;
    private static KeyMapping castingKey;

    private VectorRegnumClient() {
    }

    /** Legacy companion entrypoint. Research no longer controls the manual. */
    public static void setClientUnlocks(Set<String> unlocks) {
        ProgressionSync.setClientUnlocks(unlocks);
    }

    public static Set<String> clientUnlocks() {
        return ProgressionSync.clientUnlocks();
    }

    /** Mod event bus handlers are discovered only on a physical client. */
    @EventBusSubscriber(modid = VectorRegnumMod.MOD_ID, value = Dist.CLIENT,
            bus = EventBusSubscriber.Bus.MOD)
    public static final class ModBusEvents {
        private ModBusEvents() {
        }

        @SubscribeEvent
        public static void itemColors(net.neoforged.neoforge.client.event.RegisterColorHandlersEvent.Item event) {
            event.register((stack, layer) -> layer == 1 ? vectorregnum.neoforge.progression.AlloyItem.glow(stack)
                            : vectorregnum.neoforge.progression.AlloyItem.color(stack),
                    vectorregnum.neoforge.progression.ProgressionContent.ALLOY_INGOT.get());
            event.register((stack, layer) -> layer == 0 ? vectorregnum.neoforge.progression.AlloyItem.color(stack) : -1,
                    SmithContent.alloyTools().toArray(net.minecraft.world.item.Item[]::new));
            event.register((stack, layer) -> layer == 0 ? vectorregnum.neoforge.progression.AlloyItem.color(stack) : -1,
                    SmithContent.CASTING_RING.get(), SmithContent.LINKED_RINGS.get());
        }

        @SubscribeEvent
        public static void robeShapes(net.neoforged.neoforge.client.event.EntityRenderersEvent.RegisterLayerDefinitions event) {
            WizardRobeClient.registerLayers(event);
        }

        @SubscribeEvent
        public static void robesReloaded(net.neoforged.neoforge.client.event.EntityRenderersEvent.AddLayers event) {
            WizardRobeClient.forgetModels(event);
            vectorregnum.neoforge.channel.WornConduitLayer.add(event);
        }

        @SubscribeEvent
        public static void wardrobe(net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent event) {
            for (var set : WardrobeContent.SETS) WizardRobeClient.registerItems(event, set, WardrobeContent.get(set + "_robe"),
                    WardrobeContent.get(set + "_skirts"), WardrobeContent.get(set + "_boots"));
            event.registerItem(new StaffPose(), WardrobeContent.all().stream().filter(WardrobeContent.Staff.class::isInstance).toArray(net.minecraft.world.item.Item[]::new));
            event.registerItem(new StaffPose(), SmithContent.ALLOY_STAFF.get());
        }

        @SubscribeEvent
        public static void clientSetup(FMLClientSetupEvent ignored) {
            vectorregnum.neoforge.progression.AlloyItem.reader = () -> {
                var player = net.minecraft.client.Minecraft.getInstance().player;
                return player == null ? null : player.getUUID();
            };
            CircleEditorClientNetworking.initialize();
            PonderTraceClientNetworking.initialize();
            ClientPresentationRuntime.initialize();
            ClientFieldSight.initialize();
            ClientAmbientManaSight.initialize();
            ClientNaturalManaHearing.setGogglesActive(ClientAmbientManaSight::hasActiveSample);
        }

        @SubscribeEvent
        public static void shaders(net.neoforged.neoforge.client.event.RegisterShadersEvent event) {
            ClientPresentationRuntime.registerShaders(event);
        }

        @SubscribeEvent
        public static void registerKeyMappings(RegisterKeyMappingsEvent event) {
            ponderKey = new KeyMapping("key.vector_regnum.ponder",
                    InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_K, "category.vector_regnum");
            editorKey = new KeyMapping("key.vector_regnum.circle_editor",
                    InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_V, "category.vector_regnum");
            presentationQualityKey = new KeyMapping("key.vector_regnum.presentation_quality",
                    InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_O, "category.vector_regnum");
            fieldSightKey = new KeyMapping("key.vector_regnum.field_sight",
                    InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_J, "category.vector_regnum");
            manaGogglesKey = new KeyMapping("key.vector_regnum.mana_goggles",
                    InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_G, "category.vector_regnum");
            event.register(ponderKey);
            event.register(editorKey);
            event.register(presentationQualityKey);
            event.register(fieldSightKey);
            event.register(manaGogglesKey);
            castingKey = new KeyMapping("key.vector_regnum.casting",
                    InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, "category.vector_regnum");
            event.register(castingKey);
        }

        @SubscribeEvent
        public static void registerReloadListeners(RegisterClientReloadListenersEvent event) {
            event.registerReloadListener((ResourceManagerReloadListener) ignored ->
                    ClientPresentationRuntime.onResourceReload());
        }
    }

    /** Game event handlers remain isolated from the common {@code @Mod} class. */
    @EventBusSubscriber(modid = VectorRegnumMod.MOD_ID, value = Dist.CLIENT,
            bus = EventBusSubscriber.Bus.GAME)
    public static final class GameBusEvents {
        private GameBusEvents() {
        }

        @SubscribeEvent
        public static void onClientTick(ClientTickEvent.Post ignored) {
            Minecraft client = Minecraft.getInstance();
            while (ponderKey != null && ponderKey.consumeClick()) {
                PonderTraceClientNetworking.requestLatest("keybind");
            }
            while (editorKey != null && editorKey.consumeClick()) {
                CircleEditorClientNetworking.open();
            }
            if (fieldSightKey != null && fieldSightKey.consumeClick()) {
                while (fieldSightKey.consumeClick()) { /* Combine multiple key presses in the same tick. */ }
                if (client.player != null && client.screen == null) {
                    ClientFieldSight.clear();
                    FieldSight.toggle();
                }
            }
            if (castingKey != null && castingKey.consumeClick()) vectorregnum.neoforge.channel.ChannelNetworking.show();
            if (manaGogglesKey != null && manaGogglesKey.consumeClick()) {
                while (manaGogglesKey.consumeClick()) { /* Coalesce into one server request. */ }
                var connection = client.getConnection();
                if (client.player != null && client.screen == null && client.player.isAlive()
                        && !client.player.isSpectator() && connection != null
                        && connection.hasChannel(ManaGogglesSight.ActionPayload.TYPE)
                        && client.player.getItemBySlot(EquipmentSlot.HEAD).is(VectorRegnumContent.MANA_GOGGLES.get())) {
                    var action = Screen.hasShiftDown() ? ManaGogglesSight.Action.CYCLE : ManaGogglesSight.Action.TOGGLE;
                    ClientAmbientManaSight.devFineWakeBeforeGogglesAction(connection, action);
                    PacketDistributor.sendToServer(new ManaGogglesSight.ActionPayload(action));
                }
            }
            while (presentationQualityKey != null && presentationQualityKey.consumeClick()) {
                client.setScreen(new PresentationAccessibilityScreen());
            }
        }

        @SubscribeEvent
        public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
            // This event is also fired for the logical server in an integrated
            // client. The manual is a client presentation and must not cancel
            // the server's authoritative item interaction.
            if (!event.getLevel().isClientSide || !isFieldManual(event.getItemStack())) {
                return;
            }
            OPEN_MANUAL.run();
            event.setCancellationResult(InteractionResult.SUCCESS);
            event.setCanceled(true);
        }

        @SubscribeEvent
        public static void onScreenInit(ScreenEvent.Init.Post event) {
            Screen screen = event.getScreen();
            Minecraft client = Minecraft.getInstance();
            if (!(screen instanceof BookViewScreen) || client.player == null
                    || (!isFieldManual(client.player.getMainHandItem())
                            && !isFieldManual(client.player.getOffhandItem()))) {
                return;
            }

            // WrittenBookItem can still win the client screen race on some
            // launch paths. Re-check the active screen on the next client task
            // so ordinary vanilla books remain untouched.
            client.execute(() -> {
                if (client.screen == screen) {
                    OPEN_MANUAL.run();
                }
            });
        }
    }

    private static boolean isFieldManual(ItemStack stack) {
        if (!stack.is(Items.WRITTEN_BOOK)) {
            return false;
        }
        WrittenBookContent content = stack.get(DataComponents.WRITTEN_BOOK_CONTENT);
        return content != null
                && content.title().raw().startsWith(TutorialGuide.FIELD_MANUAL_TITLE_PREFIX);
    }
}
