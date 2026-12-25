package vectorregnum.neoforge;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;
import vectorregnum.neoforge.automation.AutomationContent;
import vectorregnum.neoforge.progression.ProgressionContent;
import vectorregnum.neoforge.progression.SmithContent;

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
                    output.accept(new ItemStack(ProgressionContent.IRON_SHARD.get()));
                    output.accept(new ItemStack(ProgressionContent.MANA_THREAD.get()));
                    // An alloy is nothing without its metals, so this shows one: three to one, sorted.
                    var alloy = vectorregnum.neoforge.progression.AlloyItem.stack(
                            new vectorregnum.core.physics.Alloy(6, 2, 0, 0, 1, 0, vectorregnum.core.physics.Energy.AMBIENT), 0);
                    output.accept(alloy);
                    // The same lump on each handle.
                    for (var tool : SmithContent.alloyTools()) {
                        var stack = new ItemStack(tool);
                        stack.set(ProgressionContent.ALLOY, vectorregnum.neoforge.progression.AlloyItem.lump(alloy));
                        output.accept(stack);
                    }
                    output.accept(new ItemStack(SmithContent.RUNECARVER_HAMMER.get()));
                    // What casters of the other three kinds hold or wear.
                    output.accept(new ItemStack(SmithContent.CASTING_ORB.get()));
                    output.accept(new ItemStack(SmithContent.CASTING_GLOVES.get()));
                    var ring = new ItemStack(SmithContent.CASTING_RING.get());
                    ring.set(ProgressionContent.ALLOY, new vectorregnum.neoforge.progression.AlloyItem.Lump(
                            new vectorregnum.core.physics.Alloy(1, 1, 0, 0, 1, 0, vectorregnum.core.physics.Energy.AMBIENT), 0));
                    output.accept(ring);
                    var rings = new ItemStack(SmithContent.LINKED_RINGS.get());
                    rings.set(ProgressionContent.ALLOY, new vectorregnum.neoforge.progression.AlloyItem.Lump(
                            new vectorregnum.core.physics.Alloy(1, 3, 0, 0, 1, 0, vectorregnum.core.physics.Energy.AMBIENT), 0));
                    output.accept(rings);
                    output.accept(new ItemStack(ProgressionContent.manaCrystalNodeItem()));
                    output.accept(new ItemStack(ProgressionContent.rawCrystalConduitItem()));
                    output.accept(new ItemStack(ProgressionContent.runedConduitItem()));
                    output.accept(new ItemStack(ProgressionContent.resonantConduitItem()));
                    output.accept(new ItemStack(ProgressionContent.crystalVialItem()));
                    output.accept(new ItemStack(ProgressionContent.runedManaCellItem()));
                    output.accept(new ItemStack(ProgressionContent.resonantVaultItem()));
                    output.accept(new ItemStack(AutomationContent.automationRelayItem()));

                    // Clothes and the staffs that go with them, for looks only.
                    vectorregnum.neoforge.wardrobe.WardrobeContent.all().forEach(output::accept);
                })
                .build());
    }

    private VectorRegnumCreativeTabs() {
    }

    static void register(IEventBus modBus) {
        TABS.register(modBus);
    }
}
