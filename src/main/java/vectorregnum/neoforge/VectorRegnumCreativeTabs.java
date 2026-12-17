package vectorregnum.neoforge;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;
import vectorregnum.neoforge.automation.AutomationContent;
import vectorregnum.neoforge.progression.ProgressionContent;

/** Collects usable Regnum items without changing their existing vanilla tab placements. */
public final class VectorRegnumCreativeTabs {
    private static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, VectorRegnumMod.MOD_ID);

    static {
        TABS.register("magic", () -> CreativeModeTab.builder()
                .title(Component.translatable("itemGroup.vector_regnum.magic"))
                .icon(() -> new ItemStack(SpellMediaContent.spellBook()))
                .displayItems((parameters, output) -> {
                    // Books and casting media.
                    output.accept(new ItemStack(VectorRegnumContent.SIGIL_TOME.get()));
                    output.accept(new ItemStack(SpellMediaContent.spellBook()));
                    output.accept(new ItemStack(SpellMediaContent.spellScroll()));
                    output.accept(new ItemStack(SpellMediaContent.carvedTabletItem()));
                    output.accept(new ItemStack(SpellMediaContent.engravedSpellCircleItem()));

                    // Field instruments.
                    output.accept(new ItemStack(VectorRegnumContent.MANA_METER.get()));
                    output.accept(new ItemStack(VectorRegnumContent.RESONANCE_LENS.get()));
                    output.accept(new ItemStack(VectorRegnumContent.MANA_GOGGLES.get()));
                    output.accept(new ItemStack(VectorRegnumContent.THAUMOMETER.get()));
                    output.accept(new ItemStack(VectorRegnumContent.RECORDING_CRYSTAL.get()));
                    output.accept(new ItemStack(VectorRegnumContent.ELEMENTAL_PRISM.get()));

                    // Sources, conduits, reservoirs, and the relay.
                    output.accept(new ItemStack(ProgressionContent.manaCrystalShard()));
                    output.accept(new ItemStack(ProgressionContent.manaCrystalNodeItem()));
                    output.accept(new ItemStack(ProgressionContent.rawCrystalConduitItem()));
                    output.accept(new ItemStack(ProgressionContent.runedConduitItem()));
                    output.accept(new ItemStack(ProgressionContent.resonantConduitItem()));
                    output.accept(new ItemStack(ProgressionContent.crystalVialItem()));
                    output.accept(new ItemStack(ProgressionContent.runedManaCellItem()));
                    output.accept(new ItemStack(ProgressionContent.resonantVaultItem()));
                    output.accept(new ItemStack(AutomationContent.automationRelayItem()));
                })
                .build());
    }

    private VectorRegnumCreativeTabs() {
    }

    static void register(IEventBus modBus) {
        TABS.register(modBus);
    }
}
