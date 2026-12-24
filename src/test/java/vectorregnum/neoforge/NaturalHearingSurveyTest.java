package vectorregnum.neoforge;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import vectorregnum.core.physics.AmbientManaField;
import vectorregnum.core.physics.CurrentDetour;
import vectorregnum.core.physics.CurrentDetour.Faces;
import vectorregnum.core.vm2.Vector3;

/**
 * How often an ordinary player on open level ground meets a natural current that can be heard, with
 * the ground slowing the current the way ManaGround reads it.
 */
class NaturalHearingSurveyTest {
    private static final int BOX = 10, SIZE = 8, PLACES = 2_000;

    @Test
    void someOpenGroundCanBeHeardAndMostStaysQuiet() {
        double bare = survey(false), real = survey(true);
        assertTrue(real > .05, "a natural current must be loud enough in some places: " + real);
        assertTrue(real <= bare && bare < .5, "and most places stay quiet: " + bare);
    }

    private static double survey(boolean ground) {
        var random = new Random(31);
        int anywhere = 0, heard = 0;
        int[] strengths = new int[16];
        for (int i = 0; i < PLACES; i++) {
            long salt = random.nextLong();
            // The surface lies anywhere in its cube, and the listener stands on it.
            int surface = 64 + random.nextInt(SIZE);
            var ear = new Vec3(random.nextInt(200_000) - 100_000 + .5, surface + 1.62, random.nextInt(200_000) - 100_000 + .5);
            int cx = Math.floorDiv((int) ear.x, SIZE) - BOX / 2, cy = 8 - BOX / 2, cz = Math.floorDiv((int) ear.z, SIZE) - BOX / 2;
            Faces change = ground ? change(salt, surface, cx, cy, cz) : null;
            NaturalManaHearing.Frame frame = p -> {
                if (p.y < surface) return Optional.empty();
                var natural = natural(salt, p.x, p.y, p.z);
                if (change == null) return Optional.of(natural);
                var flow = natural.flow().plus(at(change, p.x / SIZE - cx, p.y / SIZE - cy, p.z / SIZE - cz));
                return Optional.of(new AmbientManaField.Sample(natural.density(), flow.scaled(1 / Math.max(1, flow.length()))));
            };
            boolean any = false;
            for (var bearing : NaturalManaHearing.Bearing.values()) {
                int strength = NaturalManaHearing.qualifyingStrength(frame, ear, bearing);
                strengths[strength]++;
                if (strength > 0) heard++;
                any |= strength > 0;
            }
            if (any) anywhere++;
        }
        double chance = heard / (4.0 * PLACES);
        double minutes = (NaturalManaHearing.MIN_WAIT + NaturalManaHearing.WAIT_VARIATION / 2.0) / 1200 / chance;
        System.out.printf("NATURAL_HEARING ground=%b can_be_heard=%.3f chance_per_probe=%.3f minutes_between_cues=%.1f strengths=%s%n",
                ground, anywhere / (double) PLACES, chance, minutes, Arrays.toString(strengths));
        return anywhere / (double) PLACES;
    }

    private static AmbientManaField.Sample natural(long salt, double x, double y, double z) {
        return AmbientManaField.sample(salt, "minecraft:overworld", new Vector3(x, y, z), AmbientManaField.Scale.COARSE, List.of());
    }

    /** What level ground does to the current: a line through solid blocks lets half of it pass. */
    private static Faces change(long salt, int surface, int cx, int cy, int cz) {
        var free = new Faces(BOX, BOX, BOX);
        var open = new Faces(BOX, BOX, BOX);
        for (int axis = 0; axis < 3; axis++)
            for (int y = 0; y < BOX + (axis == 1 ? 1 : 0); y++) for (int z = 0; z < BOX + (axis == 2 ? 1 : 0); z++)
                for (int x = 0; x < BOX + (axis == 0 ? 1 : 0); x++) {
                    var flow = natural(salt, (cx + x + (axis == 0 ? 0 : .5)) * SIZE, (cy + y + (axis == 1 ? 0 : .5)) * SIZE,
                            (cz + z + (axis == 2 ? 0 : .5)) * SIZE).flow();
                    free.set(axis, x, y, z, axis == 0 ? flow.x() : axis == 1 ? flow.y() : flow.z());
                    int bottom = (cy + y) * SIZE;
                    // Up and down a line runs between two cube centres. Along the ground each layer has its own.
                    double solid = axis == 1 ? surface > bottom - SIZE / 2 ? 1 : 0 : Math.clamp((surface - bottom) / (double) SIZE, 0, 1);
                    open.set(axis, x, y, z, 1 - solid / 2);
                }
        var solved = CurrentDetour.solve(free, open);
        for (int axis = 0; axis < 3; axis++)
            for (int y = 0; y < BOX + (axis == 1 ? 1 : 0); y++) for (int z = 0; z < BOX + (axis == 2 ? 1 : 0); z++)
                for (int x = 0; x < BOX + (axis == 0 ? 1 : 0); x++)
                    solved.set(axis, x, y, z, solved.at(axis, x, y, z) - free.at(axis, x, y, z));
        return solved;
    }

    private static Vector3 at(Faces change, double x, double y, double z) {
        int cx = (int) x, cy = (int) y, cz = (int) z;
        return new Vector3(change.at(0, cx, cy, cz) * (1 - x + cx) + change.at(0, cx + 1, cy, cz) * (x - cx),
                change.at(1, cx, cy, cz) * (1 - y + cy) + change.at(1, cx, cy + 1, cz) * (y - cy),
                change.at(2, cx, cy, cz) * (1 - z + cz) + change.at(2, cx, cy, cz + 1) * (z - cz));
    }
}
