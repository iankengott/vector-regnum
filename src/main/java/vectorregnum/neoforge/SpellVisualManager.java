package vectorregnum.neoforge;

import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import vectorregnum.core.EffectCommand;
import vectorregnum.core.Element;
import vectorregnum.core.physics.ThrownMatter;
import vectorregnum.core.physics.Strike;
import vectorregnum.core.security.WildMagicEnvelope;
import vectorregnum.core.circle.CircleDiagnostic;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.NestedCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.core.presentation.PresentationElement;
import vectorregnum.core.presentation.PresentationParticleStyle;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;
import vectorregnum.neoforge.presentation.CastStagePayload;
import vectorregnum.neoforge.presentation.CirclePreviewPayload;
import vectorregnum.neoforge.presentation.ServerTraces;
import vectorregnum.neoforge.presentation.SpellAuraPayload;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.stream.Collectors;

/**
 * Turns deterministic core effect commands into authoritative world changes and
 * compact trace events. This manager never spawns vanilla particles: every
 * visual is a bounded payload that each receiving client renders through its
 * own presentation backend (Quasar motifs under Veil, guarded built-in
 * fallback otherwise).
 */
public final class SpellVisualManager {
    static final int DEV_SHOWCASE_DURATION_TICKS = 300;
    static final int MAX_ACTIVE_VISUALS = 96;
    private static final double PROJECTILE_RANGE = 24.75;
    private static final List<ActiveVisual> ACTIVE = new ArrayList<>();
    private static boolean initialized;

    private SpellVisualManager() {
    }

    public static void initialize() {
        initialized = true;
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        tick(server);
        SpellStrikes.watchFires();
        SpellFlights.tick();
        SpellAuras.tick();
        ServerTraces.flush(server);
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        ACTIVE.clear();
        SpellFlights.clear();
        ServerTraces.clear();
        SpellAuras.clear();
        initialized = false;
    }

    public static void apply(ServerPlayer caster, EffectCommand command) { apply(caster, command, 0); }

    /** @param spilled mana that got out of a spell that came apart */
    static void apply(ServerPlayer caster, EffectCommand command, double spilled) {
        if (caster == null || command == null) return;
        boolean room = ACTIVE.size() < MAX_ACTIVE_VISUALS;
        switch (command) {
            case EffectCommand.Projectile projectile -> {
                shoot(caster, projectile);
                ServerTraces.sound(caster, SoundEvents.BLAZE_SHOOT, Strike.loudness(projectile.energy()), 1.15F);
            }
            case EffectCommand.Aura aura -> {
                if (SpellWell.opens(aura.element().orElse(Element.ARCANE))) SpellWell.open(caster, aura.element().get(), List.of(caster.getBoundingBox().getCenter()), aura.energy());
                else if (room) ACTIVE.add(new AuraVisual(caster, aura));
                else LooseMana.get(caster.serverLevel()).spill(caster.getBoundingBox().getCenter(), aura.energy());
                ServerTraces.sound(caster, SoundEvents.AMETHYST_BLOCK_RESONATE, Strike.loudness(aura.energy()), 0.8F);
            }
            case EffectCommand.WildMagic wildMagic -> {
                if (!room) {
                    if (spilled > 0) LooseMana.get(caster.serverLevel()).spill(caster.getBoundingBox().getCenter(), spilled);
                    return;
                }
                ACTIVE.add(new WildMagicVisual(caster, wildMagic, spilled));
                ServerTraces.sound(caster, SoundEvents.EVOKER_PREPARE_SUMMON, Math.max(.4F, Strike.loudness(spilled)), 0.65F);
            }
        }
    }

