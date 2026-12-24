package vectorregnum.neoforge;

import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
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
import net.neoforged.neoforge.network.registration.ChannelAttributes;
import net.neoforged.neoforge.network.registration.NetworkChannel;
import net.neoforged.neoforge.network.registration.NetworkPayloadSetup;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import vectorregnum.core.physics.AmbientManaField.Scale;
import vectorregnum.core.vm2.Vector3;
import vectorregnum.neoforge.multiplayer.ClaimLedger;
import vectorregnum.neoforge.multiplayer.SpellGroundTrial;
import vectorregnum.neoforge.multiplayer.MultiplayerLifecycleService;

/** Actual unaided observer and load-free COARSE authority, independent of the rare scheduler. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class NaturalManaHearingGameTests {
    // Exact readings are compared while blocks move and chunks load, so the ground's part is held still.
    @net.minecraft.gametest.framework.BeforeBatch(batch = "natural_mana_hearing_authority_isolated")
    public static void holdGround(net.minecraft.server.level.ServerLevel world) { LooseMana.get(world).holdStill(); }

    @net.minecraft.gametest.framework.AfterBatch(batch = "natural_mana_hearing_authority_isolated")
    public static void releaseGround(net.minecraft.server.level.ServerLevel world) { LooseMana.get(world).release(); }

    @GameTest(template = "empty", timeoutTicks = 70, batch = "natural_mana_hearing_authority_isolated")
    public static void unaidedCoarseSampleRespectsRealAuthorityAndOptedInGoggles(GameTestHelper test) {
        var arena=new Arena(test);
        arena.guard(() -> {
            arena.connect();
            var actor=arena.actor;
            test.assertTrue(!actor.isCreative() && !actor.hasPermissions(2)
                    && actor.getItemBySlot(EquipmentSlot.HEAD).isEmpty(),"real unaided survival actor");
            double mana=ManaData.available(actor), capacity=ManaData.capacity(actor);
            var prior=actor.getPersistentData().copy();
            var frame=Amp.open(actor);
            var sample=frame.sample(arena.point).orElseThrow();
            test.assertValueEqual(sample,
                    AmbientManaWorld.sampleForCast(actor,BlockPos.containing(arena.point),Scale.COARSE).orElseThrow(),
                    "unaided hearing at a permitted patch reads the raw COARSE field, not the goggles average");

            // One actual vertical lattice step above the listener, out of the floor
            // and genuinely close enough that the ears can check each stencil point.
            var regionalCenter=arena.rest.above(4);
            var goggles=AmbientManaWorld.observeForGoggles(actor,Scale.COARSE).orElseThrow();
            test.assertValueEqual(goggles.center(),arena.rest,"regional lattice centers on the wearer");
            double density=0;
            Vector3 flow=Vector3.ZERO;
            for (var point : List.of(regionalCenter,regionalCenter.north(2),regionalCenter.east(2),
                    regionalCenter.south(2),regionalCenter.west(2))) {
                var raw=frame.sample(Vec3.atCenterOf(point)).orElseThrow(
                        ()->new IllegalStateException("regional reference point is not an authorized ear patch: "+point));
                density+=raw.density();
                flow=flow.plus(raw.flow());
            }
            var regional=goggles.sample(regionalCenter).orElseThrow();
            test.assertTrue(Math.abs(regional.density()-density/5)<1e-12,
                    "Coarse density equals the five independently audible real background samples");
            test.assertValueEqual(regional.flow(),flow.scaled(.2),
                    "Coarse current equals the signed five-point average, not the center vector");

            arena.put(arena.rest.west(2).above(),Blocks.STONE.defaultBlockState());
            test.assertTrue(frame.sample(arena.point).isEmpty(),"an actual wall stops the direct acoustic patch ray");
            arena.put(arena.rest.west(2).above(),Blocks.AIR.defaultBlockState());
            test.assertValueEqual(frame.sample(arena.point).orElseThrow(),sample,
                    "reopening the real ray restores the exact same local sample");

            arena.claimNeighbor();
            test.assertTrue(frame.sample(arena.point).isEmpty(),"adjacent exclusive claim masks nearby patch");
            arena.releaseClaim();
            test.assertValueEqual(frame.sample(arena.point).orElseThrow(),sample,"real permissions restored");
            test.assertTrue(frame.sample(actor.getEyePosition().add(7.01,0,0)).isEmpty(),"outside seven-block envelope");
            actor.setPos(arena.feet.add(.12,0,0));
            test.assertTrue(frame.sample(arena.point).isEmpty(),"same-block movement invalidates the pinned eye frame");
            actor.setPos(arena.feet);

            arena.probeUnloadedNeighbor();
            test.assertValueEqual(actor.getPersistentData(),prior,"sampling leaves player-persisted state alone");
            test.assertValueEqual(ManaData.available(actor),mana,"sampling neither draws nor gifts mana");
            test.assertValueEqual(ManaData.capacity(actor),capacity,"sampling cannot alter capacity");

            test.runAfterDelay(2,()->arena.guard(()->{
                test.assertTrue(frame.sample(arena.point).isEmpty(),"ear frame expires by the next server tick");
                test.assertTrue(Amp.open(actor).sample(arena.point).isPresent(),"fresh unaided frame still reads");
                actor.setItemSlot(EquipmentSlot.HEAD,new ItemStack(VectorRegnumContent.MANA_GOGGLES.get()));
                test.assertFalse(ManaGogglesSight.activeForAudio(actor),"wearing alone never suppresses natural hearing");
                arena.toggle();
            }));
            test.runAfterDelay(15,()->arena.guard(()->{
                test.assertTrue(ManaGogglesSight.activeForAudio(actor),
                        "real negotiated toggle marks only actually active goggles as the alternate audio source");
                arena.toggle();
            }));
            test.runAfterDelay(30,()->arena.guard(()->{
                test.assertFalse(ManaGogglesSight.activeForAudio(actor),
                        "real toggle off restores eligibility while goggles remain worn");
                arena.close();
                test.succeed();
            }));
        });
    }

    private static final class Amp {
        static NaturalManaHearing.Frame open(ServerPlayer actor) {
            return AmbientManaWorld.observeForHearing(actor).orElseThrow();
        }
    }

    private static final class Arena {
        final GameTestHelper test;
        final ServerLevel world;
        final BlockPos rest;
        final Vec3 feet, point;
        final LinkedHashMap<BlockPos,BlockState> before=new LinkedHashMap<>();
        final UUID privateOwner=UUID.randomUUID();
        ClaimLedger.ClaimKey denied;
        ServerPlayer actor;
        EmbeddedChannel transport;
        boolean closed;

        Arena(GameTestHelper test) {
            this.test=test; world=test.getLevel();
            var base=test.absolutePos(new BlockPos(2,3,2));
            rest=new BlockPos((base.getX()&~15)+1,base.getY(),(base.getZ()&~15)+8);
            feet=Vec3.atBottomCenterOf(rest);
            point=Vec3.atCenterOf(rest.west(4));
        }

        void connect() {
            var id=UUID.randomUUID();
            var cookie=CommonListenerCookie.createInitial(
                    new GameProfile(id,"ear"+id.toString().substring(0,8)),false);
            var server=world.getServer();
            var connection=new Connection(PacketFlow.SERVERBOUND);
            transport=new EmbeddedChannel(connection);
            actor=new ServerPlayer(server,world,cookie.gameProfile(),cookie.clientInformation());
            server.getPlayerList().placeNewPlayer(connection,actor,cookie);
            actor.setGameMode(GameType.SURVIVAL);
            actor.setItemSlot(EquipmentSlot.HEAD,ItemStack.EMPTY);
            actor.setNoGravity(true);
            actor.moveTo(feet.x,feet.y,feet.z,90,0);
            actor.connection.teleport(feet.x,feet.y,feet.z,90,0);
            for (int x=-4;x<=0;x++) for (int y=0;y<=2;y++) put(rest.offset(x,y,0),Blocks.AIR.defaultBlockState());
            for (int d=-2;d<=2;d++) for (int y=1;y<=4;y++) {
                put(rest.offset(d,y,0),Blocks.AIR.defaultBlockState());
                put(rest.offset(0,y,d),Blocks.AIR.defaultBlockState());
            }

            var toggle=ManaGogglesSight.ActionPayload.TYPE.id();
            var snapshot=ManaGogglesSight.Snapshot.TYPE.id();
            ChannelAttributes.setPayloadSetup(connection,new NetworkPayloadSetup(Map.of(ConnectionProtocol.PLAY,
                    Map.of(toggle,new NetworkChannel(toggle,ManaGogglesSight.VERSION),
                           snapshot,new NetworkChannel(snapshot,ManaGogglesSight.VERSION)))));
            test.assertTrue(actor.connection.hasChannel(ManaGogglesSight.Snapshot.TYPE),"real channel membership");
            test.onEachTick(()->{
                if (closed) return;
                actor.setPos(feet);
                actor.setDeltaMovement(Vec3.ZERO);
                actor.setKnownMovement(Vec3.ZERO);
            });
        }

        void put(BlockPos pos,BlockState state) {
            test.assertTrue(loaded(pos),"fixture uses an already loaded column");
            if (!before.containsKey(pos)) {
                test.assertTrue(world.getBlockEntity(pos)==null,"fixture never replaces device data");
                before.put(pos.immutable(),world.getBlockState(pos));
            }
            world.setBlockAndUpdate(pos,state);
        }

        private boolean loaded(BlockPos p) {
            return world.getChunkSource().getChunkNow(p.getX()>>4,p.getZ()>>4)!=null;
        }

        void claimNeighbor() {
            denied=MultiplayerLifecycleService.key(world,BlockPos.containing(point));
            test.assertFalse(denied.equals(MultiplayerLifecycleService.key(world,rest)),"listener remains permitted");
            var data=SpellGroundTrial.get(world);
            var change=data.ledger().claim(denied,privateOwner,"",ClaimLedger.Access.OWNER_ONLY);
            test.assertTrue(change.accepted() && data.replace(change.ledger()),"foreign claim genuinely active");
        }

        void releaseClaim() {
            if (denied==null) return;
            var data=SpellGroundTrial.get(world);
            var change=data.ledger().release(denied,privateOwner,false);
            if (change.accepted()) data.replace(change.ledger());
            denied=null;
        }

        void probeUnloadedNeighbor() {
            // Locate a real edge of the test server's loaded region by using
            // getChunkNow only. The actor's position changes synchronously
            // and returns in this tick, without a teleport or a chunk ticket.
            for (var side : List.of(Direction.EAST,Direction.WEST,Direction.NORTH,Direction.SOUTH)) {
                BlockPos at=rest;
                for (int chunk=1;chunk<=38;chunk++) {
                    var across=at.relative(side,16);
                    if (loaded(across)) { at=across; continue; }
                    int x=at.getX() & 15, z=at.getZ() & 15;
                    int edge=switch(side) {
                        case EAST -> 15-x;
                        case WEST -> x;
                        case SOUTH -> 15-z;
                        case NORTH -> z;
                        default -> throw new IllegalStateException();
                    };
                    var from=at.relative(side,edge).above(8);
                    var to=from.relative(side);
                    if (!loaded(from) || loaded(to)) break;
                    try {
                        actor.setPos(Vec3.atBottomCenterOf(from));
                        var target=Vec3.atCenterOf(to.above());
                        test.assertTrue(actor.getEyePosition().distanceToSqr(target)<49,"unloaded patch genuinely nearby");
                        test.assertTrue(Amp.open(actor).sample(target).isEmpty(),"missing chunk masks a local patch");
                        test.assertFalse(loaded(to),"observer did not load the missing column");
                        return;
                    } finally { actor.setPos(feet); }
                }
            }
            test.fail("fixture could not find a nearby loaded/unloaded boundary with a bounded lookup");
        }

        void toggle() {
            var type=ManaGogglesSight.ActionPayload.TYPE.id();
            var codec=NetworkRegistry.getCodec(type,ConnectionProtocol.PLAY,PacketFlow.SERVERBOUND);
            test.assertTrue(codec!=null,"registered action decoder exists");
            var buffer=new RegistryFriendlyByteBuf(Unpooled.buffer(),world.registryAccess());
            try {
                ManaGogglesSight.ActionPayload.CODEC.encode(buffer,
                        new ManaGogglesSight.ActionPayload(ManaGogglesSight.Action.TOGGLE));
                actor.connection.handleCustomPayload(new ServerboundCustomPayloadPacket(codec.decode(buffer)));
            } finally { buffer.release(); }
        }

        void guard(Runnable work) {
            try { work.run(); }
            catch (RuntimeException | Error failure) { close(); throw failure; }
        }

        void close() {
            if (closed) return;
            closed=true;
            releaseClaim();
            before.reversed().forEach(world::setBlockAndUpdate);
            if (actor!=null && world.getServer().getPlayerList().getPlayer(actor.getUUID())==actor)
                world.getServer().getPlayerList().remove(actor);
            if (transport!=null) transport.finishAndReleaseAll();
        }
    }
}
