package vectorregnum.neoforge;

import com.mojang.authlib.GameProfile;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPromise;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.ChannelAttributes;
import net.neoforged.neoforge.network.registration.NetworkPayloadSetup;
import net.neoforged.neoforge.network.registration.NetworkChannel;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.api.v1.StoryEvent;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.core.presentation.PresentationElement;
import vectorregnum.neoforge.api.v1.VectorRegnumApi;
import vectorregnum.neoforge.presentation.CirclePreviewPayload;
import vectorregnum.neoforge.presentation.SettledImpactPayload;
import vectorregnum.neoforge.progression.ProgressionSpellLibrary;

@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class SettledImpactGameTests {
    private static final double MANA = 2_000;
    private static final double EPS = .0001;

    @GameTest(template = "empty", timeoutTicks = 95, batch = "settled_impact_renamed")
    public void renamedAuthoredBlastUsesActualColliderAndSeparateAreaCenter(GameTestHelper test) {
        trial(test, blast("Cinder Orchard", PresentationElement.FIRE, 3, 3),
                PresentationElement.FIRE, 3, 3, 4, true, false, false);
    }

    @GameTest(template = "empty", timeoutTicks = 95, batch = "settled_impact_changed")
    public void ordinaryOperandsChangeSettledStrengthAreaAndElement(GameTestHelper test) {
        trial(test, blast("Harbor Pressure", PresentationElement.WATER, 5, 5),
                PresentationElement.WATER, 5, 5, 6, true, false, false);
    }

    @GameTest(template = "empty", timeoutTicks = 95, batch = "settled_impact_distinct")
    public void independentlyAuthoredDirectedLightningUsesTheSameOptionalCue(GameTestHelper test) {
        trial(test, author("Blue Needle", List.of(sigil(0, "ORIGIN_SELF"), sigil(1, "LOOK_VECTOR"),
                        sigil(2, "ELEMENT_LIGHTNING"), sigil(3, "SHAPE_PROJECTILE"),
                        sigil(4, "SET_MAGNITUDE", 2), sigil(5, "APPLY_DAMAGE"), sigil(6, "EXECUTE"))),
                PresentationElement.LIGHTNING, 0, 2, 5, true, false, false);
    }

    @GameTest(template = "empty", timeoutTicks = 95, batch = "settled_impact_local")
    public void independentlyAuthoredLocalDamageHasRadiusButNoInventedRay(GameTestHelper test) {
        trial(test, author("Granite Tuning Fork", List.of(sigil(0, "ORIGIN_SELF"), sigil(1, "SHAPE_AURA"),
                        sigil(2, "SELECT_NEARBY_ENTITIES", 4.5), sigil(3, "FILTER_HOSTILE"),
                        sigil(4, "SET_TARGET_LIMIT", 1), sigil(5, "ELEMENT_EARTH"),
                        sigil(6, "SET_MAGNITUDE", 2.5), sigil(7, "APPLY_DAMAGE"), sigil(8, "EXECUTE"))),
                PresentationElement.EARTH, 4.5, 2.5, 4, true, false, true);
    }

    @GameTest(template = "empty", timeoutTicks = 95, batch = "settled_impact_occluded")
    public void occlusionDuringWindupRefundsAndPublishesNoImpact(GameTestHelper test) {
        trial(test, blast("Occluded Cinder", PresentationElement.FIRE, 3, 3),
                PresentationElement.FIRE, 3, 3, 6, true, true, false);
    }

    @GameTest(template = "empty", timeoutTicks = 95, batch = "settled_impact_legacy")
    public void nonNegotiatedClientRetainsLegacyAutomaticCircleAndExplicitShow(GameTestHelper test) {
        trial(test, blast("Older Lantern", PresentationElement.FIRE, 3, 3),
                PresentationElement.FIRE, 3, 3, 6, false, false, false);
    }

    private static MagicCircle blast(String title, PresentationElement element, double power, double radius) {
        var original = LibraryEditableCircles.copy(ProgressionSpellLibrary.BY_ID.get("fireball"));
        return author(title, original.executionOrder().stream().map(sigil -> switch (sigil.type()) {
            case "VM_SEM_ELEMENT_FIRE" -> new PlacedSigil(sigil.coordinate(), "VM_SEM_ELEMENT_" + element.name());
            case "VM_SEM_SET_RADIUS" -> sigil.withParameters(List.of(CircleValue.number(radius)));
            case "VM_SEM_SET_MAGNITUDE" -> sigil.withParameters(List.of(CircleValue.number(power)));
            default -> sigil;
        }).toList());
    }

    private static MagicCircle author(String title, List<PlacedSigil> sigils) {
        return new MagicCircle(MagicCircle.CURRENT_SCHEMA_VERSION, UUID.randomUUID().toString(), title, 2, 8, sigils);
    }

    private static PlacedSigil sigil(int index, String type, double... numbers) {
        return new PlacedSigil(new CircleCoordinate(index / 8, index % 8),
                type.equals("EXECUTE") ? "EXECUTE" : "VM_SEM_" + type,
                java.util.Arrays.stream(numbers).mapToObj(CircleValue::number).toList());
    }

    private static void trial(GameTestHelper test, MagicCircle design, PresentationElement element,
            double radius, double power, int targetX, boolean upgraded, boolean occluded, boolean local) {
        var level = test.getLevel();
        var server = level.getServer();
        var identity = UUID.randomUUID();
        var cookie = CommonListenerCookie.createInitial(
                new GameProfile(identity, "impact" + identity.toString().substring(0,8)), false);
        var connection = new Connection(PacketFlow.SERVERBOUND);
        var embedded = new EmbeddedChannel(connection);
        var player = new ServerPlayer(server, level, cookie.gameProfile(), cookie.clientInformation());
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        var original = player.connection;
        player.setGameMode(GameType.SURVIVAL);
        player.setNoGravity(true);
        ManaData.setForTesting(player, MANA, MANA);
        var target = test.spawn(EntityType.HUSK, new BlockPos(targetX, 2, 3));
        target.setNoAi(true);
        target.setNoGravity(true);
        var control = local ? test.spawn(EntityType.HUSK, new BlockPos(7, 2, 6)) : null;
        if (control != null) {
            control.setNoAi(true);
            control.setNoGravity(true);
        }
        var feet = Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(1,2,3)));
        player.moveTo(feet.x, feet.y, feet.z, -90, 0);
        player.lookAt(EntityAnchorArgument.Anchor.EYES, local ? feet.add(0, 1.62, -5)
                : target.getBoundingBox().getCenter());
        player.connection.teleport(feet.x, feet.y, feet.z, player.getYRot(), player.getXRot());
        player.setDeltaMovement(Vec3.ZERO);
        player.setKnownMovement(Vec3.ZERO);
        var optional = SettledImpactPayload.TYPE.id();
        var circleChannel = CirclePreviewPayload.TYPE.id();
        ChannelAttributes.setPayloadSetup(connection, new NetworkPayloadSetup(Map.of(ConnectionProtocol.PLAY,
                upgraded ? Map.of(optional, new NetworkChannel(optional, SettledImpactPayload.VERSION),
                        circleChannel, new NetworkChannel(circleChannel, NeoForgeNetworking.PROTOCOL_VERSION))
                        : Map.of(circleChannel, new NetworkChannel(circleChannel, NeoForgeNetworking.PROTOCOL_VERSION)))));
        var circles = new ArrayList<CirclePreviewPayload>();
        embedded.pipeline().addLast("settled_impact_authored_circle", new ChannelOutboundHandlerAdapter() {
            @Override public void write(ChannelHandlerContext context, Object message, ChannelPromise promise)
                    throws Exception {
                if (message instanceof ClientboundCustomPayloadPacket packet
                        && packet.payload() instanceof CirclePreviewPayload circle) circles.add(circle);
                context.write(message, promise);
            }
        });
        List<SettledImpactPayload> observed = new ArrayList<>();
        List<Integer> openEscrowsAtSend = new ArrayList<>();
        new ServerGamePacketListenerImpl(server, connection, player, cookie) {
            @Override public void send(CustomPacketPayload message) {
                if (message instanceof SettledImpactPayload impact) {
                    observed.add(impact);
                    openEscrowsAtSend.add(CastingResourceService.activeCount(player.getUUID()));
                } else super.send(message);
            }
        };
        List<StoryEvent> terminals = new ArrayList<>();
        var listener = VectorRegnumApi.registry().registerStoryListener(
                "vector_regnum:settled_impact_" + identity.toString().substring(0, 8), event -> {
                    if (event.actorId().equals(identity) && event.kind().equals("vector_regnum:spell_terminal"))
                        terminals.add(event);
                });
        var wall = new BlockPos(3,2,3);
        Runnable cleanup = () -> {
            listener.close();
            player.connection = original;
            server.getPlayerList().remove(player);
            target.discard();
            if (control != null) control.discard();
            if (occluded) {
                test.setBlock(wall, Blocks.AIR);
                test.setBlock(wall.above(), Blocks.AIR);
            }
        };
        try {
            test.assertTrue(player.connection.hasChannel(CirclePreviewPayload.TYPE) && !player.isCreative()
                    && !server.getPlayerList().isOp(player.getGameProfile()),
                    "an ordinary survival payer receives the separately negotiated circle channel");
            test.assertValueEqual(player.connection.hasChannel(SettledImpactPayload.TYPE), upgraded,
                    "optional generic impact capability is exact");
            var eye = player.getEyePosition();
            var end = eye.add(player.getViewVector(1).scale(8));
            var picked = ProjectileUtil.getEntityHitResult(player, eye, end, new AABB(eye, end).inflate(1),
                    e -> e instanceof LivingEntity living && living.isAlive(), eye.distanceToSqr(end));
            test.assertTrue(local ? picked == null : picked != null && picked.getEntity() == target,
                    "directed aim hits the exact body; the local case deliberately aims elsewhere");
            var exactHit = picked == null ? null : picked.getLocation();
            var bodyStart = target.position();
            var areaCenter = bodyStart.add(0, target.getBbHeight() * .5, 0);
            float health = target.getHealth();
            float outsideHealth = control == null ? 0 : control.getHealth();
            double balance = ManaData.available(player);
            CircleAuthoringService.session(player).replaceDraft(design);
            CircleAuthoringService.show(player);
            test.assertValueEqual(circles.size(), 1, "explicit authored editor/show preview remains");
            circles.clear();
            var quote = CircleAuthoringService.quote(player, CastingMethod.BARE).orElseThrow().finalCost();
            test.assertTrue(quote.mana() > 0, "the normal authored quote is not free");
            test.assertTrue(CircleAuthoringService.cast(player), "ordinary authored draft cast admitted");
            test.assertValueEqual(CastingResourceService.activeCount(identity), 1, "one active reservation");
            close(test, ManaData.available(player), balance - quote.mana() - quote.upkeep(),
                    "exact full paid authored quote held through wind-up");
            test.assertTrue(observed.isEmpty(), "no optional impact during paid wind-up");
            test.assertValueEqual(circles.size(), upgraded ? 0 : 1,
                    "only older clients fall back to an automatic authored circle");
            if (occluded) {
                test.setBlock(wall, Blocks.STONE);
                test.setBlock(wall.above(), Blocks.STONE);
            }
            int observedAfter = Math.max(1, (int) Math.ceil(quote.castingTime())) + 19;
            test.runAfterDelay(observedAfter, () -> {
                try {
                    test.assertValueEqual(circles.size(), upgraded ? 0 : 1,
                            "terminal state does not append another automatic preview");
                    test.assertValueEqual(CastingResourceService.activeCount(identity), 0, "reservation is closed");
                    test.assertValueEqual(terminals.stream().map(StoryEvent::outcome).toList(),
                            occluded ? List.of("unloaded_target") : List.of("success"), "one authoritative terminal");
                    if (occluded) {
                        close(test, ManaData.available(player), balance, "occlusion refunds the exact paid quote");
                        close(test, target.getHealth(), health, "the blocked target receives no damage");
                        test.assertTrue(observed.isEmpty(), "rejected cast emitted no optional cue");
                    } else {
                        close(test, ManaData.available(player), balance - quote.mana(),
                                "exact settled base cost with unused upkeep refunded");
                        var kind = vectorregnum.core.Element.valueOf(element.name());
                        var body = SpellStrikes.body(target);
                        double energy = vectorregnum.core.physics.Strike.energy(power);
                        var law = local ? vectorregnum.core.physics.Strike.place(kind, power, energy, 1, 0, body)
                                : radius == 0 ? vectorregnum.core.physics.Strike.bolt(kind, power, energy, SpellStrikes.distance(player, target), body)
                                : vectorregnum.core.physics.Strike.blast(kind, power, energy, 1, Math.min(8, radius), body);
                        double expectedDrop = law.points() + (kind == vectorregnum.core.Element.FIRE ? law.lingering() / vectorregnum.core.physics.Strike.HEALTH % 1 : 0);
                        // What burns may have hurt a few times by now, and nobody loses more health than they have.
                        double atOnce = expectedDrop;
                        expectedDrop = Math.min(health, expectedDrop + (kind == vectorregnum.core.Element.FIRE ? Math.rint(health - target.getHealth() - expectedDrop) : 0));
                        test.assertTrue(expectedDrop - atOnce <= Math.floor(law.lingering() / vectorregnum.core.physics.Strike.HEALTH), "no more burning than its heat");
                        double actualDrop = health - target.getHealth();
                        close(test, actualDrop, expectedDrop, "the real body takes up what the law says");
                        if (control != null) close(test, control.getHealth(), outsideHealth, "outside control untouched");
                        if (upgraded) {
                            test.assertValueEqual(observed.size(), 1, "one measured cue for the committed effect");
                            test.assertValueEqual(openEscrowsAtSend, List.of(0), "cue follows consumption");
                            var trace = observed.getFirst();
                            test.assertValueEqual(trace.dimension(), level.dimension().location(), "actual dimension");
                            test.assertValueEqual(trace.kind(), local ? SettledImpactPayload.Kind.LOCAL
                                    : SettledImpactPayload.Kind.DIRECTED, "actual effect kind, not the draft name");
                            test.assertValueEqual(trace.element(), element, "actual authored element");
                            test.assertValueEqual(trace.medium(), SettledImpactPayload.Medium.AIR, "loaded contact medium");
                            close(test, trace.radius(), radius, "effective committed area radius");
                            close(test, trace.strength(), !local && radius > 0 ? vectorregnum.core.physics.Strike.strength(energy)
                                    : SettledCastPresentation.measuredStrength(Math.min(health, atOnce), law.speed(), body.mass()), "a blast is as strong as its energy, a strike as what really changed");
                            if (local) {
                                test.assertTrue(trace.start().distanceToSqr(feet) < EPS
                                        && trace.impact().equals(trace.start()) && trace.areaCenter().equals(trace.start())
                                        && trace.visualTicks() == 0, "true caster-centred area has no synthetic flight");
                            } else {
                                test.assertTrue(trace.start().distanceToSqr(eye) < EPS
                                        && trace.impact().distanceToSqr(exactHit) < EPS,
                                        "cue carries the actual ray length and hit, not its nominal range");
                                test.assertTrue(trace.areaCenter().distanceToSqr(radius == 0 ? exactHit : areaCenter) < EPS,
                                        "ray hit and blast center come from their distinct world positions");
                                if (radius > 0) {
                                    test.assertTrue(trace.impact().distanceToSqr(trace.areaCenter()) > .02,
                                            "the blast center did not replace the exact collider");
                                    test.assertTrue(radius == 5 ? trace.start().distanceTo(trace.impact()) > 4 : trace.start().distanceTo(trace.impact()) < 3,
                                            "variants differ in actual travel length");
                                }
                            }
                        } else test.assertTrue(observed.isEmpty(), "older clients never receive an unnegotiated cue");
                    }
                } finally { cleanup.run(); }
                test.succeed();
            });
        } catch (RuntimeException | AssertionError failure) {
            cleanup.run();
            throw failure;
        }
    }

    private static void close(GameTestHelper test, double actual, double expected, String description) {
        test.assertTrue(Math.abs(actual - expected) < EPS, description + ": expected " + expected + ", got " + actual);
    }
}
