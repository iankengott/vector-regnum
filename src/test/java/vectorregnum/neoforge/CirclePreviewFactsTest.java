package vectorregnum.neoforge;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CircleDiagnostic;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.NestedCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.neoforge.presentation.CirclePreviewPayload;
import vectorregnum.neoforge.presentation.CirclePreviewPayload.Gap;
import vectorregnum.neoforge.presentation.CirclePreviewPayload.NestedPage;
import vectorregnum.neoforge.presentation.CirclePreviewPayload.SigilDot;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What a drawn page tells the client about its breaks, its rim and the circles inside it. */
class CirclePreviewFactsTest {
    private static CirclePreviewPayload shown(MagicCircle page, double load) {
        return SpellVisualManager.describe(3, page, List.of(), load, new Vec3(1, 2, 3),
                new Vec3(1, 0, 0), new Vec3(0, 1, 0), 9);
    }

    private static MagicCircle page(int rings, int slots, List<PlacedSigil> sigils) {
        return new MagicCircle(1, "page", "Page", rings, slots, sigils);
    }

    private static PlacedSigil at(int ring, int slot, String type) {
        return new PlacedSigil(new CircleCoordinate(ring, slot), type);
    }

    private static PlacedSigil at(int ring, int slot, MagicCircle inner) {
        return new PlacedSigil(new CircleCoordinate(ring, slot), NestedCircle.TYPE,
                List.of(new CircleValue.DesignValue(inner)));
    }

    /** One ring with its first positions filled. */
    private static MagicCircle full(int slots, int sigils) {
        var placed = new ArrayList<PlacedSigil>();
        for (int slot = 0; slot < sigils; slot++) placed.add(at(0, slot, "VM_DUP"));
        return page(1, slots, placed);
    }

    @Test
    void aPageTellsItsSigilsAndLoad() {
        var shown = shown(page(2, 8, List.of(at(0, 0, "VM_DUP"), at(0, 3, "ELEMENT_FIRE"),
                at(1, 4, "VM_" + "X".repeat(50)), at(1, 5, "EXECUTE"))), .5);
        assertEquals(List.of(new SigilDot(0, 0, CirclePreviewPayload.VISUAL_DEFAULT, "VM_DUP"),
                new SigilDot(0, 3, CirclePreviewPayload.VISUAL_FIRE, "ELEMENT_FIRE"),
                new SigilDot(1, 4, CirclePreviewPayload.VISUAL_DEFAULT, ""),
                new SigilDot(1, 5, CirclePreviewPayload.VISUAL_EXECUTE, "EXECUTE")), shown.sigils());
        assertEquals(.5F, shown.rimLoad());
        assertTrue(shown.nested().isEmpty());
    }

    @Test
    void theClientFindsTheSameBreaksAsThePage() {
        for (var page : List.of(page(3, 8, List.of()), full(8, 8), full(8, 3),
                page(1, 8, List.of(at(0, 3, "VM_DUP"), at(0, 7, "EXECUTE"))),
                page(2, 8, List.of(at(0, 0, "VM_DUP"), at(0, 3, "VM_DUP"), at(1, 3, "VM_DUP"), at(1, 5, "EXECUTE"))),
                page(3, 64, List.of(at(0, 63, "VM_DUP"), at(2, 0, "VM_DUP"), at(2, 63, "EXECUTE"))))) {
            assertEquals(page.breaks().stream().map(at -> new Gap(at.ring(), at.clockwiseSlot())).toList(),
                    CirclePreviewPayload.gaps(shown(page, 0).sigils()));
        }
    }

