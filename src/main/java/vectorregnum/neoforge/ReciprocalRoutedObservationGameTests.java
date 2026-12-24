package vectorregnum.neoforge;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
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
import net.neoforged.neoforge.network.registration.ChannelAttributes;
import net.neoforged.neoforge.network.registration.NetworkChannel;
import net.neoforged.neoforge.network.registration.NetworkPayloadSetup;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import vectorregnum.core.Element;
import vectorregnum.core.NaturalElementSelector;
import vectorregnum.core.physics.AmbientManaField.Scale;
import vectorregnum.core.physics.Energy;
import vectorregnum.core.physics.LocalManaExchange;
import vectorregnum.core.physics.LocalManaExchange.CellState;
import vectorregnum.neoforge.ManaGogglesSight.Action;
import vectorregnum.neoforge.ManaGogglesSight.ActionPayload;
import vectorregnum.neoforge.ManaGogglesSight.Mode;
import vectorregnum.neoforge.ManaGogglesSight.Snapshot;
import vectorregnum.neoforge.ReciprocalManaTrialState.CopperContact;
import vectorregnum.neoforge.ReciprocalManaTrialState.Handle;
import vectorregnum.core.physics.ReciprocalFineProjection;
import vectorregnum.neoforge.ReciprocalManaTrialState.RoutedViewport;
import vectorregnum.neoforge.ReciprocalManaTrialState.Revision;
import vectorregnum.neoforge.multiplayer.ClaimLedger;
import vectorregnum.neoforge.multiplayer.SpellGroundTrial;
import vectorregnum.neoforge.multiplayer.MultiplayerLifecycleService;
import vectorregnum.neoforge.progression.ManaCrystalNodeBlock;
import vectorregnum.neoforge.progression.ProgressionContent;

