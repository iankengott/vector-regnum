package vectorregnum.neoforge;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.physics.Energy;
import vectorregnum.neoforge.multiplayer.ClaimLedger;
import vectorregnum.neoforge.multiplayer.SpellGroundTrial;
import vectorregnum.neoforge.multiplayer.MultiplayerLifecycleService;

/** Actual bound storage with a nonoperator and two independently permitted loaded copper cells. */
@GameTestHolder(VectorRegnumMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CopperThermalCompareGameTests {
    @GameTest(template="empty",batch="copper_thermal_exact_compare_isolated",timeoutTicks=25)
    public void onlyTheExactCurrentTwoCellThermalCandidatePublishes(GameTestHelper test) {
        var world=test.getLevel();
        var base=test.absolutePos(new BlockPos(2,3,2));
        var a=new BlockPos((base.getX()&~15)+15,base.getY(),(base.getZ()&~15)+6);
        var b=a.east();
        var aChunk=world.getChunkSource().getChunkNow(a.getX()>>4,a.getZ()>>4);
        var bChunk=world.getChunkSource().getChunkNow(b.getX()>>4,b.getZ()>>4);
        test.assertTrue(aChunk!=null && bChunk!=null,"both actual independent columns are already loaded");
        var oldA=aChunk.getBlockState(a);
        var oldB=bChunk.getBlockState(b);
        test.assertTrue(!oldA.hasBlockEntity() && !oldB.hasBlockEntity()
                        && !aChunk.getBlockEntities().containsKey(a) && !bChunk.getBlockEntities().containsKey(b),
                "fixture never replaces unrelated device state");
        var copper=Blocks.COPPER_BLOCK.defaultBlockState();
        int flags=Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE;
        var id=UUID.randomUUID();
        var cookie=CommonListenerCookie.createInitial(
                new GameProfile(id,"thermal"+id.toString().substring(0,7)),false);
        var link=new Connection(PacketFlow.SERVERBOUND);
        var channel=new EmbeddedChannel(link);
        var actor=new ServerPlayer(world.getServer(),world,cookie.gameProfile(),cookie.clientInformation());
        var players=world.getServer().getPlayerList();
        players.placeNewPlayer(link,actor,cookie);
        var storage=ThermalStorage.get(world);
        boolean ownSites=false;
        try {
            actor.setGameMode(GameType.SURVIVAL);
            actor.setPos(a.getX()-1.5,a.getY(),a.getZ()+.5);
            test.assertTrue(!actor.hasPermissions(2) && !actor.isCreative(),"real ordinary authenticated actor");
            long tick=world.getGameTime();
            var original=saved(test,storage);
            test.assertTrue(row(original,a)==null && row(original,b)==null,"fixture chooses two unused real thermal sites");
            ownSites=true;
            world.setBlock(a,copper,flags);
            world.setBlock(b,copper,flags);
            var first=Energy.Cell.ambient(tick).withHeat(280);
            var second=Energy.Cell.ambient(tick).withHeat(320);
            storage.write(a,copper,first,actor);
            storage.write(b,copper,second,actor);
            var before=saved(test,storage);
            var afterA=first.withHeat(309);
            var afterB=second.withHeat(313);

            test.assertFalse(storage.compareAndPublishCopper(actor,tick,a,first,afterA,b,second.withHeat(321),afterB),
                    "a wrong second temperature vetoes an otherwise valid changed first cell");
            unchanged(test,storage,before,first,second,a,b,tick,"wrong second temperature");
            test.assertFalse(storage.compareAndPublishCopper(actor,tick-1,a,first,afterA,b,second,afterB),
                    "a later tick cannot publish the earlier expected pair");
            unchanged(test,storage,before,first,second,a,b,tick,"stale exact tick");

            world.setBlock(b,Blocks.IRON_BLOCK.defaultBlockState(),flags);
            test.assertFalse(storage.compareAndPublishCopper(actor,tick,a,first,afterA,b,second,afterB),
                    "another solid material is not the selected loaded copper receiver");
            test.assertValueEqual(saved(test,storage),before,"changed second block leaves both stored sites/schedules untouched");
            world.setBlock(b,copper,flags);
            unchanged(test,storage,before,first,second,a,b,tick,"exact original copper restored");

            var claims=SpellGroundTrial.get(world);
            var denied=MultiplayerLifecycleService.key(world,b);
            var foreign=UUID.randomUUID();
            test.assertFalse(denied.equals(MultiplayerLifecycleService.key(world,a)),"only the receiver is claimed");
            var change=claims.ledger().claim(denied,foreign,"",ClaimLedger.Access.OWNER_ONLY);
            test.assertTrue(change.accepted() && claims.replace(change.ledger()),"actual foreign receiver claim");
            try {
                test.assertFalse(storage.compareAndPublishCopper(actor,tick,a,first,afterA,b,second,afterB),
                        "unknown authority on receiver vetoes the entire pair");
                unchanged(test,storage,before,first,second,a,b,tick,"receiver claim");
            } finally {
                var released=claims.ledger().release(denied,foreign,false);
                if (released.accepted()) claims.replace(released.ledger());
            }

            var missing=b.offset(100_000,0,0);
            test.assertTrue(world.getChunkSource().getChunkNow(missing.getX()>>4,missing.getZ()>>4)==null,
                    "second coordinate is actually unavailable");
            test.assertFalse(storage.compareAndPublishCopper(actor,tick,a,first,afterA,missing,second,afterB),
                    "unloaded pending receiver never falls through to a first-site write");
            test.assertTrue(world.getChunkSource().getChunkNow(missing.getX()>>4,missing.getZ()>>4)==null,
                    "refusal did not acquire the absent chunk");
            unchanged(test,storage,before,first,second,a,b,tick,"missing receiver");

            var dirtyBefore=storage.isDirty();
            var ambient=Energy.Cell.ambient(tick);
            test.assertFalse(storage.compareAndStageCopper(actor,tick,a,first,afterA,b,second,ambient,()->{
                test.assertValueEqual(storage.read(a,copper,tick),afterA,"trusted decision sees first private exact proposal");
                test.assertValueEqual(storage.read(b,copper,tick),ambient,"trusted decision sees second private removal");
                test.assertValueEqual(storage.isDirty(),dirtyBefore,"provisional pair never marks storage dirty");
                test.assertFalse(storage.compareAndPublishCopper(actor,tick,a,afterA,first,b,ambient,second),
                        "reentrant settlement cannot supersede private identities");
                boolean saveDenied=false;
                try { saved(test,storage); } catch (IllegalStateException expected) { saveDenied=true; }
                test.assertTrue(saveDenied,"no save can observe either private site");
                return false;
            }),"trusted false decision declines the entire provisional pair");
            unchanged(test,storage,before,first,second,a,b,tick,"private decision veto");
            test.assertValueEqual(storage.isDirty(),dirtyBefore,"rollback does not mark storage dirty");

            var marker=new IllegalStateException("synthetic trusted decision rejection after exact heat reads");
            boolean reported=false;
            try {
                storage.compareAndStageCopper(actor,tick,a,first,afterA,b,second,afterB,()->{
                    test.assertValueEqual(storage.read(a,copper,tick),afterA,"exception case saw first provisional value");
                    test.assertValueEqual(storage.read(b,copper,tick),afterB,"exception case saw second provisional value");
                    throw marker;
                });
            } catch (IllegalStateException expected) {
                reported=expected==marker;
            }
            test.assertTrue(reported,"same runtime rejection propagated after exact rollback");
            unchanged(test,storage,before,first,second,a,b,tick,"runtime decision rejection");

            // Out-of-contract external mutation still must not be overwritten.
            test.assertFalse(storage.compareAndStageCopper(actor,tick,a,first,afterA,b,second,afterB,()->{
                world.setBlock(b,Blocks.IRON_BLOCK.defaultBlockState(),flags);
                return true;
            }),"changed external copper invalidates even an affirmative decision");
            test.assertTrue(world.getBlockState(b).is(Blocks.IRON_BLOCK),"thermal rollback did not replace the changed block");
            test.assertValueEqual(saved(test,storage),before,"external mismatch restored exact private site/visit state");
            world.setBlock(b,copper,flags);
            test.assertTrue(storage.compareAndStageCopper(actor,tick,a,first,afterA,b,second,afterB,()->
                            storage.read(a,copper,tick).equals(afterA) && storage.read(b,copper,tick).equals(afterB)),
                    "both exact permitted copper cells accepted together after a trusted true decision");
            test.assertValueEqual(storage.read(a,copper,tick),afterA,"first exact reading installed");
            test.assertValueEqual(storage.read(b,copper,tick),afterB,"second exact reading installed");
            var installed=saved(test,storage);
            test.assertValueEqual(row(installed,a).getLong("due"),row(before,a).getLong("due"),
                    "first prior copper visit retained");
            test.assertValueEqual(row(installed,b).getLong("due"),row(before,b).getLong("due"),
                    "second prior copper visit retained");
            test.assertTrue(world.getBlockState(a)==copper && world.getBlockState(b)==copper,
                    "thermal-only publication did not change either block state");
            test.assertFalse(storage.compareAndPublishCopper(actor,tick,a,first,afterA,b,second,afterB),
                    "old readings cannot authorize publication twice");
            test.assertValueEqual(saved(test,storage),installed,"rejected replay changes no schedule or site");
        } finally {
            if (ownSites) {
                long now=world.getGameTime();
                storage.write(a,copper,Energy.Cell.ambient(now),actor);
                storage.write(b,copper,Energy.Cell.ambient(now),actor);
                world.setBlock(a,oldA,flags);
                world.setBlock(b,oldB,flags);
            }
            players.remove(actor);
            channel.finishAndReleaseAll();
        }
        test.succeed();
    }

    private static void unchanged(GameTestHelper test,ThermalStorage storage,CompoundTag before,
            Energy.Cell originalA,Energy.Cell originalB,BlockPos a,BlockPos b,long tick,String reason) {
        var copper=Blocks.COPPER_BLOCK.defaultBlockState();
        test.assertValueEqual(storage.read(a,copper,tick),originalA,reason+" leaves first quantity");
        test.assertValueEqual(storage.read(b,copper,tick),originalB,reason+" leaves second quantity");
        test.assertValueEqual(saved(test,storage),before,reason+" leaves exact persisted temporal records and visit deadlines");
    }

    private static CompoundTag saved(GameTestHelper test,ThermalStorage storage) {
        return storage.save(new CompoundTag(),test.getLevel().registryAccess());
    }

    private static CompoundTag row(CompoundTag saved,BlockPos pos) {
        for (Tag raw : saved.getList("sites",Tag.TAG_COMPOUND))
            if (raw instanceof CompoundTag cell && cell.getLong("pos")==pos.asLong()) return cell;
        return null;
    }
}
