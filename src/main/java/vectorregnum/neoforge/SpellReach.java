package vectorregnum.neoforge;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** Within a radius means within a ball. Whoever has any part of their body in it is reached. */
final class SpellReach {
    private SpellReach() {}

    static boolean within(Vec3 middle, double radius, Entity body) { return body.getBoundingBox().distanceToSqr(middle) <= radius * radius; }

    /** What a spell reaches around somebody is measured from the middle of their body. */
    static boolean around(Entity caster, double radius, Entity body) { return within(caster.getBoundingBox().getCenter(), radius, body); }
}
