package vectorregnum.neoforge.presentation;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;
import vectorregnum.core.presentation.PresentationElement;
import vectorregnum.neoforge.presentation.SettledImpactPayload.Medium;
import org.junit.jupiter.api.Test;

class EffectPartsTest {
    @Test
    void whatIsFartherAwayIsDrawnFirstAndEachEffectKeepsItsOwnOrder() {
        var parts = new EffectParts(false, 1).at(Vec3.ZERO, CastForms.ink(PresentationElement.FIRE, Medium.AIR), 1, 1);
        var starts = new ArrayList<Integer>();
        var names = new ArrayList<Integer>();
        // Three effects from near to far, of two parts, none and three.
        for (int count : new int[] {2, 0, 3}) {
            starts.add(parts.parts.size());
            for (int i = 0; i < count; i++) parts.body(EffectParts.SHIMMER, Vec3.ZERO, new Vec3(0, 1, 0), 1, 1, 10 * starts.size() + i);
        }
        var before = List.copyOf(parts.parts);
        parts.farthestFirst(starts);
        for (var part : parts.parts) names.add(before.indexOf(part));
        assertEquals(List.of(2, 3, 4, 0, 1), names);
        parts.farthestFirst(List.of(0));
        assertEquals(5, parts.parts.size());
    }

    /** Parts are used again in the next frame. Nothing of the last one may show, also after more than fit. */
    @Test
    void usedPartsAreAsGoodAsNew() {
        var stock = new java.util.ArrayList<EffectParts.Part>();
        var ink = CastForms.ink(PresentationElement.FIRE, Medium.AIR);
        var last = new EffectParts(false, 1, stock).at(Vec3.ZERO, ink, 1, 1);
        last.pace(5);
        for (int i = 0; i < EffectParts.MAX_PARTS + 50; i++) {
            last.spray(EffectParts.EMBER, EffectParts.BURST, 2, Vec3.ZERO, Vec3.ZERO, 1, 1, 1).speed(3, 2, 1).loop().stretch(4).grow(2).heat(1).shade(1).seed(i);
        }
        last.lamp(Vec3.ZERO, 5, 1);
        assertEquals(EffectParts.MAX_PARTS, last.parts.size());
        int made = stock.size();
        var used = new EffectParts(false, 1, stock);
        var fresh = new EffectParts(false, 1);
        for (var out : java.util.List.of(used, fresh)) {
            out.at(new Vec3(1, 2, 3), ink, .5, 1);
            out.body(EffectParts.FIREBALL, Vec3.ZERO, Vec3.ZERO, 1, 1, .2);
            out.ribbon(EffectParts.STRAND, Vec3.ZERO, new Vec3(1, 0, 0), .1, .2, 8, .3);
            out.spray(EffectParts.EMBER, EffectParts.BURST, 9, Vec3.ZERO, Vec3.ZERO, 1, 1, 1).speed(3, 0, 0);
            out.lamp(Vec3.ZERO, 5, 1);
        }
        assertEquals(made, stock.size());
        assertEquals(3, used.parts.size());
        for (int i = 0; i < 3; i++) {
            org.junit.jupiter.api.Assertions.assertArrayEquals(fresh.parts.get(i).data, used.parts.get(i).data);
            assertEquals(fresh.parts.get(i).quads, used.parts.get(i).quads);
            assertEquals(fresh.parts.get(i).family, used.parts.get(i).family);
        }
        org.junit.jupiter.api.Assertions.assertArrayEquals(fresh.lamps.getFirst().data, used.lamps.getFirst().data);
    }
}