    /** Matter flies as fast as its weight lets it. Light, a discharge or raw mana is at the end of its way at once. */
    private static void shoot(ServerPlayer caster, EffectCommand.Projectile command) {
        var element = command.element().orElse(Element.ARCANE);
        double power = command.magnitude(), margin = Math.clamp(command.radius(), .4, 2.5);
        var matter = ThrownMatter.of(element, power, command.energy());
        var eye = toMinecraft(command.origin());
        SpellFlights.launch(caster, element, matter == null ? new ThrownMatter(0, .16 + .04 * Math.min(4, power), PROJECTILE_RANGE) : matter, command.energy(),
                toMinecraft(command.origin()), toMinecraft(command.direction()), PROJECTILE_RANGE, margin, landing -> {
                    if (SpellWell.opens(element)) {
                        // It opens where it ends, whether somebody is there or not.
                        SpellWell.open(caster, element, List.of(landing.at().add(landing.normal().scale(.1))), command.energy());
                        return false;
                    }
                    if (landing.body() == null || !(landing.body().getEntity() instanceof LivingEntity target) || !SpellSecurityPolicy.canAffectEntity(caster, target)) return false;
                    SpellStrikes.deliver(caster, target, element, Strike.bolt(element, power, command.energy(), landing.at().distanceTo(eye), SpellStrikes.body(target)),
                            landing.normal().scale(-1));
                    return false;
                });
    }

    public static void startShowcase(ServerPlayer player) {
        ServerLevel world = player.serverLevel();
        Vec3 forward = player.getViewVector(1.0F).normalize();
        Vec3 horizontal = forward.cross(new Vec3(0.0, 1.0, 0.0));
        Vec3 right = horizontal.lengthSqr() < 1.0e-6
                ? new Vec3(1.0, 0.0, 0.0) : horizontal.normalize();
        Vec3 up = right.cross(forward).normalize();
        Vec3 center = player.getEyePosition().add(forward.scale(5.0));
        ServerTraces.circlePreview(world, new CirclePreviewPayload(
                ServerTraces.nextInstanceId(), true,
                center.x, center.y, center.z, right.x, right.y, right.z,
                up.x, up.y, up.z,
                List.of(2.25F, 1.45F), 32, List.of(),
                DEV_SHOWCASE_DURATION_TICKS, world.getGameTime()));
    }

    public static void showAuthoredCircle(ServerPlayer player, MagicCircle circle,
            List<CircleDiagnostic> diagnostics, double rimLoad) {
        broadcastPreview(player, circle, diagnostics, rimLoad, null, null);
    }

    public static void showAuthoredCircleAt(ServerPlayer player, MagicCircle circle,
            List<CircleDiagnostic> diagnostics, double rimLoad, Vec3 center) {
        broadcastPreview(player, circle, diagnostics, rimLoad, center, null);
    }

    /** Draws a fixed editor preview parallel to a server-captured block face. */
    public static void showAuthoredCircleOnFace(ServerPlayer player, MagicCircle circle,
            List<CircleDiagnostic> diagnostics, double rimLoad, Vec3 center, Direction face) {
        broadcastPreview(player, circle, diagnostics, rimLoad, center, face);
    }

    private static void tick(MinecraftServer server) {
        Iterator<ActiveVisual> iterator = ACTIVE.iterator();
        while (iterator.hasNext()) {
            ActiveVisual visual = iterator.next();
            try {
                if (!visual.tick()) {
                    iterator.remove();
                }
            } catch (RuntimeException exception) {
                VectorRegnumMod.LOGGER.error("Visual effect failed and was removed", exception);
                iterator.remove();
            }
        }
    }

