package vectorregnum.neoforge.presentation;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Compact authoritative descriptor for an animated magic-circle preview. The
 * server sends the verified topology once; the receiving client animates it
 * locally through its own presentation backend instead of the server streaming
 * vanilla particles every tick.
 *
 * @param ringRadii bounded per-ring radii in world units
 * @param sigils the page's own sigils in execution order, ring/slot coordinates with a visual ordinal (-1 marks a fault)
 * @param rimLoad 0 for an idle outer ring, 1 when it holds the cast back
 * @param nested the pages drawn inside a position, each after the page that holds it
 */
public record CirclePreviewPayload(long instanceId, boolean showcase,
        double centerX, double centerY, double centerZ,
        double rightX, double rightY, double rightZ,
        double upX, double upY, double upZ,
        List<Float> ringRadii, int slotsPerRing, List<SigilDot> sigils,
        int durationTicks, long seed, float rimLoad,
        List<NestedPage> nested) implements CustomPacketPayload {
    public static final int MAX_RINGS = 16;
    /** Every sigil counts, those on nested pages too. */
    public static final int MAX_SIGILS = 256;
    public static final int MAX_NESTED = 24;
    /** Levels of nested pages below the page itself. */
    public static final int MAX_DEPTH = 3;
    public static final int MAX_GAPS = 256;
    public static final int MAX_ID_LENGTH = 48;
    private static final Pattern ID = Pattern.compile("[A-Z0-9_]{0," + MAX_ID_LENGTH + "}");
    public static final int MAX_SLOTS_PER_RING = 64;
    public static final int MAX_DURATION_TICKS = 1_200;
    /** Visual ordinals shared by the encoder and the client animator. */
    public static final int VISUAL_FAULT = -1;
    /** Arcane retains the historical default slot for wire compatibility. */
    public static final int VISUAL_ARCANE = 0;
    public static final int VISUAL_DEFAULT = VISUAL_ARCANE;
    public static final int VISUAL_FIRE = 1;
    public static final int VISUAL_ICE = 2;
    public static final int VISUAL_VOID = 3;
    public static final int VISUAL_EXECUTE = 4;
    public static final int VISUAL_SHAPE = 5;
    public static final int VISUAL_WATER = 6;
    public static final int VISUAL_AIR = 7;
    public static final int VISUAL_EARTH = 8;
    public static final int VISUAL_LIGHTNING = 9;
    public static final int VISUAL_TIME = 10;
    public static final int VISUAL_SPACE = 11;
    public static final int VISUAL_LIGHT = 12;
    public static final int VISUAL_DARK = 13;
    public static final int VISUAL_NATURE = 14;
    public static final int VISUAL_SOUND = 15;
    /** A nested circle, which is drawn as a page of its own instead of a dot. */
    public static final int VISUAL_CIRCLE = 16;
    public static final int VISUAL_MAX = VISUAL_CIRCLE;
    private static final int WIRE_VERSION = 3;
    public static final Type<CirclePreviewPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("vector_regnum", "circle_preview"));
    public static final StreamCodec<RegistryFriendlyByteBuf, CirclePreviewPayload> CODEC =
            StreamCodec.of((buffer, value) -> value.write(buffer), CirclePreviewPayload::read);

    /** One sigil. {@code sigil} is its type id, or empty when an old server did not tell. */
    public record SigilDot(int ring, int slot, int visual, String sigil) {
        public SigilDot {
            if (ring < 0 || ring >= MAX_RINGS || slot < 0 || slot >= MAX_SLOTS_PER_RING
                    || visual < VISUAL_FAULT || visual > VISUAL_MAX
                    || sigil == null || !ID.matcher(sigil).matches()) {
                throw new IllegalArgumentException("invalid circle preview sigil");
            }
        }

        public SigilDot(int ring, int slot, int visual) {
            this(ring, slot, visual, "");
        }
    }

    /**
     * A page drawn inside one position of another.
     *
     * @param parent -1 for the page itself, or the index of an earlier nested page
     * @param position index into the parent's sigils
     */
    public record NestedPage(int parent, int position, int rings, int slots, List<SigilDot> sigils) {
        public NestedPage {
            sigils = sigils == null ? List.of() : List.copyOf(sigils);
            if (parent < -1 || parent >= MAX_NESTED || position < 0 || position >= MAX_SIGILS
                    || !validSize(rings, slots) || sigils.size() > MAX_SIGILS) {
                throw new IllegalArgumentException("invalid circle preview nested page");
            }
            for (SigilDot sigil : sigils) {
                if (sigil.ring() >= rings || sigil.slot() >= slots) {
                    throw new IllegalArgumentException("circle preview sigil outside its nested page");
                }
            }
        }
    }

    /** One empty position a stroke crosses, where mana escapes. */
    public record Gap(int ring, int slot) { }

    /** A drawing without load or nested pages. */
    public CirclePreviewPayload(long instanceId, boolean showcase,
            double centerX, double centerY, double centerZ,
            double rightX, double rightY, double rightZ,
            double upX, double upY, double upZ,
            List<Float> ringRadii, int slotsPerRing, List<SigilDot> sigils,
            int durationTicks, long seed) {
        this(instanceId, showcase, centerX, centerY, centerZ, rightX, rightY, rightZ, upX, upY, upZ,
                ringRadii, slotsPerRing, sigils, durationTicks, seed, 0.0f, List.of());
    }

    public CirclePreviewPayload {
        nested = nested == null ? List.of() : List.copyOf(nested);
        ringRadii = ringRadii == null ? List.of() : List.copyOf(ringRadii);
        sigils = sigils == null ? List.of() : List.copyOf(sigils);
        if (instanceId < 0
                || !finite(centerX, centerY, centerZ, rightX, rightY, rightZ, upX, upY, upZ)
                || ringRadii.isEmpty() || ringRadii.size() > MAX_RINGS
                || slotsPerRing < 1 || slotsPerRing > MAX_SLOTS_PER_RING
                || sigils.size() + nested.stream().mapToInt(page -> page.sigils().size()).sum() > MAX_SIGILS
                || nested.size() > MAX_NESTED
                || !(rimLoad >= 0.0f && rimLoad <= 1.0f)
                || durationTicks < 1 || durationTicks > MAX_DURATION_TICKS) {
            throw new IllegalArgumentException("invalid circle preview payload");
        }
        for (Float radius : ringRadii) {
            if (radius == null || !Float.isFinite(radius) || radius <= 0.0f || radius > 48.0f) {
                throw new IllegalArgumentException("invalid circle preview ring radius");
            }
        }
        for (int index = 0; index < nested.size(); index++) {
            NestedPage page = nested.get(index);
            if (!fits(sigils, nested.subList(0, index), page.parent(), page.position())) {
                throw new IllegalArgumentException("misplaced circle preview nested page");
            }
        }
    }

    /** The empty positions between the first and last sigil of each ring, as in {@code MagicCircle.breaks()}. */
    public static List<Gap> gaps(List<SigilDot> sigils) {
        List<Gap> gaps = new ArrayList<>();
        for (int index = 1; index < sigils.size(); index++) {
            SigilDot from = sigils.get(index - 1);
            SigilDot to = sigils.get(index);
            if (from.ring() != to.ring()) continue;
            for (int slot = from.slot() + 1; slot < to.slot() && gaps.size() < MAX_GAPS; slot++) {
                gaps.add(new Gap(from.ring(), slot));
            }
        }
        return List.copyOf(gaps);
    }

    /** The id as it may be sent, or empty when it may not. */
    public static String sendableId(String type) {
        return type != null && ID.matcher(type).matches() ? type : "";
    }

    /** Whether a page can follow the ones before it: its position exists, is still free and is not too deep. */
    private static boolean fits(List<SigilDot> own, List<NestedPage> before, int parent, int position) {
        if (parent < -1 || parent >= before.size() || position < 0
                || position >= (parent < 0 ? own : before.get(parent).sigils()).size()) return false;
        for (NestedPage other : before) {
            if (other.parent() == parent && other.position() == position) return false;
        }
        int depth = 1;
        for (int at = parent; at >= 0; at = before.get(at).parent()) depth++;
        return depth <= MAX_DEPTH;
    }

    private static boolean validSize(int rings, int slots) {
        return rings >= 1 && rings <= MAX_RINGS && slots >= 1 && slots <= MAX_SLOTS_PER_RING;
    }

    private static CirclePreviewPayload read(RegistryFriendlyByteBuf buffer) {
        long instanceId = buffer.readVarLong();
        int version = buffer.readUnsignedByte();
        // Versions 1 and 2 share one byte layout and their visual ordinals remain
        // valid. Version 3 adds sigil ids, the rim's load and nested pages.
        if (version < 1 || version > WIRE_VERSION) {
            throw new IllegalArgumentException("unsupported circle preview wire version");
        }
        boolean showcase = buffer.readBoolean();
        double centerX = buffer.readDouble(); double centerY = buffer.readDouble();
        double centerZ = buffer.readDouble();
        double rightX = buffer.readDouble(); double rightY = buffer.readDouble();
        double rightZ = buffer.readDouble();
        double upX = buffer.readDouble(); double upY = buffer.readDouble();
        double upZ = buffer.readDouble();
        int ringCount = Math.min(MAX_RINGS, buffer.readUnsignedByte());
        List<Float> ringRadii = new ArrayList<>(ringCount);
        for (int index = 0; index < ringCount; index++) {
            float radius = buffer.readFloat();
            ringRadii.add(Float.isFinite(radius) && radius > 0.0f && radius <= 48.0f ? radius : 1.0f);
        }
        int slotsPerRing = Math.clamp(buffer.readUnsignedByte(), 1, MAX_SLOTS_PER_RING);
        // Per page, the page itself first: where each sent sigil went, or -1 when it was left out.
        int[][] places = new int[MAX_NESTED + 1][MAX_SIGILS];
        List<SigilDot> sigils = readSigils(buffer, version, MAX_SIGILS, MAX_RINGS, MAX_SLOTS_PER_RING, places[0]);
        int durationTicks = Math.clamp(buffer.readShort() & 0xFFFF, 1, MAX_DURATION_TICKS);
        long seed = buffer.readLong();
        List<NestedPage> nested = new ArrayList<>();
        float rimLoad = 0.0f;
        if (version >= 3) {
            float sentLoad = buffer.readFloat();
            rimLoad = Float.isFinite(sentLoad) ? Math.clamp(sentLoad, 0.0f, 1.0f) : 0.0f;
            int[] pages = new int[MAX_NESTED];
            int room = MAX_SIGILS - sigils.size();
            int nestedCount = buffer.readVarInt();
            for (int index = 0; index < nestedCount; index++) {
                int sentParent = buffer.readVarInt() - 1;
                int sentPosition = buffer.readVarInt();
                int rings = buffer.readUnsignedByte();
                int slots = buffer.readUnsignedByte();
                boolean known = index < MAX_NESTED && sentParent >= -1 && sentParent < index
                        && sentPosition >= 0 && sentPosition < MAX_SIGILS;
                int parent = known && sentParent >= 0 ? pages[sentParent] : -1;
                // A page that was left out kept no sigils, so its children find no position either.
                int position = known ? places[sentParent + 1][sentPosition] : -1;
                boolean kept = validSize(rings, slots) && fits(sigils, nested, parent, position);
                List<SigilDot> inside = readSigils(buffer, version, kept ? room : 0, rings, slots,
                        index < MAX_NESTED ? places[index + 1] : new int[0]);
                if (index < MAX_NESTED) pages[index] = kept ? nested.size() : -1;
                if (kept) {
                    room -= inside.size();
                    nested.add(new NestedPage(parent, position, rings, slots, inside));
                }
            }
        }
        return new CirclePreviewPayload(instanceId, showcase, centerX, centerY, centerZ,
                rightX, rightY, rightZ, upX, upY, upZ, ringRadii, slotsPerRing, sigils,
                durationTicks, seed, rimLoad, nested);
    }

    /** Every entry is read, so one too many cannot shift the rest. Only valid ones with room are kept. */
    private static List<SigilDot> readSigils(RegistryFriendlyByteBuf buffer, int version, int room,
            int rings, int slots, int[] places) {
        Arrays.fill(places, -1);
        int count = version >= 3 ? buffer.readVarInt() : buffer.readUnsignedByte();
        List<SigilDot> sigils = new ArrayList<>(Math.clamp(count, 0, room));
        for (int index = 0; index < count; index++) {
            int ring = buffer.readUnsignedByte();
            int slot = buffer.readUnsignedByte();
            int visual = buffer.readByte();
            String id = version >= 3 ? readId(buffer) : "";
            if (index < places.length && sigils.size() < room && ring < rings && slot < slots
                    && visual >= VISUAL_FAULT && visual <= VISUAL_MAX) {
                places[index] = sigils.size();
                sigils.add(new SigilDot(ring, slot, visual, id));
            }
        }
        return sigils;
    }

    /** Unlike {@code readUtf}, an id that is too long is skipped instead of failing the whole drawing. */
    private static String readId(RegistryFriendlyByteBuf buffer) {
        int length = buffer.readVarInt();
        if (length >= 0 && length <= MAX_ID_LENGTH) {
            return sendableId(buffer.readCharSequence(length, StandardCharsets.US_ASCII).toString());
        }
        buffer.skipBytes(length);
        return "";
    }

    private static void writeSigils(RegistryFriendlyByteBuf buffer, List<SigilDot> sigils) {
        buffer.writeVarInt(sigils.size());
        for (SigilDot sigil : sigils) {
            buffer.writeByte(sigil.ring());
            buffer.writeByte(sigil.slot());
            buffer.writeByte(sigil.visual());
            buffer.writeUtf(sigil.sigil(), MAX_ID_LENGTH);
        }
    }

    private void write(RegistryFriendlyByteBuf buffer) {
        buffer.writeVarLong(instanceId);
        buffer.writeByte(WIRE_VERSION);
        buffer.writeBoolean(showcase);
        buffer.writeDouble(centerX); buffer.writeDouble(centerY); buffer.writeDouble(centerZ);
        buffer.writeDouble(rightX); buffer.writeDouble(rightY); buffer.writeDouble(rightZ);
        buffer.writeDouble(upX); buffer.writeDouble(upY); buffer.writeDouble(upZ);
        buffer.writeByte(ringRadii.size());
        for (Float radius : ringRadii) buffer.writeFloat(radius);
        buffer.writeByte(slotsPerRing);
        writeSigils(buffer, sigils);
        buffer.writeShort(durationTicks);
        buffer.writeLong(seed);
        buffer.writeFloat(rimLoad);
        buffer.writeVarInt(nested.size());
        for (NestedPage page : nested) {
            buffer.writeVarInt(page.parent() + 1);
            buffer.writeVarInt(page.position());
            buffer.writeByte(page.rings());
            buffer.writeByte(page.slots());
            writeSigils(buffer, page.sigils());
        }
    }

    private static boolean finite(double... values) {
        for (double value : values) if (!Double.isFinite(value)) return false;
        return true;
    }

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
