package vectorregnum.neoforge.wardrobe;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.Equipable;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import vectorregnum.neoforge.VectorRegnumMod;

/**
 * Wizard clothes and the staffs that go with them. The clothes change how a player looks and nothing else. The
 * staffs are plain wood, which lets mana through about as well as flesh does. That is enough for a staff caster
 * to start with, until they have made a {@link vectorregnum.neoforge.progression.AlloyTool} of metal.
 */
public final class WardrobeContent {
    public static final List<String> SETS = List.of("starfall", "rootbound", "emberglass");
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(VectorRegnumMod.MOD_ID);
    private static final DeferredRegister<ArmorMaterial> MATERIALS = DeferredRegister.create(Registries.ARMOR_MATERIAL, VectorRegnumMod.MOD_ID);
    /** In the order of the creative tab. */
    private static final Map<String, DeferredItem<Item>> ALL = new LinkedHashMap<>();

    static {
        for (var set : SETS) {
            Holder<ArmorMaterial> cloth = MATERIALS.register(set, () -> new ArmorMaterial(Map.of(), 0, SoundEvents.ARMOR_EQUIP_LEATHER,
                    () -> Ingredient.EMPTY, List.of(new ArmorMaterial.Layer(ResourceLocation.fromNamespaceAndPath(VectorRegnumMod.MOD_ID, set))), 0, 0));
            item(set + "_hat", Hat::new);
            item(set + "_robe", properties -> new Cloth(cloth, ArmorItem.Type.CHESTPLATE, properties));
            item(set + "_skirts", properties -> new Cloth(cloth, ArmorItem.Type.LEGGINGS, properties));
            item(set + "_boots", properties -> new Cloth(cloth, ArmorItem.Type.BOOTS, properties));
            item(set + "_staff", Staff::new);
        }
    }

    private WardrobeContent() {}

    private static void item(String id, java.util.function.Function<Item.Properties, Item> make) {
        ALL.put(id, ITEMS.register(id, () -> make.apply(new Item.Properties().stacksTo(1))));
    }

    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
        MATERIALS.register(modBus);
    }

    public static Item get(String id) { return ALL.get(id).get(); }

    public static List<Item> all() { return ALL.values().stream().map(DeferredItem::get).toList(); }

    private static void looksOnly(List<Component> lines) {
        lines.add(Component.translatable("vector_regnum.wardrobe.looks_only").withStyle(ChatFormatting.GRAY));
    }

    /** Drawn as an item on the head, so it is no ArmorItem. */
    private static final class Hat extends Item implements Equipable {
        private Hat(Properties properties) { super(properties); }
        @Override public EquipmentSlot getEquipmentSlot() { return EquipmentSlot.HEAD; }
        @Override public Holder<net.minecraft.sounds.SoundEvent> getEquipSound() { return SoundEvents.ARMOR_EQUIP_LEATHER; }
        @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            return swapWithEquipmentSlot(this, level, player, hand);
        }
        @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flags) { looksOnly(lines); }
    }

    private static final class Cloth extends ArmorItem {
        private Cloth(Holder<ArmorMaterial> material, Type type, Properties properties) { super(material, type, properties); }
        @Override public ItemAttributeModifiers getDefaultAttributeModifiers() { return ItemAttributeModifiers.EMPTY; }
        @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flags) { looksOnly(lines); }
    }

    public static final class Staff extends Item {
        private Staff(Properties properties) { super(properties); }
        @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flags) {
            lines.add(Component.translatable("vector_regnum.wardrobe.staff").withStyle(ChatFormatting.GRAY));
        }
    }
}
