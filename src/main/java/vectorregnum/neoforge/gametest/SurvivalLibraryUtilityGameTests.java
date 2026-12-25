package vectorregnum.neoforge.gametest;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.ChannelAttributes;
import net.neoforged.neoforge.network.registration.NetworkChannel;
import net.neoforged.neoforge.network.registration.NetworkPayloadSetup;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.presentation.PresentationElement;
import vectorregnum.core.presentation.PresentationParticleStyle;
import vectorregnum.core.presentation.PresentationTraceKind;
import vectorregnum.neoforge.CastingResourceService;
import vectorregnum.neoforge.CircleAuthoringService;
import vectorregnum.neoforge.LibraryEditableCircles;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.NeoForgeNetworking;
import vectorregnum.neoforge.SpellMediaContent;
import vectorregnum.neoforge.TemporarySpellContent;
import vectorregnum.neoforge.editor.CircleEditorInteraction;
import vectorregnum.neoforge.editor.CircleEditorPayload;
import vectorregnum.neoforge.editor.CircleEditorSnapshotPayload;
import vectorregnum.neoforge.effect.PersistentEffectService;
import vectorregnum.neoforge.presentation.PresentationTracePayload;
import vectorregnum.neoforge.progression.ProgressionSpellLibrary;

/** Physically share and cast the editable primitive recipes, not the named spell implementations. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class SurvivalLibraryUtilityGameTests {
    private static final BlockPos AIM = new BlockPos(5, 3, 3);
    private static final BlockPos ORE = new BlockPos(4, 2, 5);
    private static final double MANA = 5000.0;
    private static final InteractionHand HAND = InteractionHand.MAIN_HAND;

    @GameTest(template = "empty", timeoutTicks = 82, batch = "survival_book_mage_light")
    public void copiedMageLightEmitsOnePersistentPaidLamp(GameTestHelper t) { prove(t, "mage_light", true); }

    @GameTest(template = "empty", timeoutTicks = 82, batch = "survival_book_excavate")
    public void copiedExcavateRemovesMundaneBlocksButKeepsContainer(GameTestHelper t) { prove(t, "excavate", false); }

    @GameTest(template = "empty", timeoutTicks = 82, batch = "survival_book_stoneweave")
    public void copiedStoneweaveChangesOnlyItsAimedBlock(GameTestHelper t) { prove(t, "stoneweave", false); }

    @GameTest(template = "empty", timeoutTicks = 82, batch = "survival_book_life_sense")
    public void copiedLifeSenseShowsVisibleLifePrivatelyWithoutSendingHiddenLife(GameTestHelper t) { prove(t, "life_sense", false); }

    @GameTest(template = "empty", timeoutTicks = 82, batch = "survival_book_ore_resonance")
    public void copiedOreResonanceShowsRealOrePrivatelyWithoutBreakingIt(GameTestHelper t) { prove(t, "ore_resonance", false); }

    private static void prove(GameTestHelper t, String id, boolean continuing) {
        var author = connect(t, "writer", new BlockPos(1, 2, 5));
        var reader = connect(t, "reader", new BlockPos(1, 2, 3));
        var rig = new Case(t, id, author, reader);
        rig.guard(() -> {
            var expected = LibraryEditableCircles.copy(ProgressionSpellLibrary.BY_ID.get(id));
            // Author is a normal player, not an admin using the template grant.
            command(t, author.player(), "circle new " + id);
            for (var step : expected.executionOrder()) {
                var pos = step.coordinate();
                String slot = pos.ring() + " " + pos.clockwiseSlot();
                command(t, author.player(), "circle place " + slot + " " + step.type());
                if (!step.parameters().isEmpty()) {
                    String parameters = step.parameters().stream().map(CircleEditorInteraction::formatParameter)
                            .collect(Collectors.joining(" "));
                    command(t, author.player(), "circle params " + slot + " " + parameters);
                }
            }
            var authored = CircleAuthoringService.session(author.player()).current();
            t.assertValueEqual(expected.executionOrder(), authored.executionOrder(), "all curated sigils/coordinates copied verbatim through ordinary UI inputs");
            t.assertTrue(author.player().getInventory().add(new ItemStack(SpellMediaContent.spellBook())),
                    "author supplies one real blank book");
            command(t, author.player(), "circle bind book");
            var item = equipBook(t, author.player());
            var identity = item.copy();

            // Actual drop and pickup convey one physical item, then a voluntary copy request.
            author.player().setItemInHand(HAND, ItemStack.EMPTY);
            var gift = author.player().drop(item, false, true);
            t.assertTrue(gift != null && gift.isAlive(), "the bound book exists physically in the world");
            gift.setNoPickUpDelay();
            gift.setPos(reader.player().position());
            gift.playerTouch(reader.player());
            t.assertValueEqual(0, author.player().getInventory().countItem(SpellMediaContent.spellBook()), "no duplicate retained by author");
            t.assertValueEqual(1, reader.player().getInventory().countItem(SpellMediaContent.spellBook()), "only one physically transferred book");
            t.assertTrue(ItemStack.matches(identity, equipBook(t, reader.player())), "pickup kept its exact binding");
            var prior = CircleAuthoringService.session(reader.player()).current();
            reader.player().connection.handleCustomPayload(new ServerboundCustomPayloadPacket(
                    new CircleEditorPayload("copy_held", "")));

            t.runAfterDelay(2, () -> rig.guard(() -> {
                var p = reader.player();
                var copied = CircleAuthoringService.session(p).current();
                t.assertTrue(!copied.id().equals(prior.id()) && !copied.id().equals(authored.id()),
                        "the actual copy packet changed only the reader's draft to its own identity");
                t.assertValueEqual(authored.executionOrder(), copied.executionOrder(), "physically copied draft carries the real ordinary recipe");
                t.assertValueEqual(MANA, ManaData.available(p), "copy does not cast, charge, or give mana");
                rig.setupWorld();
                var quote = CircleAuthoringService.quote(p, CastingMethod.BARE).orElseThrow();
                reader.traces().clear();
                author.traces().clear();
                command(t, p, "circle cast");
                t.assertTrue(Math.abs(MANA - quote.finalCost().mana() - quote.finalCost().upkeep() - ManaData.available(p)) < 1e-6,
                        "ordinary authored cast reserves the exact live quote");
                t.runAfterDelay(46, () -> rig.guard(() -> {
                    rig.effect();
                    double paid = quote.finalCost().mana() + (continuing ? quote.finalCost().upkeep() : 0);
                    t.assertTrue(paid > 0 && Math.abs(MANA - paid - ManaData.available(p)) < 1e-6,
                            "exact authored debit after settlement: " + id + " expected " + paid
                                    + ", actual " + (MANA - ManaData.available(p)));
                    t.assertValueEqual(0, CastingResourceService.activeCount(p.getUUID()), "no unsettled escrow");
                    t.assertValueEqual(authored, CircleAuthoringService.session(author.player()).current(), "other player's draft stays intact");
                    t.assertTrue(ItemStack.matches(identity, p.getMainHandItem()),
                            "ordinary cast uses the new draft, not the still-ready physical book");
                    rig.close();
                    t.succeed();
                }));
            }));
        });
    }

    private static final class Case {
        final GameTestHelper t;
        final String id;
        final Client author, reader;
        Pig seen, hidden;
        boolean closed;

        Case(GameTestHelper t, String id, Client author, Client reader) {
            this.t = t; this.id = id; this.author = author; this.reader = reader;
        }

        void setupWorld() {
            var p = reader.player();
            switch (id) {
                case "mage_light" -> t.setBlock(AIM, Blocks.STONE);
                case "excavate" -> {
                    t.setBlock(AIM, Blocks.COBBLESTONE);
                    t.setBlock(AIM.south(), Blocks.CHEST);
                }
                case "stoneweave" -> {
                    t.setBlock(AIM, Blocks.DIRT);
                    t.setBlock(AIM.south(), Blocks.DIRT);
                }
                case "life_sense" -> {
                    seen = t.spawn(EntityType.PIG, new BlockPos(4, 2, 2));
                    hidden = t.spawn(EntityType.PIG, new BlockPos(5, 2, 5));
                    for (Pig pig : List.of(seen, hidden)) {
                        pig.setNoGravity(true);
                        pig.setNoAi(true);
                        pig.setDeltaMovement(Vec3.ZERO);
                    }
                    t.setBlock(new BlockPos(3, 2, 4), Blocks.STONE);
                    t.setBlock(new BlockPos(3, 3, 4), Blocks.STONE);
                    t.assertTrue(p.hasLineOfSight(seen) && !p.hasLineOfSight(hidden), "fixture owns both a seen and truly screened ordinary living target");
                }
                case "ore_resonance" -> {
                    // More ore than one cast may show, farther away and read before the near one.
                    for (int i = 0; i < 40; i++) t.setBlock(new BlockPos(i % 8, 7, i / 8), Blocks.COAL_ORE);
                    t.setBlock(ORE, Blocks.DIAMOND_ORE);
                }
                default -> throw new IllegalArgumentException(id);
            }
        }

        void effect() {
            switch (id) {
                case "mage_light" -> {
                    t.assertBlockPresent(Blocks.STONE, AIM);
                    var light = TemporarySpellContent.mageLight();
                    t.assertBlockPresent(light, AIM.west());
                    t.assertTrue(t.getLevel().getBlockTicks().hasScheduledTick(t.absolutePos(AIM.west()), light),
                            "temporary authored output is actually scheduled to expire");
                    t.assertValueEqual(1, PersistentEffectService.ownedBy(reader.player()).size(), "one continuing paid effect");
                }
                case "excavate" -> {
                    t.assertBlockPresent(Blocks.AIR, AIM);
                    t.assertBlockPresent(Blocks.CHEST, AIM.south());
                }
                case "stoneweave" -> {
                    t.assertBlockPresent(Blocks.STONE, AIM);
                    t.assertBlockPresent(Blocks.DIRT, AIM.south());
                }
                case "life_sense" -> {
                    var points = requirePrivateTrace(PresentationTraceKind.SENSED_BODY);
                    t.assertTrue(includes(points, seen.getBoundingBox().getCenter()), "outline contains the real visible living target");
                    t.assertTrue(!includes(points, hidden.getBoundingBox().getCenter()), "the obstructed body was never sent to the caster");
                    t.assertTrue(seen.isAlive() && hidden.isAlive(), "outline is perception, not a world mutation");
                }
                case "ore_resonance" -> {
                    var points = requirePrivateTrace(PresentationTraceKind.SENSED_BLOCK);
                    t.assertTrue(includes(points, Vec3.atCenterOf(t.absolutePos(ORE))), "the nearest ore is among those shown");
                    t.assertValueEqual(32, points.size(), "one cast shows at most 32");
                    t.assertBlockPresent(Blocks.DIAMOND_ORE, ORE);
                }
                default -> throw new IllegalArgumentException(id);
            }
        }

        private List<Vec3> requirePrivateTrace(PresentationTraceKind kind) {
            List<Vec3> points = new ArrayList<>();
            for (var trace : reader.traces().stream().filter(value -> detectionTrace(value, kind)).toList()) {
                points.add(new Vec3(trace.x(), trace.y(), trace.z()));
                for (var point : trace.extraPoints()) points.add(new Vec3(point[0], point[1], point[2]));
            }
            t.assertTrue(!points.isEmpty(), "actual private detection trace received by the caster");
            t.assertTrue(author.traces().stream().noneMatch(trace -> detectionTrace(trace, kind)),
                    "a connected nearby bystander did not receive the detection result");
            return points;
        }

        void guard(Runnable action) {
            try { action.run(); }
            catch (RuntimeException | Error failure) {
                close();
                throw failure;
            }
        }

        void close() {
            if (closed) return;
            closed = true;
            if (seen != null) seen.discard();
            if (hidden != null) hidden.discard();
            for (Client client : List.of(reader, author)) {
                client.player().connection = client.original();
                t.getLevel().getServer().getPlayerList().remove(client.player());
            }
        }
    }

    private static boolean detectionTrace(PresentationTracePayload trace, PresentationTraceKind kind) {
        return trace.kind() == kind && trace.style() == PresentationParticleStyle.SPARK
                && trace.element() == PresentationElement.ARCANE && trace.durationTicks() == 100;
    }

    private static boolean includes(List<Vec3> points, Vec3 target) {
        return points.stream().anyMatch(point -> point.distanceToSqr(target) < .04);
    }

    private static ItemStack equipBook(GameTestHelper t, ServerPlayer p) {
        for (int i = 0; i < p.getInventory().items.size(); i++) {
            ItemStack current = p.getInventory().getItem(i);
            if (!current.is(SpellMediaContent.spellBook())) continue;
            if (i != p.getInventory().selected) {
                var held = p.getMainHandItem();
                p.setItemInHand(HAND, current);
                p.getInventory().setItem(i, held);
            }
            return current;
        }
        t.fail("real bound book not found in survival inventory");
        return ItemStack.EMPTY;
    }

    private static void command(GameTestHelper t, ServerPlayer p, String cmd) {
        try {
            int result = t.getLevel().getServer().getCommands().getDispatcher().execute(
                    "vectorregnum " + cmd, p.createCommandSourceStack().withPermission(0));
            t.assertValueEqual(1, result, "ordinary survival " + cmd);
        } catch (CommandSyntaxException e) {
            t.fail(cmd + ": " + e.getMessage());
        }
    }

    private record Client(ServerPlayer player, ServerGamePacketListenerImpl original, List<PresentationTracePayload> traces) {}

    private static Client connect(GameTestHelper t, String prefix, BlockPos local) {
        var world = t.getLevel();
        var server = world.getServer();
        var id = UUID.randomUUID();
        var cookie = CommonListenerCookie.createInitial(new GameProfile(id, prefix + id.toString().substring(0, 8)), false);
        var p = new ServerPlayer(server, world, cookie.gameProfile(), cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, p, cookie);
        p.setGameMode(GameType.SURVIVAL);
        t.assertTrue(!p.hasPermissions(2) && !p.isCreative(), "real connected nonoperator survival actor");
        var at = Vec3.atBottomCenterOf(t.absolutePos(local));
        p.moveTo(at.x, at.y, at.z, -90, 0);
        p.setNoGravity(true);
        p.setDeltaMovement(Vec3.ZERO);
        p.setKnownMovement(Vec3.ZERO);
        p.lookAt(EntityAnchorArgument.Anchor.EYES, p.getEyePosition().add(1, 0, 0));
        ManaData.setForTesting(p, MANA, MANA);

        var original = p.connection;
        var edit = CircleEditorPayload.TYPE.id();
        var snapshot = CircleEditorSnapshotPayload.TYPE.id();
        var trace = PresentationTracePayload.TYPE.id();
        var version = NeoForgeNetworking.PROTOCOL_VERSION;
        ChannelAttributes.setPayloadSetup(connection, new NetworkPayloadSetup(Map.of(ConnectionProtocol.PLAY, Map.of(
                edit, new NetworkChannel(edit, version), snapshot, new NetworkChannel(snapshot, CircleEditorSnapshotPayload.VERSION),
                trace, new NetworkChannel(trace, "1")))));
        List<PresentationTracePayload> traces = new ArrayList<>();
        new ServerGamePacketListenerImpl(server, connection, p, cookie) {
            @Override public void send(CustomPacketPayload payload) {
                if (payload instanceof PresentationTracePayload received) traces.add(received);
                else if (!(payload instanceof CircleEditorSnapshotPayload)) super.send(payload);
            }
        };
        t.assertTrue(p.connection.hasChannel(PresentationTracePayload.TYPE), "actor has the real presentation channel");
        return new Client(p, original, traces);
    }
}
