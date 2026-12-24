package vectorregnum.neoforge;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.List;
import java.util.UUID;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.Element;
import vectorregnum.core.NaturalElementSelector;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.casting.ResourceEscrow;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.core.physics.LocalManaExchange;
import vectorregnum.neoforge.progression.ManaCrystalNodeBlock;
import vectorregnum.neoforge.progression.ManaDrawRules;
import vectorregnum.neoforge.progression.ProgressionContent;

@GameTestHolder(VectorRegnumMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CapturedAtomicBareAdmissionGameTests {
    private static final BlockPos NODE = new BlockPos(5, 3, 3);
    private static final int Q = LocalManaExchange.QUANTA_PER_MANA;

    @GameTest(template = "empty", batch = "captured_atomic_bare_no_topup_isolated", timeoutTicks = 25)
    public static void exactAuthoredAdmissionDoesNotDrainTheEligibleAttunedNode(GameTestHelper test) {
        var world = test.getLevel();
        var id = fireProfile();
        var cookie = CommonListenerCookie.createInitial(new GameProfile(id, "bare" + id.toString().substring(0, 8)), false);
        var link = new Connection(PacketFlow.SERVERBOUND);
        var channel = new EmbeddedChannel(link);
        var owner = new ServerPlayer(world.getServer(), world, cookie.gameProfile(), cookie.clientInformation());
        world.getServer().getPlayerList().placeNewPlayer(link, owner, cookie);
        try {
            owner.setGameMode(GameType.SURVIVAL);
            owner.setNoGravity(true);
            test.assertTrue(!owner.hasPermissions(2) && !owner.isCreative() && ManaData.naturalElement(owner) == Element.FIRE
                    && ManaData.available(owner) == 0 && ManaData.capacity(owner) == 0, "joined aligned nonoperator with no seeded credit");
            for (var hand : InteractionHand.values()) {
                var item = owner.getItemInHand(hand);
                if (!item.isEmpty()) {
                    int slot = 9;
                    while (slot < 36 && !owner.getInventory().getItem(slot).isEmpty()) slot++;
                    test.assertTrue(slot < 36, "preserve starter gear outside both hands");
                    owner.getInventory().setItem(slot, item);
                    owner.setItemInHand(hand, ItemStack.EMPTY);
                }
            }
            for (int x = 2; x <= 5; x++) for (int y = 3; y <= 5; y++) {
                var at = new BlockPos(x, y, 3);
                var pos = test.absolutePos(at);
                test.assertTrue(world.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != null,
                        "fixture uses only already loaded nearby cells");
                test.setBlock(at, Blocks.AIR);
            }
            test.setBlock(NODE, ProgressionContent.manaCrystalNode().defaultBlockState()
                    .setValue(ManaCrystalNodeBlock.CHARGE, 2)
                    .setValue(ManaCrystalNodeBlock.AFFINITY, ManaData.channelAffinity(owner)));
            var node = test.absolutePos(NODE);
            var feet = new Vec3(node.getX() - 2.4, node.getY(), node.getZ() + .5);
            owner.setPos(feet);
            owner.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(node));
            owner.connection.teleport(feet.x, feet.y, feet.z, owner.getYRot(), owner.getXRot());
            owner.setDeltaMovement(Vec3.ZERO);
            owner.setKnownMovement(Vec3.ZERO);
            var eye = owner.getEyePosition();
            var hit = InstrumentSight.firstLoadedHit(eye, eye.add(owner.getViewVector(1).scale(4)),
                    (x, z) -> world.getChunkSource().getChunkNow(x, z) != null,
                    (a, b) -> world.clip(new ClipContext(a, b, ClipContext.Block.OUTLINE,
                            ClipContext.Fluid.NONE, owner))).orElseThrow();
            test.assertTrue(hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(node),
                    "normal loaded eye hits the actual charge-bearing block");
            var shards = new ItemStack(ProgressionContent.manaCrystalShard(), 2);
            owner.setItemInHand(InteractionHand.MAIN_HAND, shards);
            test.assertTrue(click(owner, hit).consumesAction() && click(owner, hit).consumesAction()
                    && shards.isEmpty() && ManaData.capacity(owner) == 2 * ManaDrawRules.CAPACITY_PER_SHARD && ManaData.available(owner) == 0
                    && charge(test) == 2, "two ordinary shard uses give capacity, no funds");
            owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            double distance = owner.position().distanceTo(Vec3.atCenterOf(node));
            int offered = ManaDrawRules.offeredMana(ManaCrystalNodeBlock.MANA_PER_CHARGE, distance,
                    test.getBlockState(NODE).getValue(ManaCrystalNodeBlock.AFFINITY), ManaData.channelAffinity(owner));
            test.assertTrue(click(owner, hit).consumesAction() && ManaData.available(owner) == offered && charge(test) == 1
                    && node.equals(ManaData.attunedSource(owner)), "ordinary empty-handed draw gives exact distance-limited credit");
            var editor = CircleAuthoringService.session(owner);
            editor.replaceDraft(design(12));
            var authored = ReciprocalCopperPublication.captureAuthored(owner).orElseThrow();
            double base = authored.quote().finalCost().mana(), floor = authored.quote().finalCost().upkeep();
            test.assertTrue(base == 17 && floor == .25 && offered < base + floor && 2 * offered >= base + floor,
                    "one genuine charge is insufficient but an ordinary second charge would fund this exact marked quote");

            test.assertTrue(CastingResourceService.beginCapturedAtomicBare(owner, authored, (long) offered * Q).isEmpty()
                    && ManaData.available(owner) == offered && charge(test) == 1
                    && CastingResourceService.activeCount(owner.getUUID()) == 0,
                    "the private validated quote cannot auto-top-up or leave escrow");
            // Prove the ordinary legacy path really CAN take the same remaining
            // attuned charge at this exact location with the exact same quote.
            var normal = CastingResourceService.begin(owner, CastingMethod.BARE, authored.baseline(), true,
                    false, ItemStack.EMPTY, 0, true).orElseThrow();
            test.assertTrue(normal.quote().equals(authored.quote()) && charge(test) == 0
                    && ManaData.available(owner) == 2 * offered - base - floor,
                    "normal admission uses the real linked charge, unlike exact private admission");
            test.assertTrue(CastingResourceService.settle(owner, normal, ResourceEscrow.Outcome.POLICY_REJECTED).changed()
                    && ManaData.available(owner) == 2 * offered, "normal refund preserves the independently settled node draw");

            int bank = 2 * offered;
            test.assertTrue(CastingResourceService.beginCapturedAtomicBare(owner, authored, (long) (bank - 1) * Q).isEmpty()
                            && ManaData.available(owner) == bank,
                    "wrong observed wallet cannot spend or create a hold");
            editor.replaceDraft(design(13));
            test.assertTrue(CastingResourceService.beginCapturedAtomicBare(owner, authored, (long) bank * Q).isEmpty()
                            && CastingResourceService.activeCount(owner.getUUID()) == 0 && ManaData.available(owner) == bank,
                    "a previously valid compiler/quote cannot outlive an actual draft change");
            editor.replaceDraft(design(12));
            var exact = ReciprocalCopperPublication.captureAuthored(owner).orElseThrow();
            var issued = CastingResourceService.beginCapturedAtomicBare(owner, exact, (long) bank * Q).orElseThrow();
            test.assertTrue(issued.quote().equals(exact.quote()) && charge(test) == 0
                    && ManaData.available(owner) == bank - base - floor && CastingResourceService.activeCount(owner.getUUID()) == 1,
                    "the same genuine representable quote uses already observed money only");
            test.assertTrue(CastingResourceService.beginCapturedAtomicBare(owner, exact, (long) bank * Q).isEmpty(),
                    "one private exact active hold excludes duplicate or parallel reservation");
            var copy = new CastingResourceService.Reservation(issued.id(), issued.quote(), issued.castingTicks(),
                    issued.funded(), issued.thermal());
            test.assertTrue(CastingResourceService.isExactReservationHeld(owner, issued)
                            && !CastingResourceService.isExactReservationHeld(owner, copy),
                    "retention query depends on the real issued reference, not a public copy");
            var cleanRitualData = owner.getExistingData(PlayerAttachmentContent.RITUAL_ESCROWS).orElse("");
            owner.setData(PlayerAttachmentContent.RITUAL_ESCROWS, "fixture-invalid");
            try {
                test.assertTrue(CastingResourceService.prepareAtomicBarePayment(owner, issued).isEmpty(),
                        "unsafe mixed accounting cannot prepare an atomic terminal");
                boolean blocked = false;
                try {
                    CastingResourceService.refundOwner(owner, ResourceEscrow.Outcome.OWNER_LIFECYCLE);
                } catch (IllegalStateException corruptFixture) {
                    blocked = true;
                }
                test.assertTrue(blocked && CastingResourceService.isExactReservationHeld(owner, issued)
                                && ManaData.available(owner) == bank - base - floor,
                        "an unsafe lifecycle accounting attempt cannot drop a captured hold before its token");
            } finally {
                owner.setData(PlayerAttachmentContent.RITUAL_ESCROWS, cleanRitualData);
            }
            var token = CastingResourceService.prepareAtomicBarePayment(owner, issued).orElseThrow();
            var refused = CastingResourceService.settleAtomicBareCopper(token, null, null);
            test.assertTrue(refused.settlement().changed() && refused.settlement().state() == ResourceEscrow.State.REFUNDED
                    && refused.payment().isEmpty() && charge(test) == 0 && ManaData.available(owner) == bank
                    && CastingResourceService.activeCount(owner.getUUID()) == 0
                    && !CastingResourceService.isExactReservationHeld(owner, issued),
                    "refusing the private heat stage returns exactly the captured prepaid purse once");
            test.succeed();
        } finally {
            world.getServer().getPlayerList().remove(owner);
            channel.finishAndReleaseAll();
        }
    }

    private static InteractionResult click(ServerPlayer owner, BlockHitResult hit) {
        return owner.gameMode.useItemOn(owner, owner.serverLevel(), owner.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
    }

    private static int charge(GameTestHelper test) { return test.getBlockState(NODE).getValue(ManaCrystalNodeBlock.CHARGE); }

    private static MagicCircle design(int heat) {
        return new MagicCircle(1, "retained_purse", "Retained purse", 1, 8,
                List.of(step(0, "MANA_COUPLING", 1), step(1, "HEAT", heat), step(2, "LINK", 4),
                        step(3, "CONDUCT", 2), new PlacedSigil(new CircleCoordinate(0, 4), "EXECUTE")));
    }

    private static PlacedSigil step(int slot, String op, int value) {
        return new PlacedSigil(new CircleCoordinate(0, slot), "VM_" + op, List.of(CircleValue.number(value)));
    }

    private static UUID fireProfile() {
        var random = UUID.randomUUID();
        for (int offset = 0; offset < 256; offset++) {
            var candidate = new UUID(random.getMostSignificantBits() + offset, random.getLeastSignificantBits() | 1);
            if (NaturalElementSelector.select(candidate) == Element.FIRE) return candidate;
        }
        throw new IllegalStateException("No deterministic aligned fixture identity");
    }
}
