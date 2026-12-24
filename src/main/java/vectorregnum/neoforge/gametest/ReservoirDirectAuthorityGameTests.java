package vectorregnum.neoforge.gametest;

import com.mojang.authlib.GameProfile;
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
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.multiplayer.ClaimLedger;
import vectorregnum.neoforge.multiplayer.SpellGroundTrial;
import vectorregnum.neoforge.multiplayer.MultiplayerLifecycleService;
import vectorregnum.neoforge.progression.ManaAffinity;
import vectorregnum.neoforge.progression.ManaCrystalNodeBlock;
import vectorregnum.neoforge.progression.ManaReservoirBlock;
import vectorregnum.neoforge.progression.ManaReservoirBlockEntity;
import vectorregnum.neoforge.progression.ProgressionContent;

/** Ordinary reservoir controls share direct current-owner authority without altering conduit pulls. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class ReservoirDirectAuthorityGameTests {
    private static final BlockPos CELL = new BlockPos(3, 2, 3);
    private static final BlockPos NODE = CELL.east(2);
    private static final InteractionHand HAND = InteractionHand.MAIN_HAND;

    @GameTest(template = "empty", timeoutTicks = 76, batch = "reservoir_current_direct_authority")
    public void nearbyGuestCannotReadDrawOrTuneButLiveOwnerCanAndDetachedCellCannotPay(GameTestHelper t) {
        var rig = new Rig(t);
        rig.guard(() -> {
            t.setBlock(CELL, ProgressionContent.crystalVial());
            t.setBlock(CELL.east(), Blocks.AIR);
            t.setBlock(NODE, Blocks.AIR);
            t.assertTrue(rig.use(rig.guest).consumesAction(), "unclaimed cell still gives normal survivor status");
            assertStorageStatus(t, rig.guest, 0);

            rig.claim();
            var powder = new ItemStack(Items.BLAZE_POWDER, 2);
            rig.guest.player().setItemInHand(HAND, powder);
            t.assertTrue(rig.cell().canRetune(), "the empty cell would be physically tunable without the claim");
            rig.assertGuestRefused("foreign tuning request");
            t.assertValueEqual(powder.getCount(), 2, "refused tuning did not consume reagent");
            t.assertValueEqual(rig.cell().affinity(), ManaAffinity.ARCANE, "foreign tuning did not recolor or retune device");
            rig.guest.player().setItemInHand(HAND, ItemStack.EMPTY);

            t.setBlock(CELL.east(), ProgressionContent.rawCrystalConduit());
            t.setBlock(NODE, ProgressionContent.manaCrystalNode().defaultBlockState()
                    .setValue(ManaCrystalNodeBlock.AFFINITY, ManaAffinity.ARCANE)
                    .setValue(ManaCrystalNodeBlock.GROWTH_STAGE, 0).setValue(ManaCrystalNodeBlock.CHARGE, 1)
                    .setValue(ManaCrystalNodeBlock.NATURAL, false));

            t.runAfterDelay(35, () -> rig.guard(() -> {
                t.assertValueEqual(rig.cell().stored(), 80, "claimed network still made the normal finite source-to-cell pull");
                t.assertValueEqual(t.getBlockState(NODE).getValue(ManaCrystalNodeBlock.CHARGE), 0,
                        "the conduit spent its real source charge, not fixture metadata");
                rig.assertGuestRefused("foreign unloaded-free status query");
                rig.guest.player().setShiftKeyDown(true);
                try { rig.assertGuestRefused("foreign ordinary empty-hand draw"); }
                finally { rig.guest.player().setShiftKeyDown(false); }

                t.assertTrue(rig.use(rig.owner).consumesAction(), "authorized owner's ordinary status succeeds");
                assertStorageStatus(t, rig.owner, 80);
                t.assertValueEqual(ManaData.available(rig.owner.player()), 30.0, "status is not a draw");

                var previous = rig.cell();
                var state = previous.getBlockState();
                var registry = t.getLevel().registryAccess();
                var snapshot = previous.saveWithFullMetadata(registry);
                t.setBlock(CELL, Blocks.AIR);
                t.setBlock(CELL, state);
                var replacement = rig.cell();
                t.assertTrue(previous != replacement && replacement.getBlockState() == state,
                        "same location and block state now contain an actually different loaded cell");
                replacement.loadWithComponents(snapshot, registry);
                var at = t.absolutePos(CELL);
                var world = t.getLevel();
                var chunk = world.getChunkSource().getChunkNow(at.getX() >> 4, at.getZ() >> 4);
                t.assertTrue(chunk != null && chunk.getBlockEntity(at) == replacement
                                && replacement.getLevel() == world && !replacement.isRemoved(),
                        "same-state replacement is truly registered as the current loaded device");
                t.assertValueEqual(previous.stored(), 0, "a removed cell keeps nothing; its mana spilled");
                t.assertValueEqual(replacement.stored(), 80, "saved contents loaded on the current live object");
                t.assertTrue(!previous.drawTo(rig.owner.player()), "old detached block entity is never an authority to credit mana");
                t.assertValueEqual(previous.stored(), 0, "detached object is still empty");
                t.assertValueEqual(replacement.stored(), 80, "detached object did not debit the replacement");
                t.assertValueEqual(ManaData.available(rig.owner.player()), 30.0, "detached object gave no mana");

                var payer = rig.owner.player();
                t.assertTrue(rig.use(rig.owner).consumesAction(), "ordinary status reaches the replacement under the existing claim");
                assertStorageStatus(t, rig.owner, 80);
                t.assertTrue(payer.getMainHandItem().isEmpty() && payer.getOffhandItem().isEmpty(),
                        "both hands empty so vanilla sneaking dispatches to the block, not a starter item");
                t.assertValueEqual(ManaData.capacity(payer), 300.0, "owner has real reserve capacity");
                t.assertValueEqual(ManaData.channelAffinity(payer), ManaAffinity.ARCANE, "matching channel can receive a full draw");
                payer.setShiftKeyDown(true);
                try {
                    var result = rig.use(rig.owner);
                    t.assertTrue(result.consumesAction(), "the live owned cell can draw normally; result " + result
                            + ", remaining " + replacement.stored() + ", player balance " + ManaData.available(payer)
                            + ", messages " + rig.owner.overlays());
                    assertMessage(t, rig.owner, "message.vector_regnum.cell_drew", 80);
                } finally { payer.setShiftKeyDown(false); }
                t.assertValueEqual(replacement.stored(), 0, "one actual draw consumed exactly the available storage");
                t.assertValueEqual(ManaData.available(payer), 110.0, "one draw credited exactly 80 to the owner");
                t.assertValueEqual(ManaData.available(rig.guest.player()), 30.0, "guest gained nothing");

                var ownerReagent = new ItemStack(Items.BLAZE_POWDER, 2);
                payer.setItemInHand(HAND, ownerReagent);
                t.assertTrue(rig.use(rig.owner).consumesAction(), "the same physical tuning item works for the owner");
                assertMessage(t, rig.owner, "message.vector_regnum.cell_tuned", "fire");
                t.assertValueEqual(ownerReagent.getCount(), 1, "only the lawful tune consumes one powder");
                t.assertValueEqual(rig.cell().affinity(), ManaAffinity.FIRE, "lawful tune updated the stored affinity");
                t.assertValueEqual(t.getBlockState(CELL).getValue(ManaReservoirBlock.AFFINITY), ManaAffinity.FIRE,
                        "lawful tune updated the real block state");
                rig.close();
                t.succeed();
            }));
        });
    }

    private static final class Rig {
        private final GameTestHelper t;
        private final Actor owner, guest;
        private ClaimLedger.ClaimKey claimKey;
        private boolean closed;

        Rig(GameTestHelper t) {
            this.t = t;
            owner = join(t, 2);
            guest = join(t, 4);
        }

        ManaReservoirBlockEntity cell() { return t.getBlockEntity(CELL); }

        void claim() {
            var data = SpellGroundTrial.get(t.getLevel());
            claimKey = MultiplayerLifecycleService.key(t.getLevel(), t.absolutePos(CELL));
            var changed = data.ledger().claim(claimKey, owner.player().getUUID(), "", ClaimLedger.Access.OWNER_ONLY);
            t.assertTrue(changed.accepted() && data.replace(changed.ledger()), "an actual player owns the private chunk");
        }

        InteractionResult use(Actor actor) {
            var p = actor.player();
            var pos = t.absolutePos(CELL);
            p.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(pos));
            t.assertTrue(p.canInteractWithBlock(pos, 0), "actor's real position is within block interaction reach");
            var hit = new BlockHitResult(Vec3.atCenterOf(pos).add(-.5, 0, 0), Direction.WEST, pos, false);
            actor.overlays().clear();
            return p.gameMode.useItemOn(p, t.getLevel(), p.getItemInHand(HAND), HAND, hit);
        }

        void assertGuestRefused(String reason) {
            var entity = cell();
            var registry = t.getLevel().registryAccess();
            var old = entity.saveWithFullMetadata(registry);
            var state = t.getBlockState(CELL);
            var item = guest.player().getItemInHand(HAND).copy();
            double unauth = ManaData.available(guest.player()), authorized = ManaData.available(owner.player());
            t.assertTrue(!use(guest).consumesAction(), reason + " never reports a successful interaction");
            t.assertTrue(guest.overlays().stream().noneMatch(message -> message.getContents() instanceof TranslatableContents tr
                    && List.of("message.vector_regnum.cell_status", "message.vector_regnum.cell_drew",
                            "message.vector_regnum.cell_tuned").contains(tr.getKey())), reason + " reveals no protected status or success");
            t.assertValueEqual(ManaData.available(guest.player()), unauth, reason + " did not credit the guest");
            t.assertValueEqual(ManaData.available(owner.player()), authorized, reason + " did not change the owner balance");
            t.assertValueEqual(entity.saveWithFullMetadata(registry), old, reason + " left all cell data unchanged");
            t.assertValueEqual(t.getBlockState(CELL), state, reason + " left the block state unchanged");
            t.assertTrue(ItemStack.matches(item, guest.player().getItemInHand(HAND)), reason + " did not consume the guest's item");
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
            var level = t.getLevel();
            if (claimKey != null) {
                var data = SpellGroundTrial.get(level);
                var ledger = data.ledger();
                var uuid = owner.player().getUUID();
                ledger.at(claimKey).filter(claim -> claim.owner().equals(uuid))
                        .ifPresent(ignored -> data.replace(ledger.release(claimKey, uuid, false).ledger()));
            }
            level.getServer().getPlayerList().remove(guest.player());
            level.getServer().getPlayerList().remove(owner.player());
        }
    }

    private static TranslatableContents last(GameTestHelper t, Actor actor) {
        t.assertTrue(!actor.overlays().isEmpty(), "real player received its localized result");
        var contents = actor.overlays().getLast().getContents();
        t.assertTrue(contents instanceof TranslatableContents, "localized reservoir message");
        return (TranslatableContents) contents;
    }

    private static void assertStorageStatus(GameTestHelper t, Actor actor, int stored) {
        var status = last(t, actor);
        t.assertValueEqual(status.getKey(), "message.vector_regnum.cell_status", "authorized real block status");
        t.assertValueEqual(status.getArgs()[0], stored, "reported storage");
        t.assertValueEqual(status.getArgs()[1], 200, "reported capacity");
    }

    private static void assertMessage(GameTestHelper t, Actor actor, String key, Object value) {
        var message = last(t, actor);
        t.assertValueEqual(message.getKey(), key, "actual ordinary reservoir response");
        t.assertValueEqual(List.of(message.getArgs()), List.of(value), "exact draw or tune payload");
    }

    private record Actor(ServerPlayer player, List<Component> overlays) {}

    private static Actor join(GameTestHelper t, int z) {
        var world = t.getLevel();
        var server = world.getServer();
        var id = UUID.randomUUID();
        var cookie = CommonListenerCookie.createInitial(new GameProfile(id, "vial" + id.toString().substring(0, 8)), false);
        List<Component> overlays = new ArrayList<>();
        var p = new ServerPlayer(server, world, cookie.gameProfile(), cookie.clientInformation()) {
            @Override public void sendSystemMessage(Component message, boolean overlay) {
                if (overlay) overlays.add(message);
                super.sendSystemMessage(message, overlay);
            }
        };
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, p, cookie);
        p.setGameMode(GameType.SURVIVAL);
        t.assertTrue(!p.hasPermissions(2) && !p.isCreative(), "real ordinary survivor");
        var pos = Vec3.atBottomCenterOf(t.absolutePos(new BlockPos(1, 2, z)));
        p.moveTo(pos.x, pos.y, pos.z, -90, 0);
        p.setNoGravity(true);
        p.setDeltaMovement(Vec3.ZERO);
        p.setKnownMovement(Vec3.ZERO);
        ManaData.setForTesting(p, 300, 30);
        ManaData.setChannelAffinity(p, ManaAffinity.ARCANE);
        // Login supplies Field Notes and a starter tome. Put any held items in
        // the backpack, not the hands: vanilla skips block-use when crouching
        // with *either* hand occupied, even if the held item has no use action.
        for (InteractionHand hand : InteractionHand.values()) {
            var held = p.getItemInHand(hand);
            if (held.isEmpty()) continue;
            int empty = -1;
            for (int slot = 9; slot < p.getInventory().items.size(); slot++) {
                if (p.getInventory().getItem(slot).isEmpty()) {
                    empty = slot;
                    break;
                }
            }
            t.assertTrue(empty >= 0, "survivor has backpack room to free both hands");
            p.setItemInHand(hand, ItemStack.EMPTY);
            p.getInventory().setItem(empty, held);
        }
        return new Actor(p, overlays);
    }
}
