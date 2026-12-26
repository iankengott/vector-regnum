package vectorregnum.neoforge.editor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The mark each sigil leaves on a page, as pen strokes in a box of 16 by 16. Kept apart from drawing so
 * that items and blocks can carry the same marks. A sigil and its semantic twin share one mark.
 *
 * <p>{@code M x,y} lifts the pen, {@code L x,y} draws, {@code C x,y,r} is a circle, {@code D x,y} a dot
 * and {@code A x,y,r,from,to} an arc in degrees, clockwise from the right.
 */
public final class InkGlyphs {
    public static final int BOX = 16;

    public record Point(double x, double y) {}
    /** One stroke of the pen. A single point is a dot. */
    public record Stroke(List<Point> points) {
        public Stroke { points = List.copyOf(points); }
    }

    private static final Map<String, String> MARKS = new HashMap<>();
    private static final Map<String, List<Stroke>> DRAWN = new HashMap<>();
    /** Something that was put on the stack lies in a tray. */
    private static final String TRAY = " M2,11.5 L2,14 L14,14 L14,11.5";
    /** An operation that needs what lies there takes it between two rails. */
    private static final String RAILS = " M2,2 L2,14 M14,2 L14,14";

    static {
        String self = "C8,4.5,2 M8,6.5 L8,11 M4.5,8.5 L11.5,8.5 M8,11 L5.5,14.5 M8,11 L10.5,14.5";
        String eye = "A8,12,7,215,325 A8,4,7,35,145 C8,8,1.7";
        String target = "C8,8,5 M8,1 L8,5 M8,11 L8,15 M1,8 L5,8 M11,8 L15,8";
        String flame = "M8,1.5 L11.5,6 L12,10 L10,13.5 L6,13.5 L4,10 L5,7 L7,8 L8,1.5";
        String flake = "M8,1.5 L8,14.5 M2.4,4.7 L13.6,11.3 M2.4,11.3 L13.6,4.7 M6.3,3 L8,4.7 L9.7,3 M6.3,13 L8,11.3 L9.7,13";
        String arrow = "M2,8 L14,8 M10,4 L14,8 L10,12";
        String wave = "M1.5,8 L3.5,5 L5.5,8 L7.5,11 L9.5,8 L11.5,5 L14.5,8";
        String bang = "M8,8 L8,1.5 M8,8 L13,3.5 M8,8 L14.5,8 M8,8 L12.5,13 M8,8 L8,14.5 M8,8 L3.5,13 M8,8 L1.5,8 M8,8 L3.5,3.5";
        String hourglass = "M4,2 L12,2 L4,14 L12,14 L4,2";
        String lamp = "C8,6.5,3.5 M6.5,10.5 L9.5,10.5 M6.5,12.5 L9.5,12.5 M8,1 L8,2 M2.5,6.5 L3.5,6.5 M12.5,6.5 L13.5,6.5";

        mark("ORIGIN_SELF", self);
        mark("ORIGIN_TARGET", target + " D8,8");
        mark("VECTOR_FORWARD LOOK_VECTOR", "M3,13 L13,3 M8,3 L13,3 L13,8 D3,13");

        mark("ELEMENT_ARCANE", "M8,1.5 L13.6,11.2 L2.4,11.2 L8,1.5 M8,14.5 L2.4,4.8 L13.6,4.8 L8,14.5");
        mark("ELEMENT_FIRE", flame);
        mark("ELEMENT_ICE", flake);
        mark("ELEMENT_VOID", "C8,8,6 C8,8,2.2 C8,8,1");
        mark("ELEMENT_WATER", "M8,1.5 L12,8.5 M8,1.5 L4,8.5 A8,10,4.2,-20,200");
        mark("ELEMENT_AIR", "M2,6 L10,6 A10,4,2,-120,90 M2,9 L12.5,9 A12.5,11,2,-90,120 M2,12 L8,12");
        mark("ELEMENT_EARTH", "M1.5,13 L6,4 L9,9 L11,6 L14.5,13 L1.5,13");
        mark("ELEMENT_LIGHTNING", "M10,1.5 L5,8.5 L10.5,8.5 L6,14.5");
        mark("ELEMENT_TIME", "C8,8,6 M8,4 L8,8 L11,10");
        mark("ELEMENT_SPACE", "M3,3 L10,3 L10,10 L3,10 L3,3 M6,6 L13,6 L13,13 L6,13 L6,6 M3,3 L6,6 M10,3 L13,6 M10,10 L13,13 M3,10 L6,13");
        mark("ELEMENT_LIGHT", "C8,8,3 M8,1.5 L8,3.5 M8,12.5 L8,14.5 M1.5,8 L3.5,8 M12.5,8 L14.5,8 M3.4,3.4 L4.8,4.8 M11.2,11.2 L12.6,12.6 M12.6,3.4 L11.2,4.8 M4.8,11.2 L3.4,12.6");
        mark("ELEMENT_DARK", "A8,8,6,60,300 A11.5,8,5.2,105,255");
        mark("ELEMENT_NATURE", "M3,13 L12.5,3.5 M12.5,3.5 L5,4.5 L3.5,9 L5,11 M12.5,3.5 L11.5,10.5 L7,12.5 L5,11 M8.5,7.5 L8.5,5 M7,9 L10,9");
        mark("ELEMENT_SOUND", "M2,6 L4.5,6 L8,3 L8,13 L4.5,10 L2,10 L2,6 A8,8,3.5,-45,45 A8,8,6,-45,45");

        mark("SHAPE_PROJECTILE", "C4.5,8,2.5 M8,8 L14,8 M11.5,5.5 L14,8 L11.5,10.5 M8,5 L10,5 M8,11 L10,11");
        mark("SHAPE_AURA", "D8,8 C8,8,3 A8,8,6,20,70 A8,8,6,110,160 A8,8,6,200,250 A8,8,6,290,340");
        mark("SHAPE_BARRIER", "A8,8,6,200,340 M2.4,6 L2.4,13 M13.6,6 L13.6,13 M5,13 L5,4.8 M8,13 L8,2 M11,13 L11,4.8");
        mark("EXPAND SET_RADIUS", "C8,8,2 M8,5 L8,1.5 M6.5,3 L8,1.5 L9.5,3 M8,11 L8,14.5 M6.5,13 L8,14.5 L9.5,13 M5,8 L1.5,8 M3,6.5 L1.5,8 L3,9.5 M11,8 L14.5,8 M13,6.5 L14.5,8 L13,9.5");
        mark("AMPLIFY SET_MAGNITUDE", "M3,13.5 L3,10 M6.3,13.5 L6.3,7.5 M9.6,13.5 L9.6,5 M13,13.5 L13,2");
        mark("SET_DURATION DURATION", hourglass + " M13.5,5 L13.5,11");
        mark("SET_TARGET_LIMIT", "C8,8,5.5 D5.5,8 D8,8 D10.5,8");

        mark("PUSH_SELF", "C8,3.5,1.7 M8,5.2 L8,10 M5.5,7 L10.5,7" + TRAY);
        mark("PUSH_ORIGIN", "C8,6,3 D8,6" + TRAY);
        mark("PUSH_LOOK", "M5,9 L11,3 M7.5,3 L11,3 L11,6.5" + TRAY);
        mark("PUSH_NUMBER", "M6,10 L7,3 M9,10 L10,3 M5,5 L11.5,5 M4.5,8 L11,8" + TRAY);
        mark("PUSH_TEXT", "M4.5,3 L11.5,3 M8,3 L8,10" + TRAY);
        mark("PUSH_BOOLEAN", "C5.5,6,2 C11,6,2 D11,6" + TRAY);
        mark("PUSH_VECTOR", "M8,10 L8,2.5 M8,10 L13,7 M8,10 L3.5,6.5 M7,3.7 L8,2.5 L9,3.7" + TRAY);
        mark("PUSH_POINT", "M8,3 L8,9 M5,6 L11,6 D8,6" + TRAY);
        mark("PUSH_ENTITY", "C6,5,1.3 C10,5,1.3 M8,7 L6,10 L10,10 L8,7" + TRAY);
        mark("PUSH_POINT_LIST", "D4.5,7 M4.5,7 L7,3.5 D7,3.5 M7,3.5 L9.5,8 D9.5,8 M9.5,8 L12,4 D12,4" + TRAY);
        mark("POP", "M8,9 L8,1.5 M5.5,4 L8,1.5 L10.5,4" + TRAY);
        mark("DUP", "C6,6,2.3 C10,6,2.3" + TRAY);

        mark("ADD", "M8,4 L8,12 M4,8 L12,8" + RAILS);
        mark("SUBTRACT", "M4,8 L12,8" + RAILS);
        mark("MULTIPLY", "M5,5 L11,11 M11,5 L5,11" + RAILS);
        mark("DIVIDE", "M4,8 L12,8 D8,5 D8,11" + RAILS);
        mark("EQUALS", "M4.5,6.5 L11.5,6.5 M4.5,9.5 L11.5,9.5" + RAILS);
        mark("LESS_THAN", "M11,4 L5,8 L11,12" + RAILS);
        mark("GREATER_THAN", "M5,4 L11,8 L5,12" + RAILS);
        mark("NOT", "M4,7 L12,7 L12,10" + RAILS);
        mark("AND", "M4.5,12 L8,4 L11.5,12" + RAILS);
        mark("OR", "M4.5,4 L8,12 L11.5,4" + RAILS);

        mark("JUMP", "M2,12 L2,9 A7,9,5,180,360 L12,12 M9.5,9.5 L12,12.5 L14.5,9.5");
        mark("JUMP_IF_FALSE", "M8,2 L12,6 L8,10 L4,6 L8,2 M8,10 L8,14.5 M12,6 L14.5,6 L14.5,12 M12.5,10 L14.5,12 L15.5,10");
        mark("DELAY WAIT_TICKS", hourglass);
        mark("LOOP", "A6,8,4.5,40,320 M9.5,2.5 L9.5,5.5 L6.5,5.5 M13.5,3 L13.5,13");
        mark("STORE_VARIABLE", "M3,8 L3,14 L13,14 L13,8 M8,1.5 L8,10.5 M5.5,8 L8,10.5 L10.5,8");
        mark("LOAD_VARIABLE", "M3,8 L3,14 L13,14 L13,8 M8,10.5 L8,1.5 M5.5,4 L8,1.5 L10.5,4");
        mark("ITERATOR_BEGIN", "A8,8,5.5,-60,230 D5,3.2 M8,5 L8,11 M5,8 L11,8");
        mark("ITERATOR_NEXT REPEAT_BOUNDED", "A8,8,5.5,-60,230 M11,1 L10.8,3.2 L13.2,4 M6.5,5.5 L10,8 L6.5,10.5");

        mark("SELECT_RADIUS SELECT_NEARBY_ENTITIES", "C8,8,6 D8,8 D5,6 D10.5,5.5 D10,11 D5.5,11");
        mark("SELECT_HOSTILE FILTER_HOSTILE", "M3,3 L6,6 M13,3 L10,6 M4,8 L12,8 M4,8 L5.5,13 L7,9.5 L8,13 L9,9.5 L10.5,13 L12,8");
        mark("FILTER_LIVING", "M8,13.5 L2.5,8 L2.5,5 L5,3 L8,5.5 L11,3 L13.5,5 L13.5,8 L8,13.5");
        mark("FILTER_ORE", "M4,3 L12,3 L15,7 L8,14 L1,7 L4,3 M1,7 L15,7 M5.5,7 L8,14 L10.5,7");
        mark("RAYCAST_ENTITIES RAYCAST_ENTITY", eye + " D8,8 M8,12 L8,15");
        mark("RAYCAST_BLOCK", "M1.5,8 L8,8 M9,4 L14.5,4 L14.5,12 L9,12 L9,4 M6,6 L8,8 L6,10");
        mark("COLLISION", "M2.5,2.5 L9.5,2.5 L9.5,9.5 L2.5,9.5 L2.5,2.5 M6.5,6.5 L13.5,6.5 L13.5,13.5 L6.5,13.5 L6.5,6.5");
        mark("WATCH_VARIABLE", "A8,9,7,215,325 A8,1,7,35,145 D8,5 M4,10 L4,14 L12,14 L12,10");
        mark("SIGNAL", "D8,12 A8,12,3.5,-145,-35 A8,12,6.5,-145,-35 A8,12,9.5,-140,-40");
        mark("OUTPUT", "M2,2.5 L14,2.5 L14,10.5 L7,10.5 L4,14 L4,10.5 L2,10.5 L2,2.5 M5,5.5 L11,5.5 M5,7.8 L9,7.8");
        mark("FORK", "M8,14.5 L8,9 L3,3 M8,9 L13,3 M3,6 L3,3 L6,3 M10,3 L13,3 L13,6");
        mark("JOIN", "M8,14.5 L8,8 L3,2 M8,8 L13,2 M5.7,12 L8,14.5 L10.3,12");
        mark("CANCEL_BRANCH", "M8,14.5 L8,9 L3,3 M8,9 L10,6.6 M10,2 L14,6 M14,2 L10,6");
        mark("BRANCH_END", "M8,2 L8,11 M3.5,11 L12.5,11 M5.5,13.5 L10.5,13.5");

        mark("IMPULSE APPLY_IMPULSE", "M8,1.5 L14,12.5 L2,12.5 L8,1.5 M8,5 L8,10 M6,8 L8,10 L10,8");
        mark("ACCELERATION", "M2,4 L6,8 L2,12 M6,4 L10,8 L6,12 M10,4 L14,8 L10,12");
        mark("DAMPING", "M2,4 L14,4 M2,8 L10,8 M2,12 L6,12");
        mark("FOLLOW_PATH", "D3,13 M3,13 L3,8 L8,8 L8,3 L13,3 M10.5,1 L13,3 L10.5,5");
        mark("MOVE_TOWARD", "C12,8,2.5 D12,8 M1.5,8 L8,8 M5.5,5.5 L8,8 L5.5,10.5");
        mark("KEEP_DISTANCE", "D2.5,8 D13.5,8 M5,8 L11,8 M6.5,6 L5,8 L6.5,10 M9.5,6 L11,8 L9.5,10");

        // The energy laws. Heat is a flame or a level, a block is a square, a field is a ring.
        String block = "M4,8 L12,8 L12,15 L4,15 L4,8";
        mark("HEAT", flame + " M8,9.5 L8,12");
        mark("CONDUCT", "M1.5,5 L6,5 L6,11 L1.5,11 L1.5,5 M10,5 L14.5,5 L14.5,11 L10,11 L10,5 M6,8 L10,8");
        mark("PUMP", "M1.5,5 L6,5 L6,11 L1.5,11 L1.5,5 M10,5 L14.5,5 L14.5,11 L10,11 L10,5 M6,2.5 L10,2.5 M8.5,1 L10,2.5 L8.5,4 M10,13.5 L6,13.5");
        mark("LINK", "M1.5,8 L5,8 M11,8 L14.5,8 M5,5.5 L8.5,5.5 L8.5,10.5 L5,10.5 L5,5.5 M7.5,4 L11,4 L11,12 L7.5,12");
        mark("TURN", "M3,14 L3,5 L13,5 M10,2 L13,5 L10,8");
        mark("SPAN", "M2,5 L2,11 M14,5 L14,11 M2,8 L14,8 D5,8 D8,8 D11,8");
        mark("ABOVE", "M2,11 L14,11 M8,8.5 L8,2 M5,5 L8,2 L11,5");
        mark("BELOW", "M2,5 L14,5 M8,7.5 L8,14 M5,11 L8,14 L11,11");
        mark("INSULATE", "M5,5 L11,5 L11,11 L5,11 L5,5 M2,2 L14,2 L14,14 L2,14 L2,2");
        mark("RADIATE", block + " M8,6 L8,1.5 M5,6 L3,2.5 M11,6 L13,2.5");
        mark("COLLIMATE", block + " M8,7 L8,1.5 M6,7 L6,1.5 M10,7 L10,1.5");
        mark("LIFT", "M3,13 L13,13 M4,10 L8,6 L12,10 M4,6 L8,2 L12,6");
        mark("BODY", "C8,8,3.5 M8,1.5 L8,4.5");
        mark("AXIS", "M8,1.5 L8,14.5 M5.5,4 L8,1.5 L10.5,4 A8,9,5,20,160");
        mark("ANCHOR", "C8,3.5,1.8 M8,5.3 L8,14 M5,7.5 L11,7.5 A8,8.5,5.5,10,170");
        mark("FORCE", "M1.5,8 L9,8 M6,5 L9,8 L6,11 M11,3 L11,13 M14,3 L14,13");
        mark("DRAG", "C11,8,3 M1.5,5.5 L6,5.5 M3.5,8 L6,8 M1.5,10.5 L6,10.5");
        mark("SPIN", "D8,8 A8,8,5.5,-80,200 M10,.8 L8.9,2.6 L10.8,3.8");
        mark("CAPTURE", "A8,8,6,-40,220 M5,5.5 L8,8.5 L11,5.5 M8,8.5 L8,1.5");
        mark("DRIVE", "C8,8,5.5 C8,8,1.5 M8,2.5 L8,6.5 M12.8,10.8 L9.3,8.8 M3.2,10.8 L6.7,8.8");
        mark("THRUST", arrow + " M2,5 L2,11");
        mark("GRAVITY", "C8,12,2.5 M8,1.5 L8,8 M5.5,5.5 L8,8 L10.5,5.5 M3,3 L3,7 M13,3 L13,7");
        mark("BEAM", "C3.5,8,2 M5.5,8 L14.5,8 M7,5.5 L10,4.5 M7,10.5 L10,11.5");
        mark("FIELD_RADIUS", "C8,8,6 D8,8 M8,8 L12.2,3.8");
        mark("FIELD_PROFILE", "M1.5,13 L14.5,13 M2.5,12 L5,10.5 L6.5,5 L8,3 L9.5,5 L11,10.5 L13.5,12");
        mark("CHANNEL_WIDTH", "M1.5,4 L14.5,4 M1.5,12 L14.5,12 M8,5.5 L8,10.5 M6.5,7 L8,5.5 L9.5,7 M6.5,9 L8,10.5 L9.5,9");
        mark("PULSE", "M1.5,11 L5,11 L5,4 L10,4 L10,11 L14.5,11");
        mark("COUNTERFIELD", "C8,8,3 A8,8,6,120,240 A8,8,6,-60,60 M8,1 L8,3.5 M8,12.5 L8,15");
        mark("EXPOSED_LINK", "M2,6 L2,10 M14,6 L14,10 M2,8 L6,8 M10,8 L14,8 M7,5 L7,2 M9,11 L9,14 M8,5 L8,3");
        mark("MANA_COUPLING", wave + " M4,12.5 L12,12.5 M4,2.5 L12,2.5");
        mark("PRESS", "M2,10 L14,10 L14,14 L2,14 L2,10 M8,1.5 L8,9 M5.5,6.5 L8,9 L10.5,6.5 M6,10 L7.5,12 L7,14");
        mark("JET", "M8,14 L8,2 M5.5,4.5 L8,2 L10.5,4.5 M4,14 L5.5,8 M12,14 L10.5,8 M2,14.5 L14,14.5");
        mark("CURRENT", "M10,1.5 L5,8.5 L10.5,8.5 L6,14.5 M3,14.5 L13,14.5");
        mark("DYNAMO", "C8,8,5.5 M9,4.5 L6.5,8.2 L9.5,8.2 L7,11.5");
        mark("TEMPO", "C8,8,6 M8,8 L8,3.5 M8,8 L11.5,9.5");
        mark("LAST", "M2,3 L2,13 M14,3 L14,13 M2,8 L14,8 M5,6.5 L5,9.5 M8,6.5 L8,9.5 M11,6.5 L11,9.5");
        mark("CONTOUR RENDER", "A8,8,5.5,0,80 A8,8,5.5,90,170 A8,8,5.5,180,260 A8,8,5.5,270,350 M8,6.5 L8,9.5 M6.5,8 L9.5,8");
        mark("CREATE_FORM", "M8,1.5 L14,5 L14,11.5 L8,15 L2,11.5 L2,5 L8,1.5 M2,5 L8,8.5 L14,5 M8,8.5 L8,15");

        mark("APPLY_DAMAGE", "M13.5,1.5 L5,10 M3,8 L8,13 M5.2,10.8 L2,14 M13.5,1.5 L13.5,4.5 L7,11");
        mark("APPLY_SLOW", "A8,10,5,180,360 M1.5,12 L14.5,12 M8,10 L8,7 D4,14 D12,14");
        mark("APPLY_FEATHERFALL", "M3,14 L6,10 M6,10 L4.5,6 L12.5,1.5 L13,5.5 L10,9.5 L6,10 L12,3 M8,7.7 L7.5,5");
        mark("APPLY_EXPLOSION", bang + " C8,8,2.5");
        mark("PLACE_LIGHT", lamp);
        mark("BREAK_BLOCKS", "M2.5,2.5 L13.5,2.5 L13.5,13.5 L2.5,13.5 L2.5,2.5 M8,2.5 L6,6 L9.5,8.5 L7,13.5 M9.5,8.5 L13.5,7");
        mark("TRANSMUTE_BLOCK", "M1.5,3 L6.5,3 L6.5,8 L1.5,8 L1.5,3 M9.5,8 L14.5,8 L14.5,13 L9.5,13 L9.5,8 M8.5,4 L12,4 L12,6.5 M7.5,12 L4,12 L4,9.5");
        mark("EMIT_PARTICLES", "D8,8 D3,5 D12.5,3.5 D5.5,12.5 D12,11 D8.5,3 M8,6 L8,5.5 M10,8 L10.8,8 M6,8 L5.2,8");
        mark("EMIT_REDSTONE", "D8,8 C8,8,2.5 M8,1.5 L8,5.5 M8,10.5 L8,14.5 M1.5,8 L5.5,8 M10.5,8 L14.5,8");
        mark("TELEPORT_CASTER", "A4.5,8,3,0,360 A11.5,8,3,0,360 M4.5,2 L11.5,2 M9.5,.5 L11.5,2 L9.5,3.5 D4.5,8");
        mark("AT_PLACE", "M8,14.5 L3.8,7.6 M8,14.5 L12.2,7.6 A8,5.6,4.6,155,385 C8,5.6,1.7 M2,14.5 L5,14.5 M11,14.5 L14,14.5");
        mark("FORCE_ATTENTION", eye + " M2,2 L4,4 M14,2 L12,4 M2,14 L4,12 M14,14 L12,12");
        mark("CIRCLE", "C8,8,6.5 C8,8,3.5 D8,1.5 D13.6,11.2 D2.4,11.2 D8,8");
        mark("EXECUTE", "M8,1 L9.9,6 L15,6.2 L11,9.4 L12.5,14.5 L8,11.5 L3.5,14.5 L5,9.4 L1,6.2 L6.1,6 L8,1");

        // Marks on the ribbons and tabs of the book.
        mark("ui:undo", "M5,2 L2,5 L5,8 M2,5 L10,5 A10,9,4,-90,90 L5,13");
        mark("ui:blank", "M3.5,1.5 L10,1.5 L13,4.5 L13,14.5 L3.5,14.5 L3.5,1.5 M10,1.5 L10,4.5 L13,4.5");
        mark("ui:copy", "M2,4.5 L9,4.5 L9,14.5 L2,14.5 L2,4.5 M5.5,4.5 L5.5,1.5 L14,1.5 L14,11.5 L9,11.5");
        mark("ui:anchor", MARKS.get("ANCHOR"));
        mark("ui:unanchor", MARKS.get("ANCHOR") + " M2,2 L14,14");
        mark("ui:preview", eye);
        mark("ui:scroll", "M4,2 L13,2 L13,12 M4,2 L4,14 L11,14 A11,12,2,0,90 M6.5,5 L10.5,5 M6.5,8 L10.5,8");
        mark("ui:book", "M8,4 L8,14 M8,4 L5,2.5 L1.5,3 L1.5,13 L5,12.5 L8,14 M8,4 L11,2.5 L14.5,3 L14.5,13 L11,12.5 L8,14");
        mark("ui:tablet", "M2,14.5 L2,5 A8,7.5,6.5,200,340 L14,14.5 L2,14.5 C8,9,2.8");
        mark("ui:done", "M2.5,8.5 L6.5,12.5 L13.5,3.5");
        mark("ui:all", "D3.5,3.5 D8,3.5 D12.5,3.5 D3.5,8 D8,8 D12.5,8 D3.5,12.5 D8,12.5 D12.5,12.5");
        mark("ui:fewer", "M4,8 L12,8");
        mark("ui:more", "M4,8 L12,8 M8,4 L8,12");
    }

