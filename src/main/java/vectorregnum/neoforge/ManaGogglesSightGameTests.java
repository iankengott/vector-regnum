package vectorregnum.neoforge;

import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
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
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.ChannelAttributes;
import net.neoforged.neoforge.network.registration.NetworkChannel;
import net.neoforged.neoforge.network.registration.NetworkPayloadSetup;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import vectorregnum.neoforge.ManaGogglesSight.Action;
import vectorregnum.neoforge.ManaGogglesSight.Mode;
import vectorregnum.neoforge.ManaGogglesSight.Snapshot;
import vectorregnum.neoforge.multiplayer.ClaimLedger;
import vectorregnum.neoforge.multiplayer.SpellGroundTrial;
import vectorregnum.neoforge.multiplayer.MultiplayerLifecycleService;
import vectorregnum.neoforge.progression.ManaCrystalNodeBlock;
import vectorregnum.neoforge.progression.ProgressionContent;

/** One registered on-wire opt-in, actual worn item, and real source state, not synthetic packets. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class ManaGogglesSightGameTests {
    // Exact readings are compared while blocks move and chunks load, so the ground's part is held still.
    @net.minecraft.gametest.framework.BeforeBatch(batch = "ambient_goggles_privacy")
    public static void holdGround(net.minecraft.server.level.ServerLevel world) { LooseMana.get(world).holdStill(); }

    @net.minecraft.gametest.framework.AfterBatch(batch = "ambient_goggles_privacy")
    public static void releaseGround(net.minecraft.server.level.ServerLevel world) { LooseMana.get(world).release(); }

    @GameTest(template = "empty", timeoutTicks = 260, batch = "ambient_goggles_privacy")
    public static void actualWornGogglesResolveThreeScalesAndOnlyVisiblePermittedCharge(GameTestHelper t) {
        var f = new Fixture(t);
        f.guard(() -> {
            f.initialize();
            var wearer = f.viewer.player();
            wearer.setItemSlot(EquipmentSlot.MAINHAND,f.goggles);
            f.act(f.viewer,Action.TOGGLE); // Real item in hand is not the wearable.
            f.act(f.other,Action.TOGGLE);
            f.later(12, () -> {
                t.assertTrue(f.viewer.heard().isEmpty() && f.other.heard().isEmpty(),
                        "held or absent goggles cannot opt in");
                f.equip(true);
                f.rejectExtraHeading();
                f.act(f.viewer,Action.TOGGLE);
            });
            f.later(24, () -> {
                f.regional = f.expect(Mode.COARSE,8,4,147);
                f.setCharge(0);
                t.assertValueEqual(f.onWire(ManaGogglesSight.sample(wearer,Mode.COARSE)), f.regional,
                        "whole regional observation is independent of nearby nodes");
                f.setCharge(8);
                f.look(new Vec3(1,0,0));
            });
            f.later(36, () -> {
                t.assertTrue(wearer.getViewVector(1).x > .999,"real authenticated east-facing pan");
                t.assertValueEqual(f.expect(Mode.COARSE,8,4,147), f.regional,
                        "genuine same-position pan cannot rotate or hide regional approved observations");
                f.look(new Vec3(0,0,1));
                f.act(f.viewer,Action.CYCLE);
            });
            f.later(48, () -> {
                var frame = f.expect(Mode.MIDDLE,3,2,75);
                var middle=f.center(frame);
                t.assertTrue(middle.visible(),"same fixed sightline has a forward middle sample");
                f.setCharge(0);
                t.assertTrue(f.center(ManaGogglesSight.sample(wearer,Mode.MIDDLE)).density()<middle.density(),
                        "visible real charged node contributes at middle scale");
                f.setCharge(8);
                f.act(f.viewer,Action.CYCLE);
                f.noteWireTransition();
            });
            f.later(60, () -> {
                var frame = f.expectFreshFine("fully charged node");
                f.fineOrigin = frame.origin();
                f.fineBearing = frame.look();
                f.chargedFrame = frame;
                f.rawChargedCenter = f.rawFineCenter();
                t.assertTrue(f.center(frame).visible() && f.cellAt(frame,f.neighbor).visible(),
                        "actual node-adjacent focal sample and separately claimable neighbor are visible");
                f.setCharge(0);
                f.noteWireTransition();
            });
            f.later(72, () -> {
                var frame = f.expectFreshFine("fully empty node");
                f.sameFocus(frame);
                var rawEmpty = f.rawFineCenter();
                t.assertTrue(f.responds(f.rawChargedCenter, rawEmpty),
                        "true center changes its actual density and signed current even before the wire rounds");
                f.chooseWireReference(frame);
                t.assertTrue(f.responds(f.charged, f.empty),
                        "one fixed visible Fine sample responds on the actual wire in scalar AND signed current");
                f.setCharge(8);
                f.wall(true);
                f.noteWireTransition();
            });
            f.later(84, () -> {
                t.assertValueEqual(f.rayHit(),f.wall,"lateral collider intercepts only the source ray");
                var frame=f.expectFreshFine("charged node behind the physical wall");
                f.sameFocus(frame);
                t.assertValueEqual(f.cellAt(frame, f.quantizedReference), f.empty,
                        "occluded charged node contributes exactly nothing to the same wire sample");
                f.wall(false);
                f.claim();
                f.noteWireTransition();
            });
            f.later(96, () -> {
                t.assertValueEqual(f.rayHit(),f.crystal,"physical node ray becomes clear again");
                var frame=f.expectFreshFine("charged node in the foreign claim");
                f.sameFocus(frame);
                t.assertValueEqual(f.cellAt(frame, f.quantizedReference), f.empty,
                        "claimed full node contributes exactly nothing to the same wire sample");
                t.assertFalse(f.cellAt(frame,f.neighbor).visible(),"claimed grid sample is masked, not fabricated zero");
                f.release();
                f.noteWireTransition();
            });
            f.later(108, () -> {
                var frame=f.expectFreshFine("permission restored without changing charge");
                f.sameFocus(frame);
                t.assertValueEqual(f.cellAt(frame, f.quantizedReference), f.charged,
                        "visible permitted node restores the same scalar and signed wire observation");
                f.look(new Vec3(1,0,0));
            });
            f.later(120, () -> {
                var turned=f.expect(Mode.FINE,1,1,125);
                t.assertFalse(f.fineOrigin.equals(turned.origin()),"actual aim turn acquires a different focal volume");
                t.assertTrue(turned.look().x > .999 && turned.origin().getX() > turned.listener().getX(),
                        "wire gaze and focus now follow the server player's actual east-facing sightline");
                f.look(new Vec3(0,0,1));
                f.equip(false);
            });
            f.later(132, () -> {
                f.expectOff("unequip clears authority");
                f.equip(true);
                f.act(f.viewer,Action.CYCLE);
            });
            f.later(144, () -> {
                f.expectOff("cycle cannot re-enable after rewear");
                f.act(f.viewer,Action.TOGGLE);
            });
            f.later(156, () -> {
                f.expect(Mode.FINE,1,1,125);
                f.act(f.viewer,Action.TOGGLE);
            });
            f.later(168, () -> {
                f.expectOff("manual off clears while still equipped");
                f.act(f.viewer,Action.TOGGLE);
            });
            f.later(180, () -> {
                f.expect(Mode.FINE,1,1,125);
                var otherLevel = f.world.getServer().getLevel(Level.NETHER);
                t.assertTrue(otherLevel != null,"distinct live dimension");
                var spawn = otherLevel.getSharedSpawnPos();
                f.teleported=true;
                wearer.teleportTo(otherLevel,spawn.getX()+.5,spawn.getY()+1,spawn.getZ()+.5,0,0);
            });
            f.later(192, () -> {
                t.assertTrue(wearer.serverLevel().dimension().equals(Level.NETHER),"real dimension transfer completed");
                f.expectOff("new realm receives clear with no other dimension's display");
                t.assertValueEqual(f.viewer.heard().getLast().dimension(),Level.NETHER.location(),"new realm owns its clear");
                f.act(f.viewer,Action.CYCLE);
            });
            f.later(204, () -> {
                f.expectOff("new realm CYCLE alone cannot reactivate");
                Vec3 rest=Vec3.atBottomCenterOf(f.gaze);
                wearer.teleportTo(f.world,rest.x,rest.y,rest.z,0,0);
                f.teleported=false;
                f.look(new Vec3(0,0,1));
            });
            f.later(216, () -> {
                f.expectOff("returning to the first realm still does not reactivate");
                f.act(f.viewer,Action.TOGGLE);
            });
            f.later(228, () -> {
                f.sameFocus(f.expect(Mode.FINE,1,1,125));
                t.assertTrue(f.other.heard().isEmpty(),"negotiated bystander received no observations");
                f.close();
                t.succeed();
            });
        });
    }

    private record Client(ServerPlayer player, ServerGamePacketListenerImpl original, EmbeddedChannel transport,
                          List<Snapshot> heard) {}

    private static final class Fixture {
        final GameTestHelper t;
        final ServerLevel world;
        final BlockPos gaze, crystal, wall, neighbor;
        final LinkedHashMap<BlockPos,BlockState> originals=new LinkedHashMap<>();
        final UUID claimOwner=UUID.randomUUID();
        final ItemStack goggles=new ItemStack(VectorRegnumContent.MANA_GOGGLES.get());
        ClaimLedger.ClaimKey claimKey;
        Client viewer,other;
        ManaGogglesSight.Cell charged,empty,rawChargedCenter;
        Snapshot regional,chargedFrame;
        BlockPos fineOrigin,quantizedReference;
        Vec3 fineBearing;
        int receivedBeforeTransition;
        Vec3 aim = new Vec3(0,0,1);
        boolean teleported,closed;

        Fixture(GameTestHelper t) {
            this.t=t; world=t.getLevel();
            var base=t.absolutePos(new BlockPos(2,3,2));
            int chunkX=base.getX() & ~15, chunkZ=base.getZ() & ~15;
            gaze=new BlockPos(chunkX+1,base.getY(),chunkZ+6);
            crystal=gaze.offset(-2,1,4); // 26.6° left of the +Z gaze, in a different claimable chunk
            wall=gaze.offset(-1,1,2); // intersects the crystal ray, never the +Z focal ray
            neighbor=gaze.offset(-2,1,3);
        }

        void initialize() {
            // A crystal left by a finished test nearby would share the claimed chunk and vanish with it.
            for (var pos : BlockPos.betweenClosed(gaze.offset(-9,-9,-9),gaze.offset(9,9,9)))
                if (world.getBlockState(pos).is(ProgressionContent.MANA_CRYSTAL_NODE.get())) {
                    com.mojang.logging.LogUtils.getLogger().info("GOGGLES_FIXTURE removed a leftover crystal at {}",pos.subtract(gaze));
                    world.setBlockAndUpdate(pos,Blocks.AIR.defaultBlockState());
                }
            viewer=connect("goggle",gaze);
            other=connect("guest",gaze.south(3));
            for (int x=-2;x<=5;x++) for (int y=1;y<=3;y++) for (int z=0;z<=6;z++)
                put(gaze.offset(x,y,z),Blocks.AIR.defaultBlockState());
            look(aim);
            setCharge(8);
            t.assertValueEqual(rayHit(),crystal,"real lateral crystal is visible, without blocking the focal ray");
            t.onEachTick(()->{
                if (!closed && !teleported) {
                    pin(viewer.player(),gaze);
                    face(viewer.player());
                }
                if (!closed) pin(other.player(),gaze.south(3));
            });
        }

        void setCharge(int charge) {
            put(crystal,ProgressionContent.MANA_CRYSTAL_NODE.get().defaultBlockState()
                    .setValue(ManaCrystalNodeBlock.CHARGE,charge));
        }

        void wall(boolean occluded) {
            put(wall,occluded ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState());
        }

        void claim() {
            claimKey=MultiplayerLifecycleService.key(world,crystal);
            t.assertFalse(claimKey.equals(MultiplayerLifecycleService.key(world,gaze)),"viewer chunk remains permitted");
            var data=SpellGroundTrial.get(world);
            var change=data.ledger().claim(claimKey,claimOwner,"",ClaimLedger.Access.OWNER_ONLY);
            t.assertTrue(change.accepted() && data.replace(change.ledger()),"claim takes effect");
        }

        void release() {
            if (claimKey==null) return;
            var data=SpellGroundTrial.get(world);
            var change=data.ledger().release(claimKey,claimOwner,false);
            if (change.accepted()) data.replace(change.ledger());
            claimKey=null;
        }

        void put(BlockPos pos,BlockState state) {
            t.assertTrue(world.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4)!=null,
                    "fixture never force-loads a sampling column");
            if (!originals.containsKey(pos)) {
                t.assertTrue(world.getBlockEntity(pos)==null,"fixture does not replace other devices");
                originals.put(pos.immutable(),world.getBlockState(pos));
            }
            world.setBlockAndUpdate(pos,state);
        }

        BlockPos rayHit() {
            var player=viewer.player();
            return world.clip(new ClipContext(player.getEyePosition(),Vec3.atCenterOf(crystal),
                    ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,player)).getBlockPos();
        }

        void equip(boolean worn) {
            var p=viewer.player();
            p.setItemSlot(EquipmentSlot.MAINHAND,worn ? ItemStack.EMPTY : goggles);
            p.setItemSlot(EquipmentSlot.HEAD,worn ? goggles : ItemStack.EMPTY);
        }

        Snapshot expect(Mode mode,int step,int heightStep,int cells) {
            t.assertTrue(!viewer.heard().isEmpty(),"equipped negotiated wearer receives a snapshot");
            var shot=viewer.heard().getLast();
            t.assertFalse(shot.clear(),"wearer is still opted in");
            t.assertValueEqual(shot.dimension(),world.dimension().location(),"realm is correct");
            t.assertValueEqual(shot.mode(),mode,"mode matches real player action");
            t.assertValueEqual(shot.listener(),gaze,"wire listener is actual player block");
            t.assertValueEqual(shot.cells().size(),cells,"exact mode-specific cell count");
            int index=mode.centerIndex();
            t.assertValueEqual(shot.position(index),shot.origin(),"sample origin uses the mode-specific center index");
            t.assertValueEqual(shot.position(index+1),shot.origin().east(step),"true horizontal lattice spacing");
            t.assertValueEqual(shot.position(index+mode.width()),shot.origin().south(step),"z stride matches world-axis layout");
            t.assertValueEqual(shot.position(index+mode.width()*mode.width()),shot.origin().above(heightStep),"true vertical spacing");
            t.assertTrue(shot.cells().stream().anyMatch(ManaGogglesSight.Cell::visible),"some actual approved observations");
            if (mode==Mode.COARSE) {
                t.assertValueEqual(shot.look(),Vec3.ZERO,"regional gaze independent");
                t.assertValueEqual(shot.origin(),gaze,"regional origin remains at listener");
            } else {
                var actor=viewer.player();
                Vec3 actual=actor.getViewVector(1).normalize();
                t.assertTrue(Math.abs(shot.look().lengthSqr()-1)<1e-6 && actual.dot(shot.look())>.999,
                        "the quantized unit look comes from actual server aim, never the request");
                double distance=mode==Mode.MIDDLE ? 2.5 : 4;
                t.assertValueEqual(shot.origin(),BlockPos.containing(actor.getEyePosition().add(actual.scale(distance))),
                        "clear focal prefix reaches exact forward depth on real aim");
                t.assertTrue(shot.cells().stream().anyMatch(c -> !c.visible()),"forward cone has denied/outside cells");
            }
            return shot;
        }

        void sameFocus(Snapshot frame) {
            t.assertValueEqual(frame.origin(),fineOrigin,"lateral wall/claim/change leaves the real focal ray and origin fixed");
            t.assertValueEqual(frame.look(), fineBearing, "the compared packets retain exactly the same signed gaze");
        }

        void noteWireTransition() {
            receivedBeforeTransition = viewer.heard().size();
        }

        Snapshot expectFreshFine(String phase) {
            t.assertTrue(viewer.heard().size() > receivedBeforeTransition,
                    "receive a new registered Fine packet after " + phase + "; before " + receivedBeforeTransition
                            + ", now " + viewer.heard().size());
            return expect(Mode.FINE, 1, 1, 125);
        }

        ManaGogglesSight.Cell rawFineCenter() {
            var raw = ManaGogglesSight.sample(viewer.player(), Mode.FINE);
            t.assertTrue(raw != null, "the real worn subject receives a fresh authoritative Fine frame");
            t.assertValueEqual(raw.origin(), fineOrigin, "raw control uses the same true focal origin");
            return center(raw);
        }

        boolean responds(ManaGogglesSight.Cell full, ManaGogglesSight.Cell drained) {
            return full.visible() && drained.visible() && full.density() > drained.density()
                    && !full.flow().equals(drained.flow());
        }

        void chooseWireReference(Snapshot emptyFrame) {
            // At this exact focus a real current delta can be smaller than one
            // signed-byte step. Pick a responsive reference once from these
            // two registered wire observations, then hold it for all controls.
            int center = Mode.FINE.centerIndex();
            if (responds(chargedFrame.cells().get(center), emptyFrame.cells().get(center))) {
                useWireReference(emptyFrame, center);
                return;
            }

            // The other candidates must have a ray entirely on the gaze's
            // side of the source wall and remain in the wearer's own column.
            // Thus both later denial tests can mask the node but not the sample.
            var publicColumn = MultiplayerLifecycleService.key(world, gaze);
            for (int i=0;i<emptyFrame.cells().size();i++) {
                var pos = emptyFrame.position(i);
                if (pos.getX() < gaze.getX() || !MultiplayerLifecycleService.key(world, pos).equals(publicColumn))
                    continue;
                if (responds(chargedFrame.cells().get(i), emptyFrame.cells().get(i))) {
                    useWireReference(emptyFrame, i);
                    return;
                }
            }
            t.fail("no stable visible Fine reference crossed a scalar AND signed vector wire step; center: full "
                    + center(chargedFrame) + ", empty " + center(emptyFrame));
        }

        private void useWireReference(Snapshot emptyFrame, int index) {
            quantizedReference = emptyFrame.position(index);
            t.assertValueEqual(chargedFrame.position(index), quantizedReference,
                    "the paired charge frames use the exact same sample block");
            charged = chargedFrame.cells().get(index);
            empty = emptyFrame.cells().get(index);
        }

        ManaGogglesSight.Cell center(Snapshot frame) {
            return frame.cells().get(frame.mode().centerIndex());
        }

        ManaGogglesSight.Cell cellAt(Snapshot frame,BlockPos pos) {
            for (int i=0;i<frame.cells().size();i++) if (frame.position(i).equals(pos)) return frame.cells().get(i);
            throw new AssertionError("requested fixture cell does not belong to the active lattice");
        }

        void expectOff(String reason) {
            t.assertTrue(!viewer.heard().isEmpty() && viewer.heard().getLast().clear(),reason);
            t.assertValueEqual(ManaGogglesPreferences.defaultMode(viewer.player()),Mode.FINE,
                    "temporary opt-in off does not reset the last accepted Fine preference");
        }

        void look(Vec3 direction) {
            aim=direction;
            var actor=viewer.player();
            face(actor);
            Vec3 pos=Vec3.atBottomCenterOf(gaze);
            actor.connection.teleport(pos.x,pos.y,pos.z,actor.getYRot(),actor.getXRot());
            face(actor);
        }

        private void face(ServerPlayer actor) {
            actor.lookAt(EntityAnchorArgument.Anchor.EYES,actor.getEyePosition().add(aim));
        }

        Snapshot onWire(Snapshot source) {
            t.assertTrue(source!=null,"server reality produced an active sample");
            var codec=NetworkRegistry.getCodec(Snapshot.TYPE.id(),ConnectionProtocol.PLAY,PacketFlow.CLIENTBOUND);
            t.assertTrue(codec!=null,"registered clientbound decoder is present");
            var buf=new RegistryFriendlyByteBuf(Unpooled.buffer(),world.registryAccess());
            try {
                Snapshot.CODEC.encode(buf,source);
                return (Snapshot)codec.decode(buf);
            } finally { buf.release(); }
        }

        void rejectExtraHeading() {
            var codec=NetworkRegistry.getCodec(ManaGogglesSight.ActionPayload.TYPE.id(),ConnectionProtocol.PLAY,
                    PacketFlow.SERVERBOUND);
            t.assertTrue(codec!=null,"registered action decoder is present");
            var buf=new RegistryFriendlyByteBuf(Unpooled.buffer(),world.registryAccess());
            boolean rejected=false;
            try {
                ManaGogglesSight.ActionPayload.CODEC.encode(buf,new ManaGogglesSight.ActionPayload(Action.TOGGLE));
                buf.writeFloat(90.0f); // A client cannot attach its own focus/heading to this single-byte action.
                codec.decode(buf);
            } catch (io.netty.handler.codec.DecoderException expected) {
                rejected=true;
            } finally { buf.release(); }
            t.assertTrue(rejected,"extra heading bytes are rejected on the real registered action codec");
        }

        private Client connect(String name,BlockPos pos) {
            var id=UUID.randomUUID();
            var cookie=CommonListenerCookie.createInitial(
                    new GameProfile(id,name+id.toString().substring(0,7)),false);
            var server=world.getServer();
            var actor=new ServerPlayer(server,world,cookie.gameProfile(),cookie.clientInformation());
            var connection=new Connection(PacketFlow.SERVERBOUND);
            var transport=new EmbeddedChannel(connection);
            server.getPlayerList().placeNewPlayer(connection,actor,cookie);
            actor.setGameMode(GameType.SURVIVAL);
            actor.setNoGravity(true);
            pin(actor,pos);
            Vec3 rest=Vec3.atBottomCenterOf(pos);
            actor.connection.teleport(rest.x,rest.y,rest.z,0,0);
            var original=actor.connection;
            var in=ManaGogglesSight.ActionPayload.TYPE.id();
            var out=Snapshot.TYPE.id();
            ChannelAttributes.setPayloadSetup(connection,new NetworkPayloadSetup(Map.of(ConnectionProtocol.PLAY,
                    Map.of(in,new NetworkChannel(in,ManaGogglesSight.VERSION),
                           out,new NetworkChannel(out,ManaGogglesSight.VERSION)))));
            List<Snapshot> heard=new ArrayList<>();
            new ServerGamePacketListenerImpl(server,connection,actor,cookie) {
                @Override public void send(CustomPacketPayload payload) {
                    if (payload instanceof Snapshot snapshot) heard.add(onWire(snapshot));
                    else super.send(payload);
                }
            };
            t.assertTrue(!actor.hasPermissions(2) && !actor.isCreative() && actor.connection.hasChannel(Snapshot.TYPE),
                    "authenticated nonoperator with negotiated channel");
            return new Client(actor,original,transport,heard);
        }

        void act(Client client,Action action) {
            var codec=NetworkRegistry.getCodec(ManaGogglesSight.ActionPayload.TYPE.id(),ConnectionProtocol.PLAY,
                    PacketFlow.SERVERBOUND);
            t.assertTrue(codec!=null,"real registered action channel");
            var buf=new RegistryFriendlyByteBuf(Unpooled.buffer(),world.registryAccess());
            try {
                ManaGogglesSight.ActionPayload.CODEC.encode(buf,new ManaGogglesSight.ActionPayload(action));
                client.player().connection.handleCustomPayload(new ServerboundCustomPayloadPacket(codec.decode(buf)));
            } finally { buf.release(); }
        }

        static void pin(ServerPlayer player, BlockPos pos) {
            player.setPos(Vec3.atBottomCenterOf(pos));
            player.setDeltaMovement(Vec3.ZERO);
            player.setKnownMovement(Vec3.ZERO);
        }

        void later(int ticks,Runnable step) { t.runAfterDelay(ticks,()->guard(step)); }
        void guard(Runnable step) {
            try { step.run(); } catch (RuntimeException | Error failure) {
                close();
                throw failure;
            }
        }

        void close() {
            if (closed) return;
            closed=true;
            release();
            for (var client : new Client[]{viewer,other}) {
                if (client==null) continue;
                var p=client.player();
                if (world.getServer().getPlayerList().getPlayer(p.getUUID())==p) {
                    p.connection=client.original();
                    world.getServer().getPlayerList().remove(p);
                    client.transport().finishAndReleaseAll();
                }
            }
            originals.reversed().forEach(world::setBlockAndUpdate);
        }
    }
}
