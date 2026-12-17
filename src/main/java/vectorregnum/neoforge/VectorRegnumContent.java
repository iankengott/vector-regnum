package vectorregnum.neoforge;

import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/** The small set of standalone Vector-Regnum items. */
public final class VectorRegnumContent {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(VectorRegnumMod.MOD_ID);

    public static final DeferredItem<Item> SIGIL_TOME = ITEMS.register("sigil_tome",
            () -> new Item(new Item.Properties().stacksTo(1).rarity(net.minecraft.world.item.Rarity.RARE)));

    public static final DeferredItem<ManaMeterItem> MANA_METER = ITEMS.register("mana_meter",
            () -> new ManaMeterItem(new Item.Properties().stacksTo(1)));

    public static final DeferredItem<ResonanceLensItem> RESONANCE_LENS = ITEMS.register("resonance_lens",
            () -> new ResonanceLensItem(new Item.Properties().stacksTo(1)));

    public static final DeferredItem<ManaGogglesItem> MANA_GOGGLES = ITEMS.register("mana_goggles",
            () -> new ManaGogglesItem(new Item.Properties().stacksTo(1)));

    public static final DeferredItem<ThaumometerItem> THAUMOMETER = ITEMS.register("thaumometer",
            () -> new ThaumometerItem(new Item.Properties().stacksTo(1)));

    public static final DeferredItem<RecordingCrystalItem> RECORDING_CRYSTAL = ITEMS.register("recording_crystal",
            () -> new RecordingCrystalItem(new Item.Properties().stacksTo(1)));

    public static final DeferredItem<ElementalPrismItem> ELEMENTAL_PRISM = ITEMS.register("elemental_prism",
            () -> new ElementalPrismItem(new Item.Properties().stacksTo(1)));

    private VectorRegnumContent() {
    }

    /** Registers this content and its creative-tab contribution on the mod bus. */
    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
        modBus.addListener(VectorRegnumContent::addCreativeTabItems);
    }

    private static void addCreativeTabItems(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey().equals(CreativeModeTabs.TOOLS_AND_UTILITIES)) {
            event.accept(SIGIL_TOME);
            event.accept(MANA_METER);
            event.accept(RESONANCE_LENS);
            event.accept(MANA_GOGGLES);
            event.accept(THAUMOMETER);
            event.accept(RECORDING_CRYSTAL);
            event.accept(ELEMENTAL_PRISM);
        }
    }
}