    /** Broadcasts one verified circle descriptor; the client animates it locally. */
    private static void broadcastPreview(ServerPlayer player, MagicCircle circle,
            List<CircleDiagnostic> diagnostics, double rimLoad, Vec3 anchoredCenter, Direction anchorFace) {
        ServerLevel world = player.serverLevel();
        Vec3 forward;
        Vec3 right;
        Vec3 up;
        if (anchorFace == null) {
            forward = player.getViewVector(1.0F).normalize();
            Vec3 horizontal = forward.cross(new Vec3(0.0, 1.0, 0.0));
            right = horizontal.lengthSqr() < 1.0e-6
                    ? new Vec3(1.0, 0.0, 0.0) : horizontal.normalize();
            up = right.cross(forward).normalize();
        } else {
            forward = new Vec3(anchorFace.getStepX(), anchorFace.getStepY(),
                    anchorFace.getStepZ());
            Vec3 referenceUp = Math.abs(forward.y) > 0.9
                    ? new Vec3(0.0, 0.0, 1.0) : new Vec3(0.0, 1.0, 0.0);
            right = referenceUp.cross(forward).normalize();
            up = forward.cross(right).normalize();
        }
        Vec3 center = authoredPreviewCenter(player.getEyePosition(), forward,
                anchoredCenter, anchorFace != null);
        // Each edit redraws the page in the author's hands. A cast at a place of its own leaves the others alone.
        long id = anchoredCenter == null || anchorFace != null ? editorPreview(player.getUUID()) : ServerTraces.nextInstanceId();
        ServerTraces.circlePreview(world, describe(id, circle, diagnostics,
                rimLoad, center, right, up, world.getGameTime()));
    }

    /** One drawing for each author, out of the way of the numbers counted up from one. */
    static long editorPreview(java.util.UUID author) {
        return (author.getMostSignificantBits() ^ author.getLeastSignificantBits()) >>> 2 | 1L << 62;
    }

    /** A page still to be described, and the position that holds it. */
    private record Inside(MagicCircle circle, int parent, int position, int depth) { }

    /** Everything one page shows, within what a preview may hold. */
    static CirclePreviewPayload describe(long id, MagicCircle circle, List<CircleDiagnostic> diagnostics,
            double rimLoad, Vec3 center, Vec3 right, Vec3 up, long seed) {
        Set<vectorregnum.core.circle.CircleCoordinate> errors = diagnostics.stream()
                .filter(diagnostic -> diagnostic.severity() == CircleDiagnostic.Severity.ERROR)
                .flatMap(diagnostic -> diagnostic.location().stream())
                .collect(Collectors.toUnmodifiableSet());
        int ringCount = Math.min(circle.ringCount(), CirclePreviewPayload.MAX_RINGS);
        List<Float> radii = new ArrayList<>(ringCount);
        for (int ring = 0; ring < ringCount; ring++) {
            radii.add((float) radius(ring, circle));
        }
        List<CirclePreviewPayload.SigilDot> own = List.of();
        List<CirclePreviewPayload.NestedPage> nested = new ArrayList<>();
        int room = CirclePreviewPayload.MAX_SIGILS, included = 0;
        // Shallow pages come first, so a deep one never takes their place.
        var open = new ArrayDeque<Inside>();
        open.add(new Inside(circle, -1, 0, 0));
        for (int index = -1; !open.isEmpty(); index++) {
            var page = open.remove();
            List<CirclePreviewPayload.SigilDot> sigils = new ArrayList<>();
            for (PlacedSigil placed : page.circle().executionOrder()) {
                if (sigils.size() >= room) break;
                int visual = index < 0 && errors.contains(placed.coordinate())
                        ? CirclePreviewPayload.VISUAL_FAULT : visualFor(placed.type());
                var inner = NestedCircle.in(placed);
                if (inner != null && page.depth() < CirclePreviewPayload.MAX_DEPTH
                        && included < CirclePreviewPayload.MAX_NESTED) {
                    included++;
                    open.add(new Inside(inner, index, sigils.size(), page.depth() + 1));
                    if (visual != CirclePreviewPayload.VISUAL_FAULT) visual = CirclePreviewPayload.VISUAL_CIRCLE;
                }
                sigils.add(new CirclePreviewPayload.SigilDot(placed.coordinate().ring(),
                        placed.coordinate().clockwiseSlot(), visual, CirclePreviewPayload.sendableId(placed.type())));
            }
            room -= sigils.size();
            if (index < 0) own = sigils;
            else nested.add(new CirclePreviewPayload.NestedPage(page.parent(), page.position(),
                    page.circle().ringCount(), page.circle().slotsPerRing(), sigils));
        }
        return new CirclePreviewPayload(id, false,
                center.x, center.y, center.z, right.x, right.y, right.z, up.x, up.y, up.z,
                radii, Math.min(circle.slotsPerRing(), CirclePreviewPayload.MAX_SLOTS_PER_RING),
                own, DEV_SHOWCASE_DURATION_TICKS, seed, (float) rimLoad, nested);
    }

