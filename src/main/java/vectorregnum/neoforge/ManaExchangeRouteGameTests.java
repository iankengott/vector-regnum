package vectorregnum.neoforge;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.physics.Energy;
import vectorregnum.core.physics.LocalManaExchange;
import vectorregnum.neoforge.multiplayer.ClaimLedger;
import vectorregnum.neoforge.multiplayer.SpellGroundTrial;
import vectorregnum.neoforge.multiplayer.MultiplayerLifecycleService;
import vectorregnum.neoforge.progression.ManaCrystalNodeBlock;
import vectorregnum.neoforge.progression.ProgressionContent;

/** Actual authenticated eye occupancies and independently authorized copper receiver. */
@GameTestHolder(VectorRegnumMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ManaExchangeRouteGameTests {
    @GameTest(template="empty",batch="mana_exchange_actual_eye_route_isolated",timeoutTicks=45)
    public void paidRoutePreparationUsesOnlyTheRealLoadedFirstHitAndRechecksEverySite(GameTestHelper test) {
        var scene=new Scene(test);
        scene.guard(()->{
            scene.setup();
            var draft=scene.prepare().orElseThrow(()->new AssertionError("actual three faces to copper must bind"));
            var input=draft.inputs();
            test.assertValueEqual(input,new ManaExchangeRoute.Inputs(new LocalManaExchange.Grid(2,1,4),
                    List.of(0,2,4,6),List.of(new LocalManaExchange.Edge(0,2),new LocalManaExchange.Edge(2,4),
                    new LocalManaExchange.Edge(4,6)),6,7,new LocalManaExchange.Edge(6,7)),
                    "grid contains only ordered actual eye occupancies and separately authorized receiver edge");
            test.assertTrue(draft.stillValid(),"exact live three-edge draft revalidates");
            var first=scene.assertFirst(scene.focus);
            test.assertTrue(draft.binds(scene.owner,first,Energy.Face.EAST),"opaque proof binds the actual selected face");
            test.assertFalse(draft.binds(scene.owner,first.withPosition(scene.receiver),Energy.Face.EAST)
                            || draft.binds(scene.owner,first,Energy.Face.WEST),
                    "another addressed position or copper direction cannot reuse this proof");
            var originalMana=ManaData.available(scene.owner);
            var originalPlayerData=scene.owner.getPersistentData().copy();
            long now=scene.world.getGameTime();
            var copper=Blocks.COPPER_BLOCK.defaultBlockState();
            var heat=ThermalStorage.get(scene.world);
            var focusBefore=heat.read(scene.focus,copper,now);
            var receiverBefore=heat.read(scene.receiver,copper,now);
            var proposedFocus=focusBefore.withHeat(focusBefore.heat()+17);
            var proposedReceiver=receiverBefore.withHeat(receiverBefore.heat()+23);
            var independent=ManaExchangeDomain.prepare(scene.owner,scene.node,first,Energy.Face.EAST).orElseThrow();
            test.assertFalse(heat.compareAndStageCopper(scene.owner,now,scene.focus,focusBefore,proposedFocus,
                    scene.receiver,receiverBefore,proposedReceiver,()->{
                        test.assertFalse(draft.stillValid() || independent.stillValid(),
                                "original before readers reject even actual provisional successor heat");
                        test.assertTrue(draft.stillValidWithCopperReadings(proposedFocus,proposedReceiver)
                                        && independent.stillValidWithCopperReadings(proposedFocus,proposedReceiver),
                                "both originally captured physical proofs accept the exact private stage");
                        test.assertFalse(draft.stillValidWithCopperReadings(proposedFocus,receiverBefore)
                                        || independent.stillValidWithCopperReadings(focusBefore,proposedReceiver),
                                "one wrong successor copper value cannot pass either proof");
                        var oldAim=scene.owner.getViewVector(1);
                        scene.owner.setYRot(-90);
                        scene.owner.setYHeadRot(-90);
                        scene.owner.setXRot(0);
                        test.assertTrue(oldAim.dot(scene.owner.getViewVector(1))<.1
                                        && !draft.stillValidWithCopperReadings(proposedFocus,proposedReceiver)
                                        && !independent.stillValidWithCopperReadings(proposedFocus,proposedReceiver),
                                "matching staged heat never revives a lost real gaze");
                        return false;
                    }),"fixture veto preserves the original copper without paying or publishing");
            scene.start();
            test.assertTrue(draft.stillValid() && independent.stillValid()
                            && !draft.stillValidWithCopperReadings(proposedFocus,proposedReceiver),
                    "exact original geometry and readings restored after the private stage veto");

            // Geometry behind a first hit is not part of the measured eye route.
            var rear=scene.focus.south();
            scene.put(rear,Blocks.STONE.defaultBlockState());
            test.assertTrue(draft.stillValid(),"no ownership or measurement behind the first collider");
            scene.put(rear,Blocks.AIR.defaultBlockState());

            // Change a genuine routed air cell into a noncolliding irregular object.
            var transit=scene.focus.north(2);
            scene.put(transit,Blocks.TORCH.defaultBlockState());
            scene.assertFirst(scene.focus);
            scene.refuse(draft,"an irregular non-air intermediate cannot silently pass");
            scene.put(transit,Blocks.STONE.defaultBlockState());
            scene.assertFirst(transit);
            scene.refuse(draft,"an actual earlier blocker cannot select another route");
            scene.put(transit,Blocks.AIR.defaultBlockState());

            // Exact diagonal passes through a corner, not three usable cardinal spans.
            var center=Vec3.atCenterOf(scene.focus);
            scene.pose(center.add(-2,0,-2),center,true);
            scene.assertFirst(scene.focus);
            test.assertTrue(scene.prepare().isEmpty(),"corner-touch diagonal occupancy cannot mint cardinal faces");
            scene.pose(scene.eye.add(0,0,-1),center,true);
            scene.assertFirst(scene.focus);
            test.assertTrue(scene.prepare().isEmpty(),"four real faces cannot be compressed into three");
            scene.start();

            var screen=scene.receiver.north();
            scene.put(screen,Blocks.STONE.defaultBlockState());
            scene.assertFirst(scene.focus);
            scene.assertClip(Vec3.atCenterOf(scene.receiver),screen);
            scene.refuse(draft,"the separate far copper neighbor is genuinely blocked");
            scene.put(screen,Blocks.AIR.defaultBlockState());
            scene.claimReceiver();
            scene.assertFirst(scene.focus);
            scene.refuse(draft,"the separately claimed receiver is not implied by a public first focus");
            scene.releaseClaim();
            scene.put(scene.receiver,Blocks.IRON_BLOCK.defaultBlockState());
            scene.refuse(draft,"replacement with another real conductor is not the authorized copper pair");
            scene.put(scene.receiver,Blocks.COPPER_BLOCK.defaultBlockState());

            // The real scout never requests a ticket or teleports the client
            // while momentarily pointing into a genuine unavailable column.
            scene.unloadedProbe();
            var fresh=scene.prepare().orElseThrow();
            test.assertTrue(fresh.stillValid(),"fresh original geometry is still independently authorized");
            test.assertValueEqual(scene.owner.getPersistentData(),originalPlayerData,"route preparation changes no player-owned state");
            test.assertValueEqual(ManaData.available(scene.owner),originalMana,"no paid service or free mana at geometry admission");
            test.assertValueEqual(scene.world.getBlockState(scene.node).getValue(ManaCrystalNodeBlock.CHARGE),4,
                    "no crystal debit during geometry admission");
            test.assertValueEqual(CastingResourceService.activeCount(scene.owner.getUUID()),0,"no escrow or cast created");

            test.runAfterDelay(1,()->scene.guard(()->{
                scene.start();
                test.assertFalse(fresh.stillValid(),"even identical positions need a new next-tick authority");
                test.assertTrue(scene.prepare().orElseThrow().stillValid(),"unchanged world permits an exact fresh route");
                scene.close();
                test.succeed();
            }));
        });
    }

    private static final class Scene {
        final GameTestHelper test;
        final ServerLevel world;
        final ServerPlayer owner;
        final EmbeddedChannel channel;
        final BlockPos focus,receiver,node;
        final Vec3 eye;
        final UUID claimant=UUID.randomUUID();
        final LinkedHashMap<BlockPos,BlockState> before=new LinkedHashMap<>();
        ClaimLedger.ClaimKey claim;
        boolean closed;

        Scene(GameTestHelper test) {
            this.test=test;
            world=test.getLevel();
            var base=test.absolutePos(new BlockPos(2,3,2));
            focus=new BlockPos((base.getX()&~15)+15,base.getY()+2,(base.getZ()&~15)+6);
            receiver=focus.east();
            node=focus.offset(-3,0,-1);
            eye=Vec3.atLowerCornerOf(focus.north(3)).add(.25,.5,.5);
            var id=UUID.randomUUID();
            var cookie=CommonListenerCookie.createInitial(
                    new GameProfile(id,"route"+id.toString().substring(0,8)),false);
            var link=new Connection(PacketFlow.SERVERBOUND);
            channel=new EmbeddedChannel(link);
            owner=new ServerPlayer(world.getServer(),world,cookie.gameProfile(),cookie.clientInformation());
            world.getServer().getPlayerList().placeNewPlayer(link,owner,cookie);
        }

        void setup() {
            owner.setGameMode(GameType.SURVIVAL);
            owner.setNoGravity(true);
            test.assertTrue(!owner.isCreative() && !owner.hasPermissions(2),"real ordinary connected actor");
            for (int x=-4;x<=2;x++) for (int y=-2;y<=2;y++) for (int z=-5;z<=1;z++) {
                var at=focus.offset(x,y,z);
                var chunk=world.getChunkSource().getChunkNow(at.getX()>>4,at.getZ()>>4);
                test.assertTrue(chunk!=null,"only prepared already loaded arena cells "+at);
                if (!chunk.getBlockState(at).isAir()) put(at,Blocks.AIR.defaultBlockState());
            }
            put(focus,Blocks.COPPER_BLOCK.defaultBlockState());
            put(receiver,Blocks.COPPER_BLOCK.defaultBlockState());
            put(node,ProgressionContent.manaCrystalNode().defaultBlockState()
                    .setValue(ManaCrystalNodeBlock.CHARGE,4).setValue(ManaCrystalNodeBlock.NATURAL,false));
            start();
            assertFirst(focus);
        }

        void start() { pose(eye,Vec3.atCenterOf(focus),true); }

        void pose(Vec3 placedEye,Vec3 aim,boolean client) {
            var feet=placedEye.subtract(0,owner.getEyeHeight(),0);
            owner.setPos(feet);
            owner.setDeltaMovement(Vec3.ZERO);
            owner.setKnownMovement(Vec3.ZERO);
            owner.lookAt(EntityAnchorArgument.Anchor.EYES,aim);
            if (client) owner.connection.teleport(feet.x,feet.y,feet.z,owner.getYRot(),owner.getXRot());
        }

        BlockHitResult assertFirst(BlockPos expected) {
            var start=owner.getEyePosition();
            return assertClip(start.add(owner.getViewVector(1).scale(4)),expected);
        }

        BlockHitResult assertClip(Vec3 end,BlockPos expected) {
            var start=owner.getEyePosition();
            test.assertTrue(InstrumentSight.allSightlineChunksLoaded(start,end,
                    (x,z)->world.getChunkSource().getChunkNow(x,z)!=null),"diagnostic control ray is fully loaded");
            var hit=world.clip(new ClipContext(start,end,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,owner));
            test.assertTrue(hit.getType()==HitResult.Type.BLOCK && hit.getBlockPos().equals(expected),
                    "actual server gaze first hits "+expected+"; instead "+hit.getType()+" "+hit.getBlockPos());
            return hit;
        }

        java.util.Optional<ManaExchangeRoute.Draft> prepare() {
            return ManaExchangeRoute.prepare(owner,node,Energy.Face.EAST);
        }

        void refuse(ManaExchangeRoute.Draft old,String because) {
            test.assertTrue(prepare().isEmpty() && !old.stillValid(),because);
        }

        void unloadedProbe() {
            for (Direction side : List.of(Direction.NORTH,Direction.SOUTH,Direction.WEST,Direction.EAST)) {
                BlockPos here=focus;
                for (int i=0;i<38;i++) {
                    var across=here.relative(side,16);
                    if (loaded(across)) { here=across; continue; }
                    int x=here.getX()&15, z=here.getZ()&15;
                    int margin=switch(side) {
                        case NORTH->z; case SOUTH->15-z; case WEST->x; case EAST->15-x;
                        default->throw new IllegalStateException();
                    };
                    var edge=here.relative(side,margin);
                    var dry=edge.atY(Math.max(focus.getY()+12,world.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                            edge.getX(),edge.getZ())+4));
                    var next=dry.relative(side);
                    if (!loaded(dry) || loaded(next) || world.isOutsideBuildHeight(dry)
                            || !world.getBlockState(dry).isAir()) break;
                    try {
                        var high=Vec3.atCenterOf(dry);
                        pose(high,high.add(Vec3.atLowerCornerOf(side.getNormal()).scale(3)),false);
                        test.assertTrue(prepare().isEmpty() && !loaded(next),
                                "real unavailable next eye-route cell prevents preparation without loading");
                        return;
                    } finally { start(); }
                }
            }
            test.fail("fixture couldn't find a real loaded/unloaded edge using only bounded getChunkNow");
        }

        boolean loaded(BlockPos pos) {
            return world.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4)!=null;
        }

        void claimReceiver() {
            var key=MultiplayerLifecycleService.key(world,receiver);
            test.assertTrue(!key.equals(MultiplayerLifecycleService.key(world,focus))
                            && !key.equals(MultiplayerLifecycleService.key(world,node)),
                    "only the far independent copper receiver column is private");
            var data=SpellGroundTrial.get(world);
            var change=data.ledger().claim(key,claimant,"",ClaimLedger.Access.OWNER_ONLY);
            test.assertTrue(change.accepted() && data.replace(change.ledger()),"real foreign receiver claim");
            claim=key;
        }

        void releaseClaim() {
            if (claim==null) return;
            var data=SpellGroundTrial.get(world);
            var released=data.ledger().release(claim,claimant,false);
            if (released.accepted()) data.replace(released.ledger());
            claim=null;
        }

        void put(BlockPos pos,BlockState state) {
            var chunk=world.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4);
            test.assertTrue(chunk!=null,"fixture will not force a missing chunk");
            if (!before.containsKey(pos)) {
                var old=chunk.getBlockState(pos);
                // The route leaves its own plot. This batch runs alone, so a device out there was left by a test that is over.
                if (old.hasBlockEntity() && world.getServer() instanceof net.minecraft.gametest.framework.GameTestServer) {
                    world.setBlock(pos,Blocks.AIR.defaultBlockState(),2);
                    old=chunk.getBlockState(pos);
                }
                test.assertTrue(!old.hasBlockEntity() && chunk.getBlockEntities().get(pos)==null,
                        "fixture won't overwrite a prior block entity: " + old + " at " + pos + ", test at " + test.absolutePos(BlockPos.ZERO));
                before.put(pos,old);
            }
            world.setBlock(pos,state,Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE);
        }

        void guard(Runnable action) {
            try { action.run(); }
            catch (RuntimeException | Error failure) { close(); throw failure; }
        }

        void close() {
            if (closed) return;
            closed=true;
            releaseClaim();
            before.reversed().forEach((pos,state)->world.setBlock(pos,state,Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE));
            var players=world.getServer().getPlayerList();
            if (players.getPlayer(owner.getUUID())==owner) players.remove(owner);
            channel.finishAndReleaseAll();
        }
    }
}
