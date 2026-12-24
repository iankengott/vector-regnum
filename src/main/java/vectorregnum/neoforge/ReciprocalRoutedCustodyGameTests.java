package vectorregnum.neoforge;

import com.mojang.authlib.GameProfile;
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
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.casting.ResourceEscrow;
import vectorregnum.core.physics.Energy;
import vectorregnum.core.physics.LocalManaExchange;
import vectorregnum.core.physics.LocalManaExchange.Bank;
import vectorregnum.core.physics.LocalManaExchange.CellState;
import vectorregnum.core.physics.LocalManaExchange.Snapshot;
import vectorregnum.neoforge.multiplayer.ClaimLedger;
import vectorregnum.neoforge.multiplayer.SpellGroundTrial;
import vectorregnum.neoforge.multiplayer.MultiplayerLifecycleService;
import vectorregnum.neoforge.progression.ManaAffinity;
import vectorregnum.neoforge.progression.ManaCrystalNodeBlock;
import vectorregnum.neoforge.progression.ManaDrawRules;
import vectorregnum.neoforge.progression.ProgressionContent;

/** One real routed custodian, actual signed-in draw, and no independent legacy ownership. */
@GameTestHolder(VectorRegnumMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ReciprocalRoutedCustodyGameTests {
    private static final long Q=LocalManaExchange.QUANTA_PER_MANA;
    private static final Energy.Face FACE=Energy.Face.EAST;

    @GameTest(template="empty",batch="reciprocal_routed_custody_isolated",timeoutTicks=45)
    public void oneActualNodeDrawAdvancesTheCanonicalRoutedRevisionWithoutResettingAmbient(GameTestHelper test) {
        var s=new Scene(test);
        s.guard(()->{
            s.setup();
            var payer=s.connect();
            var guest=s.connect();
            s.grow(payer);
            s.look(payer,s.focus);
            var focusHit=s.hit(payer,s.focus);
            var route=ManaExchangeRoute.prepare(payer,s.node,FACE).orElseThrow().inputs();
            var explicit=s.openingCells(route);
            var forged=new ArrayList<>(explicit);
            forged.set(1,new CellState(1,0,LocalManaExchange.AMBIENT_MOBILITY_Q8));
            test.assertTrue(ReciprocalManaTrialState.openRouted(payer,UUID.randomUUID(),s.node,focusHit,FACE,forged)
                    .isEmpty(),"unmeasured rectangle cannot seed a hidden stock");

            s.setForeignClaim(s.node);
            try {
                s.look(payer,s.node);
                var realHit=s.hit(payer,s.node);
                test.assertFalse(s.click(payer,realHit).consumesAction(),"actual empty-hand draw refused at the protected node");
                s.look(payer,s.focus);
                test.assertTrue(ReciprocalManaTrialState.openRouted(payer,UUID.randomUUID(),s.node,s.hit(payer,s.focus),FACE,explicit)
                        .isEmpty(),"protected node cannot seed a routed domain either");
                test.assertValueEqual(s.charges(),2,"protected dry experiment changed no finite charges");
                test.assertValueEqual(ManaData.available(payer),0.0,"protected dry experiment changed no balance");
            } finally { s.releaseClaim(); }

            s.look(payer,s.focus);
            focusHit=s.hit(payer,s.focus);
            var id=UUID.randomUUID();
            var handle=ReciprocalManaTrialState.openRouted(payer,id,s.node,focusHit,FACE,explicit).orElseThrow();
            var opened=ReciprocalManaTrialState.view(payer,handle,id).orElseThrow();
            test.assertValueEqual(opened.generation(),0L,"one exact initial revision");
            test.assertValueEqual(opened.snapshot().grid(),route.grid(),"real proven relative lattice, not legacy two-cell fallback");
            test.assertValueEqual(opened.snapshot().cells(),explicit,"exact immutable explicit real route cells");
            test.assertValueEqual(opened.snapshot().stores(),new LocalManaExchange.Stores(200*Q,0,0,0,0),
                    "actual finite node and beginning player balance counted exactly once");
            test.assertTrue(ReciprocalManaTrialState.prepareRouted(payer,handle,id,opened,focusHit).isEmpty(),
                    "an opened ambient route cannot prepare any paid casting before a recognized draw");

            s.look(guest,s.focus);
            var guestHit=s.hit(guest,s.focus);
            test.assertTrue(ReciprocalManaTrialState.open(guest,UUID.randomUUID(),s.node,guestHit,FACE,s.legacyOpening()).isEmpty()
                            && ReciprocalManaTrialState.openRouted(guest,UUID.randomUUID(),s.node,guestHit,FACE,explicit).isEmpty(),
                    "neither opener can hold a second financial copy of this real source");
            test.assertTrue(ReciprocalManaTrialState.openRouted(payer,UUID.randomUUID(),s.node,focusHit,FACE,explicit).isEmpty()
                            && ReciprocalManaTrialState.view(guest,handle,id).isEmpty()
                            && ReciprocalManaTrialState.prepareRouted(guest,handle,id,opened,guestHit).isEmpty(),
                    "another owner/domain or duplicate handle grants no observation or custody");

            s.look(payer,s.node);
            test.assertTrue(ReciprocalManaTrialState.view(payer,handle,id).orElseThrow()==opened,
                    "ordinary look turn does not reset or invalidate retained canonical balances");
            var actualNode=s.hit(payer,s.node);
            var copied=new ReciprocalManaTrialState.Revision(opened.generation(),opened.snapshot());
            test.assertTrue(ReciprocalManaTrialState.beginDraw(payer,handle,id,copied,actualNode).isEmpty(),
                    "equal copied revision cannot authorize the real draw");
            var draw=ReciprocalManaTrialState.beginDraw(payer,handle,id,opened,actualNode).orElseThrow();
            int expected=ManaDrawRules.offeredMana(ManaCrystalNodeBlock.MANA_PER_CHARGE,
                    payer.position().distanceTo(Vec3.atCenterOf(s.node)),ManaAffinity.FIRE,ManaData.channelAffinity(payer));
            var action=s.click(payer,actualNode);
            test.assertTrue(expected>0 && expected<100 && action.consumesAction(),"actual permitted finite empty-hand debit");
            test.assertValueEqual(s.charges(),1,"one actual finite charge gone");
            test.assertValueEqual(ManaData.available(payer),(double)expected,"actual payer received the exact available mana");
            test.assertTrue(ReciprocalManaTrialState.installDraw(guest,handle,id,draw,action).isEmpty(),"bystander cannot redeem");
            var applied=ReciprocalManaTrialState.installDraw(payer,handle,id,draw,action).orElseThrow();
            test.assertValueEqual(applied.generation(),1L,"exact one recognized financial revision");
            test.assertValueEqual(applied.snapshot().cells(),explicit,"draw does not reseed or reset ambient cells");
            test.assertValueEqual(applied.snapshot().stores(),new LocalManaExchange.Stores(100*Q,expected*Q,0,0,(100-expected)*Q),
                    "measured finite debit equals actual player credit plus real mismatch remainder");
            test.assertValueEqual(applied.snapshot().accountedQuanta(),opened.snapshot().accountedQuanta(),
                    "every actual quantum counted once");
            test.assertTrue(ReciprocalManaTrialState.installDraw(payer,handle,id,draw,action).isEmpty()
                            && ReciprocalManaTrialState.beginDraw(payer,handle,id,applied,actualNode).isEmpty(),
                    "old window and same tick cannot debit or revise twice");
            test.assertValueEqual(ManaData.available(payer),(double)expected,"receipt never pays the player a second time");

            s.look(payer,s.focus);
            var aimedAgain=s.hit(payer,s.focus);
            test.assertTrue(ReciprocalManaTrialState.prepareRouted(payer,handle,id,opened,aimedAgain).isEmpty()
                            && ReciprocalManaTrialState.prepareRouted(payer,handle,id,applied,aimedAgain).isEmpty(),
                    "old revision cannot be reused and draw/paid-path preparation cannot happen in the same tick");
            test.runAfterDelay(2,()->s.guard(()->{
                s.look(payer,s.focus);
                var returnedAim=s.hit(payer,s.focus);
                var live=ReciprocalManaTrialState.prepareRouted(payer,handle,id,applied,returnedAim).orElseThrow();
                test.assertTrue(live.stillValid() && live.inputs().equals(route),
                        "returning actual gaze binds same physical domain to its current post-draw revision");
                s.setForeignClaim(s.receiver);
                try {
                    test.assertTrue(!live.stillCurrentCustody()
                                    && ReciprocalManaTrialState.prepareRouted(payer,handle,id,applied,returnedAim).isEmpty(),
                            "a separately private receiver vetoes a read-only current routed proof");
                } finally { s.releaseClaim(); }
                test.assertTrue(ReciprocalManaTrialState.prepareRouted(payer,handle,id,applied,returnedAim).isPresent(),
                        "a declined prepare did not mutate the original financial revision");

                try (var lease=live.checkout().orElseThrow()) {
                    test.assertTrue(live.checkout().isEmpty()
                                    && ReciprocalManaTrialState.view(payer,handle,id).isEmpty()
                                    && ReciprocalManaTrialState.seal(payer,handle,id).isEmpty()
                                    && ReciprocalManaTrialState.prepareRouted(payer,handle,id,applied,returnedAim).isEmpty(),
                            "exclusive custody does not allow observation to pause it or another entry to settle/reseal");
                    var reserve=CastingResourceService.begin(payer,CastingMethod.BARE,CastingResourceService.policy().floors(),
                            true,false,ItemStack.EMPTY,0,true).orElseThrow();
                    try {
                        test.assertTrue(CastingResourceService.isLiveExactReservation(payer,reserve)
                                        && ManaData.available(payer)<expected && !live.stillValid()
                                        && live.stillCurrentCustody(),
                                "an actual funded escrow lowers purse but does not revoke exact unchanged route custody");
                        long tick=s.world.getGameTime();
                        var copper=Blocks.COPPER_BLOCK.defaultBlockState();
                        var storage=ThermalStorage.get(s.world);
                        var oldFocus=storage.read(s.focus,copper,tick);
                        var oldReceiver=storage.read(s.receiver,copper,tick);
                        var newFocus=oldFocus.withHeat(oldFocus.heat()+11);
                        var newReceiver=oldReceiver.withHeat(oldReceiver.heat()+7);
                        test.assertFalse(storage.compareAndStageCopper(payer,tick,s.focus,oldFocus,newFocus,
                                s.receiver,oldReceiver,newReceiver,()->{
                                    test.assertFalse(live.stillCurrentCustody(),"before readings are now stale");
                                    test.assertTrue(live.stillCurrentCustodyWithCopperReadings(newFocus,newReceiver)
                                                    && !live.stillCurrentCustodyWithCopperReadings(newFocus,oldReceiver),
                                            "matching successor proves actual same custody with genuine escrow still held");
                                    return false;
                                }),"independent veto of private thermal stage, with no payments or cue published");
                        test.assertTrue(live.stillCurrentCustody(),"exact before custody restored while escrow is still live");
                        test.assertTrue(lease.settle(null).isEmpty(),"unprepared checkout cannot settle or fabricate a revision");
                    } finally {
                        CastingResourceService.settle(payer,reserve,ResourceEscrow.Outcome.POLICY_REJECTED);
                    }
                }
                test.assertTrue(ManaData.available(payer)==expected && live.stillValid()
                                && ReciprocalManaTrialState.view(payer,handle,id).orElseThrow()==applied,
                        "ordinary refund restores baseline without a new domain revision");
                try (var releasedCheckout=live.checkout().orElseThrow()) {
                    test.assertTrue(live.checkout().isEmpty(),"veto released exact latch and a fresh checkout excludes reentry");
                }

                test.runAfterDelay(2,()->s.guard(()->{
                    s.look(payer,s.focus);
                    var freshAim=s.hit(payer,s.focus);
                    test.assertFalse(live.stillCurrentCustody(),"even unchanged geometry can't extend a proof across ticks");
                    var fresh=ReciprocalManaTrialState.prepareRouted(payer,handle,id,applied,freshAim).orElseThrow();
                    var former=s.world.getBlockEntity(s.node);
                    var sameState=s.world.getBlockState(s.node);
                    s.put(s.node,Blocks.AIR.defaultBlockState());
                    s.put(s.node,sameState);
                    test.assertTrue(former!=s.world.getBlockEntity(s.node),"real same-state different node entity");
                    test.assertTrue(!fresh.stillCurrentCustody() && ReciprocalManaTrialState.view(payer,handle,id).isEmpty()
                                    && ReciprocalManaTrialState.openRouted(payer,UUID.randomUUID(),s.node,freshAim,FACE,explicit).isEmpty(),
                            "replaced source neither inherits custody nor reopens to reset local cells");
                    test.assertValueEqual(s.charges(),1,"opaque custody never debited a replacement");
                    test.assertValueEqual(CastingResourceService.activeCount(payer.getUUID()),0,
                            "no ordinary cast/paid thermal publication wired");
                    s.close();
                    test.succeed();
                }));
            }));
        });
    }

    @GameTest(template="empty",batch="reciprocal_shared_legacy_routed_isolated",timeoutTicks=35)
    public void legacyOpenerAlsoPreventsRoutedCustodyOfTheSameRealSource(GameTestHelper test) {
        var s=new Scene(test);
        s.guard(()->{
            s.setup();
            var legacy=s.connect();
            var other=s.connect();
            s.look(legacy,s.focus);
            var previous=ReciprocalManaTrialState.open(legacy,UUID.randomUUID(),s.node,s.hit(legacy,s.focus),FACE,
                    s.legacyOpening());
            test.assertTrue(previous.isPresent(),"unchanged real two-cell opener");
            s.look(other,s.focus);
            var topology=ManaExchangeRoute.prepare(other,s.node,FACE).orElseThrow().inputs();
            test.assertTrue(ReciprocalManaTrialState.openRouted(other,UUID.randomUUID(),s.node,s.hit(other,s.focus),
                            FACE,s.openingCells(topology)).isEmpty(),
                    "legacy-open source is also a hard conflict in the routed namespace");
            test.assertValueEqual(s.charges(),2,"unfunded opening/refusal did no actual debit");
            s.close();
            test.succeed();
        });
    }

    private record Login(ServerPlayer player,EmbeddedChannel channel) {}

    private static final class Scene {
        final GameTestHelper test;
        final ServerLevel world;
        final BlockPos node,focus,receiver;
        final Vec3 originalEye;
        final LinkedHashMap<BlockPos,BlockState> before=new LinkedHashMap<>();
        final List<Login> players=new ArrayList<>();
        final UUID foreign=UUID.randomUUID();
        ClaimLedger.ClaimKey claim;
        boolean closed;

        Scene(GameTestHelper test) {
            this.test=test; world=test.getLevel();
            var origin=test.absolutePos(new BlockPos(2,3,2));
            focus=new BlockPos((origin.getX()&~15)+15,origin.getY()+2,(origin.getZ()&~15)+6);
            receiver=focus.east(); node=focus.offset(-3,0,-1);
            originalEye=Vec3.atLowerCornerOf(focus.north(3)).add(.25,.5,.5);
        }

        void setup() {
            for (int x=-4;x<=2;x++) for (int y=-2;y<=2;y++) for (int z=-4;z<=1;z++) {
                var pos=focus.offset(x,y,z);
                var chunk=world.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4);
                test.assertTrue(chunk!=null,"controlled venue already loaded");
                if (!chunk.getBlockState(pos).isAir()) put(pos,Blocks.AIR.defaultBlockState());
            }
            put(focus,Blocks.COPPER_BLOCK.defaultBlockState());
            put(receiver,Blocks.COPPER_BLOCK.defaultBlockState());
            put(node,ProgressionContent.manaCrystalNode().defaultBlockState().setValue(ManaCrystalNodeBlock.NATURAL,false)
                    .setValue(ManaCrystalNodeBlock.CHARGE,2).setValue(ManaCrystalNodeBlock.AFFINITY,ManaAffinity.FIRE));
        }

        ServerPlayer connect() {
            var id=UUID.randomUUID();
            var cookie=CommonListenerCookie.createInitial(
                    new GameProfile(id,"routepay"+id.toString().substring(0,7)),false);
            var link=new Connection(PacketFlow.SERVERBOUND);
            var channel=new EmbeddedChannel(link);
            var actor=new ServerPlayer(world.getServer(),world,cookie.gameProfile(),cookie.clientInformation());
            players.add(new Login(actor,channel));
            world.getServer().getPlayerList().placeNewPlayer(link,actor,cookie);
            actor.setGameMode(GameType.SURVIVAL);
            actor.setNoGravity(true);
            var feet=originalEye.subtract(0,actor.getEyeHeight(),0);
            actor.moveTo(feet.x,feet.y,feet.z,0,0);
            look(actor,focus);
            actor.connection.teleport(feet.x,feet.y,feet.z,actor.getYRot(),actor.getXRot());
            for (var hand : InteractionHand.values()) {
                var held=actor.getItemInHand(hand);
                if (!held.isEmpty()) {
                    int empty=actor.getInventory().getFreeSlot();
                    test.assertTrue(empty>=0,"preserve ordinary onboarding items");
                    actor.getInventory().setItem(empty,held);
                    actor.setItemInHand(hand,ItemStack.EMPTY);
                }
            }
            test.assertTrue(!actor.hasPermissions(2) && !actor.isCreative() && ManaData.available(actor)==0
                            && ManaData.channelAffinity(actor)==ManaAffinity.ARCANE,
                    "actual nonoperator ordinary new player, initially unfunded");
            return actor;
        }

        void look(ServerPlayer actor,BlockPos target) {
            actor.lookAt(EntityAnchorArgument.Anchor.EYES,Vec3.atCenterOf(target));
            actor.setDeltaMovement(Vec3.ZERO);
            actor.setKnownMovement(Vec3.ZERO);
        }

        BlockHitResult hit(ServerPlayer actor,BlockPos target) {
            var eye=actor.getEyePosition();
            var end=eye.add(actor.getViewVector(1).scale(Math.min(4.5,actor.blockInteractionRange())));
            var hit=InstrumentSight.firstLoadedHit(eye,end,(x,z)->world.getChunkSource().getChunkNow(x,z)!=null,
                    (a,b)->world.clip(new ClipContext(a,b,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,actor))).orElseThrow();
            test.assertTrue(hit.getType()==HitResult.Type.BLOCK && hit.getBlockPos().equals(target),
                    "real aimed first geometry selected "+target+"; observed "+hit.getBlockPos());
            return hit;
        }

        void grow(ServerPlayer actor) {
            look(actor,node);
            var shard=new ItemStack(ProgressionContent.manaCrystalShard());
            actor.setItemInHand(InteractionHand.MAIN_HAND,shard);
            test.assertTrue(click(actor,hit(actor,node)).consumesAction() && shard.isEmpty(),
                    "real shard use creates capacity, not free payment");
            actor.setItemInHand(InteractionHand.MAIN_HAND,ItemStack.EMPTY);
            test.assertValueEqual(ManaData.available(actor),0.0,"capacity alone does not fund the trial");
            test.assertValueEqual(ManaData.capacity(actor),(double) ManaDrawRules.CAPACITY_PER_SHARD,"ordinary shard gave observed capacity");
        }

        InteractionResult click(ServerPlayer player,BlockHitResult hit) {
            return player.gameMode.useItemOn(player,world,player.getMainHandItem(),InteractionHand.MAIN_HAND,hit);
        }

        int charges() { return world.getBlockState(node).getValue(ManaCrystalNodeBlock.CHARGE); }

        Snapshot legacyOpening() {
            var empty=new CellState(0,0,LocalManaExchange.AMBIENT_MOBILITY_Q8);
            return new Snapshot(new LocalManaExchange.Grid(2,1,1),List.of(empty,empty),
                    new LocalManaExchange.Stores(charges()*100*Q,0,0,0,0));
        }

        List<CellState> openingCells(ManaExchangeRoute.Inputs topology) {
            List<CellState> cells=new ArrayList<>();
            for (int i=0;i<topology.grid().size();i++) {
                boolean active=topology.orderedCells().contains(i) || i==topology.receiverCell();
                cells.add(new CellState(active ? 19+i : 0,active ? 13 : 0,LocalManaExchange.AMBIENT_MOBILITY_Q8));
            }
            return List.copyOf(cells);
        }

        void setForeignClaim(BlockPos pos) {
            claim=MultiplayerLifecycleService.key(world,pos);
            var data=SpellGroundTrial.get(world);
            var claimed=data.ledger().claim(claim,foreign,"",ClaimLedger.Access.OWNER_ONLY);
            test.assertTrue(claimed.accepted() && data.replace(claimed.ledger()),"actual foreign claim");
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
                var old=chunk.getBlockState(pos);
                test.assertTrue(!old.hasBlockEntity() && chunk.getBlockEntities().get(pos)==null,"preserve previous nonfixture devices");
                before.put(pos,old);
            }
            world.setBlock(pos,state,Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE);
        }

        void guard(Runnable body) {
            try { body.run(); }
            catch (RuntimeException | Error failed) { close(); throw failed; }
        }

        void close() {
            if (closed) return;
            closed=true;
            releaseClaim();
            before.reversed().forEach((pos,state)->world.setBlock(pos,state,Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE));
            var list=world.getServer().getPlayerList();
            for (var login : players) {
                if (list.getPlayer(login.player.getUUID())==login.player) list.remove(login.player);
                login.channel.finishAndReleaseAll();
            }
        }
    }
}
