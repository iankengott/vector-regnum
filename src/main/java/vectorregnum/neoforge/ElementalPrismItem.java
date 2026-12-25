package vectorregnum.neoforge;

import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import vectorregnum.core.Element;
import vectorregnum.core.circle.CircleAuthoringCompiler;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.NestedCircle;
import vectorregnum.core.circle.Vm2CircleCompiler;
import vectorregnum.core.physics.Energy;
import vectorregnum.core.semantic.SemanticInstruction;
import vectorregnum.core.semantic.SemanticOpcode;
import vectorregnum.core.vm2.Instruction;
import vectorregnum.core.vm2.Vector3;

/** A private, qualitative analysis of a held or personally authored spell design, not a cast. */
public final class ElementalPrismItem extends Item {
    private static final String MESSAGE = "message.vector_regnum.elemental_prism.";
    private static final int MAX_SIGILS = 64;
    private static final int READ_INTERVAL = 12;
    private static final Map<ServerPlayer, Long> LAST_READ = new WeakHashMap<>();

    public record Reading(boolean media, List<Element> elements) {
        public Reading { elements = List.copyOf(elements); }
    }

    public ElementalPrismItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (hand != InteractionHand.MAIN_HAND || player.isSpectator() || !player.isAlive()) {
            return InteractionResultHolder.pass(stack);
        }
        if (player instanceof ServerPlayer server && ready(server)) {
            long tick = server.serverLevel().getServer().overworld().getGameTime();
            Long previous = LAST_READ.get(server);
            if (previous == null || tick - previous >= READ_INTERVAL) {
                LAST_READ.put(server, tick);
                var reading = read(server);
                Component message = reading.<Component>map(value -> Component.translatable(
                        MESSAGE + (value.media() ? "media" : "draft"), names(value.elements())))
                        .orElseGet(() -> Component.translatable(MESSAGE + "no_sample"));
                server.sendSystemMessage(message, true);
            }
        }
        // Consume even a refused or throttled inspection so the offhand spell
        // can never become the fallback action for the same click.
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }

    public static Optional<Reading> read(ServerPlayer player) {
        if (!ready(player) || !player.getMainHandItem().is(VectorRegnumContent.ELEMENTAL_PRISM.get())) {
            return Optional.empty();
        }
        var offhand = player.getOffhandItem();
        boolean fromMedia = !offhand.isEmpty();
        Optional<MagicCircle> circle = fromMedia ? CircleAuthoringService.readPortableDesign(offhand)
                : Optional.of(CircleAuthoringService.session(player).current());
        return circle.flatMap(ElementalPrismItem::elements).map(values -> new Reading(fromMedia, values));
    }

    private static boolean ready(ServerPlayer player) {
        var server = player.serverLevel().getServer();
        return server.isSameThread() && player.isAlive() && !player.isRemoved() && !player.isSpectator()
                && server.getPlayerList().getPlayer(player.getUUID()) == player;
    }

    private static Optional<List<Element>> elements(MagicCircle circle) {
        var ordered = circle.executionOrder();
        if (ordered.isEmpty() || NestedCircle.strokes(circle) > MAX_SIGILS || oversized(circle)) return Optional.empty();

        var elements = EnumSet.noneOf(Element.class);
        if (Vm2CircleCompiler.isVm2Circle(circle)) {
            var context = new Vm2CircleCompiler.Context("prism_sample", new Vector3(0, 0, 0), new Vector3(0, 0, 1));
            var program = Vm2CircleCompiler.compile(circle, context).compiledProgram();
            if (program.isEmpty()) return Optional.empty();
            for (Instruction instruction : program.orElseThrow().instructions()) {
                SemanticInstruction step = instruction.semantic();
                if (step != null) collect(elements, step);
            }
        } else {
            if (CircleAuthoringCompiler.compile(circle).hasErrors()) return Optional.empty();
            for (var sigil : ordered) marker(elements, sigil.type());
        }
        if (elements.isEmpty()) elements.add(Element.ARCANE);
        return Optional.of(List.copyOf(elements));
    }

    private static boolean oversized(MagicCircle circle) {
        return circle.sigils().stream().flatMap(sigil -> sigil.parameters().stream()).anyMatch(parameter -> switch (parameter) {
            case CircleValue.NumberValue number -> number.value().precision() > 128
                    || Math.abs((long) number.value().scale()) > 512;
            case CircleValue.TextValue text -> text.value().length() > 256;
            case CircleValue.BooleanValue ignored -> false;
            case CircleValue.DesignValue design -> oversized(design.circle());
        });
    }

    private static void collect(EnumSet<Element> elements, SemanticInstruction step) {
        marker(elements, step.opcode().name());
        if (step.opcode() == SemanticOpcode.PLACE_LIGHT) elements.add(Element.LIGHT);
        if (step.opcode() == SemanticOpcode.CREATE_FORM) {
            elements.add(switch (step.creationSpec().material()) {
                case STONE -> Element.EARTH;
                case ICE -> Element.ICE;
                case WATER -> Element.WATER;
                case FIRE -> Element.FIRE;
                case LIGHT -> Element.LIGHT;
                case ARCANE_FORCE -> Element.ARCANE;
            });
        } else if (step.opcode() == SemanticOpcode.ENERGY) {
            switch (Energy.Step.read(step).op()) {
                case HEAT -> elements.add(Element.FIRE);
                case PUMP -> elements.add(Element.ICE);
                case BEAM, RADIATE -> elements.add(Element.LIGHT);
                case CURRENT, DYNAMO -> elements.add(Element.LIGHTNING);
                default -> { }
            }
        }
    }

    private static void marker(EnumSet<Element> elements, String id) {
        if (id.startsWith("ELEMENT_")) Element.fromId(id.substring("ELEMENT_".length())).ifPresent(elements::add);
    }

    private static Component names(List<Element> elements) {
        MutableComponent result = Component.empty();
        for (int i = 0; i < elements.size(); i++) {
            if (i > 0) result.append(", ");
            result.append(Component.translatable("element.vector_regnum." + elements.get(i).id()));
        }
        return result;
    }
}
