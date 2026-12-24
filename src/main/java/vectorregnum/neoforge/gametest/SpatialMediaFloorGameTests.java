package vectorregnum.neoforge.gametest;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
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
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.api.v1.CastContext;
import vectorregnum.api.v1.CastModifier;
import vectorregnum.core.Element;
import vectorregnum.core.casting.CastCost;
import vectorregnum.core.casting.CastQuote;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.casting.Conduit;
import vectorregnum.core.casting.ReagentKind;
import vectorregnum.core.circle.SpellArtifact;
import vectorregnum.core.circle.SpellArtifactPersistence;
import vectorregnum.neoforge.AfterCast;
import vectorregnum.neoforge.CastingResourceService;
import vectorregnum.neoforge.CircleAuthoringService;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.NeoForgeVmService;
import vectorregnum.neoforge.SpellMediaContent;
import vectorregnum.neoforge.SpellTabletBlockEntity;
import vectorregnum.neoforge.api.v1.VectorRegnumApi;

/** Exceptional spatial charge survives physical media and ordinary cast discounts. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class SpatialMediaFloorGameTests {
    private static final BlockPos START = new BlockPos(1, 2, 3);
    private static final BlockPos WALL = new BlockPos(6, 3, 3);
    private static final BlockPos CARVING = new BlockPos(4, 3, 3);
    private static final String PAYLOAD = "vector_regnum_artifact";
    private static final InteractionHand HAND = InteractionHand.MAIN_HAND;
    private static final double FUNDS = 5_000.0;

    @GameTest(template = "empty", timeoutTicks = 400, batch = "spatial_floor_book")
    public void discountedRealBookStillNeedsTheFullExceptionalSpatialCharge(GameTestHelper t) {
        prove(t, CastingMethod.SPELLBOOK);
    }

    @GameTest(template = "empty", timeoutTicks = 400, batch = "spatial_floor_engraving")
    public void discountedRealEngravingStillNeedsTheFullExceptionalSpatialCharge(GameTestHelper t) {
        prove(t, CastingMethod.ENGRAVING);
    }

    private static void prove(GameTestHelper t, CastingMethod method) {
        boolean engraving = method == CastingMethod.ENGRAVING;
        var p = player(t);
        var start = p.position();
        try {
            design(t, p);
            Item blank = engraving ? SpellMediaContent.engravedSpellCircleItem() : SpellMediaContent.spellBook();
            String kind = engraving ? "engraving" : "book";
            t.assertTrue(p.getInventory().add(new ItemStack(blank)), "survival supplies its actual blank " + kind);
            command(t, p, "circle bind " + kind);
            var physical = equip(t, p, blank);
            var original = CircleAuthoringService.readArtifact(physical).orElseThrow();
            t.assertValueEqual(CircleAuthoringService.session(p).current(), original.circle(),
                    "held media contains the same authored primitive recipe");
            if (engraving) {
                var support = t.absolutePos(CARVING.below());
                t.setBlock(CARVING.below(), Blocks.STONE);
                p.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(support).add(0, .47, 0));
                var clicked = aimedBlock(t, p, support, Direction.UP);
                t.assertTrue(blockClick(t, p, clicked).consumesAction(), "real survival placement used the bound engraving");
                t.assertBlockPresent(SpellMediaContent.engravedSpellCircle(), CARVING);
                t.assertTrue(p.getMainHandItem().isEmpty(), "placement consumed the one bound item");
                t.assertValueEqual(original, saved(t, CARVING), "placement conveyed the original ready engraving");
            } else {
                t.setBlock(WALL, Blocks.STONE);
            }
            BlockPos face = t.absolutePos(engraving ? CARVING : WALL);
            p.lookAt(EntityAnchorArgument.Anchor.EYES, p.getEyePosition().add(1, 0, 0));
            var hit = aimedBlock(t, p, face, Direction.WEST);
            var destination = Vec3.atBottomCenterOf(face.west());
            var surcharge = 2500 + 75 * (engraving ? 3 : 5);
            t.assertValueEqual(surcharge, 2500 + 75 * (int) Math.ceil(start.distanceTo(destination)),
                    "known fixed-floor travel geometry, independent of the production quoting helper");
            t.assertTrue(p.getInventory().add(new ItemStack(Items.AMETHYST_SHARD)), "survival supplies one mana reagent");
            command(t, p, "reagents stage mana 1");
            CastCost baseline = ordinary(t, p, method);
            var seen = new ArrayList<CastContext>();
            CastQuote quote;
            try (var modifier = VectorRegnumApi.registry().registerCastModifierProvider(
                    "test:spatial_media_floor", context -> {
                        if (!context.playerId().equals(p.getUUID())) return CastModifier.IDENTITY;
                        seen.add(context);
                        return new CastModifier(.5, 1, 1, 1);
                    })) {
                var adjusted = ordinary(t, p, method);
                t.assertTrue(near(baseline.mana() / 2, adjusted.mana()), "companion cut the ordinary mana component in half");
                var normal = CastingResourceService.quote(p, method, adjusted, true);
                t.assertTrue(normal.finalCost().mana() < adjusted.mana(), "real staged amethyst further discounts ordinary mana");
                quote = CircleAuthoringService.quote(p, method).orElseThrow();
                // A book is held in the hand, which loses a little of so large a flow. A little more than the working pays for.
                double all = normal.finalCost().mana() + surcharge;
                double beyond = engraving ? 0 : Math.max(0, Conduit.HAND.lost(all, quote.finalCost().castingTime()) - normal.finalCost().mana());
                t.assertTrue(near(all + beyond, quote.finalCost().mana()),
                        "quoted media cost adds exactly one undiscounted spatial surcharge after both discounts");
                t.assertTrue(near(normal.baseline().mana() + surcharge + beyond, quote.baseline().mana()),
                        "reported baseline also contains the undiscounted distance charge");
                t.assertValueEqual(normal.contributions(), quote.contributions(), "exceptional charge is not an ingredient discount");
                t.assertTrue(near(normal.finalCost().upkeep(), quote.finalCost().upkeep()), "surcharge is not upkeep");

                double tiny = Math.max(80, Math.ceil(normal.finalCost().mana() + normal.finalCost().upkeep()) + 1);
                t.assertTrue(tiny < surcharge / 5.0, "tiny probe would buy the ordinary-only mistaken quote");
                for (double funds : List.of(tiny, surcharge - 1.0)) {
                    ManaData.setForTesting(p, FUNDS, funds);
                    use(t, p, engraving, hit);
                    t.assertTrue(near(funds, ManaData.available(p)), "insufficient physical cast did not debit " + funds);
                    t.assertValueEqual(0, CastingResourceService.activeCount(p.getUUID()), "no unaffordable escrow");
                    t.assertTrue(!NeoForgeVmService.hasActiveSpell(p.getUUID()), "no unaffordable spatial VM");
                    t.assertTrue(p.position().distanceToSqr(start) < 1e-8, "unfunded activation never moved the caster");
                    t.assertValueEqual(1, CastingResourceService.staged(p).units(ReagentKind.MANA),
                            "unfunded activation did not spend the staged reagent");
                    var remaining = engraving ? saved(t, CARVING) : CircleAuthoringService.readArtifact(p.getMainHandItem()).orElseThrow();
                    t.assertValueEqual(original.id(), remaining.id(), "unfunded activation did not consume or replace media");
                    t.assertValueEqual(original.circle(), remaining.circle(), "unfunded activation left the bound design unchanged");
                    t.assertValueEqual(0L, remaining.successfulActivations(), "unfunded use is not a paid success");
                    if (!engraving) {
                        t.assertTrue(!p.getCooldowns().isOnCooldown(blank), "unfunded book does not gain a cooldown");
                        t.assertValueEqual(SpellArtifact.State.READY, remaining.state(), "unfunded book stays ready");
                    }
                }

                ManaData.setForTesting(p, FUNDS, FUNDS);
                use(t, p, engraving, hit);
                t.assertValueEqual(1, CastingResourceService.activeCount(p.getUUID()), "real funded media reserved one cast");
                t.assertTrue(near(FUNDS - quote.finalCost().mana() - quote.finalCost().upkeep(), ManaData.available(p)),
                        "actual media admission reserved precisely the discounted quote plus full floor");
                t.assertTrue(seen.size() >= 5 && seen.stream().allMatch(c ->
                                c.castingMethod().equals(method.stableId()) && c.elementId().equals("space")),
                        "ordinary provider ran on the actual same media method and SPACE context for quote and live attempts: " + seen);
            }
            AfterCast.run(t, p, 56, () -> {
                try {
                    t.assertTrue(p.position().distanceToSqr(destination) < 1e-8,
                            "funded real " + kind + " transported survival caster to the adjacent face, not through it");
                    t.assertTrue(near(FUNDS - quote.finalCost().mana(), ManaData.available(p)),
                            "completed one-shot transit charged the exact exceptional quote, no upkeep or second debit");
                    t.assertValueEqual(0, CastingResourceService.activeCount(p.getUUID()), "paid spatial escrow settled");
                    t.assertValueEqual(0, CastingResourceService.staged(p).units(ReagentKind.MANA),
                            "successful media cast consumed one staged discount reagent");
                    var paid = engraving ? saved(t, CARVING) : CircleAuthoringService.readArtifact(p.getMainHandItem()).orElseThrow();
                    t.assertValueEqual(original.id(), paid.id(), "successful cast preserved the real reusable medium");
                    t.assertValueEqual(original.circle(), paid.circle(), "same authored spell remains on the physical medium");
                    t.assertValueEqual(1L, paid.successfulActivations(), "only the one funded successful hop counted");
                } finally {
                    clean(t, p);
                }
                t.succeed();
            });
        } catch (RuntimeException | Error failure) {
            clean(t, p);
            throw failure;
        } catch (Exception failure) {
            clean(t, p);
            throw new IllegalStateException("Could not close isolated modifier registration", failure);
        }
    }

    private static BlockHitResult aimedBlock(GameTestHelper t, ServerPlayer p, BlockPos pos, Direction face) {
        var raw = p.pick(7, 1, false);
        t.assertValueEqual(HitResult.Type.BLOCK, raw.getType(), "actual survival gaze acquired a block");
        var hit = (BlockHitResult) raw;
        t.assertValueEqual(pos, hit.getBlockPos(), "actual gaze acquired the intended carrier face");
        t.assertValueEqual(face, hit.getDirection(), "visible face determines the landing, not a provided coordinate");
        return hit;
    }

    private static void use(GameTestHelper t, ServerPlayer p, boolean engraving, BlockHitResult hit) {
        InteractionResult result = engraving ? blockClick(t, p, hit)
                : p.gameMode.useItem(p, t.getLevel(), p.getItemInHand(HAND), HAND);
        t.assertTrue(result.consumesAction(), "normal interaction reached the physical carrier: " + result);
    }

    private static InteractionResult blockClick(GameTestHelper t, ServerPlayer p, BlockHitResult hit) {
        return p.gameMode.useItemOn(p, t.getLevel(), p.getItemInHand(HAND), HAND, hit);
    }

    private static SpellArtifact saved(GameTestHelper t, BlockPos local) {
        var carving = (SpellTabletBlockEntity) t.getBlockEntity(local);
        return SpellArtifactPersistence.decode(carving.saveWithFullMetadata(t.getLevel().registryAccess()).getString(PAYLOAD));
    }

    private static CastCost ordinary(GameTestHelper t, ServerPlayer p, CastingMethod method) {
        var compiled = CircleAuthoringService.compile(p);
        t.assertTrue(!compiled.hasErrors(), "ordinary source validates before quoting");
        var program = compiled.vm2().compiledProgram().orElseThrow();
        return CastingResourceService.integratedBaseline(p, CircleAuthoringService.session(p).current().name(), Element.SPACE,
                method, ManaData.adjustedCost(p, program.manaCost().atOnce(), Element.SPACE),
                program.instructions().size(), ManaData.adjustedUpkeep(p, program.manaCost().duration(), Element.SPACE),
                ManaData.instability(p, Element.SPACE));
    }

    private static ItemStack equip(GameTestHelper t, ServerPlayer p, Item item) {
        for (int i = 0; i < p.getInventory().items.size(); i++) {
            ItemStack current = p.getInventory().getItem(i);
            if (!current.is(item)) continue;
            if (i != p.getInventory().selected) {
                var held = p.getMainHandItem();
                p.setItemInHand(HAND, current);
                p.getInventory().setItem(i, held);
            }
            return current;
        }
        t.fail("bound medium missing from survival inventory");
        return ItemStack.EMPTY;
    }

    private static void design(GameTestHelper t, ServerPlayer p) {
        command(t, p, "circle new spatial_media_floor");
        var sigils = List.of("VM_SEM_ORIGIN_SELF", "VM_SEM_LOOK_VECTOR", "VM_SEM_RAYCAST_BLOCK",
                "VM_SEM_ELEMENT_SPACE", "VM_SEM_TELEPORT_CASTER", "EXECUTE");
        for (int i = 0; i < sigils.size(); i++) command(t, p, "circle place 0 " + i + " " + sigils.get(i));
    }

    private static void command(GameTestHelper t, ServerPlayer p, String command) {
        try {
            t.assertValueEqual(1, t.getLevel().getServer().getCommands().getDispatcher().execute(
                    "vectorregnum " + command, p.createCommandSourceStack().withPermission(0)), "survival " + command);
        } catch (CommandSyntaxException e) {
            t.fail("command " + command + " failed: " + e.getMessage());
        }
    }

    private static ServerPlayer player(GameTestHelper t) {
        var world = t.getLevel();
        var server = world.getServer();
        var id = UUID.randomUUID();
        var cookie = CommonListenerCookie.createInitial(
                new GameProfile(id, "space" + id.toString().substring(0, 8)), false);
        var p = new ServerPlayer(server, world, cookie.gameProfile(), cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, p, cookie);
        p.setGameMode(GameType.SURVIVAL);
        t.assertTrue(!p.hasPermissions(2) && !p.isCreative(), "real connected survival caster");
        var pos = Vec3.atBottomCenterOf(t.absolutePos(START));
        p.moveTo(pos.x, pos.y, pos.z, -90, 0);
        p.setNoGravity(true);
        p.setDeltaMovement(Vec3.ZERO);
        p.setKnownMovement(Vec3.ZERO);
        ManaData.setForTesting(p, FUNDS, FUNDS);
        return p;
    }

    private static boolean near(double a, double b) { return Math.abs(a - b) < 1e-6; }

    private static void clean(GameTestHelper t, ServerPlayer p) {
        CastingResourceService.clearStaged(p);
        t.getLevel().getServer().getPlayerList().remove(p);
    }
}