    private InkGlyphs() {}

    private static void mark(String names, String path) {
        for (String name : names.split(" ")) if (MARKS.put(name, path) != null) throw new IllegalStateException("Two marks for " + name);
    }

    /** Name shared by a sigil and its semantic twin. */
    static String key(String id) {
        return id.startsWith("VM_SEM_") ? id.substring(7) : id.startsWith("VM_") ? id.substring(3) : id;
    }

    /** Every mark a page can hold, under one of its names. */
    public static List<String> onPages() {
        var seen = new java.util.HashSet<String>();
        return MARKS.keySet().stream().filter(name -> !name.startsWith("ui:")).sorted().filter(name -> seen.add(MARKS.get(name))).toList();
    }

    /** Whether two sigils leave the same mark. */
    public static String path(String id) { return MARKS.get(key(id)); }

    public static boolean known(String id) { return MARKS.containsKey(key(id)); }

    /** An unknown sigil from a newer or foreign design gets an empty box. */
    public static List<Stroke> of(String id) {
        return DRAWN.computeIfAbsent(key(id), k -> parse(MARKS.getOrDefault(k, "M3,3 L13,3 L13,13 L3,13 L3,3 M3,3 L13,13")));
    }

    private static List<Stroke> parse(String path) {
        var strokes = new ArrayList<Stroke>();
        var pen = new ArrayList<Point>();
        for (String step : path.trim().split("\\s+")) {
            String[] text = step.substring(1).split(",");
            double[] v = new double[text.length];
            for (int i = 0; i < v.length; i++) v[i] = Double.parseDouble(text[i]);
            switch (step.charAt(0)) {
                case 'M' -> { lift(strokes, pen); pen.add(new Point(v[0], v[1])); }
                case 'L' -> pen.add(new Point(v[0], v[1]));
                case 'D' -> { lift(strokes, pen); strokes.add(new Stroke(List.of(new Point(v[0], v[1])))); }
                case 'C' -> { lift(strokes, pen); arc(pen, v[0], v[1], v[2], 0, 360); lift(strokes, pen); }
                // An arc carries on from where the pen is, so a hook is one stroke.
                case 'A' -> {
                    if (pen.size() == 1 || pen.size() > 1 && far(pen.getLast(), v)) lift(strokes, pen);
                    arc(pen, v[0], v[1], v[2], v[3], v[4]);
                }
                default -> throw new IllegalArgumentException("Unknown pen step " + step);
            }
        }
        lift(strokes, pen);
        return List.copyOf(strokes);
    }

    private static boolean far(Point pen, double[] arc) {
        double angle = Math.toRadians(arc[3]);
        return Math.hypot(arc[0] + arc[2] * Math.cos(angle) - pen.x, arc[1] + arc[2] * Math.sin(angle) - pen.y) > 1.5;
    }

    private static void arc(List<Point> pen, double x, double y, double r, double from, double to) {
        int steps = Math.max(3, (int) Math.ceil(Math.abs(to - from) / 24));
        for (int i = 0; i <= steps; i++) {
            double angle = Math.toRadians(from + (to - from) * i / steps);
            pen.add(new Point(x + r * Math.cos(angle), y + r * Math.sin(angle)));
        }
    }

    private static void lift(List<Stroke> strokes, List<Point> pen) {
        if (pen.size() > 1) strokes.add(new Stroke(pen));
        pen.clear();
    }
}
