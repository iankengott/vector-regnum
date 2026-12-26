package vectorregnum.neoforge;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.netty.channel.embedded.EmbeddedChannel;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ServerboundEditBookPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.WritableBookContent;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.Element;
import vectorregnum.core.ElementalAffinityMatrix;
import vectorregnum.core.NaturalElementSelector;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.circle.CirclePersistence;
import vectorregnum.core.physics.Energy;
import vectorregnum.neoforge.multiplayer.ClaimSavedData;
import vectorregnum.neoforge.multiplayer.MultiplayerLifecycleService;
import vectorregnum.neoforge.multiplayer.PlayerDataMigration;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;
import vectorregnum.neoforge.progression.ManaAffinity;
import vectorregnum.neoforge.progression.ManaCrystalNodeBlock;
import vectorregnum.neoforge.progression.ManaDrawRules;
import vectorregnum.neoforge.progression.ProgressionContent;

/** A guided, one-player first field experiment without any fixture-funded mana. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class FreshSurvivalFieldworkGameTests {
    static final BlockPos NODE = new BlockPos(5, 2, 5);
    static final BlockPos PLATE = new BlockPos(5, 2, 2);
    static final BlockPos LAMP = PLATE.west();
    private static final int HEAT = 16;
    private static final int RADIATE = 5;
    private static final String NOTE = "Field observation: one finite charge funded the copper trial. "
            + "The plate kept 11 heat above ambient and the face lamp lit.";

    @GameTest(template = "empty", batch = "survival_spatial_supply", timeoutTicks = 400)
    public void oneBlockJumpUsesFiniteSurvivalSupply(GameTestHelper test) {
        checkJumpSupply(test, 1, JumpCase.LOCAL);
    }

    @GameTest(template = "empty", batch = "survival_spatial_supply", timeoutTicks = 400)
    public void twoBlockJumpUsesFiniteSurvivalSupply(GameTestHelper test) {
        checkJumpSupply(test, 2, JumpCase.LOCAL);
    }

    @GameTest(template = "empty", batch = "survival_spatial_supply", timeoutTicks = 400)
    public void threeBlockJumpUsesFiniteSurvivalSupply(GameTestHelper test) {
        checkJumpSupply(test, 3, JumpCase.LOCAL);
    }

    @GameTest(template = "empty", batch = "survival_spatial_supply", timeoutTicks = 400)
    public void linkedNodeCoversOneBlockJumpShortfall(GameTestHelper test) {
        checkJumpSupply(test, 1, JumpCase.LINKED, Element.SPACE);
    }

    @GameTest(template = "empty", batch = "survival_spatial_supply", timeoutTicks = 400)
    public void lastLinkedChargeFundsJumpThroughWindup(GameTestHelper test) {
        checkJumpSupply(test, 1, JumpCase.LAST_CHARGE, Element.SPACE);
    }

    @GameTest(template = "empty", batch = "survival_spatial_supply", timeoutTicks = 400)
    public void blockedJumpSpillsInsteadOfReturningToCaster(GameTestHelper test) {
        checkJumpSupply(test, 1, JumpCase.BLOCKED, Element.SPACE);
    }

    @GameTest(template = "empty", batch = "survival_spatial_elements", timeoutTicks = 400)
    public void oneBlockJumpAsWater(GameTestHelper test) {
        checkJumpSupply(test, 1, JumpCase.LOCAL, Element.WATER);
    }

    @GameTest(template = "empty", batch = "survival_spatial_elements", timeoutTicks = 400)
    public void oneBlockJumpAsAir(GameTestHelper test) {
        checkJumpSupply(test, 1, JumpCase.LOCAL, Element.AIR);
    }

    @GameTest(template = "empty", batch = "survival_spatial_elements", timeoutTicks = 400)
    public void oneBlockJumpAsEarth(GameTestHelper test) {
        checkJumpSupply(test, 1, JumpCase.LOCAL, Element.EARTH);
    }

    @GameTest(template = "empty", batch = "survival_spatial_elements", timeoutTicks = 400)
    public void oneBlockJumpAsLightning(GameTestHelper test) {
        checkJumpSupply(test, 1, JumpCase.LOCAL, Element.LIGHTNING);
    }

    @GameTest(template = "empty", batch = "survival_spatial_elements", timeoutTicks = 400)
    public void oneBlockJumpAsTime(GameTestHelper test) {
        checkJumpSupply(test, 1, JumpCase.LOCAL, Element.TIME);
    }

    @GameTest(template = "empty", batch = "survival_spatial_elements", timeoutTicks = 400)
    public void oneBlockJumpAsSpace(GameTestHelper test) {
        checkJumpSupply(test, 1, JumpCase.LOCAL, Element.SPACE);
    }

    @GameTest(template = "empty", batch = "survival_spatial_elements", timeoutTicks = 400)
    public void oneBlockJumpAsLight(GameTestHelper test) {
        checkJumpSupply(test, 1, JumpCase.LOCAL, Element.LIGHT);
    }

    @GameTest(template = "empty", batch = "survival_spatial_elements", timeoutTicks = 400)
    public void oneBlockJumpAsDark(GameTestHelper test) {
        checkJumpSupply(test, 1, JumpCase.LOCAL, Element.DARK);
    }

    @GameTest(template = "empty", batch = "survival_spatial_elements", timeoutTicks = 400)
    public void oneBlockJumpAsNature(GameTestHelper test) {
        checkJumpSupply(test, 1, JumpCase.LOCAL, Element.NATURE);
    }

    @GameTest(template = "empty", batch = "survival_spatial_elements", timeoutTicks = 400)
    public void oneBlockJumpAsIce(GameTestHelper test) {
        checkJumpSupply(test, 1, JumpCase.LOCAL, Element.ICE);
    }

    @GameTest(template = "empty", batch = "survival_spatial_elements", timeoutTicks = 400)
    public void oneBlockJumpAsSound(GameTestHelper test) {
        checkJumpSupply(test, 1, JumpCase.LOCAL, Element.SOUND);
    }

    @GameTest(template = "empty", batch = "survival_spatial_elements", timeoutTicks = 400)
    public void oneBlockJumpAsVoid(GameTestHelper test) {
        checkJumpSupply(test, 1, JumpCase.LOCAL, Element.VOID);
    }

    @GameTest(template = "empty", batch = "survival_spatial_elements_longer", timeoutTicks = 400)
    public void threeBlockJumpAsSpace(GameTestHelper test) {
        checkJumpSupply(test, 3, JumpCase.LOCAL, Element.SPACE);
    }

    @GameTest(template = "empty", batch = "survival_spatial_elements_longer", timeoutTicks = 400)
    public void threeBlockJumpAsLight(GameTestHelper test) {
        checkJumpSupply(test, 3, JumpCase.LOCAL, Element.LIGHT);
    }

    @GameTest(template = "empty", batch = "survival_spatial_elements_longer", timeoutTicks = 400)
    public void threeBlockJumpAsLightning(GameTestHelper test) {
        checkJumpSupply(test, 3, JumpCase.LOCAL, Element.LIGHTNING);
    }

    @GameTest(template = "empty", batch = "survival_spatial_elements_longer", timeoutTicks = 400)
    public void threeBlockJumpAsWater(GameTestHelper test) {
        checkJumpSupply(test, 3, JumpCase.LOCAL, Element.WATER);
    }

    @GameTest(template = "empty", batch = "survival_spatial_elements_longer", timeoutTicks = 400)
    public void lastLinkedChargeSurveyOneBlockAsSpace(GameTestHelper test) {
        checkJumpSupply(test, 1, JumpCase.LAST_CHARGE_SURVEY, Element.SPACE);
    }

    @GameTest(template = "empty", batch = "survival_spatial_elements_longer", timeoutTicks = 400)
    public void lastLinkedChargeSurveyThreeBlockAsSpace(GameTestHelper test) {
        checkJumpSupply(test, 3, JumpCase.LAST_CHARGE_SURVEY, Element.SPACE);
    }

    @GameTest(template = "empty", batch = "survival_spatial_elements_longer", timeoutTicks = 400)
    public void lastLinkedChargeSurveyOneBlockAsLight(GameTestHelper test) {
        checkJumpSupply(test, 1, JumpCase.LAST_CHARGE_SURVEY, Element.LIGHT);
    }

    @GameTest(template = "empty", batch = "survival_spatial_elements_longer", timeoutTicks = 400)
    public void lastLinkedChargeSurveyThreeBlockAsLight(GameTestHelper test) {
        checkJumpSupply(test, 3, JumpCase.LAST_CHARGE_SURVEY, Element.LIGHT);
    }

    @GameTest(template = "empty", batch = "survival_spatial_elements_longer", timeoutTicks = 400)
    public void lastLinkedChargeSurveyOneBlockAsLightning(GameTestHelper test) {
        checkJumpSupply(test, 1, JumpCase.LAST_CHARGE_SURVEY, Element.LIGHTNING);
    }

    @GameTest(template = "empty", batch = "survival_spatial_elements_longer", timeoutTicks = 400)
    public void lastLinkedChargeSurveyThreeBlockAsLightning(GameTestHelper test) {
        checkJumpSupply(test, 3, JumpCase.LAST_CHARGE_SURVEY, Element.LIGHTNING);
    }

    @GameTest(template = "empty", batch = "survival_spatial_elements_longer", timeoutTicks = 400)
    public void lastLinkedChargeSurveyOneBlockAsWater(GameTestHelper test) {
        checkJumpSupply(test, 1, JumpCase.LAST_CHARGE_SURVEY, Element.WATER);
    }

    @GameTest(template = "empty", batch = "survival_spatial_elements_longer", timeoutTicks = 400)
    public void lastLinkedChargeSurveyThreeBlockAsWater(GameTestHelper test) {
        checkJumpSupply(test, 3, JumpCase.LAST_CHARGE_SURVEY, Element.WATER);
    }

    /**
     * LAST_CHARGE_SURVEY: same layout and funding as LAST_CHARGE, but for an arbitrary price. Every
     * charge but the linked node's last is drawn directly; that last charge can only reach the caster
     * as one attenuated remote draw. Whether it closes the gap is predicted from the draw rules and the
     * game must agree, so an unaffordable element asserts a clean refusal instead of being topped up.
     */
    private enum JumpCase { LOCAL, LINKED, LAST_CHARGE, BLOCKED, LAST_CHARGE_SURVEY }

    private static void checkJumpSupply(GameTestHelper test, int blocks, JumpCase scenario) {
        checkJumpSupply(test, blocks, scenario, Element.FIRE);
    }

    private static void checkJumpSupply(GameTestHelper test, int blocks, JumpCase scenario, Element element) {
        boolean remoteFinish = scenario != JumpCase.LOCAL;
        boolean survey = scenario == JumpCase.LAST_CHARGE_SURVEY;
        boolean exhaust = scenario == JumpCase.LAST_CHARGE || scenario == JumpCase.BLOCKED || survey;
        boolean blocked = scenario == JumpCase.BLOCKED;
        var f = new Fieldwork(test, alignedIdentity(test, element));
        f.guard(() -> {
            f.install(8);
            test.assertValueEqual(ManaData.naturalElement(f.player), element, "natural identity assigned on login");
            test.assertValueEqual(ManaData.channelAffinity(f.player), ManaAffinity.ARCANE, "same raw channel");
            f.stowHands();
            f.balance(0, "no fixture funding");
            test.assertValueEqual(ManaData.capacity(f.player), 0.0, "start without capacity");
            f.aimPlate(blocks);
            f.expect(1, "circle new finite-jump");
            var steps = List.of("VM_SEM_ORIGIN_SELF", "VM_SEM_LOOK_VECTOR", "VM_SEM_RAYCAST_BLOCK",
                    "VM_SEM_ELEMENT_SPACE", "VM_SEM_TELEPORT_CASTER", "EXECUTE");
            for (int i = 0; i < steps.size(); i++) f.expect(1, "circle place 0 " + i + " " + steps.get(i));
            f.expect(1, "circle compile");
            var quote = f.quote();
            // The bare six-sigil program costs 31.22 before affinity. Only this part scales.
            double ordinary = ElementalAffinityMatrix.canonical().adjustedCost(31.22, element, Element.SPACE);
            for (int distance = 1; distance <= 3; distance++) {
                f.aimPlate(distance);
                var measured = f.quote();
                double expected = ordinary + 2500 + 75 * distance;
                test.assertTrue(Math.abs(measured.mana() - expected) < 1e-6,
                        element + " at " + distance + " blocks expected " + expected + ", got " + measured);
                test.assertValueEqual(measured.upkeep(), 0.25, "fixed initial upkeep");
            }
            f.aimPlate(blocks);
            double price = quote.mana() + quote.upkeep();
            test.assertTrue(price >= 2500 + 75 * blocks && price <= 3200, "spatial floor fits four full nodes: " + quote);
            int charges = (int) Math.ceil(price / ManaCrystalNodeBlock.MANA_PER_CHARGE);
            int shards = (int) Math.ceil(price / ManaDrawRules.CAPACITY_PER_SHARD);
            f.approachNode();
            for (int i = 0; i < shards; i++) {
                var shard = f.craft(ProgressionContent.manaCrystalShard(),
                        Items.AMETHYST_SHARD, Items.LAPIS_LAZULI, Items.GLOWSTONE_DUST);
                f.player.setItemInHand(InteractionHand.MAIN_HAND, shard);
                test.assertTrue(f.useNode() && shard.isEmpty(), "capacity shard " + i + " consumed");
            }
            f.balance(0, "capacity did not create spendable mana");
            test.assertValueEqual(ManaData.capacity(f.player), (double) shards * ManaDrawRules.CAPACITY_PER_SHARD, "earned capacity");
            int full = f.charges();
            var node = test.getBlockState(NODE);
            for (int i = 1; i < 4; i++) f.fixture(NODE.west(i), node);
            if (exhaust) {
                // The fourth node starts partially depleted. Only admission can take its last charge.
                f.fixture(NODE.west(3), node.setValue(ManaCrystalNodeBlock.CHARGE, charges - 3 * full));
            }
            // For local funding take the partial node first, then drain three complete nodes.
            // The last link must be empty when testing the underfunded cast:
            // a live link can legitimately cover the shortfall by remote draw.
            int partial = charges - 3 * full - 1;
            int directDraws = remoteFinish ? charges - 1 : charges;
            for (int i = 0; i < directDraws; i++) {
                if (i == charges - 1) {
                    f.aimPlate(blocks);
                    test.assertValueEqual(f.quote(), quote, "same price before refusal");
                    test.assertValueEqual(ManaData.attunedSource(f.player), test.absolutePos(NODE.west(2)),
                            "last link points to the exhausted third node");
                    var origin = f.player.position();
                    f.expect(0, "circle cast");
                    test.assertValueEqual(f.player.position(), origin, "refused jump cannot move the player");
                    test.assertValueEqual(CastingResourceService.activeCount(f.player.getUUID()), 0, "no rejected escrow");
                    f.balance(i * 100, "one draw short leaves the reserve intact");
                    test.assertFalse(NeoForgeVmService.hasActiveSpell(f.player.getUUID()), "short jump refused");
                }
                int localIndex = i < partial || i == charges - 1 ? 3 : (i - partial) / full;
                var source = NODE.west(remoteFinish ? i / full : localIndex);
                int before = test.getBlockState(source).getValue(ManaCrystalNodeBlock.CHARGE);
                var pos = test.absolutePos(source);
                f.move(new Vec3(pos.getX() + .5, pos.getY(), pos.getZ() - .35), Vec3.atCenterOf(pos));
                test.assertTrue(f.useNode(source), "ordinary draw " + i);
                test.assertValueEqual(test.getBlockState(source).getValue(ManaCrystalNodeBlock.CHARGE),
                        before - 1, "each draw depletes the selected node");
                f.balance((i + 1) * 100, "only exact finite draws funded the reserve");
            }
            f.aimPlate(blocks);
            test.assertValueEqual(f.quote(), quote, "unchanged quote after charging");
            int supplied = directDraws * ManaCrystalNodeBlock.MANA_PER_CHARGE;
            double shortfall = 0;
            int offer = 0;
            int needed = 0;
            if (remoteFinish) {
                // Use the same fourth node, this time without breaking its link.
                var last = test.absolutePos(NODE.west(3));
                test.assertValueEqual(ManaData.attunedSource(f.player), last, "fourth node still linked");
                if (survey) {
                    test.assertTrue(supplied < price, "direct draws alone cannot fund the quote: " + quote);
                } else {
                    test.assertTrue(supplied < price && price - supplied <= 9,
                            "only one weak remote charge is missing: " + quote);
                }
                offer = ManaDrawRules.offeredMana(ManaCrystalNodeBlock.MANA_PER_CHARGE,
                        f.player.position().distanceTo(Vec3.atCenterOf(last)), ManaAffinity.ARCANE,
                        ManaData.channelAffinity(f.player));
                test.assertValueEqual(offer, 9, "one attenuated charge can cover the shortfall");
                shortfall = price - supplied;
                needed = (int) Math.ceil((shortfall - 1.0e-9) / offer);
                // The survey node keeps exactly one charge, so it funds the jump only if one draw closes the gap.
                if (!survey || needed <= 1) supplied += offer;
            }
            if (survey && needed > 1) {
                var stay = f.player.position();
                int lastCharge = test.getBlockState(NODE.west(3)).getValue(ManaCrystalNodeBlock.CHARGE);
                test.assertValueEqual(lastCharge, 1, "one linked charge before the refused admission");
                f.expect(0, "circle cast");
                test.assertValueEqual(f.player.position(), stay, "refused jump cannot move the player");
                test.assertValueEqual(CastingResourceService.activeCount(f.player.getUUID()), 0, "no rejected escrow");
                f.balance(supplied, "refusal leaves the direct reserve intact and draws nothing remotely");
                test.assertFalse(NeoForgeVmService.hasActiveSpell(f.player.getUUID()), "unaffordable jump refused");
                test.assertValueEqual(test.getBlockState(NODE.west(3)).getValue(ManaCrystalNodeBlock.CHARGE),
                        1, "refusal leaves the last linked charge untouched");
                int remainingCharges = 0;
                for (int i = 0; i < 4; i++) remainingCharges += test.getBlockState(NODE.west(i)).getValue(ManaCrystalNodeBlock.CHARGE);
                test.assertValueEqual(remainingCharges, 1, "no node was drawn by the refusal");
                logSpatial(element, blocks, scenario, "REFUSED", false, ordinary, quote, charges, shards, supplied,
                        ManaData.available(f.player), remainingCharges, shortfall, offer, needed);
                f.close();
                test.succeed();
                return;
            }
            var origin = f.player.position();
            if (exhaust) test.assertValueEqual(test.getBlockState(NODE.west(3)).getValue(ManaCrystalNodeBlock.CHARGE),
                    1, "one charge before admission");
            int funded = supplied;
            final double gap = shortfall;
            final int offerLog = offer;
            final int neededLog = needed;
            f.expect(1, "circle cast");
            f.balance(funded - price, "full spatial quote reserved");
            if (exhaust) test.assertValueEqual(test.getBlockState(NODE.west(3)).getValue(ManaCrystalNodeBlock.CHARGE),
                    0, "admission exhausted the link");
            if (blocked) {
                // A full head-height block intercepts this steep one-block ray and changes the target.
                f.fixture(LAMP, Blocks.STONE_SLAB.defaultBlockState());
                var hit = f.aimed();
                test.assertTrue(hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK
                        && hit.getBlockPos().equals(test.absolutePos(PLATE)) && hit.getDirection() == Direction.WEST,
                        "the low slab obstructs the landing without redirecting the gaze");
            }
            AfterCast.run(test, f.player, 56, () -> f.guard(() -> {
                if (blocked) {
                    test.assertValueEqual(f.player.position(), origin, "blocked jump never moved the caster");
                } else {
                    var target = Vec3.atBottomCenterOf(test.absolutePos(LAMP));
                    test.assertTrue(f.player.position().distanceToSqr(target) < 1e-8,
                            "the paid jump ended at the west face");
                }
                f.balance(funded - quote.mana(), "only the unused upkeep returns; a blocked jump spills the rest");
                test.assertValueEqual(CastingResourceService.activeCount(f.player.getUUID()), 0, "no open reservation");
                int left = 0;
                for (int i = 0; i < 4; i++) left += test.getBlockState(NODE.west(i)).getValue(ManaCrystalNodeBlock.CHARGE);
                test.assertValueEqual(left, exhaust ? 0 : 4 * full - charges, "no extra draw or source refill");
                com.mojang.logging.LogUtils.getLogger().info(
                        "SURVIVAL_JUMP blocks={} shards={} charges={} supplied={} mana={} upkeep={} remaining={} case={} nodeCharges={} element={}",
                        blocks, shards, charges, funded, quote.mana(), quote.upkeep(), ManaData.available(f.player),
                        scenario, left, element);
                logSpatial(element, blocks, scenario, blocked ? "BLOCKED" : "JUMPED", true, ordinary, quote, charges,
                        shards, funded, ManaData.available(f.player), left, gap, offerLog, neededLog);
                f.close();
                test.succeed();
            }));
        });
    }

    /** One parseable comparison line per case; spent = funded - remaining, refunded = reserved price - spent. */
    private static void logSpatial(Element element, int blocks, JumpCase scenario, String outcome, boolean admitted,
            double ordinary, vectorregnum.core.casting.CastCost quote, int charges, int shards, int funded,
            double remaining, int nodeCharges, double shortfall, int remoteOffer, int remoteChargesNeeded) {
        double price = quote.mana() + quote.upkeep();
        double spent = funded - remaining;
        double refunded = admitted ? price - spent : 0.0;
        com.mojang.logging.LogUtils.getLogger().info(
                "SURVIVAL_SPATIAL element={} distance={} case={} outcome={} ordinary={} surcharge={} upkeep={} price={}"
                        + " charges={} shards={} funded={} spent={} refunded={} remaining={} nodeCharges={}"
                        + " shortfall={} remoteOffer={} remoteChargesNeeded={}",
                element, blocks, scenario, outcome, ordinary, 2500 + 75 * blocks, quote.upkeep(), price,
                charges, shards, funded, spent, refunded, remaining, nodeCharges,
                shortfall, remoteOffer, remoteChargesNeeded);
    }

    @GameTest(template = "empty", batch = "survival_spatial_remote", timeoutTicks = 400)
    public void twoLinkedChargesFundOneBlockJumpAsLight(GameTestHelper test) {
        checkRemoteCharges(test, Element.LIGHT, 2, false);
    }

    @GameTest(template = "empty", batch = "survival_spatial_remote", timeoutTicks = 400)
    public void oneLinkedChargeShortRefusesOneBlockJumpAsLight(GameTestHelper test) {
        checkRemoteCharges(test, Element.LIGHT, 2, true);
    }

    @GameTest(template = "empty", batch = "survival_spatial_remote", timeoutTicks = 400)
    public void sixLinkedChargesFundOneBlockJumpAsLightning(GameTestHelper test) {
        checkRemoteCharges(test, Element.LIGHTNING, 6, false);
    }

    @GameTest(template = "empty", batch = "survival_spatial_remote", timeoutTicks = 400)
    public void oneLinkedChargeShortRefusesOneBlockJumpAsLightning(GameTestHelper test) {
        checkRemoteCharges(test, Element.LIGHTNING, 6, true);
    }

    @GameTest(template = "empty", batch = "survival_spatial_remote", timeoutTicks = 400)
    public void remoteCreditAboveCapacitySpills(GameTestHelper test) {
        checkRemoteCapacityClamp(test);
    }

    @GameTest(template = "empty", batch = "survival_spatial_remote", timeoutTicks = 400, skyAccess = true)
    public void fiveBlockJumpAsSpace(GameTestHelper test) {
        checkLongJump(test, Element.SPACE, 5);
    }

    @GameTest(template = "empty", batch = "survival_spatial_remote", timeoutTicks = 400, skyAccess = true)
    public void eightBlockJumpAsSpace(GameTestHelper test) {
        checkLongJump(test, Element.SPACE, 8);
    }

    @GameTest(template = "empty", batch = "survival_spatial_remote", timeoutTicks = 400, skyAccess = true)
    public void longestJumpAsSpace(GameTestHelper test) {
        checkLongJump(test, Element.SPACE, LONGEST_BILLED);
    }

    @GameTest(template = "empty", batch = "survival_spatial_remote", timeoutTicks = 400, skyAccess = true)
    public void fiveBlockJumpAsWater(GameTestHelper test) {
        checkLongJump(test, Element.WATER, 5);
    }

    @GameTest(template = "empty", batch = "survival_spatial_remote", timeoutTicks = 400, skyAccess = true)
    public void eightBlockJumpAsWater(GameTestHelper test) {
        checkLongJump(test, Element.WATER, 8);
    }

    @GameTest(template = "empty", batch = "survival_spatial_remote", timeoutTicks = 400, skyAccess = true)
    public void longestJumpAsWater(GameTestHelper test) {
        checkLongJump(test, Element.WATER, LONGEST_BILLED);
    }

    /**
     * The spell ray is 24 blocks from the eye, but the jump is billed from the feet, so a steep
     * upward look at a side face bills 26. Straight down, the same ray allows only 22.38.
     */
    private static final int LONGEST_BILLED = 26;
    private static final BlockPos HIGH = new BlockPos(5, 27, 2);

    @GameTest(template = "empty", batch = "survival_spatial_remote", timeoutTicks = 400, skyAccess = true)
    public void targetBeyondTheRayRefusesJumpAndSpendsNothing(GameTestHelper test) {
        var f = new Fieldwork(test, alignedIdentity(test, Element.SPACE));
        restoringSky(test, f, () -> {
            prepareJump(test, f, Element.SPACE);
            aimLong(test, f, LONGEST_BILLED);
            var quote = f.quote();
            double price = quote.mana() + quote.upkeep();
            int charges = (int) Math.ceil(price / ManaCrystalNodeBlock.MANA_PER_CHARGE);
            buyCapacity(test, f, price);
            var nodes = fundLocally(test, f, charges);
            int funded = charges * ManaCrystalNodeBlock.MANA_PER_CHARGE;
            int stocked = chargesAcross(test, nodes);

            // Move the only target one block higher and keep looking up its side face.
            f.fixture(HIGH, Blocks.AIR.defaultBlockState());
            f.fixture(HIGH.above(), Blocks.STONE.defaultBlockState());
            f.move(at(test, 3.5, 2, 2.5), at(test, 5, 28.25, 2.5));
            test.assertTrue(f.player.pick(24, 1, false).getType() == HitResult.Type.MISS, "beyond the spell ray");
            var longer = (BlockHitResult) f.player.pick(26, 1, false);
            test.assertTrue(longer.getType() == HitResult.Type.BLOCK
                    && longer.getBlockPos().equals(test.absolutePos(HIGH.above())), "only just beyond it");
            var stay = f.player.position();
            test.assertTrue(CircleAuthoringService.quote(f.player, CastingMethod.BARE).isEmpty(), "no price offered");
            f.expect(0, "circle cast");
            test.assertValueEqual(f.player.position(), stay, "refused jump cannot move the player");
            test.assertValueEqual(CastingResourceService.activeCount(f.player.getUUID()), 0, "no rejected escrow");
            test.assertFalse(NeoForgeVmService.hasActiveSpell(f.player.getUUID()), "no spell runs");
            f.balance(funded, "out of range spends nothing, not even the opening surcharge");
            test.assertValueEqual(chargesAcross(test, nodes), stocked, "no remote draw for a refused target");
            com.mojang.logging.LogUtils.getLogger().info(
                    "SURVIVAL_RANGE element=SPACE outcome=OUT_OF_RANGE funded={} remaining={} nodeCharges={}",
                    funded, ManaData.available(f.player), stocked);
            f.fixture(HIGH.above(), Blocks.AIR.defaultBlockState());
            f.close();
            test.succeed();
        });
    }

    /** The checkJumpSupply design on a fresh survival login, left aimed at the one-block jump. */
    static vectorregnum.core.casting.CastCost prepareJump(GameTestHelper test, Fieldwork f,
            Element element) {
        f.install(8);
        test.assertValueEqual(ManaData.naturalElement(f.player), element, "natural identity assigned on login");
        f.stowHands();
        f.balance(0, "no fixture funding");
        f.aimPlate(1);
        f.expect(1, "circle new finite-jump");
        var steps = List.of("VM_SEM_ORIGIN_SELF", "VM_SEM_LOOK_VECTOR", "VM_SEM_RAYCAST_BLOCK",
                "VM_SEM_ELEMENT_SPACE", "VM_SEM_TELEPORT_CASTER", "EXECUTE");
        for (int i = 0; i < steps.size(); i++) f.expect(1, "circle place 0 " + i + " " + steps.get(i));
        f.expect(1, "circle compile");
        var quote = f.quote();
        double expected = ElementalAffinityMatrix.canonical().adjustedCost(31.22, element, Element.SPACE) + 2575;
        test.assertTrue(Math.abs(quote.mana() - expected) < 1e-6, element + " expected " + expected + ": " + quote);
        test.assertValueEqual(quote.upkeep(), 0.25, "fixed initial upkeep");
        return quote;
    }

    /** One ordinary shard for each part of the capacity, only as many as the price needs. */
    static void buyCapacity(GameTestHelper test, Fieldwork f, double price) {
        int shards = (int) Math.ceil(price / ManaDrawRules.CAPACITY_PER_SHARD);
        f.approachNode();
        for (int i = 0; i < shards; i++) {
            var shard = f.craft(ProgressionContent.manaCrystalShard(),
                    Items.AMETHYST_SHARD, Items.LAPIS_LAZULI, Items.GLOWSTONE_DUST);
            f.player.setItemInHand(InteractionHand.MAIN_HAND, shard);
            test.assertTrue(f.useNode() && shard.isEmpty(), "capacity shard " + i + " consumed");
        }
        f.balance(0, "capacity did not create spendable mana");
        test.assertValueEqual(ManaData.capacity(f.player), (double) shards * ManaDrawRules.CAPACITY_PER_SHARD, "earned capacity");
    }

    private static void setNode(GameTestHelper test, Fieldwork f, BlockPos node, int charge) {
        f.fixture(node, test.getBlockState(NODE).setValue(ManaCrystalNodeBlock.CHARGE, charge));
    }

    private static int chargeAt(GameTestHelper test, BlockPos node) {
        return test.getBlockState(node).getValue(ManaCrystalNodeBlock.CHARGE);
    }

    private static int chargesAcross(GameTestHelper test, List<BlockPos> nodes) {
        return nodes.stream().mapToInt(node -> chargeAt(test, node)).sum();
    }

    /** One in-reach draw from the north side; it also links the player to that node. */
    private static void drawFrom(GameTestHelper test, Fieldwork f, BlockPos source, double expected) {
        int before = chargeAt(test, source);
        var pos = test.absolutePos(source);
        f.move(new Vec3(pos.getX() + .5, pos.getY(), pos.getZ() - .35), Vec3.atCenterOf(pos));
        test.assertTrue(f.useNode(source), "ordinary draw from " + source);
        test.assertValueEqual(chargeAt(test, source), before - 1, "each draw depletes the selected node");
        f.balance(expected, "only exact finite draws funded the reserve");
    }

    /** Full eight-charge nodes, as many as the price needs (six inside the template at most). */
    static List<BlockPos> fundLocally(GameTestHelper test, Fieldwork f, int charges) {
        var row = List.of(NODE, NODE.west(), NODE.west(2), NODE.west(3), NODE.west(4), NODE.east());
        int count = (charges + 7) / 8;
        test.assertTrue(count <= row.size(), "price fits the finite node row: " + charges);
        var nodes = row.subList(0, count);
        for (var node : nodes) setNode(test, f, node, 8);
        for (int i = 0; i < charges; i++) {
            drawFrom(test, f, nodes.get(i / 8), (i + 1) * ManaCrystalNodeBlock.MANA_PER_CHARGE);
        }
        return nodes;
    }

    private static int remoteOffer(GameTestHelper test, Fieldwork f, BlockPos link) {
        test.assertValueEqual(ManaData.attunedSource(f.player), test.absolutePos(link), "linked node");
        return ManaDrawRules.offeredMana(ManaCrystalNodeBlock.MANA_PER_CHARGE,
                f.player.position().distanceTo(Vec3.atCenterOf(test.absolutePos(link))), ManaAffinity.ARCANE,
                ManaData.channelAffinity(f.player));
    }

    /**
     * All but one of the price's charges are drawn directly; the linked node is left holding exactly
     * the attenuated charges that close the gap, or one fewer.
     */
    private static void checkRemoteCharges(GameTestHelper test, Element element, int k, boolean oneShort) {
        var f = new Fieldwork(test, alignedIdentity(test, element));
        f.guard(() -> {
            var quote = prepareJump(test, f, element);
            double price = quote.mana() + quote.upkeep();
            int direct = (int) Math.ceil(price / ManaCrystalNodeBlock.MANA_PER_CHARGE) - 1;
            buyCapacity(test, f, price);
            var link = NODE.west(3);
            var nodes = List.of(NODE, NODE.west(), NODE.west(2), link);
            int held = oneShort ? k - 1 : k;
            test.assertTrue(direct > 24 && direct - 24 + held <= 8, "direct draws end on the linked node: " + direct);
            for (int i = 0; i < 3; i++) setNode(test, f, nodes.get(i), 8);
            setNode(test, f, link, direct - 24 + held);
            for (int i = 0; i < direct; i++) {
                drawFrom(test, f, nodes.get(i / 8), (i + 1) * ManaCrystalNodeBlock.MANA_PER_CHARGE);
            }
            f.aimPlate(1);
            test.assertValueEqual(f.quote(), quote, "unchanged quote after charging");
            int funded = direct * ManaCrystalNodeBlock.MANA_PER_CHARGE;
            int offer = remoteOffer(test, f, link);
            test.assertValueEqual(offer, 9, "attenuated remote draw");
            double gap = price - funded;
            test.assertValueEqual((int) Math.ceil((gap - 1.0e-9) / offer), k, "remote charges needed");
            test.assertValueEqual(chargeAt(test, link), held, "linked charges before admission");
            var origin = f.player.position();
            if (oneShort) {
                f.expect(0, "circle cast");
                test.assertValueEqual(f.player.position(), origin, "refused jump cannot move the player");
                test.assertValueEqual(CastingResourceService.activeCount(f.player.getUUID()), 0, "no rejected escrow");
                test.assertFalse(NeoForgeVmService.hasActiveSpell(f.player.getUUID()), "unaffordable jump refused");
                f.balance(funded, "refusal keeps the direct reserve");
                test.assertValueEqual(chargeAt(test, link), held, "refusal takes no linked charge");
                test.assertValueEqual(chargesAcross(test, nodes), held, "no node was drawn by the refusal");
                logRemote(element, 1, "ONE_SHORT", "REFUSED", gap, offer, 0, 0, f);
                f.close();
                test.succeed();
                return;
            }
            f.expect(1, "circle cast");
            int taken = held - chargeAt(test, link);
            double credited = ManaData.available(f.player) + price - funded;
            test.assertValueEqual(taken, k, "admission took every needed charge at once");
            test.assertTrue(Math.abs(credited - offer * k) < 1e-6, "observed remote credit: " + credited);
            f.balance(funded + offer * k - price, "full spatial quote reserved");
            AfterCast.run(test, f.player, 56, () -> f.guard(() -> {
                test.assertTrue(f.player.position().distanceToSqr(Vec3.atBottomCenterOf(test.absolutePos(LAMP)))
                        < 1e-8, "the paid jump ended at the west face");
                f.balance(funded + offer * k - quote.mana(), "upkeep returned");
                test.assertValueEqual(CastingResourceService.activeCount(f.player.getUUID()), 0, "no open reservation");
                test.assertValueEqual(chargesAcross(test, nodes), 0, "no extra draw or source refill");
                logRemote(element, 1, "EXACT_CHARGES", "JUMPED", gap, offer, taken, credited, f);
                f.close();
                test.succeed();
            }));
        });
    }

    /**
     * A spill above capacity needs a remote offer larger than the free capacity, which the usual 9 never
     * is. A node beside the caster offers 79 (80 on paper; the distance round trip floors it), and
     * Lightning at three blocks needs two of those with only 100 capacity free.
     */
    private static void checkRemoteCapacityClamp(GameTestHelper test) {
        var f = new Fieldwork(test, alignedIdentity(test, Element.LIGHTNING));
        f.guard(() -> {
            prepareJump(test, f, Element.LIGHTNING);
            f.aimPlate(3);
            var quote = f.quote();
            double price = quote.mana() + quote.upkeep();
            int direct = (int) Math.ceil(price / ManaCrystalNodeBlock.MANA_PER_CHARGE) - 1;
            buyCapacity(test, f, price);
            // Shards alone would leave more room than two linked charges fill.
            ManaData.setForTesting(f.player, Math.ceil(price / 100) * 100, 0);
            var link = LAMP.west(3).south();
            var nodes = List.of(NODE, NODE.west(), NODE.west(2), link);
            test.assertTrue(direct > 24 && direct - 24 + 2 <= 8, "direct draws end on the linked node: " + direct);
            for (int i = 0; i < 3; i++) setNode(test, f, nodes.get(i), 8);
            setNode(test, f, link, direct - 24 + 2);
            for (int i = 0; i < direct; i++) {
                drawFrom(test, f, nodes.get(i / 8), (i + 1) * ManaCrystalNodeBlock.MANA_PER_CHARGE);
            }
            f.aimPlate(3);
            test.assertValueEqual(f.quote(), quote, "unchanged quote after charging");
            int funded = direct * ManaCrystalNodeBlock.MANA_PER_CHARGE;
            int offer = remoteOffer(test, f, link);
            test.assertValueEqual(offer, 79, "adjacent linked draw");
            double capacity = ManaData.capacity(f.player);
            double gap = price - funded;
            test.assertValueEqual((int) Math.ceil((gap - 1.0e-9) / offer), 2, "remote charges needed");
            test.assertTrue(offer * 2 > capacity - funded, "offer exceeds free capacity");
            f.expect(1, "circle cast");
            int taken = 2 - chargeAt(test, link);
            double credited = ManaData.available(f.player) + price - funded;
            test.assertValueEqual(taken, 2, "both charges are consumed in full");
            test.assertTrue(Math.abs(credited - (capacity - funded)) < 1e-6, "credit clamped: " + credited);
            f.balance(capacity - price, "full spatial quote reserved from a full purse");
            AfterCast.run(test, f.player, 56, () -> f.guard(() -> {
                test.assertTrue(f.player.position().distanceToSqr(Vec3.atBottomCenterOf(test.absolutePos(LAMP)))
                        < 1e-8, "the paid jump ended at the west face");
                f.balance(capacity - quote.mana(), "only upkeep returns; the clamped credit spilled");
                test.assertValueEqual(CastingResourceService.activeCount(f.player.getUUID()), 0, "no open reservation");
                test.assertValueEqual(chargesAcross(test, nodes), 0, "no extra draw or source refill");
                logRemote(Element.LIGHTNING, 3, "CAPACITY_CLAMP", "JUMPED", gap, offer, taken, credited, f);
                f.close();
                test.succeed();
            }));
        });
    }

    /** lost = node mana removed - mana credited; clamped is the part of that lost to capacity. */
    private static void logRemote(Element element, int blocks, String scenario, String outcome, double shortfall,
            int offer, int taken, double credited, Fieldwork f) {
        int removed = taken * ManaCrystalNodeBlock.MANA_PER_CHARGE;
        com.mojang.logging.LogUtils.getLogger().info(
                "SURVIVAL_REMOTE element={} distance={} case={} outcome={} shortfall={} remoteOffer={} chargesTaken={}"
                        + " nodeRemoved={} credited={} lost={} clamped={} capacity={} remaining={}",
                element, blocks, scenario, outcome, shortfall, offer, taken, removed, credited, removed - credited,
                offer * taken - credited, ManaData.capacity(f.player), ManaData.available(f.player));
    }

    private static Vec3 at(GameTestHelper test, double x, double y, double z) {
        var origin = test.absolutePos(BlockPos.ZERO);
        return new Vec3(origin.getX() + x, origin.getY() + y, origin.getZ() + z);
    }

    /**
     * Vertical jumps stay inside this test's own column, clear of the neighbours and the arena walls
     * (skyAccess removes the barrier roof). Below the maximum the caster hovers and looks straight down
     * at the plate; the maximum looks up at a side face of a temporary block above the template.
     */
    private static Vec3 aimLong(GameTestHelper test, Fieldwork f, int billed) {
        boolean up = billed == LONGEST_BILLED;
        var target = up ? HIGH : PLATE;
        if (up) {
            f.fixture(HIGH, Blocks.STONE.defaultBlockState());
            f.move(at(test, 3.5, 2, 2.5), at(test, 5, 27.25, 2.5));
        } else {
            f.move(at(test, 5.5, 3 + billed, 2.5), at(test, 5.5, 3, 2.5));
        }
        var hit = (BlockHitResult) f.player.pick(24, 1, false);
        test.assertTrue(hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(test.absolutePos(target))
                && hit.getDirection() == (up ? Direction.WEST : Direction.UP), "spell ray reaches " + target);
        return Vec3.atBottomCenterOf(test.absolutePos(up ? HIGH.west() : PLATE.above()));
    }

    /** Never leave the temporary high targets behind, whether the step passes or fails. */
    private static void restoringSky(GameTestHelper test, Fieldwork f, Runnable step) {
        try {
            f.guard(step);
        } catch (RuntimeException | Error failure) {
            test.setBlock(HIGH, Blocks.AIR.defaultBlockState());
            test.setBlock(HIGH.above(), Blocks.AIR.defaultBlockState());
            throw failure;
        }
    }

    private static void checkLongJump(GameTestHelper test, Element element, int billed) {
        var f = new Fieldwork(test, alignedIdentity(test, element));
        restoringSky(test, f, () -> {
            prepareJump(test, f, element);
            var target = aimLong(test, f, billed);
            double distance = f.player.position().distanceTo(target);
            test.assertValueEqual((int) Math.ceil(distance), billed, "billed blocks");
            var quote = f.quote();
            double ordinary = ElementalAffinityMatrix.canonical().adjustedCost(31.22, element, Element.SPACE);
            test.assertTrue(Math.abs(quote.mana() - (ordinary + 2500 + 75 * billed)) < 1e-6,
                    element + " at " + billed + ": " + quote);
            double price = quote.mana() + quote.upkeep();
            int charges = (int) Math.ceil(price / ManaCrystalNodeBlock.MANA_PER_CHARGE);
            buyCapacity(test, f, price);
            var nodes = fundLocally(test, f, charges);
            int funded = charges * ManaCrystalNodeBlock.MANA_PER_CHARGE;
            aimLong(test, f, billed);
            test.assertValueEqual(f.quote(), quote, "unchanged quote after charging");
            f.expect(1, "circle cast");
            f.balance(funded - price, "full spatial quote reserved");
            AfterCast.run(test, f.player, 90, () -> restoringSky(test, f, () -> {
                test.assertTrue(f.player.position().distanceToSqr(target) < 1e-8, "the paid jump ended on target");
                f.balance(funded - quote.mana(), "settlement returns upkeep");
                test.assertValueEqual(CastingResourceService.activeCount(f.player.getUUID()), 0, "no open reservation");
                int left = chargesAcross(test, nodes);
                test.assertValueEqual(left, nodes.size() * 8 - charges, "no extra draw or source refill");
                com.mojang.logging.LogUtils.getLogger().info("SURVIVAL_RANGE element={} measured={} billed={} price={}",
                        element, distance, billed, price);
                logSpatial(element, billed, JumpCase.LOCAL, "JUMPED", true, ordinary, quote, charges, charges,
                        funded, ManaData.available(f.player), left, 0, 0, 0);
                f.fixture(HIGH, Blocks.AIR.defaultBlockState());
                f.close();
                test.succeed();
            }));
        });
    }

    @GameTest(template = "empty", batch = "fresh_survival_fieldwork_isolated", timeoutTicks = 110)
    public void freshSurvivalFindsFiniteManaAuthorsPaidLightAndWritesAFieldNote(GameTestHelper test) {
        var f = new Fieldwork(test);
        f.guard(() -> {
            f.install();
            test.assertValueEqual(ManaData.naturalElement(f.player), Element.FIRE,
                    "aligned disposable identity was assigned naturally at login");
            f.balance(0, "normal login has no accessible mana");
            test.assertValueEqual(ManaData.capacity(f.player), 0.0, "normal login has no usable mana capacity");
            test.assertTrue(ManaData.attunedSource(f.player) == null, "no pre-attuned source");
            f.aimPlate();
            for (String command : List.of("circle new first-field-lamp", "circle place 0 0 VM_HEAT",
                    "circle parameter 0 0 " + HEAT, "circle place 0 1 VM_INSULATE",
                    "circle parameter 0 1 120", "circle place 0 2 VM_RADIATE",
                    "circle parameter 0 2 " + RADIATE, "circle place 0 3 EXECUTE", "circle compile")) {
                f.expect(1, command);
            }
            var draft = CircleAuthoringService.session(f.player).current();
            var quote = f.quote();
            test.assertTrue(quote.mana() > 0 && quote.mana() + quote.upkeep() < ManaDrawRules.CAPACITY_PER_SHARD,
                    "normal authored quote fits one ordinary capacity shard and one full draw: " + quote);
            f.expect(0, "circle cast");
            f.assertRefusal("fresh zero capacity");

            var shard = f.craft(ProgressionContent.manaCrystalShard(),
                    Items.AMETHYST_SHARD, Items.LAPIS_LAZULI, Items.GLOWSTONE_DUST);
            f.stowHands();
            f.player.setItemInHand(InteractionHand.MAIN_HAND, shard);
            f.approachNode();
            test.assertTrue(f.useNode() && shard.isEmpty(), "one actually crafted shard consumed on the node");
            test.assertValueEqual(ManaData.capacity(f.player), (double) ManaDrawRules.CAPACITY_PER_SHARD,
                    "ordinary shard only opened capacity");
            f.balance(0, "capacity is not a grant of mana");
            test.assertTrue(ManaData.attunedSource(f.player) == null, "capacity interaction did not supply a source link");
            f.aimPlate();
            f.expect(0, "circle cast");
            f.assertRefusal("expanded but still empty and unattuned");

            f.approachNode();
            test.assertTrue(f.player.getMainHandItem().isEmpty() && f.player.getOffhandItem().isEmpty(),
                    "ordinary draw has genuinely empty hands");
            double distance = f.player.position().distanceTo(Vec3.atCenterOf(test.absolutePos(NODE)));
            int earned = ManaDrawRules.offeredMana(ManaCrystalNodeBlock.MANA_PER_CHARGE, distance,
                    ManaAffinity.ARCANE, ManaData.channelAffinity(f.player));
            test.assertValueEqual(earned, 100, "normal in-reach matched draw offers one full charge");
            test.assertTrue(f.useNode(), "vanilla survival use draws from the actual ray-hit finite node");
            test.assertValueEqual(f.charges(), 0, "actual final finite charge spent");
            f.balance(earned, "only the real draw credited this same player");
            test.assertValueEqual(ManaData.attunedSource(f.player), test.absolutePos(NODE), "normal draw sets the real link");
            f.aimPlate();
            test.assertValueEqual(f.quote(), quote, "identical authored quote before and after earning mana");
            f.expect(1, "circle cast");
            test.assertValueEqual(CastingResourceService.activeCount(f.player.getUUID()), 1, "one admitted paid escrow");
            f.balance(earned - quote.mana() - quote.upkeep(), "full quoted amount reserved for real output");
            test.assertBlockPresent(Blocks.AIR, LAMP);
            test.assertValueEqual(f.heat(), Energy.AMBIENT, "no heat before settlement");

            int afterCast = Math.max(1, (int) Math.ceil(quote.castingTime())) + 15;
            test.runAfterDelay(afterCast, () -> f.guard(() -> {
                test.assertValueEqual(CastingResourceService.activeCount(f.player.getUUID()), 0, "no open cast reservation");
                test.assertFalse(NeoForgeVmService.hasActiveSpell(f.player.getUUID()), "the actual VM completed");
                test.assertBlockPresent(Blocks.COPPER_BLOCK, PLATE);
                test.assertBlockPresent(TemporarySpellContent.mageLight(), LAMP);
                test.assertValueEqual(f.heat(), Energy.AMBIENT + HEAT - RADIATE, "real heat retained after light conversion");
                double remaining = earned - quote.mana() - quote.upkeep();
                f.balance(remaining, "settled exactly the original live price including the light lease");
                test.assertValueEqual(f.charges(), 0, "no extra node charge from casting");

                var journal = f.craft(Items.WRITABLE_BOOK, Items.BOOK, Items.FEATHER, Items.INK_SAC);
                f.player.setItemInHand(InteractionHand.MAIN_HAND, journal);
                f.expect(1, "journal record");
                var pages = f.pages(journal);
                test.assertTrue(pages.size() > 1 && pages.getFirst().contains("Observations"),
                        "an actual Book and Quill now holds the ordinary recorded design and cover");
                var revision = new ArrayList<>(pages);
                revision.set(0, pages.getFirst() + "\n\n" + NOTE);
                // Edit through the actual vanilla book packet; text filtering may complete on a later server turn.
                f.player.connection.handleEditBook(new ServerboundEditBookPacket(
                        f.player.getInventory().selected, revision, Optional.empty()));
                f.awaitNote(journal, List.copyOf(revision), draft.sigils(), remaining, 20);
            }));
        });
    }

    /**
     * Keep one finite draw sufficient even when this fixture runs at a new
     * origin. Actual login still assigns identity; no affinity attachment or
     * price is overwritten. Include arena origin and tick to avoid reusing a
     * saved synthetic profile across different test origins.
     */
    static UUID alignedIdentity(GameTestHelper test, Element element) {
        String location = test.absolutePos(NODE).asLong() + ":" + test.getLevel().getGameTime();
        for (int attempt = 0; attempt < 2048; attempt++) {
            var bytes = ("regnum:fresh-fieldwork:" + location + ":" + attempt).getBytes(StandardCharsets.UTF_8);
            var candidate = UUID.nameUUIDFromBytes(bytes);
            if (NaturalElementSelector.select(candidate) == element) return candidate;
        }
        throw new IllegalStateException("No " + element + " disposable identity in bounded fixture search");
    }

    @GameTest(template = "empty", batch = "fresh_survival_fieldwork_isolated", timeoutTicks = 40)
    public void starterItemsStayGoneAndRequestedManualSurvivesRelog(GameTestHelper test) {
        UUID id = UUID.randomUUID();
        try (var first = new Fieldwork(test, id)) {
            first.player.setGameMode(GameType.SURVIVAL);
            test.assertTrue(!first.player.hasPermissions(2), "fresh nonoperator");
            var note = first.onlyBook("Field Notes");
            test.assertValueEqual(note.pages().size(), 2, "only a clue and controls");
            var inventory = first.player.getInventory();
            test.assertValueEqual(inventory.countItem(VectorRegnumContent.SIGIL_TOME.get()), 1, "one starter tome");
            // Remove both gifts so an inventory check cannot masquerade as a saved receipt.
            inventory.clearContent();
            inventory.setItem(0, new ItemStack(Items.FLINT, 3));
        }
        try (var returning = new Fieldwork(test, id)) {
            var inventory = returning.player.getInventory();
            test.assertValueEqual(inventory.countItem(Items.FLINT), 3, "same saved inventory reloaded");
            test.assertTrue(returning.player.getData(PlayerAttachmentContent.RECEIVED_TUTORIAL_GUIDE),
                    "receipt survives logout");
            test.assertValueEqual(inventory.countItem(Items.WRITTEN_BOOK), 0, "no replacement note or manual");
            test.assertValueEqual(inventory.countItem(VectorRegnumContent.SIGIL_TOME.get()), 0, "no replacement tome");
            returning.expect(1, "guide");
            returning.onlyBook(TutorialGuide.FIELD_MANUAL_TITLE);
        }
        try (var reader = new Fieldwork(test, id)) {
            reader.onlyBook(TutorialGuide.FIELD_MANUAL_TITLE);
            test.assertValueEqual(reader.player.getData(PlayerAttachmentContent.TUTORIAL_GUIDE_VERSION), TutorialGuide.CURRENT_GUIDE_VERSION,
                    "requested manual version survives logout");
            reader.balance(0, "requesting a guide never grants mana");
        }
        test.succeed();
    }

    @GameTest(template = "empty", batch = "fresh_survival_fieldwork_isolated", timeoutTicks = 40)
    public void schemaTwoFrostSurvivesDiskMigrationAndSecondLogin(GameTestHelper test) throws IOException {
        UUID id = UUID.randomUUID();
        long source = test.absolutePos(NODE).asLong();
        String dimension = test.getLevel().dimension().location().toString();
        // Seed only this disposable profile. Logout writes the real player file.
        try (var legacy = new Fieldwork(test, id)) {
            var player = legacy.player;
            player.setGameMode(GameType.SURVIVAL);
            player.getInventory().clearContent();
            player.getInventory().setItem(0, new ItemStack(Items.AMETHYST_SHARD, 7));
            player.setData(PlayerAttachmentContent.PLAYER_DATA_SCHEMA, 2);
            player.setData(PlayerAttachmentContent.NATURAL_ELEMENT, "FROST");
            player.setData(PlayerAttachmentContent.MANA_AFFINITY, "FROST");
            player.setData(PlayerAttachmentContent.MANA_CAPACITY, 500.0);
            player.setData(PlayerAttachmentContent.MANA, 173.125);
            player.setData(PlayerAttachmentContent.ATTUNED_SOURCE, source);
            player.setData(PlayerAttachmentContent.ATTUNED_DIMENSION, dimension);
            player.setData(PlayerAttachmentContent.TUTORIAL_GUIDE_VERSION, 15);
        }
        var file = test.getLevel().getServer().getWorldPath(LevelResource.PLAYER_DATA_DIR).resolve(id + ".dat");
        for (int pass = 0; pass <= 2; pass++) {
            var disk = NbtIo.readCompressed(file, NbtAccounter.create(1_048_576))
                    .getCompound(AttachmentHolder.ATTACHMENTS_NBT_KEY);
            test.assertValueEqual(disk.getInt("vector_regnum:player_data_schema"),
                    pass == 0 ? 2 : PlayerDataMigration.CURRENT_SCHEMA, "schema on disk after logout " + pass);
            for (String key : List.of("natural_element", "mana_affinity")) {
                test.assertValueEqual(disk.getString("vector_regnum:" + key), pass == 0 ? "FROST" : "ICE",
                        key + " on disk after logout " + pass);
            }
            if (pass == 2) break;
            try (var migrated = new Fieldwork(test, id)) {
                var player = migrated.player;
                test.assertValueEqual(ManaData.naturalElement(player), Element.ICE, "permanent identity");
                test.assertValueEqual(ManaData.channelAffinity(player), ManaAffinity.ICE, "current channel");
                test.assertValueEqual(ManaData.capacity(player), 1_500.0, "five old shards raised once, at the first login only");
                migrated.balance(173.125, "exact fractional balance");
                test.assertValueEqual(player.getData(PlayerAttachmentContent.ATTUNED_SOURCE), source, "source");
                test.assertValueEqual(player.getData(PlayerAttachmentContent.ATTUNED_DIMENSION), dimension, "dimension");
                test.assertValueEqual(player.getData(PlayerAttachmentContent.TUTORIAL_GUIDE_VERSION), 15,
                        "legacy manual receipt stays until requested");
                var inventory = player.getInventory();
                test.assertValueEqual(inventory.countItem(Items.AMETHYST_SHARD), 7, "retained inventory");
                test.assertValueEqual(inventory.countItem(Items.WRITTEN_BOOK), 0, "no extra books");
                test.assertValueEqual(inventory.countItem(VectorRegnumContent.SIGIL_TOME.get()), 0, "no extra tome");
            }
        }
        test.succeed();
    }

    @GameTest(template = "empty", batch = "mixed_schema_claim_isolated", timeoutTicks = 60)
    public void mixedSchemaPlayersKeepSeparateDraftsBalancesAndClaims(GameTestHelper test) {
        var world = test.getLevel();
        var site = test.absolutePos(NODE);
        var key = MultiplayerLifecycleService.key(world, site);
        var ownerId = UUID.randomUUID();
        var visitorId = UUID.randomUUID();
        test.assertTrue(MultiplayerLifecycleService.claims(world).at(key).isEmpty(), "unclaimed test chunk");
        try {
            String ownerDraft, visitorDraft, revisedDraft;
            try (var owner = new Fieldwork(test, ownerId); var visitor = new Fieldwork(test, visitorId)) {
                ownerDraft = owner.seedLegacy(1, "FIRE", "FROST", 137.25, 12);
                visitorDraft = visitor.seedLegacy(2, "FROST", "WATER", 61.5, 16);
                test.assertFalse(ownerDraft.equals(visitorDraft), "two distinct saved designs");
                owner.move(Vec3.atBottomCenterOf(site), Vec3.atCenterOf(site.east()));
                owner.expect(1, "security claim private");
            }
            // The visitor returns first, while the claim owner is still offline.
            try (var visitor = new Fieldwork(test, visitorId)) {
                visitor.move(Vec3.atBottomCenterOf(site), Vec3.atCenterOf(site.east()));
                visitor.checkMigrated(Element.ICE, ManaAffinity.WATER, 61.5, visitorDraft);
                visitor.expect(0, "security release");
                test.assertTrue(MultiplayerLifecycleService.claims(world).at(key).isPresent()
                                && SpellSecurityPolicy.canModifyBlock(visitor.player, site, world.getBlockState(site)),
                        "the claim outlasts its owner's session and never limits a visitor");
                try (var owner = new Fieldwork(test, ownerId)) {
                    owner.move(Vec3.atBottomCenterOf(site), Vec3.atCenterOf(site.east()));
                    owner.checkMigrated(Element.FIRE, ManaAffinity.ICE, 137.25, ownerDraft);
                    test.assertTrue(SpellSecurityPolicy.canModifyBlock(owner.player, site, world.getBlockState(site)),
                            "returning owner retains access");
                    visitor.expect(0, "security claim private");
                    visitor.expect(1, "circle parameter 0 0 20");
                    revisedDraft = visitor.player.getData(PlayerAttachmentContent.AUTHORED_CIRCLE);
                    test.assertFalse(visitorDraft.equals(revisedDraft),
                            "visitor changed the heat setting");
                    owner.checkMigrated(Element.FIRE, ManaAffinity.ICE, 137.25, ownerDraft);
                    owner.expect(1, "security release");
                    test.assertTrue(SpellSecurityPolicy.canModifyBlock(visitor.player, site, world.getBlockState(site)),
                            "release changes nothing for the visitor");
                }
                visitor.balance(61.5, "editing and claim checks did not change the visitor balance");
            }
            try (var owner = new Fieldwork(test, ownerId); var visitor = new Fieldwork(test, visitorId)) {
                owner.checkMigrated(Element.FIRE, ManaAffinity.ICE, 137.25, ownerDraft);
                visitor.checkMigrated(Element.ICE, ManaAffinity.WATER, 61.5, revisedDraft);
                test.assertTrue(MultiplayerLifecycleService.claims(world).at(key).isEmpty(), "release survives relog");
            }
        } finally {
            var data = ClaimSavedData.get(world);
            var ledger = data.ledger();
            ledger.at(key).filter(c -> c.owner().equals(ownerId) || c.owner().equals(visitorId))
                    .ifPresent(c -> data.replace(ledger.release(key, c.owner(), false).ledger()));
        }
        test.succeed();
    }

    static final class Fieldwork implements AutoCloseable {
        final GameTestHelper test;
        final ServerPlayer player;
        final EmbeddedChannel transport;
        private boolean closed;

        Fieldwork(GameTestHelper test) {
            this(test, alignedIdentity(test, Element.FIRE));
        }

        Fieldwork(GameTestHelper test, UUID id) {
            this.test = test;
            var level = test.getLevel();
            var cookie = CommonListenerCookie.createInitial(
                    new GameProfile(id, "fieldwork" + id.toString().substring(0, 7)), false);
            var link = new Connection(PacketFlow.SERVERBOUND);
            transport = new EmbeddedChannel(link);
            player = new ServerPlayer(level.getServer(), level, cookie.gameProfile(), cookie.clientInformation());
            level.getServer().getPlayerList().placeNewPlayer(link, player, cookie);
        }

        String seedLegacy(int schema, String natural, String channel, double mana, int heat) {
            player.setGameMode(GameType.SURVIVAL);
            // Same design name on both accounts. Only the heat parameter differs.
            expect(1, "circle new shared-name");
            expect(1, "circle place 0 0 VM_HEAT");
            expect(1, "circle parameter 0 0 " + heat);
            expect(1, "circle place 0 1 EXECUTE");
            expect(1, "circle compile");
            player.setData(PlayerAttachmentContent.PLAYER_DATA_SCHEMA, schema);
            player.setData(PlayerAttachmentContent.NATURAL_ELEMENT, natural);
            player.setData(PlayerAttachmentContent.MANA_AFFINITY, channel);
            player.setData(PlayerAttachmentContent.MANA_CAPACITY, 200.0);
            player.setData(PlayerAttachmentContent.MANA, mana);
            return player.getData(PlayerAttachmentContent.AUTHORED_CIRCLE);
        }

        void checkMigrated(Element natural, ManaAffinity channel, double mana, String draft) {
            test.assertTrue(!player.hasPermissions(2) && !player.isCreative() && !player.isSpectator(),
                    "ordinary returning player");
            test.assertValueEqual(player.getData(PlayerAttachmentContent.PLAYER_DATA_SCHEMA),
                    PlayerDataMigration.CURRENT_SCHEMA, "login migrated the player");
            test.assertValueEqual(ManaData.naturalElement(player), natural, "individual permanent element");
            test.assertValueEqual(ManaData.channelAffinity(player), channel, "individual channel");
            test.assertValueEqual(player.getData(PlayerAttachmentContent.AUTHORED_CIRCLE), draft, "individual draft");
            test.assertValueEqual(CirclePersistence.encode(CircleAuthoringService.session(player).current()),
                    draft, "live editor matches the saved draft");
            balance(mana, "individual balance");
        }

        net.minecraft.world.item.component.WrittenBookContent onlyBook(String title) {
            var inventory = player.getInventory();
            test.assertValueEqual(inventory.countItem(Items.WRITTEN_BOOK), 1, "exactly one book: " + title);
            var content = inventory.items.stream().filter(stack -> stack.is(Items.WRITTEN_BOOK))
                    .findFirst().orElseThrow().get(DataComponents.WRITTEN_BOOK_CONTENT);
            test.assertTrue(content != null && content.title().raw().equals(title), "expected " + title);
            return content;
        }

        void install() {
            install(1);
        }

        void install(int initialCharges) {
            player.setGameMode(GameType.SURVIVAL);
            player.setNoGravity(true);
            test.assertTrue(player.serverLevel().getServer().getPlayerList().getPlayer(player.getUUID()) == player
                    && !player.hasPermissions(2) && !player.getAbilities().instabuild, "real nonoperator survival login");
            for (int x = 1; x <= 6; x++) {
                for (int dy = 2; dy <= 4; dy++) {
                    fixture(new BlockPos(x, dy, PLATE.getZ()), Blocks.AIR.defaultBlockState());
                    fixture(new BlockPos(x, dy, NODE.getZ()), Blocks.AIR.defaultBlockState());
                }
            }
            fixture(PLATE, Blocks.COPPER_BLOCK.defaultBlockState());
            fixture(PLATE.below(), Blocks.OBSIDIAN.defaultBlockState());
            fixture(NODE.below(), Blocks.DEEPSLATE.defaultBlockState());
            fixture(NODE, ProgressionContent.manaCrystalNode().defaultBlockState()
                    .setValue(ManaCrystalNodeBlock.AFFINITY, ManaAffinity.ARCANE)
                    .setValue(ManaCrystalNodeBlock.CHARGE, initialCharges)
                    .setValue(ManaCrystalNodeBlock.NATURAL, true));
            test.assertValueEqual(charges(), initialCharges, "installed finite natural node");
        }

        void fixture(BlockPos relative, net.minecraft.world.level.block.state.BlockState state) {
            var p = test.absolutePos(relative);
            test.assertTrue(test.getLevel().getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) != null,
                    "all fixture cells are in the already loaded GameTest template");
            test.setBlock(relative, state);
        }

        ItemStack craft(Item expected, Item... ordinaryIngredients) {
            // Only raw materials are fixture supplied. The real vanilla player grid
            // resolves the datapack/vanilla recipe and the result click consumes each input.
            var menu = player.inventoryMenu;
            test.assertTrue(player.containerMenu == menu && menu.getCarried().isEmpty(), "ordinary inventory crafting menu");
            var grid = menu.getCraftSlots();
            for (int i = 0; i < ordinaryIngredients.length; i++) grid.setItem(i, new ItemStack(ordinaryIngredients[i]));
            test.assertTrue(menu.getSlot(InventoryMenu.RESULT_SLOT).getItem().is(expected),
                    "registered survival recipe produced " + expected);
            menu.clicked(InventoryMenu.RESULT_SLOT, 0, ClickType.PICKUP, player);
            var created = menu.getCarried();
            test.assertTrue(created.is(expected) && created.getCount() == 1 && grid.isEmpty(),
                    "ordinary result pickup consumed the real recipe inputs");
            menu.setCarried(ItemStack.EMPTY);
            return created;
        }

        void stowHands() {
            for (var hand : InteractionHand.values()) {
                ItemStack original = player.getItemInHand(hand);
                if (!original.isEmpty()) {
                    int free = player.getInventory().getFreeSlot();
                    test.assertTrue(free >= 0, "preserve any first-join materials or books");
                    player.getInventory().setItem(free, original);
                    player.setItemInHand(hand, ItemStack.EMPTY);
                }
            }
        }

        void approachNode() {
            var p = test.absolutePos(NODE);
            var near = new Vec3(p.getX() - .35, p.getY(), p.getZ() + .5);
            move(near, Vec3.atCenterOf(p));
            test.assertTrue(player.canInteractWithBlock(p, 0), "after approach the finite source is within real reach");
            var hit = aimed();
            test.assertValueEqual(hit.getBlockPos(), p, "normal looking discovers the actual first collider");
            test.assertTrue(test.getBlockState(NODE).getValue(ManaCrystalNodeBlock.NATURAL), "real natural node state");
        }

        boolean useNode() {
            return useNode(NODE);
        }

        boolean useNode(BlockPos source) {
            var hit = aimed();
            test.assertValueEqual(hit.getBlockPos(), test.absolutePos(source), "use the actual ray from this player");
            return player.gameMode.useItemOn(player, test.getLevel(), player.getMainHandItem(),
                    InteractionHand.MAIN_HAND, hit).consumesAction();
        }

        void aimPlate() {
            aimPlate(2);
        }

        void aimPlate(int blocksFromWestFace) {
            var p = test.absolutePos(PLATE);
            move(Vec3.atBottomCenterOf(test.absolutePos(LAMP.west(blocksFromWestFace))), Vec3.atCenterOf(p));
            var hit = aimed();
            test.assertTrue(p.equals(hit.getBlockPos()) && hit.getDirection() == Direction.WEST,
                    "first real target is the copper west face, with the intended exposed lamp position");
        }

        private BlockHitResult aimed() {
            var eye = player.getEyePosition();
            var end = eye.add(player.getViewVector(1).scale(4));
            test.assertTrue(InstrumentSight.allSightlineChunksLoaded(eye, end,
                    (x, z) -> test.getLevel().getChunkSource().getChunkNow(x, z) != null),
                    "normal local pick reaches only already loaded neighboring columns");
            var hit = player.pick(4, 1, false);
            test.assertTrue(hit instanceof BlockHitResult && hit.getType() == HitResult.Type.BLOCK,
                    "current gaze really contacts a block before any interaction");
            return (BlockHitResult) hit;
        }

        private void move(Vec3 feet, Vec3 aim) {
            player.moveTo(feet.x, feet.y, feet.z, 0, 0);
            player.lookAt(EntityAnchorArgument.Anchor.EYES, aim);
            player.connection.teleport(feet.x, feet.y, feet.z, player.getYRot(), player.getXRot());
            player.setDeltaMovement(Vec3.ZERO);
            player.setKnownMovement(Vec3.ZERO);
        }

        vectorregnum.core.casting.CastCost quote() {
            return CircleAuthoringService.quote(player, CastingMethod.BARE).orElseThrow().finalCost();
        }

        void expect(int expected, String command) {
            try {
                int actual = test.getLevel().getServer().getCommands().getDispatcher().execute(
                        "vectorregnum " + command, player.createCommandSourceStack().withPermission(0));
                test.assertValueEqual(actual, expected, "ordinary survival command: " + command);
            } catch (CommandSyntaxException failure) {
                throw new IllegalStateException("survival command unavailable: " + command, failure);
            }
        }

        void assertRefusal(String stage) {
            balance(0, stage + ": no mana from quoting or refusing");
            test.assertValueEqual(CastingResourceService.activeCount(player.getUUID()), 0, stage + ": no admitted escrow");
            test.assertTrue(!NeoForgeVmService.hasActiveSpell(player.getUUID()), stage + ": no running spell");
            test.assertValueEqual(heat(), Energy.AMBIENT, stage + ": no heat gained");
            test.assertValueEqual(charges(), 1, stage + ": finite source unchanged");
            test.assertBlockPresent(Blocks.AIR, LAMP);
        }

        int charges() {
            return test.getBlockState(NODE).getValue(ManaCrystalNodeBlock.CHARGE);
        }

        int heat() {
            var pos = test.absolutePos(PLATE);
            var world = test.getLevel();
            return ThermalStorage.get(world).read(pos, world.getBlockState(pos), world.getGameTime()).heat();
        }

        void balance(double expected, String stage) {
            double actual = ManaData.available(player);
            test.assertTrue(Math.abs(actual - expected) < 1e-6, stage + ": expected " + expected + ", got " + actual);
        }

        List<String> pages(ItemStack book) {
            return book.getOrDefault(DataComponents.WRITABLE_BOOK_CONTENT, WritableBookContent.EMPTY)
                    .pages().stream().map(page -> page.raw()).toList();
        }

        void awaitNote(ItemStack book, List<String> expected, List<vectorregnum.core.circle.PlacedSigil> design,
                double balance, int ticks) {
            if (!pages(book).equals(expected)) {
                test.assertTrue(ticks > 0, "real vanilla edit must write the field note while preserving encoded pages");
                test.runAfterDelay(1, () -> guard(() -> awaitNote(book, expected, design, balance, ticks - 1)));
                return;
            }
            test.assertTrue(player.getMainHandItem() == book && book.is(Items.WRITABLE_BOOK),
                    "measured field note is stored in the exact physical journal");
            expect(1, "circle new field-note-readback");
            expect(1, "journal study");
            test.assertValueEqual(CircleAuthoringService.session(player).current().sigils(), design,
                    "existing validated readback preserves the independently authored design");
            test.assertValueEqual(pages(book), expected, "study never changes the field note or immutable source pages");
            balance(balance, "recording, writing and studying never grant or spend mana");
            test.assertValueEqual(charges(), 0, "observation never recreates the source charge");
            close();
            test.succeed();
        }

        void guard(Runnable step) {
            try {
                step.run();
            } catch (RuntimeException | Error failure) {
                close();
                throw failure;
            }
        }

        @Override
        public void close() {
            if (closed) return;
            closed = true;
            test.getLevel().getServer().getPlayerList().remove(player);
            transport.finishAndReleaseAll();
        }
    }
}