    @Test
    void nestedPagesAreSentAsPagesShallowOnesFirst() {
        var inmost = page(2, 4, List.of(at(0, 0, "VM_DUP"), at(1, 3, "EXECUTE")));
        var middle = page(1, 8, List.of(at(0, 0, "VM_DUP"), at(0, 1, inmost), at(0, 2, "EXECUTE")));
        var other = full(16, 2);
        var shown = shown(page(1, 8, List.of(at(0, 0, middle), at(0, 2, other), at(0, 4, "EXECUTE"))), 0);
        assertEquals(List.of(new SigilDot(0, 0, CirclePreviewPayload.VISUAL_CIRCLE, NestedCircle.TYPE),
                new SigilDot(0, 2, CirclePreviewPayload.VISUAL_CIRCLE, NestedCircle.TYPE),
                new SigilDot(0, 4, CirclePreviewPayload.VISUAL_EXECUTE, "EXECUTE")), shown.sigils());
        var dup = new SigilDot(0, 0, CirclePreviewPayload.VISUAL_DEFAULT, "VM_DUP");
        assertEquals(List.of(
                new NestedPage(-1, 0, 1, 8, List.of(dup, new SigilDot(0, 1, CirclePreviewPayload.VISUAL_CIRCLE, NestedCircle.TYPE),
                        new SigilDot(0, 2, CirclePreviewPayload.VISUAL_EXECUTE, "EXECUTE"))),
                new NestedPage(-1, 1, 1, 16, List.of(dup, new SigilDot(0, 1, CirclePreviewPayload.VISUAL_DEFAULT, "VM_DUP"))),
                new NestedPage(0, 1, 2, 4, List.of(dup, new SigilDot(1, 3, CirclePreviewPayload.VISUAL_EXECUTE, "EXECUTE")))),
                shown.nested());
    }

    @Test
    void aPageDeeperThanTheLimitStaysASigil() {
        var page = full(4, 1);
        for (int level = 0; level <= CirclePreviewPayload.MAX_DEPTH; level++) page = page(1, 4, List.of(at(0, 0, page)));
        var shown = shown(page, 0);
        assertEquals(CirclePreviewPayload.MAX_DEPTH, shown.nested().size());
        assertEquals(CirclePreviewPayload.VISUAL_CIRCLE, shown.nested().get(1).sigils().getFirst().visual());
        assertEquals(new SigilDot(0, 0, CirclePreviewPayload.VISUAL_DEFAULT, NestedCircle.TYPE),
                shown.nested().getLast().sigils().getFirst());
    }

    @Test
    void aFaultInANestedCircleStillSmokes() {
        var fault = new CircleDiagnostic(CircleDiagnostic.Severity.ERROR, "BROKEN", "Broken", new CircleCoordinate(0, 0), 0);
        var shown = SpellVisualManager.describe(3, page(1, 8, List.of(at(0, 0, full(8, 2)))), List.of(fault), 0,
                Vec3.ZERO, new Vec3(1, 0, 0), new Vec3(0, 1, 0), 9);
        assertEquals(CirclePreviewPayload.VISUAL_FAULT, shown.sigils().getFirst().visual());
        assertEquals(1, shown.nested().size());
        assertEquals(CirclePreviewPayload.VISUAL_DEFAULT, shown.nested().getFirst().sigils().getFirst().visual(),
                "the fault is on the page, not at the same place inside");
    }

    @Test
    void aPageOverEveryLimitIsCutDownToIt() {
        var many = new ArrayList<PlacedSigil>();
        for (int slot = 0; slot < 30; slot++) many.add(at(0, slot, full(8, 2)));
        var shown = shown(page(1, 32, many), 1);
        assertEquals(30, shown.sigils().size());
        assertEquals(CirclePreviewPayload.MAX_NESTED, shown.nested().size());
        assertEquals(CirclePreviewPayload.MAX_NESTED, shown.sigils().stream()
                .filter(sigil -> sigil.visual() == CirclePreviewPayload.VISUAL_CIRCLE).count(), "the others stay dots");

        var crowded = new ArrayList<PlacedSigil>();
        for (int slot = 0; slot < 5; slot++) crowded.add(at(0, slot, full(64, 64)));
        assertEquals(List.of(64, 64, 64, 59, 0), shown(page(1, 8, crowded), 0).nested().stream()
                .map(page -> page.sigils().size()).toList());

        var wide = new ArrayList<PlacedSigil>();
        wide.add(at(0, 0, full(8, 2)));
        for (int index = 1; index < 5 * 64; index++) wide.add(at(index / 64, index % 64, "VM_DUP"));
        var full = shown(page(5, 64, wide), 0);
        assertEquals(CirclePreviewPayload.MAX_SIGILS, full.sigils().size());
        assertEquals(0, full.nested().getFirst().sigils().size(), "the page's own sigils used all the room");
    }
}
