package vectorregnum.neoforge.progression;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapedRecipePattern;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AnvilUpdateEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import vectorregnum.neoforge.VectorRegnumMod;

/** What a smith makes from an alloy, and the hammer that carves runes. Attack numbers wait for Ian's review. */
public final class SmithContent {
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(VectorRegnumMod.MOD_ID);
    private static final DeferredRegister<RecipeSerializer<?>> SERIALIZERS = DeferredRegister.create(Registries.RECIPE_SERIALIZER, VectorRegnumMod.MOD_ID);

    public static final DeferredItem<AlloyTool> ALLOY_STAFF = tool("alloy_staff", AlloyTool.Head.STAFF);
    public static final DeferredItem<AlloyTool> SMITH_HAMMER = tool("smith_hammer", AlloyTool.Head.HAMMER);
    public static final DeferredItem<AlloyTool> GOLIATH_MAUL = tool("goliath_maul", AlloyTool.Head.MAUL);
    /** Made for fine work: ordinary iron and gold, light and quick, and a poor weapon. */
    public static final DeferredItem<Item> RUNECARVER_HAMMER = ITEMS.register("runecarver_hammer", () -> new Runecarver(new Item.Properties().durability(250)));

    /** What the four ways of casting use. The staffs are above and in the wardrobe. */
    public static final DeferredItem<vectorregnum.neoforge.channel.CastingRingItem> CASTING_RING =
            ITEMS.register("casting_ring", () -> new vectorregnum.neoforge.channel.CastingRingItem(new Item.Properties(), false));
    public static final DeferredItem<vectorregnum.neoforge.channel.CastingRingItem> LINKED_RINGS =
            ITEMS.register("linked_rings", () -> new vectorregnum.neoforge.channel.CastingRingItem(new Item.Properties(), true));
    public static final DeferredItem<vectorregnum.neoforge.channel.CastingGlovesItem> CASTING_GLOVES =
            ITEMS.register("casting_gloves", () -> new vectorregnum.neoforge.channel.CastingGlovesItem(new Item.Properties()));
    public static final DeferredItem<vectorregnum.neoforge.channel.CastingOrbItem> CASTING_ORB =
            ITEMS.register("casting_orb", () -> new vectorregnum.neoforge.channel.CastingOrbItem(new Item.Properties()));

    private static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<OnHandle>> ON_HANDLE =
            SERIALIZERS.register("alloy_on_handle", OnHandle.Serializer::new);

    private SmithContent() {}

    private static DeferredItem<AlloyTool> tool(String id, AlloyTool.Head head) {
        return ITEMS.register(id, () -> new AlloyTool(head, new Item.Properties()));
    }

    public static List<AlloyTool> alloyTools() { return List.of(ALLOY_STAFF.get(), SMITH_HAMMER.get(), GOLIATH_MAUL.get()); }

    static List<Item> hammers() { return List.of(SMITH_HAMMER.get(), GOLIATH_MAUL.get(), RUNECARVER_HAMMER.get()); }

    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
        SERIALIZERS.register(modBus);
        NeoForge.EVENT_BUS.addListener(SmithContent::keepApart);
    }

    /** An anvil would mend one head with another and lose the mana in the second. */
    private static void keepApart(AnvilUpdateEvent event) {
        if (event.getLeft().getItem() instanceof AlloyTool && event.getRight().getItem() instanceof AlloyTool) event.setCanceled(true);
    }

    private static final class Runecarver extends Item {
        /** A light tap, for finishing. The head is ordinary iron. */
        private static final double WORK = 2, SPEED = 1.6, HARDNESS = 2;
        private Runecarver(Properties properties) { super(properties.attributes(AlloyTool.strikes(4, SPEED))); }
        @Override public net.minecraft.world.InteractionResult onItemUseFirst(ItemStack stack, net.minecraft.world.item.context.UseOnContext context) {
            return HammerBlow.strike(context, WORK, SPEED, HARDNESS);
        }
        @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<net.minecraft.network.chat.Component> lines, net.minecraft.world.item.TooltipFlag flag) {
            lines.add(net.minecraft.network.chat.Component.translatable("tooltip.vector_regnum.hammer_use").withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
        }
        @Override public boolean isValidRepairItem(ItemStack stack, ItemStack with) { return with.is(Items.IRON_INGOT); }
        @Override public boolean hurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) { return true; }
        @Override public void postHurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
            stack.hurtAndBreak(1, attacker, EquipmentSlot.MAINHAND);
        }
    }

    /** A shaped recipe with one alloy in it. The very same lump goes on the handle, with its mana, grain and bond. */
    public static final class OnHandle extends ShapedRecipe {
        private final ShapedRecipePattern shape;
        private final ItemStack made;

        private OnHandle(ShapedRecipePattern shape, ItemStack made) {
            super("", CraftingBookCategory.EQUIPMENT, shape, made);
            this.shape = shape;
            this.made = made;
        }

        private static AlloyItem.Lump lump(CraftingInput input) {
            AlloyItem.Lump found = null;
            for (var stack : input.items()) {
                var lump = stack.is(ProgressionContent.ALLOY_INGOT.get()) ? AlloyItem.lump(stack) : null;
                if (lump != null && found != null) return null;
                if (lump != null) found = lump;
            }
            return found;
        }

        @Override
        public boolean matches(CraftingInput input, Level level) {
            var lump = super.matches(input, level) ? lump(input) : null;
            return lump != null && made.getItem() instanceof AlloyItem tool && tool.takes(lump);
        }

        @Override
        public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
            var stack = super.assemble(input, registries);
            stack.set(ProgressionContent.ALLOY, lump(input));
            return stack;
        }

        @Override public RecipeSerializer<?> getSerializer() { return ON_HANDLE.get(); }

        private static final class Serializer implements RecipeSerializer<OnHandle> {
            private static final MapCodec<OnHandle> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                    ShapedRecipePattern.MAP_CODEC.forGetter(r -> r.shape), ItemStack.STRICT_CODEC.fieldOf("result").forGetter(r -> r.made))
                    .apply(i, OnHandle::new));
            private static final StreamCodec<RegistryFriendlyByteBuf, OnHandle> STREAM_CODEC = StreamCodec.composite(
                    ShapedRecipePattern.STREAM_CODEC, r -> r.shape, ItemStack.STREAM_CODEC, r -> r.made, OnHandle::new);
            @Override public MapCodec<OnHandle> codec() { return CODEC; }
            @Override public StreamCodec<RegistryFriendlyByteBuf, OnHandle> streamCodec() { return STREAM_CODEC; }
        }
    }
}