    static Vec3 authoredPreviewCenter(Vec3 eye, Vec3 forward, Vec3 anchor, boolean fixedFace) {
        // The topology diagram is a preview, not the spell's execution origin.
        // Capture it ahead of eye-origin casts instead of emitting at the camera.
        if (anchor == null || (!fixedFace && anchor.distanceToSqr(eye) < 1.0e-8)) {
            return eye.add(forward.scale(5.0));
        }
        return anchor;
    }

    static int visualFor(String sigil) {
        // The shared semantic sigils mean the same as their older twins, so they look the same.
        String type = sigil.startsWith("VM_SEM_") ? sigil.substring("VM_SEM_".length()) : sigil;
        if (type.startsWith("ELEMENT_")) {
            return Element.fromId(type.substring("ELEMENT_".length()))
                    .map(SpellVisualManager::visualForElement)
                    .orElse(CirclePreviewPayload.VISUAL_DEFAULT);
        }
        if (type.equals("EXECUTE")) return CirclePreviewPayload.VISUAL_EXECUTE;
        if (type.startsWith("SHAPE_")) return CirclePreviewPayload.VISUAL_SHAPE;
        return CirclePreviewPayload.VISUAL_DEFAULT;
    }

    private static int visualForElement(Element element) {
        return switch (element) {
            case FIRE -> CirclePreviewPayload.VISUAL_FIRE;
            case ICE -> CirclePreviewPayload.VISUAL_ICE;
            case VOID -> CirclePreviewPayload.VISUAL_VOID;
            case WATER -> CirclePreviewPayload.VISUAL_WATER;
            case AIR -> CirclePreviewPayload.VISUAL_AIR;
            case EARTH -> CirclePreviewPayload.VISUAL_EARTH;
            case LIGHTNING -> CirclePreviewPayload.VISUAL_LIGHTNING;
            case TIME -> CirclePreviewPayload.VISUAL_TIME;
            case SPACE -> CirclePreviewPayload.VISUAL_SPACE;
            case LIGHT -> CirclePreviewPayload.VISUAL_LIGHT;
            case DARK -> CirclePreviewPayload.VISUAL_DARK;
            case NATURE -> CirclePreviewPayload.VISUAL_NATURE;
            case SOUND -> CirclePreviewPayload.VISUAL_SOUND;
            case ARCANE -> CirclePreviewPayload.VISUAL_DEFAULT;
        };
    }

    private static double radius(int ring, MagicCircle circle) {
        double step = 2.2 / Math.max(1, circle.ringCount());
        return 2.6 - ring * step;
    }

    private interface ActiveVisual {
        boolean tick();
    }

    private static boolean casterAvailable(ServerPlayer caster, ServerLevel world) {
        return caster != null && !caster.isRemoved() && caster.isAlive()
                && caster.serverLevel() == world
                && SpellCasters.isCurrent(caster)
                && world.isLoaded(caster.blockPosition());
    }

