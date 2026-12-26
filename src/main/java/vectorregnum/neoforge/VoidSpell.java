package vectorregnum.neoforge;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import vectorregnum.core.physics.LooseManaPockets;
import vectorregnum.core.physics.Strike;
import vectorregnum.core.physics.VoidWell;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;
import vectorregnum.neoforge.presentation.WellPayload;

/**
 * Holes in the mana field, see {@link VoidWell}. The mana of a void spell pushes one open. What is fuller flows in by itself:
 * loose mana, what a player holds, and the life of a body whose mana no longer pushes back as hard as the hole does. When it closes, all of that and the mana that
 * opened it are loose there.
 *
 * <p>A store is not in here. Its wall lets through a share of the difference in pressure each minute, and an empty
 * surrounding is only a little emptier than an ordinary one.
 */
final class VoidSpell extends SpellWell {
    /** Life leaves in whole points, and a body feels it this often. */
    private static final int FELT = 10;
    private final int ticks;
    /** What opened it. The rest of what is inside flowed in. */
    private final double opening;
    /** Life that is on its way out of a body but not yet a whole point. */
    private final Map<LivingEntity, Double> leaving = new IdentityHashMap<>();
    private int beats;

    VoidSpell(ServerPlayer owner, Vec3 centre, long quanta) {
        super(owner, centre, quanta);
        opening = Math.min(LooseManaPockets.mana(quanta), VoidWell.MAX_OPENING);
        ticks = well(0).durationTicks();
    }

    private VoidWell well(double more) { return new VoidWell(opening, Math.max(0, LooseManaPockets.mana(inside) - opening) + more); }

    @Override int left(int age) { return ticks - age; }
    @Override double radius() { return well(0).radius(); }
    @Override double depth() { return 1 - well(0).pressure(); }
    @Override WellPayload.Kind kind() { return WellPayload.Kind.VOID; }

    @Override void act() {
        var well = well(leaving.values().stream().mapToDouble(Double::doubleValue).sum());
        var from = around(well);
        var step = well.stepTick(from.stream().map(From::source).toList());
        for (int i = 0; i < from.size(); i++) from.get(i).give.accept(step.drained()[i]);
        if (++beats % FELT == 0) feel();
    }

    @Override void ending() { feel(); }

    private double distance(AABB box) { return Math.sqrt(box.distanceToSqr(centre)); }

    /** Something that mana can flow out of, and how it does. */
    private record From(VoidWell.Source source, java.util.function.DoubleConsumer give) {}

    private List<From> around(VoidWell well) {
        var from = new ArrayList<From>();
        double radius = well.radius(), pressure = well.pressure();
        var loose = LooseMana.get(world);
        int side = LooseManaPockets.CELL_BLOCKS;
        for (int x = Math.floorDiv((int) Math.floor(centre.x - radius), side); x <= Math.floorDiv((int) Math.floor(centre.x + radius), side); x++)
            for (int y = Math.floorDiv((int) Math.floor(centre.y - radius), side); y <= Math.floorDiv((int) Math.floor(centre.y + radius), side); y++)
                for (int z = Math.floorDiv((int) Math.floor(centre.z - radius), side); z <= Math.floorDiv((int) Math.floor(centre.z + radius), side); z++) {
                    var cube = new AABB(x * side, y * side, z * side, (x + 1) * side, (y + 1) * side, (z + 1) * side);
                    var middle = cube.getCenter();
                    double here = loose.at(middle), away = distance(cube);
                    if (here > 0 && away < radius) from.add(new From(VoidWell.Source.loose(here, away), mana -> {
                        long quanta = LooseManaPockets.quanta(Math.min(mana, loose.at(middle)));
                        if (quanta <= 0) return;
                        loose.take(middle, LooseManaPockets.mana(quanta));
                        inside += quanta;
                    }));
                }
        world.getEntitiesOfClass(LivingEntity.class, new AABB(centre, centre).inflate(radius), body -> body != owner && body.isAlive()
                        && !(body instanceof ArmorStand) && distance(body.getBoundingBox()) < radius && SpellSecurityPolicy.canAffectEntity(owner, body)).stream()
                .sorted(Comparator.comparingDouble(body -> distance(body.getBoundingBox()))).limit(VoidWell.MAX_SOURCES - from.size())
                .forEach(body -> from.add(from(body, pressure)));
        return from;
    }

    /** Held mana lies around a life and shields it for as long as its pressure is above that in the hole. */
    private From from(LivingEntity body, double pressure) {
        double away = distance(body.getBoundingBox());
        if (body instanceof ServerPlayer player) {
            var held = VoidWell.Source.body(ManaData.available(player), ManaData.quality(player), away);
            if (held.pressure() > pressure) return new From(held, mana -> {
                long quanta = LooseManaPockets.quanta(Math.min(mana, ManaData.available(player)));
                if (quanta > 0 && ManaData.trySpend(player, LooseManaPockets.mana(quanta))) inside += quanta;
            });
        }
        double all = Math.max(body.getMaxHealth(), body.getHealth()) * Strike.HEALTH;
        double left = Math.clamp(body.getHealth() * Strike.HEALTH - leaving.getOrDefault(body, 0.0), 0, all);
        return new From(VoidWell.Source.vessel(left, all, away, Strike.OPENNESS), mana -> { if (mana > 0) leaving.merge(body, mana, Double::sum); });
    }

    /** Only what a body really loses is in the well. */
    private void feel() {
        for (var one : List.copyOf(leaving.entrySet())) {
            var body = one.getKey();
            int points = (int) (one.getValue() / Strike.HEALTH);
            if (!body.isAlive() || body.level() != world || distance(body.getBoundingBox()) >= radius() || !SpellSecurityPolicy.canAffectEntity(owner, body)) leaving.remove(body);
            else if (points > 0) {
                leaving.merge(body, -points * Strike.HEALTH, Double::sum);
                double before = body.getHealth() + body.getAbsorptionAmount();
                int safe = body.invulnerableTime;
                body.invulnerableTime = 0;
                body.hurt(world.damageSources().magic(), points);
                body.invulnerableTime = safe;
                gain(LooseManaPockets.quanta(Math.clamp(before - Math.max(0, body.getHealth()) - body.getAbsorptionAmount(), 0, points) * Strike.HEALTH));
            }
        }
    }
}
