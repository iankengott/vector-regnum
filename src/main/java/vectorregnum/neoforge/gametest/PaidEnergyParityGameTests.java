package vectorregnum.neoforge.gametest;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.UUID;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.casting.CastQuote;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.circle.SpellArtifact;
import vectorregnum.core.circle.SpellArtifactPersistence;
import vectorregnum.core.physics.Energy;
import vectorregnum.neoforge.CastingResourceService;
import vectorregnum.neoforge.CircleAuthoringService;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.SpellMediaContent;
import vectorregnum.neoforge.SpellTabletBlockEntity;
import vectorregnum.neoforge.TemporarySpellContent;
import vectorregnum.neoforge.ThermalStorage;
import vectorregnum.neoforge.automation.AutomationContent;
import vectorregnum.neoforge.automation.AutomationRelayBlockEntity;

/** One real thermal program, using the same assertions through every supported survival ingress. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class PaidEnergyParityGameTests {
    private static final BlockPos FOCUS = new BlockPos(5, 2, 3);
    private static final BlockPos DEVICE = FOCUS.above();
    private static final BlockPos POWER = DEVICE.east();
    private static final InteractionHand HAND = InteractionHand.MAIN_HAND;
    private static final String ARTIFACT = "vector_regnum_artifact";
    private static final double FUNDS = 5000;
    private static final int NET_HEAT = 64 - 8;

    @GameTest(template = "empty", timeoutTicks = 90, batch = "parity_bare_energy")
    public void bareUsesTheSamePaidHeatToLightRoute(GameTestHelper t) {
        var p = setup(t);
        var quote = quote(p, CastingMethod.BARE);
        ok(t, p, "circle cast");
        reserved(t, p, FUNDS, quote);
        t.runAfterDelay(72, () -> finish(t, p, () -> {
            result(t, p, DEVICE, Energy.AMBIENT + NET_HEAT, FUNDS, quote);
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 200, batch = "parity_book_energy")
    public void boundBookUsesAndReusesTheSamePaidHeatToLightRoute(GameTestHelper t) {
        var p = setup(t);
        var book = bind(t, p, SpellMediaContent.spellBook(), "book");
        var original = stored(book);
        var quote = quote(p, CastingMethod.SPELLBOOK);
        clickAir(t, p);
        reserved(t, p, FUNDS, quote);
        t.assertTrue(p.getCooldowns().isOnCooldown(book.getItem()), "the real first book click installed its media cooldown");
        t.runAfterDelay(72, () -> {
            result(t, p, DEVICE, Energy.AMBIENT + NET_HEAT, FUNDS, quote);
            checkCopy(t, p, original, 1);
        });
        t.runAfterDelay(125, () -> {
            t.assertBlockPresent(Blocks.AIR, DEVICE);
            double before = ManaData.available(p);
            allowElapsedMediaCooldown(t, p, book.getItem());
            clickAir(t, p);
            reserved(t, p, before, quote);
            t.runAfterDelay(55, () -> finish(t, p, () -> {
                result(t, p, DEVICE, Energy.AMBIENT + 2 * NET_HEAT, before, quote);
                checkCopy(t, p, original, 2);
            }));
        });
    }

    @GameTest(template = "empty", timeoutTicks = 190, batch = "parity_scroll_energy")
    public void boundScrollIsConsumedOnSuccessAndRestoredAfterMissingSurface(GameTestHelper t) {
        var p = setup(t);
        Item scroll = SpellMediaContent.spellScroll();
        bind(t, p, scroll, "scroll");
        var quote = quote(p, CastingMethod.SCROLL);
        clickAir(t, p);
        reserved(t, p, FUNDS, quote);
        t.assertTrue(p.getCooldowns().isOnCooldown(scroll), "the real first scroll click installed its media cooldown");
        t.runAfterDelay(72, () -> {
            result(t, p, DEVICE, Energy.AMBIENT + NET_HEAT, FUNDS, quote);
            t.assertValueEqual(0, p.getInventory().countItem(scroll), "the successful scroll was spent");
        });
        t.runAfterDelay(125, () -> {
            t.assertBlockPresent(Blocks.AIR, DEVICE);
            allowElapsedMediaCooldown(t, p, scroll);
            var backed = bind(t, p, scroll, "scroll").copy();
            p.lookAt(EntityAnchorArgument.Anchor.EYES, p.getEyePosition().add(0, 35, 0));
            double before = ManaData.available(p);
            clickAir(t, p);
            reserved(t, p, before, quote);
            t.runAfterDelay(45, () -> finish(t, p, () -> {
                t.assertValueEqual(0, CastingResourceService.activeCount(p.getUUID()), "failed cast settled");
                balance(t, p, before, "missing surface refunded the full commitment");
                t.assertValueEqual(1, p.getInventory().countItem(scroll), "failed cast returned one scroll");
                t.assertTrue(ItemStack.matches(backed, find(p, scroll)),
                        "failed cast returned the exact originally ready scroll, not new or consumed media");
                t.assertBlockPresent(Blocks.AIR, DEVICE);
                t.assertValueEqual(Energy.AMBIENT + NET_HEAT, heat(t), "unavailable route did not add or consume heat");
            }));
        });
    }

    @GameTest(template = "empty", timeoutTicks = 200, batch = "parity_tablet_energy")
    public void boundPlacedTabletUsesAndReusesTheSamePaidHeatToLightRoute(GameTestHelper t) {
        var p = setup(t);
        var original = stored(bind(t, p, SpellMediaContent.carvedTabletItem(), "tablet"));
        t.assertTrue(useOn(t, p, FOCUS).consumesAction(), "normal BlockItem use placed survival-bound tablet");
        t.assertBlockPresent(SpellMediaContent.carvedTablet(), DEVICE);
        t.assertTrue(p.getMainHandItem().isEmpty(), "placing a real tablet consumed the held item");
        var tablet = (SpellTabletBlockEntity) t.getBlockEntity(DEVICE);
        t.assertValueEqual(original, tabletArtifact(t, tablet), "placement conveyed the actual bound artifact");
        var quote = quote(p, CastingMethod.INSTALLED_CIRCLE);
        t.assertTrue(useOn(t, p, DEVICE).consumesAction(), "normal block use activated the installed tablet");
        reserved(t, p, FUNDS, quote);
        t.runAfterDelay(72, () -> {
            result(t, p, DEVICE.above(), Energy.AMBIENT + NET_HEAT, FUNDS, quote);
            assertInstalled(t, tablet, original, 1);
        });
        t.runAfterDelay(125, () -> {
            t.assertBlockPresent(Blocks.AIR, DEVICE.above());
            double before = ManaData.available(p);
            t.assertTrue(useOn(t, p, DEVICE).consumesAction(), "normal block use reactivated the same tablet");
            reserved(t, p, before, quote);
            t.runAfterDelay(55, () -> finish(t, p, () -> {
                result(t, p, DEVICE.above(), Energy.AMBIENT + 2 * NET_HEAT, before, quote);
                assertInstalled(t, tablet, original, 2);
            }));
        });
    }

    @GameTest(template = "empty", timeoutTicks = 220, batch = "parity_engraved_energy")
    public void paidEngravingPersistsAndEachReplayMustPayAgain(GameTestHelper t) {
        var p = setup(t);
        var original = stored(bind(t, p, SpellMediaContent.engravedSpellCircleItem(), "engraving"));
        t.assertValueEqual(vectorregnum.core.circle.SpellMedium.ENGRAVING, original.medium(),
                "the physical artifact is an engraving, not a tablet");
        t.assertTrue(useOn(t, p, FOCUS).consumesAction(), "ordinary BlockItem placement installed the bound engraving");
        t.assertBlockPresent(SpellMediaContent.engravedSpellCircle(), DEVICE);
        t.assertTrue(p.getMainHandItem().isEmpty(), "placement consumed its one physical bound item");
        var carving = (SpellTabletBlockEntity) t.getBlockEntity(DEVICE);
        t.assertValueEqual(original, tabletArtifact(t, carving), "the placed engraving carried the original ready payload");

        var quote = quote(p, CastingMethod.ENGRAVING);
        t.assertTrue(quote.finalCost().castingTime() > quote(p, CastingMethod.INSTALLED_CIRCLE).finalCost().castingTime(),
                "engraving exercises the distinct casting method instead of the tablet wind-up");
        t.assertTrue(useOn(t, p, DEVICE).consumesAction(), "ordinary engraving block click activates");
        reserved(t, p, FUNDS, quote);
        t.runAfterDelay(20, () -> {
            t.assertValueEqual(1, CastingResourceService.activeCount(p.getUUID()), "engraving still winds up after tablet time");
            t.assertBlockPresent(Blocks.AIR, DEVICE.above());
            t.assertValueEqual(Energy.AMBIENT, heat(t), "heat is not published early");
        });
        t.runAfterDelay(72, () -> {
            result(t, p, DEVICE.above(), Energy.AMBIENT + NET_HEAT, FUNDS, quote);
            assertInstalled(t, carving, original, 1);
        });
        t.runAfterDelay(125, () -> {
            t.assertBlockPresent(Blocks.AIR, DEVICE.above());
            var registries = t.getLevel().registryAccess();
            var saved = carving.saveWithFullMetadata(registries);
            var savedArtifact = tabletArtifact(t, carving);
            var existingState = carving.getBlockState();
            // Round-trip the block entity through the normal persisted payload while
            // keeping its original anchor, not through the administrative bind path.
            t.setBlock(DEVICE, Blocks.AIR);
            t.setBlock(DEVICE, existingState);
            var restored = (SpellTabletBlockEntity) t.getBlockEntity(DEVICE);
            t.assertTrue(restored != carving, "loading targets a fresh block entity");
            restored.loadWithComponents(saved, registries);
            t.assertValueEqual(savedArtifact, tabletArtifact(t, restored), "identity, anchor and paid count survive reload");

            double fundsAfterFirst = ManaData.available(p);
            ManaData.setForTesting(p, FUNDS, 0);
            t.assertTrue(useOn(t, p, DEVICE).consumesAction(), "unfunded replay still reached the normal block interaction");
            t.assertValueEqual(0, CastingResourceService.activeCount(p.getUUID()), "reloaded engraving has no free escrow");
            t.runAfterDelay(9, () -> {
                t.assertTrue(!vectorregnum.neoforge.NeoForgeVmService.hasActiveSpell(p.getUUID()),
                        "the restored engraving did not queue an unpaid VM");
                t.assertBlockPresent(Blocks.AIR, DEVICE.above());
                t.assertValueEqual(Energy.AMBIENT + NET_HEAT, heat(t), "unpaid replay did not alter stored heat");
                t.assertValueEqual(savedArtifact, tabletArtifact(t, restored), "unpaid replay left installed payload unchanged");
                balance(t, p, 0, "there was no usable or borrowed mana at reload");

                ManaData.setForTesting(p, FUNDS, fundsAfterFirst);
                t.assertTrue(useOn(t, p, DEVICE).consumesAction(), "reloaded engraving can cast when funded again");
                reserved(t, p, fundsAfterFirst, quote);
                t.runAfterDelay(61, () -> finish(t, p, () -> {
                    result(t, p, DEVICE.above(), Energy.AMBIENT + 2 * NET_HEAT, fundsAfterFirst, quote);
                    assertInstalled(t, restored, original, 2);
                }));
            });
        });
    }

    @GameTest(template = "empty", timeoutTicks = 210, batch = "parity_relay_energy")
    public void programmedRelayUsesTheSamePaidRouteAndRefundsABlockedOutlet(GameTestHelper t) {
        var p = setup(t);
        t.setBlock(DEVICE, AutomationContent.automationRelay());
        var relay = (AutomationRelayBlockEntity) t.getBlockEntity(DEVICE);
        var pos = t.absolutePos(DEVICE);
        ok(t, p, "automation program " + pos.getX() + " " + pos.getY() + " " + pos.getZ());
        var quote = quote(p, CastingMethod.INSTALLED_CIRCLE);
        t.setBlock(POWER, Blocks.REDSTONE_BLOCK);
        t.runAfterDelay(72, () -> {
            result(t, p, DEVICE.above(), Energy.AMBIENT + NET_HEAT, FUNDS, quote);
            t.assertValueEqual(1L, relay.acceptedActivations(), "one rising edge enqueued one normal activation");
            t.assertValueEqual(1L, relay.successfulActivations(), "same authored circle settled via relay");
            t.setBlock(POWER, Blocks.AIR);
        });
        t.runAfterDelay(125, () -> {
            t.assertBlockPresent(Blocks.AIR, DEVICE.above());
            t.setBlock(DEVICE.above(), Blocks.STONE);
            double before = ManaData.available(p);
            t.setBlock(POWER, Blocks.REDSTONE_BLOCK);
            t.runAfterDelay(52, () -> finish(t, p, () -> {
                t.setBlock(POWER, Blocks.AIR);
                t.assertValueEqual(2L, relay.acceptedActivations(), "second physical edge reached the normal cast path");
                t.assertValueEqual(1L, relay.successfulActivations(), "blocked outlet did not report success");
                balance(t, p, before, "blocked route fully refunded relay owner");
                t.assertValueEqual(0, CastingResourceService.activeCount(p.getUUID()), "no leaked relay escrow");
                t.assertBlockPresent(Blocks.STONE, DEVICE.above());
                t.assertValueEqual(Energy.AMBIENT + NET_HEAT, heat(t), "blocked route published no partial heat");
            }));
        });
    }

    @GameTest(template = "empty", timeoutTicks = 95, batch = "parity_individual_ritual_energy")
    public void offeringBackedIndividualRitualWorksButPooledEnergyDoesNot(GameTestHelper t) {
        var p = setup(t);
        t.assertValueEqual(0, command(t, p, "ritual create split 500 0 100"), "unsupported pooled design refused");
        balance(t, p, FUNDS, "refused pooled design took no funds");
        p.getInventory().add(new ItemStack(Items.QUARTZ));
        ok(t, p, "reagents stage offering 1");
        var quote = quote(p, CastingMethod.RITUAL);
        t.assertValueEqual(1, quote.loadout().offeringUnits(), "ordinary individual ritual supplied one offering");
        ok(t, p, "circle ritual");
        reserved(t, p, FUNDS, quote);
        t.runAfterDelay(80, () -> finish(t, p, () -> {
            result(t, p, DEVICE, Energy.AMBIENT + NET_HEAT, FUNDS, quote);
            t.assertValueEqual(0, p.getInventory().countItem(Items.QUARTZ), "successful ritual used its quartz");
            t.assertValueEqual(0, CastingResourceService.staged(p).offeringUnits(), "offering no longer staged");
        }));
    }

    private static ServerPlayer setup(GameTestHelper t) {
        var world = t.getLevel();
        var server = world.getServer();
        var id = UUID.randomUUID();
        var cookie = CommonListenerCookie.createInitial(
                new GameProfile(id, "parity" + id.toString().substring(0, 8)), false);
        var p = new ServerPlayer(server, world, cookie.gameProfile(), cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, p, cookie);
        p.setGameMode(GameType.SURVIVAL);
        t.assertTrue(!p.hasPermissions(2) && !p.isCreative(), "connected ordinary survival caster");
        var start = Vec3.atBottomCenterOf(t.absolutePos(new BlockPos(2, 4, 3)));
        p.moveTo(start.x, start.y, start.z, -90.0F, 0.0F);
        p.setNoGravity(true);
        p.setDeltaMovement(Vec3.ZERO);
        p.setKnownMovement(Vec3.ZERO);
        p.lookAt(EntityAnchorArgument.Anchor.EYES, top(t.absolutePos(FOCUS)).subtract(0, .04, 0));
        t.setBlock(FOCUS, Blocks.AMETHYST_BLOCK);
        t.setBlock(DEVICE, Blocks.AIR);
        t.setBlock(DEVICE.above(), Blocks.AIR);
        ManaData.setForTesting(p, FUNDS, FUNDS);
        ok(t, p, "circle new prepaid_glow");
        ok(t, p, "circle place 0 0 VM_INSULATE");
        ok(t, p, "circle parameter 0 0 200");
        ok(t, p, "circle place 0 1 VM_HEAT");
        ok(t, p, "circle parameter 0 1 64");
        ok(t, p, "circle place 0 2 VM_RADIATE");
        ok(t, p, "circle parameter 0 2 8");
        ok(t, p, "circle place 0 3 EXECUTE");
        return p;
    }

    private static ItemStack bind(GameTestHelper t, ServerPlayer p, Item item, String medium) {
        t.assertValueEqual(0, command(t, p, "circle bind " + medium), "binding cannot mint a medium");
        t.assertTrue(p.getInventory().add(new ItemStack(item)), "supply one real blank medium");
        ok(t, p, "circle bind " + medium);
        ItemStack artifact = find(p, item);
        t.assertValueEqual(1, p.getInventory().countItem(item), "binding exchanged one blank for one artifact");
        t.assertValueEqual(CircleAuthoringService.session(p).current(), stored(artifact).circle(),
                "the artifact carries exactly the survival-authored circle");
        for (int i = 0; i < p.getInventory().items.size(); i++) {
            if (p.getInventory().getItem(i) == artifact) {
                if (i != p.getInventory().selected) {
                    var prior = p.getMainHandItem();
                    p.setItemInHand(HAND, artifact);
                    p.getInventory().setItem(i, prior);
                }
                break;
            }
        }
        return artifact;
    }

    private static ItemStack find(ServerPlayer p, Item item) {
        return p.getInventory().items.stream().filter(stack -> stack.is(item)).findFirst().orElseThrow();
    }

    private static SpellArtifact stored(ItemStack stack) {
        return CircleAuthoringService.readArtifact(stack).orElseThrow();
    }

    private static SpellArtifact tabletArtifact(GameTestHelper t, SpellTabletBlockEntity tablet) {
        return SpellArtifactPersistence.decode(tablet.saveWithFullMetadata(t.getLevel().registryAccess())
                .getString(ARTIFACT));
    }

    private static void checkCopy(GameTestHelper t, ServerPlayer p, SpellArtifact original, long activations) {
        var current = stored(p.getMainHandItem());
        t.assertValueEqual(original.id(), current.id(), "same physical reusable book");
        t.assertValueEqual(original.circle(), current.circle(), "book design survives activation");
        t.assertValueEqual(SpellArtifact.State.READY, current.state(), "book still usable");
        t.assertValueEqual(activations, current.successfulActivations(), "only successful uses increment book count");
    }

    private static void assertInstalled(GameTestHelper t, SpellTabletBlockEntity tablet, SpellArtifact original,
            long activations) {
        var now = tabletArtifact(t, tablet);
        t.assertValueEqual(original.id(), now.id(), "same physical installed artifact");
        t.assertValueEqual(original.circle(), now.circle(), "installed design survives activation");
        t.assertValueEqual(SpellArtifact.State.INSTALLED, now.state(), "artifact remains installed");
        t.assertValueEqual(activations, now.successfulActivations(), "one persisted count per successful use");
    }

    private static void allowElapsedMediaCooldown(GameTestHelper t, ServerPlayer p, Item item) {
        // Embedded players may not receive Player.tick from the network listener.
        // World time has already advanced 125 ticks; advance only the test player's
        // remaining ordinary cooldown ticks here, rather than removing its cooldown.
        for (int i = 0; i < 20 && p.getCooldowns().isOnCooldown(item); i++) {
            p.getCooldowns().tick();
        }
        t.assertTrue(!p.getCooldowns().isOnCooldown(item), "the normal 20-tick media cooldown elapsed");
    }

    private static void clickAir(GameTestHelper t, ServerPlayer p) {
        ItemStack stack = p.getMainHandItem();
        t.assertTrue(!stack.isEmpty() && !p.getCooldowns().isOnCooldown(stack.getItem()),
                "ready physical media in hand and off cooldown");
        InteractionResult result = p.gameMode.useItem(p, t.getLevel(), stack, HAND);
        t.assertTrue(result.consumesAction(), "ordinary media click result " + result
                + "; matching artifact " + CircleAuthoringService.readArtifact(stack).isPresent()
                + "; active escrow " + CastingResourceService.activeCount(p.getUUID()));
    }

    private static InteractionResult useOn(GameTestHelper t, ServerPlayer p, BlockPos local) {
        var at = t.absolutePos(local);
        return p.gameMode.useItemOn(p, t.getLevel(), p.getMainHandItem(), HAND,
                new BlockHitResult(top(at), Direction.UP, at, false));
    }

    private static Vec3 top(BlockPos pos) { return Vec3.atCenterOf(pos).add(0, .5, 0); }

    private static CastQuote quote(ServerPlayer p, CastingMethod method) {
        return CircleAuthoringService.quote(p, method).orElseThrow();
    }

    private static void reserved(GameTestHelper t, ServerPlayer p, double before, CastQuote quote) {
        t.assertValueEqual(1, CastingResourceService.activeCount(p.getUUID()), "ordinary funded escrow started");
        balance(t, p, before - quote.finalCost().mana() - quote.finalCost().upkeep(),
                quote.method() + " exact live quote was reserved");
    }

    private static void result(GameTestHelper t, ServerPlayer p, BlockPos light, int expectedHeat,
            double before, CastQuote quote) {
        t.assertValueEqual(0, CastingResourceService.activeCount(p.getUUID()), "cast completed and escrow closed");
        t.assertBlockPresent(Blocks.AMETHYST_BLOCK, FOCUS);
        t.assertBlockPresent(TemporarySpellContent.mageLight(), light);
        t.assertValueEqual(expectedHeat, heat(t), "same conserved heat after paying for identical light output");
        balance(t, p, before - quote.finalCost().mana() - quote.finalCost().upkeep(),
                quote.method() + " settled exactly the quoted charge, including the light lease");
    }

    private static int heat(GameTestHelper t) {
        var w = t.getLevel();
        var at = t.absolutePos(FOCUS);
        return ThermalStorage.get(w).read(at, w.getBlockState(at), w.getGameTime()).heat();
    }

    private static void balance(GameTestHelper t, ServerPlayer p, double expected, String explanation) {
        double actual = ManaData.available(p);
        t.assertTrue(Math.abs(expected - actual) < 1e-6, explanation + " (expected " + expected + ", got " + actual + ")");
    }

    private static int command(GameTestHelper t, ServerPlayer p, String input) {
        try {
            return t.getLevel().getServer().getCommands().getDispatcher().execute("vectorregnum " + input,
                    p.createCommandSourceStack().withPermission(0));
        } catch (CommandSyntaxException e) {
            t.fail("command failed: " + input + ": " + e.getMessage());
            return 0;
        }
    }

    private static void ok(GameTestHelper t, ServerPlayer p, String input) {
        t.assertValueEqual(1, command(t, p, input), "survival command: " + input);
    }

    private static void finish(GameTestHelper t, ServerPlayer p, Runnable assertions) {
        try { assertions.run(); }
        finally { t.getLevel().getServer().getPlayerList().remove(p); }
        t.succeed();
    }
}
