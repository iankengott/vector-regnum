package vectorregnum.neoforge;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

class CastPreviewAnchorTest {
    @Test
    void eyeOriginCastUsesTheSameCapturedDiagramPositionAsAnOrdinaryPreview() {
        Vec3 eye = new Vec3(2, 65.62, -8);
        Vec3 forward = new Vec3(0, 0, 1);
        Vec3 cast = SpellVisualManager.authoredPreviewCenter(eye, forward, eye, false);
        assertEquals(new Vec3(2, 65.62, -3), cast);
        assertEquals(SpellVisualManager.authoredPreviewCenter(eye, forward, null, false), cast);
        assertEquals(new Vec3(2, 65.62, -8), eye);
    }

    @Test
    void installedAndFixedFaceDiagramsKeepTheirWorldAnchor() {
        Vec3 eye = new Vec3(2, 65.62, -8);
        Vec3 forward = new Vec3(0, 0, 1);
        Vec3 tablet = new Vec3(4, 64, -3);
        assertSame(tablet, SpellVisualManager.authoredPreviewCenter(eye, forward, tablet, false));
        assertSame(eye, SpellVisualManager.authoredPreviewCenter(eye, forward, eye, true));
    }
}
