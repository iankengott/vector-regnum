package vectorregnum.core.physics;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import vectorregnum.core.physics.Energy.Material;

class BlockStressTest {
    private static final List<Material> SOLIDS = Arrays.stream(Material.values()).filter(BlockStress::bears).toList();

    /** Damage after so many seconds of one load. */
    private static double under(Material material, double bonds, double stress, int seconds) {
        double damage = 0;
        for (int i = 0; i < seconds && damage < 1; i++)
            damage = BlockStress.cracked(bonds, damage, Math.min(BlockStress.excess(material, damage, stress), (1 - damage) * bonds));
        return damage;
    }

    /** Stress in a block this hot beside something at natural heat. */
    private static double beside(Material own, Material other, double heat) {
        return BlockStress.fromHeat(own, BlockStress.drop(own, other, heat - Energy.AMBIENT));
    }

    @Test
    void onlyAirAndWaterBearNothing() {
        assertFalse(BlockStress.bears(Material.AIR) || BlockStress.bears(Material.WATER));
        assertEquals(Material.values().length - 2, SOLIDS.size());
    }

    @Test
    void aLoadBelowTheLimitNeverHarms() {
        for (var material : SOLIDS) {
            double limit = BlockStress.limit(material, 0);
            assertEquals(0, under(material, 4, limit * .999, 100_000), material.name());
            assertTrue(under(material, 4, limit * 1.1, 1) > 0, material.name());
        }
    }

    @Test
    void waterCracksHotStoneAndDryNeighboursDoNot() {
        double stone = Matter.bonds(1.5);
        assertEquals(1, under(Material.STONE, stone, beside(Material.STONE, Material.WATER, 1000), 10));
        assertEquals(0, under(Material.STONE, stone, beside(Material.STONE, Material.WATER, 700), 10_000), "warm stone may get wet");
        for (var other : Material.values()) {
            if (other == Material.WATER) continue;
            assertEquals(0, under(Material.STONE, stone, beside(Material.STONE, other, Energy.CAPACITY), 10_000), other.name());
        }
        assertEquals(0, under(Material.IRON, Matter.bonds(5), beside(Material.IRON, Material.WATER, Energy.CAPACITY), 10_000), "sound iron takes a quench");
        assertEquals(0, under(Material.STONE, stone, beside(Material.STONE, Material.WATER, 0), 10_000), "so does frozen stone");
    }

    @Test
    void whatPassesNoHeatIsNotStrainedByIt() {
        assertEquals(0, BlockStress.drop(Material.OBSIDIAN, Material.WATER, 768));
        assertEquals(0, BlockStress.drop(Material.STONE, Material.OBSIDIAN, 768));
    }

    @Test
    void aWallLeaksLongBeforeItCracks() {
        for (var material : List.of(Material.OBSIDIAN, Material.DIAMOND, Material.NETHERITE))
            assertTrue(BlockStress.limit(material, 0) > 1.2 * material.strength, material.name());
        double limit = BlockStress.limit(Material.OBSIDIAN, 0), one = Material.OBSIDIAN.strength;
        assertEquals(limit, BlockStress.fromPressure(Material.OBSIDIAN, limit, one), 1e-9);
        assertEquals(limit, BlockStress.fromPressure(Material.OBSIDIAN, 2 * limit, 2 * one), 1e-9, "two layers share it");
        assertTrue(BlockStress.fromPressure(Material.OBSIDIAN, limit, ManaSeam.strength(Material.OBSIDIAN, 2)) > limit, "a hot wall bears less");
    }

    @Test
    void theToughOnesTakeMost() {
        double stone = whole(Material.STONE, 1.5), iron = whole(Material.IRON, 5), diamond = whole(Material.DIAMOND, 5);
        double obsidian = whole(Material.OBSIDIAN, 50), netherite = whole(Material.NETHERITE, 50);
        assertTrue(stone < iron && iron < diamond && diamond < obsidian && obsidian < netherite,
                stone + " " + iron + " " + diamond + " " + obsidian + " " + netherite);
    }

    private static double whole(Material material, double hardness) {
        var blow = BlockStress.blow(material, Matter.bonds(hardness), 0, 0, 1000);
        assertEquals(1, blow.damage());
        assertEquals(1000, blow.fracture() + blow.spring() + blow.left(), 1e-9);
        assertEquals(Matter.bonds(hardness), blow.fracture(), 1e-9, "the same price as digging");
        return blow.fracture() + blow.spring();
    }

    @Test
    void blowsAddUpOnlyWhenEachIsHardEnough() {
        double bonds = Matter.bonds(5), damage = 0, spent = 0;
        double tough = BlockStress.toughness(Material.IRON, 0);
        assertEquals(0, BlockStress.blow(Material.IRON, bonds, 0, 0, tough).damage());
        int blows = 0;
        while (damage < 1) {
            var blow = BlockStress.blow(Material.IRON, bonds, damage, 0, tough + 2);
            assertTrue(blow.damage() > damage);
            damage = blow.damage();
            spent += blow.fracture();
            blows++;
        }
        assertTrue(blows > 1 && blows < 7, "cracks weaken it: " + blows);
        assertEquals(bonds, spent, 1e-6);
    }

    @Test
    void aStrainedBlockHasLessRoomForABlow() {
        double stress = .9 * BlockStress.limit(Material.STONE, 0);
        double work = .5 * BlockStress.toughness(Material.STONE, 0);
        assertEquals(0, BlockStress.blow(Material.STONE, 4, 0, 0, work).damage());
        assertTrue(BlockStress.blow(Material.STONE, 4, 0, stress, work).damage() > 0);
    }

    @Test
    void aBlockWithoutBondsBreaksAtTheFirstHarm() {
        assertEquals(0, BlockStress.blow(Material.STONE, 0, 0, 0, .5).damage());
        var blow = BlockStress.blow(Material.STONE, 0, 0, 0, 5);
        assertEquals(1, blow.damage());
        assertEquals(0, blow.fracture());
    }

    @Test
    void metalClosesItsCracksNearItsMeltingHeat() {
        assertEquals(.5, BlockStress.healed(Material.IRON, .5, Energy.AMBIENT, 10_000), "never when cold");
        assertEquals(.5, BlockStress.healed(Material.STONE, .5, 1000, 10_000), "and stone never does");
        double hot = BlockStress.healed(Material.IRON, .5, 820, 20), warm = BlockStress.healed(Material.IRON, .5, 500, 20);
        assertTrue(hot < .25 && warm > .49 && warm < .5, hot + " " + warm);
        assertTrue(BlockStress.healed(Material.NETHERITE, .5, 820, 20) > hot, "each at its own heat");
    }
}