    static PresentationElement trailElement(Element element) {
        return switch (element) {
            case FIRE -> PresentationElement.FIRE;
            case ICE -> PresentationElement.ICE;
            case VOID -> PresentationElement.VOID;
            case ARCANE -> PresentationElement.ARCANE;
            case WATER -> PresentationElement.WATER;
            case AIR -> PresentationElement.AIR;
            case EARTH -> PresentationElement.EARTH;
            case LIGHTNING -> PresentationElement.LIGHTNING;
            case TIME -> PresentationElement.TIME;
            case SPACE -> PresentationElement.SPACE;
            case LIGHT -> PresentationElement.LIGHT;
            case DARK -> PresentationElement.DARK;
            case NATURE -> PresentationElement.NATURE;
            case SOUND -> PresentationElement.SOUND;
        };
    }

    /**
     * Work that spreads from the caster. The spell gives it the same energy every tick, so the area it has reached grows
     * evenly and its edge gets slower: half the way takes a quarter of the time. Everybody is struck once, when it
     * comes to them.
     */
    private static final class AuraVisual implements ActiveVisual {
        private static final int SPREADS = 32;
        private final ServerPlayer caster;
        private final ServerLevel world;
        private final Vec3 center;
        private final Element element;
        private final double targetRadius;
        private final double magnitude, energy;
        /** What nobody has taken up yet. */
        private double left;
        private final Set<java.util.UUID> struck = new java.util.HashSet<>();
        private int age;

        private AuraVisual(ServerPlayer caster, EffectCommand.Aura command) {
            this.caster = caster;
            this.world = caster.serverLevel();
            this.center = toMinecraft(command.origin()).add(0.0, -1.35, 0.0);
            this.element = command.element().orElse(Element.ARCANE);
            this.targetRadius = Math.max(1.0, Math.min(command.radius(), 12.0));
            this.magnitude = command.magnitude();
            this.energy = this.left = command.energy();
            long shown = SpellAuras.reach(world, center, targetRadius, () -> energy, trailElement(element), SPREADS, SPREADS + 1, null, () -> casterAvailable(caster, world));
            // Clients that do not know the edge grow a plain ring. It takes half its time to get there.
            ServerTraces.ring(this.world, shown, this.center, (float) this.targetRadius,
                    trailElement(this.element), 2 * SPREADS, Math.max(.2F, Strike.width(energy)));
        }

        @Override
        public boolean tick() {
            if (!casterAvailable(caster, world) || ++age > SPREADS) return false;
            double reached = targetRadius * Math.sqrt(age / (double) SPREADS);
            var waiting = world.getEntitiesOfClass(LivingEntity.class, new AABB(center, center).inflate(targetRadius),
                    entity -> entity != caster && entity.isAlive() && !struck.contains(entity.getUUID())
                            && SpellReach.within(center, targetRadius, entity) && SpellSecurityPolicy.canAffectEntity(caster, entity));
            // Everybody still in its reach gets an equal part of what is left, so it is shared however they move.
            double part = left / Math.max(1, waiting.size());
            for (LivingEntity target : waiting) {
                if (!SpellReach.within(center, reached, target)) continue;
                struck.add(target.getUUID());
                left -= part;
                var way = target.getBoundingBox().getCenter().subtract(center).multiply(1, 0, 1);
                SpellStrikes.deliver(caster, target, element, Strike.place(element, magnitude, part, part / energy, way.length(), SpellStrikes.body(target)), way);
            }
            return true;
        }
    }

    private static final class WildMagicVisual implements ActiveVisual {
        private static final int CADENCE_TICKS = 4;
        /** The older traces carry it too. Clients that are told what went off leave them out. */
        private final long id = ServerTraces.nextInstanceId();
        private final ServerPlayer caster;
        private final ServerLevel world;
        private final EffectCommand.WildMagic command;
        private final SplittableRandom random;
        private final Vec3 origin;
        private final Vec3 violentDirection;
        private final WildMagicEnvelope envelope;
        /** Mana that got out. It is loose now and does what loose mana does. Nothing else is done to the caster. */
        private final double spilled;
        private int age;

