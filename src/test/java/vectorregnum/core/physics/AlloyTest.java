package vectorregnum.core.physics;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class AlloyTest {
    private static Alloy cooled(Alloy alloy, double heatASecond) {
        for (double heat = alloy.heat(); heat > Energy.AMBIENT; heat -= heatASecond) alloy = alloy.settle(heat, 1);
        return alloy.settle(Energy.AMBIENT, 1);
    }

    private static Alloy melt(int copper, int gold, int iron, int netherite) {
        return Alloy.melted(copper, gold, iron, netherite, 900);
    }

    private static Alloy held(Alloy alloy, double heat, int seconds) {
        for (int i = 0; i < seconds; i++) alloy = alloy.settle(heat, 1);
        return cooled(alloy, 1000);
    }

    @Test
    void plainMetalsSlowlyCooledAreLikeTheirBlocks() {
        for (var metal : Alloy.Metal.values()) {
            var alloy = cooled(new Alloy(metal == Alloy.Metal.COPPER ? 4 : 0, metal == Alloy.Metal.GOLD ? 4 : 0,
                    metal == Alloy.Metal.IRON ? 4 : 0, metal == Alloy.Metal.NETHERITE ? 4 : 0, 0, 1, 1000), 1);
            assertEquals(metal.block.openness, alloy.openness(), .05 * metal.block.openness, metal.name());
            assertEquals(metal.block.throughput / 128.0, alloy.conduction(), .05, metal.name());
        }
    }

    @Test
    void mixingHardensAndHoldsManaBack() {
        var mixed = cooled(melt(9, 7, 0, 0), 1);
        var copper = cooled(melt(16, 0, 0, 0), 1);
        assertTrue(mixed.hardness() > 1.5 * copper.hardness());
        assertTrue(mixed.openness() < .6 * copper.openness());
        assertTrue(mixed.leak() < copper.leak(), "it also keeps mana better");
    }

    @Test
    void slowCoolingSortsTheRightShares() {
        // Three to one fits the cell of four, five to three does not.
        var fits = cooled(melt(12, 4, 0, 0), 1);
        var rushed = cooled(melt(12, 4, 0, 0), 200);
        var misfits = cooled(melt(10, 6, 0, 0), 1);
        assertTrue(fits.order() > .9 && rushed.order() < .2, fits + " " + rushed);
        assertTrue(fits.openness() > 1.6 * rushed.openness(), fits.openness() + " " + rushed.openness());
        assertTrue(fits.openness() > 1.4 * misfits.openness());
        assertTrue(rushed.hardness() > fits.hardness() && rushed.toughness() < fits.toughness());
    }

    @Test
    void temperingTradesHardnessForToughness() {
        var rushed = cooled(melt(3, 0, 13, 0), 200);
        double hard = rushed.hardness(), tough = rushed.toughness();
        for (int seconds : new int[] {15, 60, 240}) {
            var tempered = held(rushed, rushed.melts() - 64, seconds);
            assertTrue(tempered.hardness() < hard && tempered.toughness() > tough, "after " + seconds);
            hard = tempered.hardness();
            tough = tempered.toughness();
        }
        // At ordinary heat nothing changes, however long it lies there.
        var kept = rushed.settle(Energy.AMBIENT, 100_000);
        assertEquals(rushed.stress(), kept.stress(), .1);
    }

    @Test
    void noOneMixIsBestAtEverything() {
        Alloy open = null, tight = null, hard = null;
        for (int c = 0; c <= 16; c += 2) for (int g = 0; c + g <= 16; g += 2) for (int i = 0; c + g + i <= 16; i += 2)
            for (double rate : new double[] {1, 10, 300}) {
                var alloy = cooled(new Alloy(c, g, i, 16 - c - g - i, 0, 1, 1000), rate);
                if (open == null || alloy.openness() > open.openness()) open = alloy;
                if (tight == null || alloy.leak() < tight.leak()) tight = alloy;
                if (hard == null || alloy.hardness() > hard.hardness()) hard = alloy;
                assertTrue(alloy.openness() > 0 && alloy.openness() <= 1 && alloy.conduction() <= 1 && alloy.toughness() > 0);
            }
        System.out.println("ALLOY open=" + open + " tight=" + tight + " hard=" + hard);
        assertTrue(open.leak() > 3 * tight.leak() && open.hardness() < .3 * hard.hardness());
    }

    @Test
    void metalThatSettlesInDenseManaIsBetterAtEverything() {
        var plain = melt(3, 0, 13, 0);
        var woven = plain;
        double hot = plain.melts() - 8;
        for (int i = 0; i < 40; i++) { plain = plain.settle(hot, 1); woven = woven.settle(hot, 1, 48); }
        plain = plain.settle(Energy.AMBIENT, 1);
        woven = woven.settle(Energy.AMBIENT, 1);
        assertEquals(0, plain.grain());
        assertTrue(woven.grain() > .6 && woven.grain() < .75, "a dense place sets the limit: " + woven.grain());
        assertTrue(woven.openness() > 1.4 * plain.openness() && woven.toughness() > 1.25 * plain.toughness()
                && woven.hardness() > plain.hardness() && woven.capacity() > 1.6 * plain.capacity() && woven.leak() < plain.leak());
        assertEquals(woven.grain(), woven.grainOf(woven.woven()), 1e-12);
        assertEquals(woven.grain(), woven.settle(Energy.AMBIENT, 100_000, 900).grain(), "cold metal takes in nothing");
        var loosened = woven;
        for (int i = 0; i < 60; i++) loosened = loosened.settle(hot, 1);
        assertTrue(loosened.grain() < .1, "kept hot without mana it lets go again");
        assertEquals(0, woven.settle(woven.melts(), 1, 900).grain(), "and melting undoes it");
        // Dense mana in cold or molten metal does nothing, so it takes both a smith and a wizard.
        assertTrue(melt(3, 0, 13, 0).settle(hot - 300, 60, 48).grain() < .05);
    }

    private static Alloy forged(Alloy alloy, double heat, int blows, double work, double density) {
        // The block below holds the lump at one heat between the blows.
        for (int i = 0; i < blows; i++) alloy = new Alloy(alloy.copper(), alloy.gold(), alloy.iron(), alloy.netherite(), alloy.order(), alloy.stress(), heat, alloy.grain()).struck(work, density);
        return alloy;
    }

    @Test
    void hotBlowsSortAndColdBlowsHarden() {
        var rough = new Alloy(3, 1, 0, 0, 0, 1, 256);
        double melts = rough.melts();
        var hot = forged(rough, melts - 60, 40, 8, 0);
        var left = held(rough, melts - 60, 33);
        assertTrue(hot.order() > left.order() + .15 && hot.stress() < left.stress(), "forged beats the same time spent waiting: " + hot + ", " + left);
        assertTrue(hot.toughness() > rough.toughness() && hot.openness() > rough.openness());

        var soft = new Alloy(3, 1, 0, 0, 1, 0, 256);
        var cold = forged(soft, 256, 40, 8, 0);
        assertTrue(cold.hardness() > soft.hardness() + 1 && cold.toughness() < soft.toughness() && cold.openness() < soft.openness(), "harder, more brittle and less open: " + cold);
        assertTrue(cold.order() < .5 && forged(cold, melts - 20, 60, 8, 0).order() > .8, "and it can be forged back");
    }

    @Test
    void aBlowSpreadsThroughTheWholeLumpAndHeatsIt() {
        var small = new Alloy(0, 0, 2, 0, 0, 1, 700);
        var big = new Alloy(0, 0, 16, 0, 0, 1, 700);
        assertTrue(big.shifted(8) < .2 * small.shifted(8) && big.shifted(24) > 2.5 * big.shifted(8), "a big lump wants a maul");
        assertTrue(new Alloy(0, 0, 2, 0, 0, 0, 700).shifted(8) > small.shifted(8), "hard metal gives way less");
        assertEquals(8, small.mass() * (small.struck(8, 0).heat() - 700), 1e-9, "all the work stays in the metal as heat");
        var liquid = small.settle(900, 1);
        assertEquals(liquid, liquid.struck(8, 0));
        assertEquals(small, small.struck(0, 0));
        var edge = new Alloy(3, 1, 0, 0, .9, .1, 565, .3);
        var splashed = edge.struck(24, 16);
        assertEquals((24 - (edge.melts() - 565) * edge.mass()) / (4 * Alloy.MELTING), splashed.liquid(), 1e-9, "what the blow has left over melts a part");
        assertTrue(splashed.heat() == edge.melts() && splashed.order() < .7 * edge.order() && splashed.grain() < .75 * edge.grain(), "and that part loses its pattern: " + splashed);
    }

    private static double held(Alloy alloy) { return alloy.heat() * alloy.mass() + alloy.liquid() * alloy.ingots() * Alloy.MELTING; }

    @Test
    void whatMeltingTakesFreezingGivesBack() {
        var solid = new Alloy(3, 1, 0, 0, .8, .1, 500, .4);
        double before = held(solid);
        var metal = solid;
        int melting = 0;
        for (int i = 0; i < 200; i++) {
            metal = metal.warmed(1);
            assertEquals(before + i + 1, held(metal), 1e-9);
            if (metal.liquid() > 0 && metal.liquid() < 1) { melting++; assertEquals(solid.melts(), metal.heat()); }
        }
        assertTrue(melting >= 63 && melting <= 64, "sixteen for each of four ingots, all at one heat: " + melting);
        assertTrue(metal.liquid() == 1 && metal.order() == 0 && metal.stress() == 1 && metal.grain() == 0, "liquid has no pattern: " + metal);
        assertEquals(before + 200, held(solid.warmed(200)), 1e-9);
        assertEquals(metal.heat(), solid.warmed(200).heat(), 1e-9, "at once or bit by bit");
        for (int i = 0; i < 200; i++) metal = metal.warmed(-1);
        assertEquals(500, metal.heat(), 1e-9, "the same heat brings it back to where it was");
        assertTrue(metal.liquid() == 0 && metal.order() == 0 && metal.stress() == 1, "but not its pattern: " + metal);

        // Half melted, only the solid half sorts itself.
        var half = solid.warmed((solid.melts() - 500) * solid.mass() + 2 * Alloy.MELTING);
        assertEquals(.5, half.liquid(), 1e-9);
        assertEquals(.4, half.order(), 1e-9);
        for (int i = 0; i < 300; i++) half = half.rest(1, 0);
        assertTrue(Math.abs(half.order() - .5) < 1e-3 && Math.abs(half.stress() - .5) < 1e-3, half.toString());
        assertEquals(half, half.struck(8, 0), "and a blow only splashes");
    }

    @Test
    void blowsDriveManaInWhileHotAndOutWhileCold() {
        var rough = new Alloy(3, 1, 0, 0, 0, 1, 256);
        var hot = forged(rough, rough.melts() - 40, 30, 8, 16);
        assertTrue(hot.grain() > .3, "dense mana goes into the grain: " + hot);
        assertTrue(forged(hot, 256, 30, 8, 16).grain() < .5 * hot.grain(), "cold blows break it out again");
        var bond = new MetalBond(java.util.Optional.empty(), 0, java.util.Optional.of(new java.util.UUID(1, 2)), .8);
        assertEquals(.6, bond.strained(.25).strength(), 1e-9);
        assertEquals(MetalBond.NONE, bond.strained(1));
    }

    @Test
    void metalSetsForThePersonWhoseManaFillsIt() {
        var me = java.util.UUID.randomUUID();
        var you = java.util.UUID.randomUUID();
        var bond = MetalBond.NONE.pour(me, 100);
        assertEquals(.5, bond.openness(.5, me), "mana alone binds nothing");
        for (int i = 0; i < 60; i++) bond = bond.set(.05, 100);
        assertTrue(bond.strength() > .9 && bond.owner().orElseThrow().equals(me));
        assertTrue(bond.openness(.5, me) > .7 && bond.openness(.5, you) < .2, "it opens for one and closes to others");
        assertTrue(bond.openness(1, me) <= 1);
        // Emptied, it stays bound. Somebody else can fill it, and has to undo the old pattern first.
        bond = bond.keep(0);
        assertEquals(java.util.Optional.empty(), bond.giver());
        assertTrue(bond.strength() > .9);
        bond = bond.pour(you, 100);
        double before = bond.strength();
        bond = bond.set(.05, 100);
        assertTrue(bond.strength() < before && bond.owner().orElseThrow().equals(me));
        for (int i = 0; i < 100; i++) bond = bond.set(.05, 100);
        assertTrue(bond.strength() > .9 && bond.owner().orElseThrow().equals(you));
        var mixed = MetalBond.NONE.pour(me, 50).pour(you, 50);
        assertEquals(MetalBond.NONE, mixed.set(.5, 100), "two equal shares bind nobody");
        assertEquals(java.util.Optional.empty(), bond.melted().owner());
    }

    @Test
    void theSameBatchGivesTheSameMetal() {
        assertEquals(cooled(melt(12, 4, 0, 0), 3), cooled(melt(12, 4, 0, 0), 3));
        assertThrows(IllegalArgumentException.class, () -> melt(0, 0, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> melt(17, 0, 0, 0));
        assertEquals(cooled(melt(3, 1, 0, 0), 2).openness(), cooled(melt(12, 4, 0, 0), 2).openness(), 1e-12);
    }
}