/** A real paid trial exposes only its current private relative observation. */
@GameTestHolder(VectorRegnumMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ReciprocalRoutedObservationGameTests {
    private static final Energy.Face FACE=Energy.Face.SOUTH;
    private static final long DENSE_BASELINE=4096;

    // Exact readings are compared while blocks move and chunks load, so the ground's part is held still.
    @net.minecraft.gametest.framework.BeforeBatch(batch = "reciprocal_private_observation_isolated")
    public static void holdGround(net.minecraft.server.level.ServerLevel world) { LooseMana.get(world).holdStill(); }

    @net.minecraft.gametest.framework.AfterBatch(batch = "reciprocal_private_observation_isolated")
    public static void releaseGround(net.minecraft.server.level.ServerLevel world) { LooseMana.get(world).release(); }

    @GameTest(template="empty",batch="reciprocal_private_observation_isolated",timeoutTicks=100)
    public void ownerSeesOnlyLatestCompletePhysicalFootprint(GameTestHelper test) {
        var scene=new Scene(test);
        scene.guard(()->{
            scene.open();
            var aim=scene.aimCopper();
            var route=ManaExchangeRoute.prepare(scene.owner,scene.node,FACE).orElseThrow().inputs();
            var initial=new ArrayList<CellState>();
            for (int i=0;i<route.grid().size();i++) {
                long q=route.orderedCells().contains(i) || i==route.receiverCell() ? DENSE_BASELINE : 0;
                initial.add(new CellState(q,q,LocalManaExchange.AMBIENT_MOBILITY_Q8));
            }
            var domain=UUID.randomUUID();
            var handle=ReciprocalManaTrialState.openRouted(scene.owner,domain,scene.node,aim,FACE,initial).orElseThrow();
            var opening=ReciprocalManaTrialState.view(scene.owner,handle,domain).orElseThrow();
            var nodeHit=scene.aimNode();
            var draw=ReciprocalManaTrialState.beginDraw(scene.owner,handle,domain,opening,nodeHit).orElseThrow();
            var result=scene.click(nodeHit);
            test.assertTrue(result.consumesAction(),"genuine ordinary finite node draw");
            var funded=ReciprocalManaTrialState.installDraw(scene.owner,handle,domain,draw,result).orElseThrow();
            var guest=scene.connectGuest();
            test.assertTrue(guest.position().equals(scene.owner.position()),"authenticated watcher is physically co-located");
            scene.enableGear();
            scene.action(Action.TOGGLE);
            test.runAfterDelay(12,()->scene.guard(()->{
                test.assertValueEqual(scene.lastMode,Mode.COARSE,"ordinary G toggles on in recorded default Coarse");
                scene.action(Action.CYCLE);
            }));
            test.runAfterDelay(24,()->scene.guard(()->{
                test.assertValueEqual(scene.lastMode,Mode.MIDDLE,"first registered Shift+G reaches Middle");
                scene.action(Action.CYCLE);
            }));
            test.runAfterDelay(36,()->scene.guard(()->{
                var exact=scene.aimCopper();
                test.assertTrue(scene.lastMode==Mode.FINE && ManaGogglesSight.isLiveFineWearer(scene.owner),
                        "ordinary second Shift+G selected genuine active Fine");
                test.assertTrue(!observe(scene.owner,handle,domain,funded,exact,viewport->{
                    throw new AssertionError("draw alone must not open a physical observation");
                }).isPresent(),"ordinary draw establishes no paid observation");
                Revision paid;
                try (var cast=ReciprocalRoutedCast.begin(scene.owner,handle,domain,funded,exact).orElseThrow()) {
                    var terminal=cast.finish();
                    test.assertValueEqual(terminal.status(),ReciprocalRoutedCast.Status.COMMITTED,"authentic paid routed cast");
                    var publication=terminal.publication().orElseThrow();
                    paid=publication.revision();
                    test.assertTrue(publication.payment().isPresent() && publication.packet().depositedQuanta()>0,
                            "actual successful payment retained positive wake stock");
                }
                var focusFace=scene.visibleCopperSurface(scene.focus);
                var receiverFace=scene.visibleCopperSurface(scene.receiver);
                var frame=AmbientManaWorld.observeForGoggles(scene.owner,Scale.FINE).orElseThrow();
                test.assertTrue(frame.sample(scene.focus).isEmpty() && frame.sample(scene.receiver).isEmpty(),
                        "strict ordinary Fine air rules still reject both solid coppers");
                for (var pos : List.of(BlockPos.containing(scene.owner.getEyePosition()),scene.focus.west())) {
                    test.assertTrue(frame.sample(pos).isPresent(),
                            "ordinary Fine actually admits route air cell " + pos + " within the real gaze");
                }
                test.assertTrue(observe(scene.owner,handle,domain,paid,exact,
                        v->ManaGogglesSight.privateFineViewport(scene.owner,v)).isEmpty(),
                        "old strict private viewport remains unchanged even with actual Fine gear");
                var falseFace=new BlockHitResult(exact.getLocation(),exact.getDirection().getOpposite(),scene.focus,false);
                var inside=new BlockHitResult(Vec3.atCenterOf(scene.focus),exact.getDirection(),scene.focus,false);
                var retained=new AtomicReference<RoutedViewport>();
                var seen=new ArrayList<BlockPos>();
                var paidView=observe(scene.owner,handle,domain,paid,exact,viewport->{
                    retained.set(viewport);
                    test.assertTrue(!viewport.currentFor(guest),"opaque viewport itself is owner-bound");
                    test.assertTrue(viewport.certifiesCopper(scene.owner,CopperContact.FOCUS,focusFace)
                                    && viewport.certifiesCopper(scene.owner,CopperContact.RECEIVER,receiverFace),
                            "exact loaded plain copper first hits match their private role without changing the original gaze");
                    test.assertTrue(!viewport.certifiesCopper(scene.owner,CopperContact.RECEIVER,exact)
                                    && !viewport.certifiesCopper(scene.owner,CopperContact.FOCUS,falseFace)
                                    && !viewport.certifiesCopper(scene.owner,CopperContact.FOCUS,inside)
                                    && !viewport.certifiesCopper(scene.owner,CopperContact.FOCUS,exact.withPosition(scene.node))
                                    && !viewport.certifiesCopper(guest,CopperContact.FOCUS,exact),
                            "wrong role, opposite face, interior spoof, other device and co-located guest are not contacts");
                    return viewport.project(pos->{ seen.add(pos); return true; });
                }).orElseThrow();
                test.assertTrue(seen.size()==route.orderedCells().size()+1 && seen.contains(scene.focus)
                                && seen.contains(scene.receiver) && !seen.contains(scene.node),
                        "only the actual short physical route and copper receiver enter projection");
                test.assertTrue(!paidView.stock().isEmpty() && !paidView.transfers().isEmpty()
                                && paidView.transfers().stream().allMatch(flow->
                                    flow.kind()==ReciprocalFineProjection.TransferKind.PAID_CROSSING),
                        "trusted paid publication reveals only local relative stock and actual carried quanta");
                var sight=scene.observeFine(handle,domain,paid,exact).orElseThrow(
                        ()->new AssertionError("active Fine with both exact first copper contacts must reveal the paid scope"));
                test.assertValueEqual(sight,paidView,
                        "ordinary equipped Fine delivers exactly the paid signed projection without altering it");
                test.assertTrue(!retained.get().currentFor(scene.owner) && !retained.get().project(pos->true)
                                && !retained.get().certifiesCopper(scene.owner,CopperContact.FOCUS,exact),
                        "viewport capability closes immediately after the synchronous query");
                test.assertTrue(observe(scene.owner,handle,domain,paid,exact,v->true).isEmpty(),
                        "a filter cannot return true without checking the complete actual footprint");
                test.assertTrue(observe(scene.owner,handle,domain,paid,exact,
                        v->v.project(pos->!pos.equals(scene.receiver))).isEmpty(),
                        "a missing receiver masks the whole sample, never a partial current leak");
                test.assertTrue(observe(guest,handle,domain,paid,exact,v->{
                    throw new AssertionError("same-cell guest reached private viewport");
                }).isEmpty(),"same-cell guest cannot inspect exact private routed revision");
                test.assertTrue(observe(scene.owner,handle,domain,new Revision(paid.generation(),paid.snapshot()),exact,
                        v->v.project(pos->true)).isEmpty(),"copied record is not installed identity");
                scene.owner.setPos(scene.feet.add(.1,0,0));
                test.assertTrue(observe(scene.owner,handle,domain,paid,exact,v->v.project(pos->true)).isEmpty(),
                        "old focus does not authorize a different physical eye");
                scene.aimCopper();
                scene.world.setBlock(scene.focus.west(),Blocks.STONE.defaultBlockState(),Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE);
                try {
                    test.assertTrue(scene.observeFine(handle,domain,paid,exact).isEmpty(),
                            "an actual nearer opaque block ahead of the known copper masks the signed projection");
                } finally {
                    scene.world.setBlock(scene.focus.west(),Blocks.AIR.defaultBlockState(),Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE);
                }
                scene.setReceiverClaim();
                try {
                    test.assertTrue(observe(scene.owner,handle,domain,paid,exact,v->{
                        throw new AssertionError("foreign-claimed route reached the viewport");
                    }).isEmpty() && scene.observeFine(handle,domain,paid,exact).isEmpty(),
                            "exact foreign claim silences the entire retained field");
                } finally { scene.releaseClaim(); }
                scene.action(Action.CYCLE);
                test.runAfterDelay(1,()->scene.guard(()->{
                    test.assertTrue(scene.lastMode==Mode.COARSE && !ManaGogglesSight.isLiveFineWearer(scene.owner)
                                    && observe(scene.owner,handle,domain,paid,scene.aimCopper(),v->v.project(pos->true)).isPresent()
                                    && scene.observeFine(handle,domain,paid,scene.aimCopper()).isEmpty(),
                            "fresh paid projection remains available in custody but a negotiated wrong mode hides it");
                }));
                test.runAfterDelay(12,()->scene.guard(()->scene.action(Action.CYCLE)));
                test.runAfterDelay(24,()->scene.guard(()->scene.action(Action.CYCLE)));
                test.runAfterDelay(36,()->scene.guard(()->{
                    var focus=scene.aimCopper();
                    test.assertTrue(observe(scene.owner,handle,domain,paid,focus,v->v.project(pos->true)).isEmpty(),
                            "expired exact paid revision cannot revive into a fresh observation");
                    var later=ReciprocalManaTrialState.relax(scene.owner,handle,domain,paid,focus).orElseThrow();
                    test.assertTrue(scene.lastMode==Mode.FINE && ManaGogglesSight.isLiveFineWearer(scene.owner),
                            "actual controls restored active Fine before the measured step");
                    var relaxed=scene.observeFine(handle,domain,later.revision(),focus).orElseThrow();
                    test.assertTrue(!relaxed.transfers().isEmpty() && relaxed.transfers().stream().allMatch(flow->
                                    flow.kind()==ReciprocalFineProjection.TransferKind.RELAXATION_STEP),
                            "latest canonical signed step replaces paid crossing, rather than mixing them");
                    test.assertTrue(observe(scene.owner,handle,domain,paid,focus,v->v.project(pos->true)).isEmpty(),
                            "older paid data is never stitched to the current measurement");
                    scene.action(Action.TOGGLE);
                    test.runAfterDelay(1,()->scene.guard(()->{
                        var sameAim=scene.aimCopper();
                        test.assertTrue(!ManaGogglesSight.activeForAudio(scene.owner) && ManaGogglesSight.wearing(scene.owner)
                                        && observe(scene.owner,handle,domain,later.revision(),sameAim,v->v.project(pos->true)).isPresent()
                                        && scene.observeFine(handle,domain,later.revision(),sameAim).isEmpty(),
                                "normal G-off hides a still-current measurement without removing the physical goggles");
                        var players=scene.world.getServer().getPlayerList();
                        players.remove(scene.owner);
                        test.assertTrue(observe(scene.owner,handle,domain,later.revision(),sameAim,v->v.project(pos->true)).isEmpty(),
                                "ordinary logout immediately revokes the retained private observation");
                        scene.close();
                        test.succeed();
                    }));
                }));
            }));
        });
    }

    private static java.util.Optional<ReciprocalFineProjection.View> observe(ServerPlayer observer,Handle handle,
            UUID domain,Revision current,BlockHitResult focus,Predicate<RoutedViewport> filter) {
        return ReciprocalManaTrialState.observeRoutedInViewport(observer,handle,domain,current,focus,filter);
    }

    private record Login(ServerPlayer player,EmbeddedChannel channel,Connection link,CommonListenerCookie cookie) {}

    private static final class Scene {
        final GameTestHelper test;
        final ServerLevel world;
        final BlockPos node,focus,receiver;
        final Vec3 feet;
        final List<Login> actors=new ArrayList<>();
        final LinkedHashMap<BlockPos,BlockState> before=new LinkedHashMap<>();
        final UUID foreign=UUID.randomUUID();
        ServerPlayer owner;
        Mode lastMode;
        ClaimLedger.ClaimKey claim;
        boolean closed;

        Scene(GameTestHelper test) {
            this.test=test; world=test.getLevel();
            var p=test.absolutePos(new BlockPos(3,3,3));
            focus=new BlockPos((p.getX()&~15)+9,p.getY()+2,(p.getZ()&~15)+15);
            receiver=focus.south();
            var anchor=focus.west(2).below();
            node=anchor.north();
            feet=Vec3.atLowerCornerOf(anchor).add(.12,0,.25);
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
            edit("new private_observation");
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

        void enableGear() {
            var login=actors.stream().filter(candidate->candidate.player==owner).findFirst().orElseThrow();
            var link=login.link;
            var inbound=ActionPayload.TYPE.id();
            var outbound=Snapshot.TYPE.id();
            ChannelAttributes.setPayloadSetup(link,new NetworkPayloadSetup(Map.of(ConnectionProtocol.PLAY,Map.of(
                    inbound,new NetworkChannel(inbound,ManaGogglesSight.VERSION),
                    outbound,new NetworkChannel(outbound,ManaGogglesSight.VERSION)))));
            new ServerGamePacketListenerImpl(world.getServer(),link,owner,login.cookie) {
                @Override public void send(CustomPacketPayload packet) {
                    if (packet instanceof Snapshot snapshot) {
                        if (!snapshot.clear()) lastMode=snapshot.mode();
                    } else super.send(packet);
                }
            };
            owner.setItemSlot(EquipmentSlot.HEAD,new ItemStack(VectorRegnumContent.MANA_GOGGLES.get()));
            test.assertTrue(ManaGogglesSight.wearing(owner) && owner.connection.hasChannel(Snapshot.TYPE),
                    "real Head-slot goggles on negotiated authenticated connection");
            aimCopper();
        }

        void action(Action action) {
            var codec=NetworkRegistry.getCodec(ActionPayload.TYPE.id(),ConnectionProtocol.PLAY,PacketFlow.SERVERBOUND);
            test.assertTrue(codec!=null,"real registered goggles input codec");
            var buf=new RegistryFriendlyByteBuf(Unpooled.buffer(),world.registryAccess());
            try {
                ActionPayload.CODEC.encode(buf,new ActionPayload(action));
                owner.connection.handleCustomPayload(new ServerboundCustomPayloadPacket(codec.decode(buf)));
            } finally { buf.release(); }
        }

        BlockHitResult visibleCopperSurface(BlockPos to) {
            var eye=owner.getEyePosition();
            var center=Vec3.atCenterOf(to);
            var found=InstrumentSight.firstLoadedHit(eye,center,(x,z)->world.getChunkSource().getChunkNow(x,z)!=null,
                    (a,b)->world.clip(new ClipContext(a,b,ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,owner)))
                    .orElseThrow();
            test.assertTrue(found.getType()==HitResult.Type.BLOCK && found.getBlockPos().equals(to)
                            && found.getDirection()==Direction.WEST && !found.isInside()
                            && ManaGogglesFootprint.coneAllows(Scale.FINE,eye,owner.getViewVector(1),center)
                            && ManaGogglesFootprint.coneAllows(Scale.FINE,eye,owner.getViewVector(1),found.getLocation()),
                    "exact current first OUTLINE reaches the original west face and fits Fine: " + to + " vs " + found.getBlockPos());
            return found;
        }

        java.util.Optional<ReciprocalFineProjection.View> observeFine(Handle handle,UUID domain,Revision revision,
                BlockHitResult hit) {
            return observe(owner,handle,domain,revision,hit,
                    v->ManaGogglesSight.privateFineViewportWithExactCopperContacts(owner,v));
        }

        ServerPlayer connectGuest() { return connect(UUID.randomUUID()); }

        ServerPlayer connect(UUID id) {
            var cookie=CommonListenerCookie.createInitial(
                    new GameProfile(id,"flow"+id.toString().substring(0,8)),false);
            var link=new Connection(PacketFlow.SERVERBOUND);
            var channel=new EmbeddedChannel(link);
            var actor=new ServerPlayer(world.getServer(),world,cookie.gameProfile(),cookie.clientInformation());
            actors.add(new Login(actor,channel,link,cookie));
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
            return aim(new Vec3(focus.getX()+.5,eye.y-.03,eye.z+.14),focus);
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
                throw new IllegalStateException("Authored paid observation "+part,problem);
            }
        }

        InteractionResult click(BlockHitResult hit) {
            return owner.gameMode.useItemOn(owner,world,owner.getMainHandItem(),InteractionHand.MAIN_HAND,hit);
        }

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