        private WildMagicVisual(ServerPlayer caster, EffectCommand.WildMagic command, double spilled) {
            this.spilled = spilled;
            this.caster = caster;
            this.world = caster.serverLevel();
            this.command = command;
            this.envelope = command.envelope();
            this.random = new SplittableRandom(command.variationSeed());
            this.origin = command.origin().map(SpellVisualManager::toMinecraft)
                    .orElse(caster.getEyePosition());
            this.violentDirection = randomDirection(random);
        }

        @Override
        public boolean tick() {
            if (age++ >= envelope.durationTicks() || !casterAvailable(caster, world)) {
                return false;
            }
            if (age == 1) goOff();
            if (age % CADENCE_TICKS != 0) {
                return true;
            }
            switch (command.category()) {
                case INTERNAL_MANA_DETONATION -> ServerTraces.burst(world, id,
                        new Vec3(caster.getX(), caster.getY() + caster.getBbHeight() * 0.6,
                                caster.getZ()),
                        PresentationParticleStyle.TOTEM, PresentationElement.ARCANE,
                        1.2F, Math.max(.2F, Strike.width(spilled)), 8);
                case UNSTRUCTURED_ELEMENT_BURST -> {
                    List<Vec3> points = new ArrayList<>(envelope.targetLimit());
                    for (int i = 0; i < envelope.targetLimit(); i++) {
                        points.add(origin.add(randomDirection(random)
                                .scale(0.4 + random.nextDouble() * envelope.radius())));
                    }
                    ServerTraces.burstAll(world, id, points, PresentationParticleStyle.WITCH,
                            PresentationElement.VOID, 0.25F, 0.7F, 10);
                }
                case VIOLENT_MISCAST -> {
                    Vec3 tip = origin.add(violentDirection.scale(
                            Math.min(envelope.radius(), age * 0.48)));
                    ServerTraces.beam(world, id, origin, tip,
                            PresentationParticleStyle.LARGE_SMOKE, PresentationElement.VOID,
                            0.3F, 10, 0.8F);
                    ServerTraces.beam(world, id, origin, tip,
                            PresentationParticleStyle.MOTES, PresentationElement.FIRE,
                            0.15F, 10, 0.6F);
                }
                case COERCIVE_ATTENTION -> ServerTraces.ring(world,
                        origin.add(0, -.8, 0), (float) envelope.radius(),
                        PresentationElement.ARCANE, 10, .8F);
            }
            return true;
        }

        /** What really happens happens once, and is told once. */
        private void goOff() {
            var element = command.element().map(SpellVisualManager::trailElement).orElse(PresentationElement.ARCANE);
            switch (command.category()) {
                case INTERNAL_MANA_DETONATION -> {
                    SpellBursts.detonated(id, caster, spilled);
                    ServerTraces.burst(world, id, origin, PresentationParticleStyle.EXPLOSION,
                            PresentationElement.ARCANE, (float) envelope.radius(), Math.max(.2F, Strike.width(spilled)), 4);
                }
                case UNSTRUCTURED_ELEMENT_BURST -> SpellBursts.escaped(id, world, origin, element, envelope.radius());
                case VIOLENT_MISCAST -> SpellBursts.miscast(id, world, origin, violentDirection.scale(envelope.radius()), element);
                case COERCIVE_ATTENTION -> { }
            }
        }
    }

    private static Vec3 randomDirection(SplittableRandom random) {
        for (int attempt = 0; attempt < 16; attempt++) {
            Vec3 vector = new Vec3(
                    random.nextDouble(-1.0, 1.0),
                    random.nextDouble(-0.6, 1.0),
                    random.nextDouble(-1.0, 1.0));
            if (vector.lengthSqr() > 1.0e-6) {
                return vector.normalize();
            }
        }
        return new Vec3(0.0, 1.0, 0.0);
    }

    private static Vec3 toMinecraft(vectorregnum.core.Vec3 vector) {
        return new Vec3(vector.x(), vector.y(), vector.z());
    }
}
