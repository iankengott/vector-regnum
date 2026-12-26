package vectorregnum.neoforge;

import net.minecraft.core.BlockPos;
import net.minecraft.core.QuartPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.Vec3;
import vectorregnum.core.presentation.OpeningOptics;
import vectorregnum.neoforge.presentation.OpeningViewPayload;

/**
 * Looks around from the middle of one mouth, so that the other can show what is really there. It takes some ticks, a few
 * rays in each, and sees only blocks in chunks that are loaded anyway. It loads none, and what is not loaded looks like sky.
 */
final class OpeningView {
    /** Points of the picture, and rays in a tick. 128 by 64 is ready after a second. */
    private static final int WIDTH = 128, HEIGHT = 64, RAYS = 400;
    private static final double REACH = 64;
    /** The mean brightness of the game's pictures of grass and leaves, which it colors by the climate. */
    private static final double GRASS = .62, LEAVES = .50;

    private final ServerLevel world;
    private final Vec3 centre;
    private final byte[] rgb = new byte[3 * WIDTH * HEIGHT];
    private final BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(), before = new BlockPos.MutableBlockPos();
    private double[] zenith, horizon;
    private double time, rain, day, ambient;
    private int next;

    // Where the ray is now. Most steps stay in the same sixteen blocks.
    private LevelChunk chunk;
    private LevelChunkSection section;
    private int sectionX, sectionY, sectionZ;
    /** Whether the ray has been in the open. The middle of a mouth may lie inside a block. */
    private boolean open;
    private BlockState hit;
    private int hitFace;
    private double hitFar;

    private OpeningView(ServerLevel world, Vec3 centre) {
        this.world = world;
        this.centre = centre;
    }

    static OpeningView of(ServerLevel world, Vec3 centre) { return new OpeningView(world, centre); }

    /** Goes on looking. Call it once a tick, until it says that the picture is finished. */
    boolean step() {
        if (next >= WIDTH * HEIGHT) return true;
        if (zenith == null) sky();
        // Chunks may have come and gone since the last tick.
        section = null;
        chunk = null;
        for (int end = Math.min(next + RAYS, WIDTH * HEIGHT); next < end; next++) {
            var color = look(OpeningOptics.direction(next % WIDTH, next / WIDTH, WIDTH, HEIGHT));
            for (int i = 0; i < 3; i++) rgb[3 * next + i] = (byte) Math.clamp(Math.round(255 * color[i]), 0, 255);
        }
        chunk = null;
        section = null;
        return next >= WIDTH * HEIGHT;
    }

    /** For the mouth that shows this. That is the other one, not the one it was seen from. */
    OpeningViewPayload payload(long mouthId) { return new OpeningViewPayload(mouthId, WIDTH, HEIGHT, rgb.clone()); }

    private void sky() {
        var from = BlockPos.containing(centre);
        var here = world.getChunkSource().getChunkNow(from.getX() >> 4, from.getZ() >> 4);
        int above = 0x78a7ff, around = 0xc0d8ff;
        if (here != null) {
            var biome = here.getNoiseBiome(QuartPos.fromBlock(from.getX()), QuartPos.fromBlock(from.getY()), QuartPos.fromBlock(from.getZ())).value();
            above = biome.getSkyColor();
            around = biome.getFogColor();
        }
        zenith = OpeningOptics.shares(above);
        horizon = OpeningOptics.shares(around);
        ambient = world.dimensionType().ambientLight();
        if (world.dimensionType().hasSkyLight()) {
            time = world.getTimeOfDay(1);
            rain = world.getRainLevel(1);
        } else {
            // Only fog all around, as in the Nether. The End is darker still.
            double share = ambient > 0 ? 1 : .15;
            for (int i = 0; i < 3; i++) zenith[i] = horizon[i] *= share;
        }
        day = OpeningOptics.day(time, rain);
    }

