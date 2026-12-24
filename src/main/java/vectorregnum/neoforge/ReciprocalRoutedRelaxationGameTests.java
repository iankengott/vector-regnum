package vectorregnum.neoforge;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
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
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.Element;
import vectorregnum.core.NaturalElementSelector;
import vectorregnum.core.physics.Energy;
import vectorregnum.core.physics.LocalManaExchange;
import vectorregnum.core.physics.LocalManaExchange.CellState;
import vectorregnum.neoforge.ReciprocalManaTrialState.Handle;
import vectorregnum.neoforge.ReciprocalManaTrialState.Relaxation;
import vectorregnum.neoforge.ReciprocalManaTrialState.Revision;
import vectorregnum.neoforge.multiplayer.ClaimLedger;
import vectorregnum.neoforge.multiplayer.SpellGroundTrial;
import vectorregnum.neoforge.multiplayer.MultiplayerLifecycleService;
import vectorregnum.neoforge.progression.ManaCrystalNodeBlock;
import vectorregnum.neoforge.progression.ProgressionContent;

/** Actual paid routed wake, then two explicit authorized ticks only; never a background field. */
@GameTestHolder(VectorRegnumMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ReciprocalRoutedRelaxationGameTests {
    private static final Energy.Face FACE=Energy.Face.SOUTH;
    private static final long DENSE_BASELINE=4096;

    @GameTest(template="empty",batch="reciprocal_paid_relaxation_isolated",timeoutTicks=40)
    public void onlyPrivatePaidLineageRelaxesOnLaterTicksAndRetainsTheDepositedTotal(GameTestHelper test) {
        var scene=new Scene(test);
        scene.guard(()->{
            scene.open();
            var aim=scene.aimCopper();
            var route=ManaExchangeRoute.prepare(scene.owner,scene.node,FACE).orElseThrow().inputs();
            var cells=new ArrayList<CellState>();
            for (int i=0;i<route.grid().size();i++) {
                long q=route.orderedCells().contains(i) || i==route.receiverCell() ? DENSE_BASELINE : 0;
                cells.add(new CellState(q,q,LocalManaExchange.AMBIENT_MOBILITY_Q8));
            }
            var id=UUID.randomUUID();
            var handle=ReciprocalManaTrialState.openRouted(scene.owner,id,scene.node,aim,FACE,cells).orElseThrow();
            var before=ReciprocalManaTrialState.view(scene.owner,handle,id).orElseThrow();
            var aimedNode=scene.aimNode();
            var draw=ReciprocalManaTrialState.beginDraw(scene.owner,handle,id,before,aimedNode).orElseThrow();
            var result=scene.click(aimedNode);
            test.assertTrue(result.consumesAction(),"authenticated ordinary finite draw at the same exact eye occupancy");
            var funded=ReciprocalManaTrialState.installDraw(scene.owner,handle,id,draw,result).orElseThrow();
            test.assertTrue(scene.charges()==1 && ManaData.available(scene.owner)==100
                            && funded.snapshot().cells().equals(cells),
                    "actual prior payment capacity and matching node yielded one real debit, not an ambient reset");
            test.runAfterDelay(2,()->scene.guard(()->{
                var copper=scene.aimCopper();
                test.assertTrue(ReciprocalManaTrialState.relax(scene.owner,handle,id,funded,copper).isEmpty(),
                        "an earlier genuine draw or a dense static lattice is not a paid wake");
                var settlement=ReciprocalRoutedCast.begin(scene.owner,handle,id,funded,copper).orElseThrow();
                Revision paid;
                double balance;
                try (settlement) {
                    var outcome=settlement.finish();
                    test.assertValueEqual(outcome.status(),ReciprocalRoutedCast.Status.COMMITTED,
                            "genuine authored paid copper cast establishes canonical relaxation lineage");
                    var physical=outcome.publication().orElseThrow();
                    paid=physical.revision();
                    balance=ManaData.available(scene.owner);
                    test.assertTrue(physical.payment().isPresent() && balance<100 && physical.packet().depositedQuanta()>0,
                            "actual escrow spent and positive authored wake deposited");
                    test.assertValueEqual(paid.snapshot().cellQuanta(),funded.snapshot().cellQuanta()
                                    +physical.packet().depositedQuanta(),"paid current stock includes exact persistent wake");
                }
                test.assertTrue(ReciprocalManaTrialState.relax(scene.owner,handle,id,paid,copper).isEmpty(),
                        "paid stage cannot run a relaxation in its own commit tick");
                var focusHeat=scene.heat(scene.focus);
                var receiverHeat=scene.heat(scene.receiver);
                test.assertTrue(focusHeat.heat()>Energy.AMBIENT && receiverHeat.heat()>Energy.AMBIENT,
                        "actual physical paid copper temperatures present");
                test.assertValueEqual(paid.snapshot().cells().get(route.focusCell()).mobilityQ8(),mobility(focusHeat),
                        "retained focus mobility fitted to actual settled copper");
                test.assertValueEqual(paid.snapshot().cells().get(route.receiverCell()).mobilityQ8(),mobility(receiverHeat),
                        "retained receiver mobility fitted to actual settled copper");
                test.runAfterDelay(2,()->scene.guard(()->{
                    var first=step(scene,route,handle,id,paid);
                    test.assertTrue(first.claimForOwner(scene.connectGuest(),scene.aimCopper()).isEmpty(),
                            "a real bystander cannot claim signed flow from this opaque trial");
                    assertOwnedStep(scene,route,first,paid);
                    test.assertTrue(first.claimForOwner(scene.owner,scene.aimCopper()).isEmpty(),
                            "accepted same-tick observation is one-use");
                    test.assertTrue(ReciprocalManaTrialState.relax(scene.owner,handle,id,first.revision(),
                            scene.aimCopper()).isEmpty(),"no more than one authoritative relaxation per tick");
                    test.runAfterDelay(2,()->scene.guard(()->{
                        var second=step(scene,route,handle,id,first.revision());
                        scene.setReceiverClaim();
                        try {
                            test.assertTrue(second.claimForOwner(scene.owner,scene.aimCopper()).isEmpty(),
                                    "current observation refuses a newly private receiver without changing the stored step");
                        } finally { scene.releaseClaim(); }
                        assertOwnedStep(scene,route,second,first.revision());
                        test.assertTrue(first.claimForOwner(scene.owner,scene.aimCopper()).isEmpty(),
                                "earlier revision can't act as a current observation");
                        test.runAfterDelay(2,()->scene.guard(()->{
                            scene.setReceiverClaim();
                            try {
                                test.assertTrue(ReciprocalManaTrialState.relax(scene.owner,handle,id,second.revision(),
                                                scene.aimCopper()).isEmpty(),
                                        "closed actual copper face refuses the whole step, rather than revealing remaining links");
                            } finally { scene.releaseClaim(); }
                            var finalRevision=ReciprocalManaTrialState.view(scene.owner,handle,id).orElseThrow();
                            test.assertTrue(finalRevision==second.revision(),"permission denial did not replace any canonical stock");
                            test.assertValueEqual(finalRevision.snapshot().accountedQuanta(),paid.snapshot().accountedQuanta(),
                                    "all cell and active/disposed stock conserves exact paid accounting");
                            test.assertValueEqual(finalRevision.snapshot().cellQuanta(),paid.snapshot().cellQuanta(),
                                    "wake spreads without decaying back to the original regional amount");
                            test.assertValueEqual(ManaData.available(scene.owner),balance,"relaxation and refusal neither spend nor credit purse");
                            test.assertValueEqual(scene.charges(),1,"no extra node draw while relaxing");
                            test.assertValueEqual(CastingResourceService.activeCount(scene.owner.getUUID()),0,"no pending experimental escrow");
                            long now=scene.world.getGameTime();
                            test.assertValueEqual(scene.heat(scene.focus),focusHeat.at(now),
                                    "relaxation doesn't change physical focus except ordinary lazy drift");
                            test.assertValueEqual(scene.heat(scene.receiver),receiverHeat.at(now),
                                    "relaxation doesn't change physical receiver except ordinary lazy drift");
                            scene.close();
                            test.succeed();
                        }));
                    }));
                }));
            }));
        });
    }

    private static Relaxation step(Scene scene,ManaExchangeRoute.Inputs route,Handle handle,UUID id,Revision previous) {
        var aimed=scene.aimCopper();
        var copied=new Revision(previous.generation(),previous.snapshot());
        scene.test.assertTrue(ReciprocalManaTrialState.relax(scene.owner,handle,id,copied,aimed).isEmpty(),
                "equal-looking prior cannot replay actual paid lineage");
        var accepted=ReciprocalManaTrialState.relax(scene.owner,handle,id,previous,aimed).orElseThrow();
        scene.test.assertTrue(accepted.previous()==previous && accepted.revision().generation()==previous.generation()+1,
                "one exact current revision becomes one immutable successor");
        return accepted;
    }

    private static void assertOwnedStep(Scene scene,ManaExchangeRoute.Inputs route,Relaxation accepted,Revision before) {
        var trusted=accepted.claimForOwner(scene.owner,scene.aimCopper()).orElseThrow();
        var faces=new ArrayList<>(route.authorizedFaces());
        faces.add(route.authorizedCopperFace());
        var old=before.snapshot();
        var measured=LocalManaExchange.planStep(old,faces,List.of()).commitAgainst(old).orElseThrow();
        scene.test.assertTrue(trusted.snapshot()==accepted.revision().snapshot()
                        && trusted.snapshot().equals(measured.snapshot())
                        && trusted.faceExchanges().equals(measured.faceExchanges())
                        && !trusted.faceExchanges().isEmpty(),
                "receipts are the exact nonzero signed canonical q/step using both retained fitted mobilities");
        scene.test.assertTrue(trusted.faceExchanges().stream().allMatch(edge->faces.contains(edge.face())),
                "no closed/filler or invented direction emitted");
        scene.test.assertTrue(contrast(route,trusted.snapshot())<contrast(route,old),"stored paid contrast narrowed");
        scene.test.assertValueEqual(trusted.snapshot().stores(),old.stores(),"all named banks untouched");
        scene.test.assertValueEqual(trusted.snapshot().cellQuanta(),old.cellQuanta(),"conservative closed lattice");
    }

    private static long contrast(ManaExchangeRoute.Inputs route,LocalManaExchange.Snapshot snapshot) {
        long min=snapshot.cells().get(route.receiverCell()).manaQuanta(), max=min;
        for (int cell : route.orderedCells()) {
            long stock=snapshot.cells().get(cell).manaQuanta();
            min=Math.min(min,stock); max=Math.max(max,stock);
        }
        return max-min;
    }

    private static int mobility(Energy.Cell copper) {
        return Math.clamp(LocalManaExchange.AMBIENT_MOBILITY_Q8+Math.floorDiv(copper.heat()-Energy.AMBIENT,4),
                LocalManaExchange.MIN_MOBILITY_Q8,LocalManaExchange.MAX_MOBILITY_Q8);
    }

    private record Login(ServerPlayer player,EmbeddedChannel channel) {}

    private static final class Scene {
        final GameTestHelper test;
        final ServerLevel world;
        final BlockPos node,focus,receiver;
        final Vec3 feet;
        final List<Login> actors=new ArrayList<>();
        final LinkedHashMap<BlockPos,BlockState> before=new LinkedHashMap<>();
        final UUID foreign=UUID.randomUUID();
        ServerPlayer owner;
        ClaimLedger.ClaimKey claim;
        boolean closed;

        Scene(GameTestHelper test) {
            this.test=test; world=test.getLevel();
            var p=test.absolutePos(new BlockPos(3,3,3));
            focus=new BlockPos((p.getX()&~15)+9,p.getY()+2,(p.getZ()&~15)+15);
            receiver=focus.south();
            var anchor=focus.west(2).below();
            node=anchor.north();
            feet=Vec3.atLowerCornerOf(anchor).add(.5,0,.2);
        }

        void open() {
            for (int x=-3;x<=1;x++) for (int y=-2;y<=2;y++) for (int z=-2;z<=2;z++) {
                var p=focus.offset(x,y,z);
                var chunk=world.getChunkSource().getChunkNow(p.getX()>>4,p.getZ()>>4);
                test.assertTrue(chunk!=null,"native proof uses only an already loaded two-column fixture");
                if (!chunk.getBlockState(p).isAir()) put(p,Blocks.AIR.defaultBlockState());
            }
            owner=connect(fireIdentity());
            put(focus,Blocks.COPPER_BLOCK.defaultBlockState());
            put(receiver,Blocks.COPPER_BLOCK.defaultBlockState());
            put(node,ProgressionContent.manaCrystalNode().defaultBlockState().setValue(ManaCrystalNodeBlock.NATURAL,false)
                    .setValue(ManaCrystalNodeBlock.CHARGE,2).setValue(ManaCrystalNodeBlock.AFFINITY,ManaData.channelAffinity(owner)));
            var shard=new ItemStack(ProgressionContent.manaCrystalShard());
            owner.setItemInHand(InteractionHand.MAIN_HAND,shard);
            test.assertTrue(click(aimNode()).consumesAction() && shard.isEmpty()
                            && ManaData.capacity(owner)==vectorregnum.neoforge.progression.ManaDrawRules.CAPACITY_PER_SHARD && ManaData.available(owner)==0,
                    "actual shard use gives only initial capacity");
            owner.setItemInHand(InteractionHand.MAIN_HAND,ItemStack.EMPTY);
            edit("new paid_relaxation_witness");
            edit("place 0 0 VM_MANA_COUPLING"); edit("parameter 0 0 1");
            edit("place 0 1 VM_HEAT"); edit("parameter 0 1 12");
            edit("place 0 2 VM_LINK"); edit("parameter 0 2 4");
            edit("place 0 3 VM_CONDUCT"); edit("parameter 0 3 32");
            edit("place 0 4 EXECUTE");
            test.assertTrue(heat(focus).heat()==Energy.AMBIENT && heat(receiver).heat()==Energy.AMBIENT,
                    "fixture both actual copper blocks begin genuinely ambient");
        }

        private static UUID fireIdentity() {
            var seed=UUID.randomUUID();
            for (int i=0;i<256;i++) {
                var choice=new UUID(seed.getMostSignificantBits()+i,seed.getLeastSignificantBits()|1L);
                if (NaturalElementSelector.select(choice)==Element.FIRE) return choice;
            }
            throw new IllegalStateException("No Fire test identity");
        }

        ServerPlayer connectGuest() { return connect(UUID.randomUUID()); }

        ServerPlayer connect(UUID id) {
            var cookie=CommonListenerCookie.createInitial(
                    new GameProfile(id,"flow"+id.toString().substring(0,8)),false);
            var link=new Connection(PacketFlow.SERVERBOUND);
            var channel=new EmbeddedChannel(link);
            var actor=new ServerPlayer(world.getServer(),world,cookie.gameProfile(),cookie.clientInformation());
            actors.add(new Login(actor,channel));
            world.getServer().getPlayerList().placeNewPlayer(link,actor,cookie);
            actor.setGameMode(GameType.SURVIVAL);
            actor.setNoGravity(true);
            actor.moveTo(feet.x,feet.y,feet.z,0,0);
            actor.connection.teleport(feet.x,feet.y,feet.z,actor.getYRot(),actor.getXRot());
            for (var hand : InteractionHand.values()) {
                var item=actor.getItemInHand(hand);
                if (item.isEmpty()) continue;
                int free=actor.getInventory().getFreeSlot();
                test.assertTrue(free>=0,"keep each onboarding item before real empty-hand node use");
                actor.getInventory().setItem(free,item);
                actor.setItemInHand(hand,ItemStack.EMPTY);
            }
            test.assertTrue(!actor.isCreative() && !actor.hasPermissions(2) && ManaData.available(actor)==0,
                    "ordinary fresh real connected survival actor");
            return actor;
        }

        BlockHitResult aimCopper() {
            var eye=feet.add(0,owner.getEyeHeight(),0);
            return aim(new Vec3(focus.getX()+.5,eye.y,eye.z),focus);
        }

        BlockHitResult aimNode() {
            test.assertTrue(feet.distanceToSqr(Vec3.atCenterOf(node))<1,"true matching finite draw is at full geometric efficiency");
            return aim(Vec3.atCenterOf(node),node);
        }

        BlockHitResult aim(Vec3 point,BlockPos expected) {
            owner.setPos(feet);
            owner.setDeltaMovement(Vec3.ZERO);
            owner.setKnownMovement(Vec3.ZERO);
            owner.lookAt(EntityAnchorArgument.Anchor.EYES,point);
            owner.connection.teleport(feet.x,feet.y,feet.z,owner.getYRot(),owner.getXRot());
            var eye=owner.getEyePosition();
            var end=eye.add(owner.getViewVector(1).scale(4));
            var hit=InstrumentSight.firstLoadedHit(eye,end,(x,z)->world.getChunkSource().getChunkNow(x,z)!=null,
                    (a,b)->world.clip(new ClipContext(a,b,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,owner))).orElseThrow();
            test.assertTrue(hit.getType()==HitResult.Type.BLOCK && hit.getBlockPos().equals(expected),
                    "real fixed-occupancy gaze hits expected "+expected+" instead of "+hit.getBlockPos());
            return hit;
        }

        void edit(String part) {
            try {
                test.assertValueEqual(world.getServer().getCommands().getDispatcher().execute("vectorregnum circle "+part,
                        owner.createCommandSourceStack().withPermission(0)),1,"actual ordinary typed editor "+part);
            } catch (CommandSyntaxException problem) {
                throw new IllegalStateException("Authored paid relaxation "+part,problem);
            }
        }

        InteractionResult click(BlockHitResult hit) {
            return owner.gameMode.useItemOn(owner,world,owner.getMainHandItem(),InteractionHand.MAIN_HAND,hit);
        }

        int charges() { return world.getBlockState(node).getValue(ManaCrystalNodeBlock.CHARGE); }

        Energy.Cell heat(BlockPos pos) {
            return ThermalStorage.get(world).read(pos,world.getBlockState(pos),world.getGameTime());
        }

        void setReceiverClaim() {
            var key=MultiplayerLifecycleService.key(world,receiver);
            test.assertTrue(!key.equals(MultiplayerLifecycleService.key(world,focus)),"only receiver column newly private");
            var data=SpellGroundTrial.get(world);
            var change=data.ledger().claim(key,foreign,"",ClaimLedger.Access.OWNER_ONLY);
            test.assertTrue(change.accepted() && data.replace(change.ledger()),"real external claim");
            claim=key;
        }

        void releaseClaim() {
            if (claim==null) return;
            var data=SpellGroundTrial.get(world);
            var released=data.ledger().release(claim,foreign,false);
            if (released.accepted()) data.replace(released.ledger());
            claim=null;
        }

        void put(BlockPos pos,BlockState state) {
            var chunk=world.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4);
            test.assertTrue(chunk!=null,"no fixture chunk acquisition");
            if (!before.containsKey(pos)) {
                var previous=chunk.getBlockState(pos);
                test.assertTrue(!previous.hasBlockEntity() && chunk.getBlockEntities().get(pos)==null,"preserve any prior device");
                before.put(pos,previous);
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
            if (owner!=null) {
                var storage=ThermalStorage.get(world);
                var ambient=Energy.Cell.ambient(world.getGameTime());
                for (var pos : List.of(focus,receiver))
                    if (before.containsKey(pos) && world.getBlockState(pos).is(Blocks.COPPER_BLOCK))
                        storage.write(pos,Blocks.COPPER_BLOCK.defaultBlockState(),ambient,owner);
            }
            before.reversed().forEach((pos,state)->world.setBlock(pos,state,Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE));
            var players=world.getServer().getPlayerList();
            for (var login : actors) {
                if (players.getPlayer(login.player.getUUID())==login.player) players.remove(login.player);
                login.channel.finishAndReleaseAll();
            }
        }
    }
}
