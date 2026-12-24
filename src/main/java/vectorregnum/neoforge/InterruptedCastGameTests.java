package vectorregnum.neoforge;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.casting.CastCost;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.casting.ReagentKind;
import vectorregnum.core.casting.ResourceEscrow;

/** A crash loses the running cast, so the player's save must be able to refund it alone. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class InterruptedCastGameTests {
    @GameTest(template = "empty", batch = "interrupted_cast")
    public void saveMadeDuringACastRefundsItExactlyOnce(GameTestHelper t) {
        var world = t.getLevel();
        var caster = t.makeMockServerPlayerInLevel();
        try {
            ManaData.setForTesting(caster, 1_000, 900);
            var reagent = CastingResourceService.reagentItem(ReagentKind.values()[0]);
            caster.getInventory().add(new net.minecraft.world.item.ItemStack(reagent, 2));
            t.assertTrue(CastingResourceService.stage(caster, ReagentKind.values()[0], 2), "reagents staged");
            var scroll = new net.minecraft.world.item.ItemStack(SpellMediaContent.spellScroll());
            var held = CastingResourceService.begin(caster, CastingMethod.SCROLL,
                    new CastCost(100, 20, 5, 1), true, true, scroll).orElseThrow();
            double left = ManaData.available(caster);
            t.assertTrue(left < 900 && scroll.isEmpty(), "the cast holds mana and its scroll");
            var crashSave = caster.saveWithoutId(new CompoundTag());

            CastingResourceService.settle(caster, held, ResourceEscrow.Outcome.SUCCESS);
            t.assertTrue(caster.getData(PlayerAttachmentContent.HELD_CASTS).isEmpty(), "a settled cast leaves no hold");
            var quietSave = caster.saveWithoutId(new CompoundTag());

            // Reading the mid-cast save back is what the next login does after a crash.
            caster.getInventory().clearContent();
            caster.load(crashSave);
            t.assertValueEqual(ManaData.available(caster), left, "the save was made after the debit");
            CastingResourceService.returnHeld(caster);
            t.assertTrue(Math.abs(ManaData.available(caster) - 900) < 1.0e-6, "mana returned: " + ManaData.available(caster));
            t.assertValueEqual(caster.getInventory().countItem(reagent), 2, "reagents returned");
            t.assertValueEqual(caster.getInventory().countItem(SpellMediaContent.spellScroll()), 1, "scroll returned");
            CastingResourceService.returnHeld(caster);
            t.assertTrue(Math.abs(ManaData.available(caster) - 900) < 1.0e-6
                    && caster.getInventory().countItem(reagent) == 2, "a second login returns nothing more");

            caster.load(quietSave);
            double settled = ManaData.available(caster);
            CastingResourceService.returnHeld(caster);
            t.assertValueEqual(ManaData.available(caster), settled, "a finished cast is not refunded");
        } finally {
            world.getServer().getPlayerList().remove(caster);
        }
        t.succeed();
    }

    /** Refilling during a cast once stopped the server when the cast ended. */
    @GameTest(template = "empty", batch = "interrupted_cast")
    public void refundThatNoLongerFitsSpillsInsteadOfFailing(GameTestHelper t) {
        var world = t.getLevel();
        var caster = t.makeMockServerPlayerInLevel();
        try {
            for (var outcome : new ResourceEscrow.Outcome[] {ResourceEscrow.Outcome.SUCCESS,
                    ResourceEscrow.Outcome.ENGINE_FAILURE}) {
                ManaData.setForTesting(caster, 1_000, 900);
                var held = CastingResourceService.begin(caster, CastingMethod.BARE,
                        new CastCost(100, 20, 5, 1), true, true, net.minecraft.world.item.ItemStack.EMPTY).orElseThrow();
                var loose = LooseMana.get(world);
                double before = loose.at(caster.position());
                double owed = CastingResourceService.reservedMana(caster.getUUID());
                ManaData.refill(caster);
                t.assertTrue(CastingResourceService.settle(caster, held, outcome).changed(), outcome + " settled");
                double back = outcome.consumesResources() ? owed - held.quote().finalCost().mana() : owed;
                double spilled = loose.at(caster.position()) - before;
                t.assertTrue(back > 0 && Math.abs(spilled - back) < 1.0e-3, outcome + " spilled " + spilled + " of " + back);
                t.assertValueEqual(ManaData.available(caster), 1_000.0, "a full channel stays full");
                t.assertValueEqual(CastingResourceService.activeCount(caster.getUUID()), 0, "nothing stays held");
                loose.take(caster.position(), spilled);
            }

            // Part of the refund fits.
            ManaData.setForTesting(caster, 1_000, 900);
            var held = CastingResourceService.begin(caster, CastingMethod.BARE,
                    new CastCost(100, 20, 5, 1), true, true, net.minecraft.world.item.ItemStack.EMPTY).orElseThrow();
            double owed = CastingResourceService.reservedMana(caster.getUUID());
            ManaData.setForTesting(caster, 1_000, 990);
            var loose = LooseMana.get(world);
            double before = loose.at(caster.position());
            CastingResourceService.settle(caster, held, ResourceEscrow.Outcome.ENGINE_FAILURE);
            double spilled = loose.at(caster.position()) - before;
            t.assertTrue(Math.abs(ManaData.available(caster) - 1_000) < 1.0e-9 && Math.abs(spilled - (owed - 10)) < 1.0e-3,
                    "10 of " + owed + " returned and the rest spilled: " + spilled);
            loose.take(caster.position(), spilled);
        } finally {
            CastingResourceService.refundOwner(caster, ResourceEscrow.Outcome.ENGINE_FAILURE);
            world.getServer().getPlayerList().remove(caster);
        }
        t.succeed();
    }
}
