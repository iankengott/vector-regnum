package vectorregnum.neoforge.gametest;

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
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.Element;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.casting.ReagentKind;
import vectorregnum.neoforge.CastingResourceService;
import vectorregnum.neoforge.CircleAuthoringService;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.VectorRegnumMod;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;

/** Live editor quote coverage independent from the teleport execution itself. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class SpatialQuoteGameTests {
    private static final BlockPos START = new BlockPos(1, 2, 3);
    private static final BlockPos WALL = new BlockPos(6, 3, 3);

    private static ServerPlayer prepare(GameTestHelper t) {
        var world = t.getLevel();
        var server = world.getServer();
        var id = UUID.randomUUID();
        var cookie = CommonListenerCookie.createInitial(
                new GameProfile(id, "quote" + id.toString().substring(0, 8)), false);
        var player = new ServerPlayer(server, world, cookie.gameProfile(), cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        try {
            player.setGameMode(GameType.SURVIVAL);
            t.assertTrue(!player.isCreative() && !player.hasPermissions(2),
                    "real connected non-operator survival caster");

            // The five-block reach and its padded outline prefix stay within the forced
            // 8×8 template at every chunk alignment. Do not request any further chunks.
            for (int x = 1; x < WALL.getX(); x++) {
                t.setBlock(new BlockPos(x, 3, 3), Blocks.AIR);
                t.setBlock(new BlockPos(x, 4, 3), Blocks.AIR);
            }
            t.setBlock(START, Blocks.AIR);
            t.setBlock(WALL, Blocks.STONE);
            var start = Vec3.atBottomCenterOf(t.absolutePos(START));
            player.moveTo(start.x, start.y, start.z, -90, 0);
            player.setNoGravity(true);
            player.setDeltaMovement(Vec3.ZERO);
            player.setKnownMovement(Vec3.ZERO);
            var eye = player.getEyePosition();
            var wall = t.absolutePos(WALL);
            player.lookAt(EntityAnchorArgument.Anchor.EYES, new Vec3(wall.getX(), eye.y, wall.getZ() + .5));
            // The live head look and connection must agree instead of keeping the login teleport pending.
            player.connection.teleport(start.x, start.y, start.z, player.getYRot(), player.getXRot());
            t.assertTrue(player.position().distanceToSqr(start) < 1e-8 && player.getViewVector(1).x > .999999,
                    "exact survival pose and eastward server gaze: " + player.position() + " / " + player.getViewVector(1));
            assertWestFace(t, player, true);

            ManaData.setForTesting(player, 5000, 5000);
            CircleAuthoringService.newCircle(player, "authored-test-jump");
            var steps = List.of("VM_SEM_ORIGIN_SELF", "VM_SEM_LOOK_VECTOR", "VM_SEM_RAYCAST_BLOCK",
                    "VM_SEM_ELEMENT_SPACE", "VM_SEM_TELEPORT_CASTER", "EXECUTE");
            for (int slot = 0; slot < steps.size(); slot++) {
                t.assertTrue(CircleAuthoringService.place(player, 0, slot, steps.get(slot)), "place " + steps.get(slot));
            }
            return player;
        } catch (RuntimeException | Error failure) {
            server.getPlayerList().remove(player);
            throw failure;
        }
    }

    private static void assertWestFace(GameTestHelper t, ServerPlayer player, boolean clear) {
        var world = t.getLevel();
        var eye = player.getEyePosition();
        var look = player.getViewVector(1);
        var wall = t.absolutePos(WALL);
        // At x = wall + .5 this matches the final guarded one-block segment,
        // including the outline's one-block fringe, without reading beyond it.
        var end = eye.add(look.scale(5));
        var min = t.absolutePos(new BlockPos(0, 3, 2));
        var max = t.absolutePos(new BlockPos(7, 3, 4));
        int minX = min.getX() >> 4;
        int maxX = max.getX() >> 4;
        int minZ = min.getZ() >> 4;
        int maxZ = max.getZ() >> 4;
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                t.assertTrue(world.getChunkSource().getChunkNow(x, z) != null,
                        "first-hit outline fringe already loaded: chunk " + x + "," + z + " eye=" + eye + " end=" + end);
            }
        }
        var hit = world.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        t.assertTrue(hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(wall)
                        && hit.getDirection() == Direction.WEST,
                "first visible block is the authored wall's west face: eye=" + eye + " look=" + look
                        + " hit=" + hit.getType() + "/" + hit.getBlockPos() + "/" + hit.getDirection());
        var feet = wall.west();
        var bounds = player.getDimensions(player.getPose()).makeBoundingBox(Vec3.atBottomCenterOf(feet));
        t.assertTrue(world.getWorldBorder().isWithinBounds(bounds)
                        && SpellSecurityPolicy.canModifyBlock(player, feet, world.getBlockState(feet)),
                "landing cell inside world and claim-permitted: " + feet);
        t.assertTrue(world.noCollision(player, bounds) == clear,
                "landing collision has the intended polarity (clear=" + clear + "): " + feet
                        + " state=" + world.getBlockState(feet));
    }

    @GameTest(template = "empty", batch = "authored_spatial_quote_reagent_isolated")
    public void authoredSpatialQuoteAddsExactlyOnceAfterReagents(GameTestHelper t) {
        var p = prepare(t);
        try {
            var method = CastingMethod.BARE;
            var compiled = CircleAuthoringService.compile(p);
            t.assertTrue(!compiled.hasErrors(), "authored teleport compiles");
            var program = compiled.vm2().compiledProgram().orElseThrow();
            var ordinary = CastingResourceService.integratedBaseline(p, "authored_circle",
                    Element.SPACE, method,
                    ManaData.adjustedCost(p, program.manaCost().total(), Element.SPACE),
                    program.instructions().size(),
                    ManaData.adjustedUpkeep(p, program.manaCost().duration(), Element.SPACE),
                    ManaData.instability(p, Element.SPACE));
            t.assertTrue(p.getInventory().add(new ItemStack(Items.AMETHYST_SHARD)), "fixture shard inserted");
            t.assertTrue(CastingResourceService.stage(p, ReagentKind.MANA, 1), "mana reagent staged");
            var discounted = CastingResourceService.quote(p, method, ordinary, true);
            t.assertTrue(discounted.finalCost().mana() < discounted.baseline().mana(), "real reagent discount applied");

            var quote = CircleAuthoringService.quote(p, method).orElseThrow();
            // Start to destination is sqrt(4^2 + 1^2), rounded up to five blocks.
            double surcharge = 2500 + 5 * 75;
            t.assertValueEqual(discounted.baseline().mana() + surcharge, quote.baseline().mana(),
                    "the distance levy appears once in the reported baseline");
            t.assertValueEqual(discounted.finalCost().mana() + surcharge, quote.finalCost().mana(),
                    "the levy is added after the mana reagent discount");
            t.assertValueEqual(discounted.contributions(), quote.contributions(), "reagent accounting unchanged");
            t.assertValueEqual(discounted.finalCost().upkeep(), quote.finalCost().upkeep(), "not an upkeep charge");
            t.assertValueEqual(5000.0, ManaData.available(p), "quoting does not reserve mana");
            t.assertValueEqual(1, CastingResourceService.staged(p).units(ReagentKind.MANA),
                    "quoting does not consume staged ingredients");
            t.assertTrue(CircleAuthoringService.cooperativeBaseline(p,
                    CircleAuthoringService.session(p).current()).isEmpty(),
                    "a valid individual teleport cannot receive a pooled quote");
        } finally {
            CastingResourceService.clearStaged(p);
            t.getLevel().getServer().getPlayerList().remove(p);
        }
        t.succeed();
    }

    private static final int SKY_REACH = 24;
    private static final int QUIET_UPDATE = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    private static void aimOpenColumn(GameTestHelper t, ServerPlayer p,
                                      LinkedHashMap<BlockPos,BlockState> removed) {
        var world = t.getLevel();
        BlockPos firstUnsafe = null;
        // Prefer the original sightline. A neighboring column is only a fallback
        // if editing the preferred one would touch a device/protected space.
        for (var local : List.of(START, START.east(), START.east(2),
                START.south(), START.east().south(), START.east(2).south())) {
            var base = t.absolutePos(local);
            boolean loaded = true;
            for (int x = (base.getX()-1)>>4; x <= (base.getX()+1)>>4; x++)
                for (int z = (base.getZ()-1)>>4; z <= (base.getZ()+1)>>4; z++)
                    loaded &= world.getChunkSource().getChunkNow(x,z)!=null;
            if (!loaded) {
                if (firstUnsafe==null) firstUnsafe=base;
                continue;
            }
            var chunk=world.getChunkSource().getChunkNow(base.getX()>>4,base.getZ()>>4);
            if (chunk==null) continue;
            var feet=Vec3.atBottomCenterOf(base);
            p.connection.teleport(feet.x,feet.y,feet.z,0,-90);
            var eye=p.getEyePosition();
            var top=BlockPos.containing(eye.add(0,SKY_REACH,0));
            var prior=new LinkedHashMap<BlockPos,BlockState>();
            boolean safe=true;
            for (int y=base.getY(); y<=top.getY(); y++) {
                var at=base.atY(y);
                if (world.isOutsideBuildHeight(at) || !world.getWorldBorder().isWithinBounds(at)) {
                    if (firstUnsafe==null) firstUnsafe=at;
                    safe=false;
                    break;
                }
                var old=chunk.getBlockState(at);
                if (old.hasBlockEntity() || world.getBlockEntity(at)!=null
                        || !SpellSecurityPolicy.canModifyBlock(p,at,old)) {
                    if (firstUnsafe==null) firstUnsafe=at;
                    safe=false;
                    break;
                }
                if (!old.isAir()) prior.put(at,old);
            }
            if (!safe) continue;
            p.lookAt(EntityAnchorArgument.Anchor.EYES,eye.add(0,10,0));
            p.connection.teleport(feet.x,feet.y,feet.z,p.getYRot(),p.getXRot());
            var end=eye.add(p.getViewVector(1).scale(SKY_REACH));
            var before=world.clip(new ClipContext(eye,end,ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,p));
            if (before.getType()==HitResult.Type.BLOCK)
                VectorRegnumMod.LOGGER.info("Spatial quote sky fixture clearing actual first obstacle at {} ({})",
                        before.getBlockPos(),chunk.getBlockState(before.getBlockPos()));
            prior.forEach((at,old)->{
                removed.put(at,old);
                t.assertTrue(world.setBlock(at,Blocks.AIR.defaultBlockState(),QUIET_UPDATE),
                        "temporary sky cell opened: "+at+" from "+old);
            });
            return;
        }
        t.fail("no safe already-loaded 24-block vertical test column; first unsafe position="+firstUnsafe);
    }

    @GameTest(template = "empty", batch = "authored_spatial_quote_visibility_isolated")
    public void authoredSpatialQuoteNeedsAClearVisibleDestination(GameTestHelper t) {
        var p = prepare(t);
        var removedSky = new LinkedHashMap<BlockPos,BlockState>();
        try {
            t.assertTrue(CircleAuthoringService.quote(p, CastingMethod.BARE).isPresent(),
                    "clear visible west face can be priced");
            // At y + .62 the horizontal ray still sees the stone wall above this bottom slab.
            // The landing body's feet would collide with the slab in its destination cell.
            t.setBlock(WALL.west(), Blocks.STONE_SLAB);
            assertWestFace(t, p, false);
            t.assertTrue(CircleAuthoringService.quote(p, CastingMethod.BARE).isEmpty(),
                    "a visible but obstructed landing is unquotable");
            aimOpenColumn(t,p,removedSky);
            var eye = p.getEyePosition();
            var look = p.getViewVector(1);
            var miss = t.getLevel().clip(new ClipContext(eye, eye.add(look.scale(SKY_REACH)), ClipContext.Block.OUTLINE,
                    ClipContext.Fluid.NONE, p));
            t.assertTrue(look.y > .999999 && miss.getType() == HitResult.Type.MISS,
                    "no-target control genuinely looks into open sky: eye=" + eye + " look=" + look
                            + " hit=" + miss.getType() + "/" + miss.getBlockPos());
            t.assertTrue(CircleAuthoringService.quote(p, CastingMethod.BARE).isEmpty(),
                    "no visible target must not show an ordinary below-floor quote");
            t.assertValueEqual(5000.0, ManaData.available(p), "unavailable quotes spend nothing");
        } finally {
            try {
                removedSky.reversed().forEach((at,old)->t.getLevel().setBlock(at,old,QUIET_UPDATE));
            } finally {
                t.getLevel().getServer().getPlayerList().remove(p);
            }
        }
        t.succeed();
    }
}