    private double[] look(double[] way) {
        hit = null;
        open = false;
        OpeningOptics.walk(centre.x, centre.y, centre.z, way[0], way[1], way[2], REACH, this::stops);
        if (hit == null) return air(way, true);
        var color = surface();
        double haze = OpeningOptics.haze(hitFar, REACH);
        if (haze > 0) {
            // The sun does not shine through a hill.
            var air = air(way, false);
            OpeningOptics.mix(color, air[0], air[1], air[2], haze);
        }
        return color;
    }

    /** A place without a sky has no sun either. */
    private double[] air(double[] way, boolean sun) {
        return world.dimensionType().hasSkyLight() ? OpeningOptics.sky(way[0], way[1], way[2], zenith, horizon, time, rain, sun) : horizon.clone();
    }

    private boolean stops(int x, int y, int z, int face, double far) {
        if (y < world.getMinBuildHeight() || y >= world.getMaxBuildHeight()) {
            // Nothing comes back down from above, or up from below.
            open = true;
            return y < world.getMinBuildHeight() ? face == 1 : face == 0;
        }
        if (section == null || x >> 4 != sectionX || y >> 4 != sectionY || z >> 4 != sectionZ) {
            if (!enter(x, y, z)) return true;
        }
        var state = section.hasOnlyAir() ? null : section.getBlockState(x & 15, y & 15, z & 15);
        at.set(x, y, z);
        if (state == null || state.isAir() || !seen(state)) {
            open = true;
            before.set(at);
            return false;
        }
        if (!open) return false;
        hit = state;
        hitFace = face;
        hitFar = far;
        return true;
    }

    /** False where nothing is loaded. */
    private boolean enter(int x, int y, int z) {
        if (chunk == null || x >> 4 != sectionX || z >> 4 != sectionZ) chunk = world.getChunkSource().getChunkNow(x >> 4, z >> 4);
        sectionX = x >> 4;
        sectionY = y >> 4;
        sectionZ = z >> 4;
        section = chunk == null ? null : chunk.getSection(chunk.getSectionIndex(y));
        return section != null;
    }

    /** Glass, torches and flowers would each fill a whole block here, so they are left out. Water and thin snow are not. */
    private boolean seen(BlockState state) {
        if (!state.getFluidState().isEmpty()) return true;
        var color = state.getMapColor(world, at);
        return color != MapColor.NONE && (color == MapColor.SNOW || state.blocksMotion());
    }

    private double[] surface() {
        double[] color;
        var map = hit.getMapColor(world, at);
        boolean water = hit.getFluidState().is(FluidTags.WATER) && !hit.blocksMotion();
        // Cherry leaves and the like have a color of their own.
        boolean leaves = map == MapColor.PLANT && hit.is(BlockTags.LEAVES);
        if (water || leaves || map == MapColor.GRASS) {
            var biome = chunk.getNoiseBiome(QuartPos.fromBlock(at.getX()), QuartPos.fromBlock(at.getY()), QuartPos.fromBlock(at.getZ())).value();
            if (water) color = scaled(biome.getWaterColor(), .70);
            else {
                var climate = biome.getModifiedClimateSettings();
                var own = leaves ? biome.getSpecialEffects().getFoliageColorOverride() : biome.getSpecialEffects().getGrassColorOverride();
                color = scaled(own.orElseGet(() -> OpeningOptics.growth(climate.temperature(), climate.downfall(), leaves)), leaves ? LEAVES : GRASS);
            }
        } else color = scaled(map.col, .86);
        // The light in front of a surface is what falls on it.
        var light = OpeningOptics.light(world.getBrightness(LightLayer.SKY, before), Math.max(world.getBrightness(LightLayer.BLOCK, before), hit.getLightEmission(world, at)), day, ambient);
        double shade = OpeningOptics.shade(hitFace);
        for (int i = 0; i < 3; i++) color[i] = Mth.clamp(color[i] * light[i] * shade, 0, 1);
        if (water) OpeningOptics.mix(color, horizon[0] * day, horizon[1] * day, horizon[2] * day, .25);
        return color;
    }

    private static double[] scaled(int rgb, double share) {
        var color = OpeningOptics.shares(rgb);
        for (int i = 0; i < 3; i++) color[i] *= share;
        return color;
    }
}
