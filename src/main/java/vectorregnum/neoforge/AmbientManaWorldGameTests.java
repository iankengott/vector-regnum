package vectorregnum.neoforge;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.LinkedHashMap;
import java.util.UUID;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.physics.AmbientManaField.Scale;
import vectorregnum.neoforge.multiplayer.ClaimLedger;
import vectorregnum.neoforge.multiplayer.SpellGroundTrial;
import vectorregnum.neoforge.multiplayer.MultiplayerLifecycleService;
import vectorregnum.neoforge.progression.ManaCrystalNodeBlock;
import vectorregnum.neoforge.progression.ProgressionContent;

/** Exact same-cell authority and private real source; never inject a seed or send a packet. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class AmbientManaWorldGameTests {
    // Exact readings are compared while blocks move and chunks load, so the ground's part is held still.
    @net.minecraft.gametest.framework.BeforeBatch(batch = "ambient_cast_focus_isolated")
    public static void holdGround(net.minecraft.server.level.ServerLevel world) { LooseMana.get(world).holdStill(); }

    @net.minecraft.gametest.framework.AfterBatch(batch = "ambient_cast_focus_isolated")
    public static void releaseGround(net.minecraft.server.level.ServerLevel world) { LooseMana.get(world).release(); }

    @GameTest(template = "empty", batch = "ambient_cast_focus_isolated")
    public static void sharedAmbientFocusUsesRealChargeAndRejectsInvalidAuthority(GameTestHelper t) {
        ServerLevel world = t.getLevel();
        var server = world.getServer();
        var id = UUID.randomUUID();
        var cookie = CommonListenerCookie.createInitial(
                new GameProfile(id,"sample"+id.toString().substring(0,7)),false);
        var p = new ServerPlayer(server,world,cookie.gameProfile(),cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        var transport = new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection,p,cookie);
        p.setGameMode(GameType.SURVIVAL);
        p.setItemSlot(EquipmentSlot.HEAD,ItemStack.EMPTY);

        var base = t.absolutePos(new BlockPos(2,3,2));
        var rest = new BlockPos((base.getX() & ~15)+1,base.getY(),(base.getZ() & ~15)+8);
        var focus = rest.offset(-2,1,0); // Adjacent column can be denied without claiming the player.
        // A solid node supplies nearby current, but the view must not sample
        // a point inside its collider. Both paths are compared at the open focus.
        var source = focus.south();
        var wall = rest.west();
        var feet = Vec3.atBottomCenterOf(rest);
        p.moveTo(feet.x,feet.y,feet.z,90,0);
        p.lookAt(EntityAnchorArgument.Anchor.EYES,Vec3.atCenterOf(focus));
        p.connection.teleport(feet.x,feet.y,feet.z,p.getYRot(),p.getXRot());
        p.setNoGravity(true);
        p.setDeltaMovement(Vec3.ZERO);
        p.setKnownMovement(Vec3.ZERO);

        var changes = new LinkedHashMap<BlockPos,BlockState>();
        var claim = SpellGroundTrial.get(world);
        var key = MultiplayerLifecycleService.key(world,focus);
        var owner = UUID.randomUUID();
        boolean assertedClaim = false;
        try {
            t.assertTrue(!p.isCreative() && !p.hasPermissions(2) && p.getItemBySlot(EquipmentSlot.HEAD).isEmpty(),
                    "connected nonoperator needs no goggles to sample an actual spell focus");
            for (int x=-4;x<=0;x++) for (int y=0;y<=2;y++) for (int z=0;z<=1;z++) {
                var pos = rest.offset(x,y,z);
                t.assertTrue(world.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4)!=null,
                        "fixtures use already loaded space");
                t.assertTrue(world.getBlockEntity(pos)==null,"fixture won't replace an existing block entity");
                changes.put(pos.immutable(),world.getBlockState(pos));
                world.setBlockAndUpdate(pos,Blocks.AIR.defaultBlockState());
            }
            var charged = ProgressionContent.MANA_CRYSTAL_NODE.get().defaultBlockState();
            world.setBlockAndUpdate(source,charged.setValue(ManaCrystalNodeBlock.CHARGE,8));
            // A storage room in the same chunk must not hide the crystal.
            for (int i=0;i<160;i++) {
                var pos = rest.offset(-3-i%8,6+i/32,i/8%4);
                changes.put(pos.immutable(),world.getBlockState(pos));
                world.setBlockAndUpdate(pos,Blocks.CHEST.defaultBlockState());
            }
            var cast = AmbientManaWorld.sampleForCast(p,focus,Scale.FINE).orElseThrow();
            var frame = AmbientManaWorld.observeForGoggles(p,Scale.FINE).orElseThrow();
            var intended=Vec3.atCenterOf(focus).subtract(p.getEyePosition()).normalize();
            t.assertTrue(frame.look().dot(intended)>.999999 && frame.shape().contains(frame.center(),focus)
                            && ManaGogglesFootprint.coneAllows(Scale.FINE,p.getEyePosition(),frame.look(),Vec3.atCenterOf(focus)),
                    "the actual pinned Fine gaze acquires a lattice containing the permitted focus: center="
                            +frame.center()+" focus="+focus+" gaze="+frame.look());
            t.assertValueEqual(frame.sample(focus).orElseThrow(),cast,
                    "the exact permitted sample agrees with the real Fine goggles-frame path");
            t.assertTrue(frame.sample(rest.east(3)).isEmpty(),"frame cannot probe past its fine lattice");
            double funds = ManaData.available(p);
            world.setBlockAndUpdate(source,charged.setValue(ManaCrystalNodeBlock.CHARGE,0));
            var spent = AmbientManaWorld.sampleForCast(p,focus,Scale.FINE).orElseThrow();
            var spentView = AmbientManaWorld.observeForGoggles(p,Scale.FINE).orElseThrow();
            t.assertTrue(cast.density()>spent.density() || spent.density()==1,"visible actual charge adds local density, up to the most there is");
            t.assertValueEqual(spentView.sample(focus).orElseThrow(),spent,
                    "a fresh Fine frame observes the same real source depletion");
            t.assertValueEqual(ManaData.available(p),funds,"ambient observation never credits or debits player mana");

            world.setBlockAndUpdate(wall.above(),Blocks.STONE.defaultBlockState());
            var blocked = AmbientManaWorld.observeForGoggles(p,Scale.FINE).orElseThrow();
            t.assertTrue(AmbientManaWorld.sampleForCast(p,focus,Scale.FINE).isEmpty()
                            && frame.sample(focus).isEmpty() && blocked.sample(focus).isEmpty(),
                    "a real earlier solid block denies both focus rays, including a frame created before the wall");
            t.assertTrue(blocked.center().distSqr(rest)<frame.center().distSqr(rest),
                    "a fresh Fine gaze stops on the near side of the actual wall");
            world.setBlockAndUpdate(wall.above(),Blocks.AIR.defaultBlockState());
            t.assertValueEqual(AmbientManaWorld.observeForGoggles(p,Scale.FINE).orElseThrow()
                    .sample(focus).orElseThrow(),spent,"reopened Fine ray restores the permitted focus");

            var changed = claim.ledger().claim(key,owner,"",ClaimLedger.Access.OWNER_ONLY);
            assertedClaim = changed.accepted() && claim.replace(changed.ledger());
            t.assertTrue(assertedClaim,"exclusive neighbor claim takes effect");
            t.assertTrue(AmbientManaWorld.sampleForCast(p,focus,Scale.FINE).isEmpty()
                            && frame.sample(focus).isEmpty(),
                    "both current permission checks deny the private cell");
            t.assertTrue(AmbientManaWorld.sampleForCast(p,rest.east(25),Scale.COARSE).isEmpty(),
                    "beyond the fixed spell range is not a possible observation");
            t.succeed();
        } finally {
            if (assertedClaim) {
                var removed = claim.ledger().release(key,owner,false);
                if (removed.accepted()) claim.replace(removed.ledger());
            }
            changes.reversed().forEach(world::setBlockAndUpdate);
            server.getPlayerList().remove(p);
            transport.finishAndReleaseAll();
        }
    }
}
