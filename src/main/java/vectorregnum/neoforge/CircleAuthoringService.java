package vectorregnum.neoforge;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import vectorregnum.neoforge.automation.RelayOperator;
import vectorregnum.core.CastResult;
import vectorregnum.core.Element;
import vectorregnum.core.casting.CastCost;
import vectorregnum.core.casting.CastQuote;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.casting.ResourceEscrow;
import vectorregnum.core.casting.RimCapacity;
import vectorregnum.core.casting.SpatialCost;
import vectorregnum.core.semantic.SemanticCostModel;
import vectorregnum.core.circle.CircleAuthoringCompiler;
import vectorregnum.core.circle.CircleCompilation;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CircleDiagnostic;
import vectorregnum.core.circle.CircleEditorSession;
import vectorregnum.core.circle.CirclePersistence;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.NestedCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.core.circle.SpellArtifact;
import vectorregnum.core.circle.SpellArtifactPersistence;
import vectorregnum.core.circle.SpellMedium;
import vectorregnum.core.circle.Vm2CircleCompilation;
import vectorregnum.core.circle.Vm2CircleCompiler;
import vectorregnum.core.semantic.SemanticOpcode;
import vectorregnum.neoforge.editor.CircleEditorInteraction;
import vectorregnum.neoforge.editor.CircleEditorAnchor;
import vectorregnum.core.vm2.Vector3;
import vectorregnum.neoforge.ponder.PonderTraceNetworking;
import vectorregnum.neoforge.presentation.SettledImpactPayload;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/** Player-facing, server-authoritative editor and spell-media integration. */
public final class CircleAuthoringService {
    private static final String ARTIFACT_KEY = "vector_regnum_artifact";
    // The copied circle must fit the existing editor snapshot, not just the persistence codec.
    private static final int MAX_COPY_SNAPSHOT_CHARS = 65_536;
    private static final int MAX_COPY_ARTIFACT_CHARS = (MAX_COPY_SNAPSHOT_CHARS * 4 + 2) / 3 + 2_048;
    private static final double EDITOR_ANCHOR_RANGE = 8.0;
    private static final Map<UUID, CircleEditorSession> SESSIONS = new ConcurrentHashMap<>();
    private static final Map<UUID, CircleEditorAnchor> EDITOR_ANCHORS = new ConcurrentHashMap<>();

    private CircleAuthoringService() {
    }

    public static void initialize() {
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                SESSIONS.put(player.getUUID(), load(player));
            }
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> {
            SESSIONS.remove(event.getEntity().getUUID());
            EDITOR_ANCHORS.remove(event.getEntity().getUUID());
        });
    }

    public static CircleEditorSession session(ServerPlayer player) {
        return SESSIONS.computeIfAbsent(player.getUUID(), ignored -> load(player));
    }

    public static void newCircle(ServerPlayer player, String id) {
        replace(player, MagicCircle.empty(id, displayName(id), 3, 8));
        player.sendSystemMessage(Component.translatable("message.vector_regnum.circle.new", id)
                .withStyle(ChatFormatting.GOLD));
        showEditorPreview(player, session(player).current());
    }

    public static void loadStarter(ServerPlayer player) {
        replace(player, starterCircle());
        player.sendSystemMessage(Component.translatable("message.vector_regnum.circle.loaded_aura")
                .withStyle(ChatFormatting.GOLD));
        show(player);
    }

    public static void loadVmStarter(ServerPlayer player) {
        replace(player, vmStarterCircle());
        player.sendSystemMessage(Component.translatable("message.vector_regnum.circle.loaded_vector_step")
                .withStyle(ChatFormatting.GOLD));
        show(player);
    }

    public static boolean place(ServerPlayer player, int ring, int slot, String sigil) {
        if (sigil.equalsIgnoreCase(NestedCircle.TYPE)) return nestHeld(player, ring, slot) == null;
        CircleEditorSession.EditResult result = session(player).place(
                new CircleCoordinate(ring, slot), sigil.toUpperCase());
        finishEdit(player, result);
        return result.changed();
    }

    /** Draws a copy of the held design inside one position. Returns why it could not, or null. */
    public static Component nestHeld(ServerPlayer player, int ring, int slot) {
        var held = heldDesign(player);
        Component refusal = held.problem() == null ? null : held.problem().component();
        if (refusal == null) {
            var session = session(player);
            var result = session.place(new CircleCoordinate(ring, slot), NestedCircle.TYPE,
                    List.of(new CircleValue.DesignValue(held.circle())));
            if (result.changed() && CirclePersistence.encode(result.circle()).length() > MAX_COPY_SNAPSHOT_CHARS) {
                session.undo();
                refusal = Component.translatable("message.vector_regnum.circle.page_full");
            } else {
                finishEdit(player, result);
                return result.changed() ? null : PlayerText.of(result.diagnostics().getFirst().message());
            }
        }
        player.sendSystemMessage(refusal.copy().withStyle(ChatFormatting.RED));
        return refusal;
    }

    /** Makes the design drawn at one position the draft. Undo brings the outer circle back. */
    public static boolean openNested(ServerPlayer player, int ring, int slot) {
        var at = new CircleCoordinate(ring, slot);
        var inner = session(player).current().sigils().stream().filter(sigil -> sigil.coordinate().equals(at))
                .map(NestedCircle::in).filter(Objects::nonNull).findFirst();
        if (inner.isEmpty() || !mayReplaceDraft(player)) {
            player.sendSystemMessage(Component.translatable("message.vector_regnum.circle.no_nested").withStyle(ChatFormatting.RED));
            return false;
        }
        return replaceWithCopy(player, inner.orElseThrow());
    }

    public static boolean parameterize(
            ServerPlayer player, int ring, int slot, String canonicalNumber) {
        CircleEditorSession.EditResult result;
        try {
            result = session(player).parameterize(new CircleCoordinate(ring, slot),
                    List.of(new CircleValue.NumberValue(canonicalNumber)));
        } catch (RuntimeException exception) {
            player.sendSystemMessage(Component.translatable("message.vector_regnum.circle.invalid_number", canonicalNumber)
                    .withStyle(ChatFormatting.RED));
            return false;
        }
        finishEdit(player, result);
        return result.changed();
    }

    public static boolean parameterizeValues(
            ServerPlayer player, int ring, int slot, String rawValues) {
        try {
            List<CircleValue> values = CircleEditorInteraction.parseParameterInput(rawValues).stream()
                    .map(CircleAuthoringService::parseValue)
                    .toList();
            CircleEditorSession.EditResult result = session(player).parameterize(
                    new CircleCoordinate(ring, slot), values);
            finishEdit(player, result);
            return result.changed();
        } catch (RuntimeException exception) {
            player.sendSystemMessage(Component.translatable("message.vector_regnum.circle.invalid_parameters", PlayerText.of(String.valueOf(exception.getMessage())))
                    .withStyle(ChatFormatting.RED));
            return false;
        }
    }

    public static boolean remove(ServerPlayer player, int ring, int slot) {
        CircleEditorSession.EditResult result = session(player).remove(new CircleCoordinate(ring, slot));
        finishEdit(player, result);
        return result.changed();
    }

    public static boolean move(ServerPlayer player, int sourceRing, int sourceSlot,
            int destinationRing, int destinationSlot) {
        CircleEditorSession.EditResult result = session(player).move(
                new CircleCoordinate(sourceRing, sourceSlot),
                new CircleCoordinate(destinationRing, destinationSlot));
        finishEdit(player, result);
        return result.changed();
    }

    /** Redraws the page with more or fewer rings and positions. A wider rim carries more mana a tick. */
    public static Component resize(ServerPlayer player, int rings, int slots) {
        CircleEditorSession.EditResult result = session(player).resize(rings, slots);
        finishEdit(player, result);
        return result.changed() ? Component.translatable(rings == 1 ? "message.vector_regnum.circle.resized_one"
                : "message.vector_regnum.circle.resized", rings, slots, vectorregnum.core.casting.RimCapacity.perTick(slots))
                : PlayerText.of(result.diagnostics().getFirst().message());
    }

    /** Turns to an empty page as one edit, so Undo brings the old page back. */
    public static boolean blankPage(ServerPlayer player) {
        if (!mayReplaceDraft(player)) return false;
        var result = session(player).replaceDraft(MagicCircle.blank());
        finishEdit(player, result);
        return result.changed();
    }

    public static boolean rename(ServerPlayer player, String name) {
        var result = session(player).replaceDraft(session(player).current().renamed(name));
        finishEdit(player, result);
        return result.changed();
    }

    public static boolean undo(ServerPlayer player) {
        CircleEditorSession.EditResult result = session(player).undo();
        finishEdit(player, result);
        return result.changed();
    }

    public static AuthoringCompilation compile(ServerPlayer player) {
        MagicCircle circle = session(player).current();
        if (Vm2CircleCompiler.isVm2Circle(circle)) {
            Vm2CircleCompilation typed = Vm2CircleCompiler.compile(circle,
                    vmContext(player, editorOrigin(player)));
            sendVmCompilation(player, typed);
            showEditorPreview(player, circle, typed.diagnostics(),
                    rimLoad(player, circle, typed, CastingMethod.BARE, true));
            PonderTraceNetworking.publishCompilation(player, "server-compiler-trace",
                    circle.name() + " — authoritative compilation", typed);
            return new AuthoringCompilation(null, typed);
        }
        CircleCompilation legacy = session(player).compilePreview();
        sendCompilation(player, legacy);
        showEditorPreview(player, circle, legacy.diagnostics(), 0);
        return new AuthoringCompilation(legacy, null);
    }

    /** Captures the server's current block raycast; the client never supplies coordinates. */
    public static EditorAnchorResult captureEditorAnchor(ServerPlayer player) {
        HitResult rawHit = player.pick(EDITOR_ANCHOR_RANGE, 1.0F, false);
        if (!(rawHit instanceof BlockHitResult hit) || rawHit.getType() != HitResult.Type.BLOCK) {
            return EditorAnchorResult.rejected(Component.translatable("message.vector_regnum.editor.anchor_result.look"));
        }
        BlockPos position = hit.getBlockPos();
        if (!player.serverLevel().hasChunkAt(position)
                || player.serverLevel().getBlockState(position).isAir()) {
            return EditorAnchorResult.rejected(Component.translatable("message.vector_regnum.editor.anchor_result.not_solid"));
        }
        CircleEditorAnchor anchor = new CircleEditorAnchor(
                player.serverLevel().dimension().location().toString(),
                position.getX(), position.getY(), position.getZ(),
                CircleEditorAnchor.Face.valueOf(hit.getDirection().name()));
        EDITOR_ANCHORS.put(player.getUUID(), anchor);
        showEditorPreview(player, session(player).current());
        return EditorAnchorResult.accepted(Component.translatable("message.vector_regnum.editor.anchor_result.anchored", anchorText(anchor)));
    }

    public static EditorAnchorResult clearEditorAnchor(ServerPlayer player) {
        CircleEditorAnchor removed = EDITOR_ANCHORS.remove(player.getUUID());
        showEditorPreview(player, session(player).current());
        return removed == null
                ? EditorAnchorResult.rejected(Component.translatable("message.vector_regnum.editor.anchor_result.none"))
                : EditorAnchorResult.accepted(Component.translatable("message.vector_regnum.editor.anchor_result.cleared"));
    }

    /** Where the circle is fixed, or an empty message when it is not. */
    public static Component editorAnchorDescription(ServerPlayer player) {
        return validEditorAnchor(player).map(CircleAuthoringService::anchorText).orElse(Component.empty());
    }

    private static Component anchorText(CircleEditorAnchor anchor) {
        return Component.translatable("message.vector_regnum.editor.anchor", anchor.dimension(),
                String.valueOf(anchor.x()), String.valueOf(anchor.y()), String.valueOf(anchor.z()),
                Component.translatable("message.vector_regnum.editor.anchor_face."
                        + anchor.face().name().toLowerCase(java.util.Locale.ROOT)));
    }

    public static boolean cast(ServerPlayer player) {
        boolean pupil = TutorialProgress.isSurvivalPupil(player);
        return activateCircleAt(player, session(player).current(), true, player.getEyePosition(),
                CastingMethod.BARE, true, ItemStack.EMPTY, outcome -> {
                    if (pupil && outcome == ResourceEscrow.Outcome.SUCCESS) {
                        TutorialProgress.awardForSurvival(player, TutorialProgress.Step.FIRST_PAID_CIRCLE);
                    }
                });
    }

    public static boolean ritual(ServerPlayer player) {
        return activateCircleAt(player, session(player).current(), true, player.getEyePosition(),
                CastingMethod.RITUAL, true, ItemStack.EMPTY, ignored -> { });
    }

    public static Optional<CastQuote> quote(ServerPlayer player, CastingMethod method) { return quote(player, method, true); }

    /** What casting the draft would cost now, without telling the player anything. */
    public static Optional<CastQuote> price(ServerPlayer player) {
        try {
            return session(player).current().sigils().isEmpty() ? Optional.empty() : quote(player, CastingMethod.BARE, false);
        } catch (RuntimeException unpriced) {
            return Optional.empty();
        }
    }

    private static Optional<CastQuote> quote(ServerPlayer player, CastingMethod method, boolean aloud) {
        if (method.requiresOffering() && CastingResourceService.staged(player).offeringUnits() == 0) {
            if (aloud) player.sendSystemMessage(Component.translatable("message.vector_regnum.reagents.offering_first")
                    .withStyle(ChatFormatting.YELLOW), false);
            return Optional.empty();
        }
        MagicCircle circle = session(player).current();
        if (Vm2CircleCompiler.isVm2Circle(circle)) {
            Vm2CircleCompilation compilation = Vm2CircleCompiler.compile(circle,
                    vmContext(player, editorOrigin(player)));
            if (aloud) sendVmCompilation(player, compilation);
            if (compilation.hasErrors()) return Optional.empty();
            var program = compilation.compiledProgram().orElseThrow();
            long jumps = SpatialCost.jumps(program);
            if (jumps > 1) return Optional.empty();
            double spatial = SemanticSpellExecutor.teleportSurcharge(player, program);
            if (!Double.isFinite(spatial)) {
                if (aloud) player.sendSystemMessage(Component.translatable("message.vector_regnum.circle.no_destination")
                        .withStyle(ChatFormatting.YELLOW), true);
                return Optional.empty();
            }
            Element element = spellElement(compilation.executionOrder());
            CastCost baseline = CastingResourceService.integratedBaseline(player,
                    circle.name(), element, method,
                    ManaData.adjustedCost(player, program.manaCost().atOnce(), element) - SemanticCostModel.deliveredEnergy(program),
                    program.instructions().size(),
                    ManaData.adjustedUpkeep(player, program.manaCost().duration(), element),
                    ManaData.instability(player, element));
            return Optional.of(CastingResourceService.quote(player, method, baseline, true, spatial + SemanticCostModel.deliveredEnergy(program),
                    compilation.linework(), aloud));
        }
        CircleCompilation compilation = CircleAuthoringCompiler.compile(circle);
        if (aloud) sendCompilation(player, compilation);
        if (compilation.hasErrors()) return Optional.empty();
        // Compatibility casts enter CastService under this stable context, not the draft title.
        Element element = compilation.compatibilitySource().stream().map(sigil -> sigil.type())
                .filter(type -> type.startsWith("ELEMENT_"))
                .map(type -> type.substring("ELEMENT_".length()))
                .map(Element::fromId).flatMap(Optional::stream).findFirst().orElse(Element.ARCANE);
        CastCost baseline = CastingResourceService.integratedBaseline(player,
                "compatibility", element, method,
                ManaData.adjustedCost(player, compilation.compiledSpell().totalManaCost(), element) - compilation.compiledSpell().strikeEnergy(),
                compilation.compiledSpell().instructionCount(), 0.0,
                ManaData.instability(player, element));
        return Optional.of(CastingResourceService.quote(player, method, baseline, true, compilation.compiledSpell().strikeEnergy(),
                vectorregnum.core.casting.Linework.NONE, aloud));
    }

    /**
     * How close the rim is to holding this cast back, for a preview. A page that cannot be cast loads nothing.
     * Pass the compilation when there is one. Without it the page is compiled here, silently. Companion mods
     * are asked once for each real quote and cast, so what they change is not in it.
     */
    private static double rimLoad(ServerPlayer player, MagicCircle circle, Vm2CircleCompilation known,
            CastingMethod method, boolean useStaged) {
        // Older sigils are cast without a rim.
        if (!Vm2CircleCompiler.isVm2Circle(circle)) return 0;
        try {
            var compilation = known != null ? known
                    : Vm2CircleCompiler.compile(circle, vmContext(player, editorOrigin(player)));
            if (compilation.hasErrors()) return 0;
            var program = compilation.compiledProgram().orElseThrow();
            long jumps = SpatialCost.jumps(program);
            double spatial = SemanticSpellExecutor.teleportSurcharge(player, program);
            if (jumps > 1 || !Double.isFinite(spatial)) return 0;
            Element element = spellElement(compilation.executionOrder());
            CastCost baseline = CastingResourceService.baseline(method,
                    ManaData.adjustedCost(player, program.manaCost().atOnce(), element) - SemanticCostModel.deliveredEnergy(program),
                    program.instructions().size(),
                    ManaData.adjustedUpkeep(player, program.manaCost().duration(), element),
                    ManaData.instability(player, element));
            var linework = compilation.linework();
            return RimCapacity.load(CastingResourceService.quote(player, method, baseline, useStaged, spatial + SemanticCostModel.deliveredEnergy(program),
                    linework, false).finalCost(), linework.slots());
        } catch (RuntimeException unpriced) {
            return 0;
        }
    }

    /** Why this circle cannot be cast from pooled mana, in words for its leader. */
    public static Component cooperativeProblem(ServerPlayer player, MagicCircle circle, boolean oneExecution) {
        if (Vm2CircleCompiler.isVm2Circle(circle)) {
            var program = Vm2CircleCompiler.compile(circle, vmContext(player, player.getEyePosition())).compiledProgram();
            Component problem = program.map(p -> NeoForgeVmService.pooledProblem(p, oneExecution)).orElse(null);
            if (problem != null) return problem;
        }
        return Component.translatable("message.vector_regnum.circle.not_cooperative");
    }

    /** The energy one copy of this circle puts into others. Everyone's price has it, and no offering takes it off. */
    public static double cooperativeStrike(ServerPlayer player, MagicCircle circle) {
        if (Vm2CircleCompiler.isVm2Circle(circle)) return Vm2CircleCompiler.compile(circle, vmContext(player, player.getEyePosition()))
                .compiledProgram().map(SemanticCostModel::deliveredEnergy).orElse(0.0);
        var compilation = CircleAuthoringCompiler.compile(circle);
        return compilation.hasErrors() ? 0 : compilation.compiledSpell().strikeEnergy();
    }

    /** What the jump in this circle costs from where the caster stands and aims, 0 without one. */
    public static double cooperativeJump(ServerPlayer player, MagicCircle circle) {
        if (!Vm2CircleCompiler.isVm2Circle(circle)) return 0;
        return Vm2CircleCompiler.compile(circle, vmContext(player, player.getEyePosition())).compiledProgram()
                .map(program -> SemanticSpellExecutor.teleportSurcharge(player, program)).orElse(0.0);
    }

    /** Produces the exact pre-reagent ritual baseline for a frozen circle and one contributor. */
    public static Optional<CastCost> cooperativeBaseline(ServerPlayer player, MagicCircle circle,
            boolean oneExecution) {
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(circle, "circle");
        if (Vm2CircleCompiler.isVm2Circle(circle)) {
            Vm2CircleCompilation compilation = Vm2CircleCompiler.compile(circle,
                    vmContext(player, player.getEyePosition()));
            if (compilation.hasErrors()) return Optional.empty();
            var program = compilation.compiledProgram().orElseThrow();
            // The same rule admits the execution later, so nobody approves a circle that cannot start.
            if (NeoForgeVmService.pooledProblem(program, oneExecution) != null) return Optional.empty();
            Element element = spellElement(compilation.executionOrder());
            return Optional.of(CastingResourceService.integratedBaseline(player,
                    "cooperative_ritual", element, CastingMethod.RITUAL,
                    ManaData.adjustedCost(player, program.manaCost().atOnce(), element) - SemanticCostModel.deliveredEnergy(program),
                    program.instructions().size(),
                    ManaData.adjustedUpkeep(player, program.manaCost().duration(), element),
                    ManaData.instability(player, element)));
        }
        CircleCompilation compilation = CircleAuthoringCompiler.compile(circle);
        if (compilation.hasErrors()) return Optional.empty();
        Element element = spellElement(compilation.executionOrder());
        return Optional.of(CastingResourceService.integratedBaseline(player,
                "cooperative_ritual", element, CastingMethod.RITUAL,
                ManaData.adjustedCost(player, compilation.compiledSpell().totalManaCost(), element) - compilation.compiledSpell().strikeEnergy(),
                compilation.compiledSpell().instructionCount(), 0.0,
                ManaData.instability(player, element)));
    }

    public static void show(ServerPlayer player) {
        MagicCircle circle = session(player).current();
        player.sendSystemMessage(Component.translatable("message.vector_regnum.circle.summary", circle.name(), circle.ringCount(), circle.sigils().size())
                .withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD));
        if (circle.sigils().isEmpty()) {
            player.sendSystemMessage(Component.translatable("message.vector_regnum.circle.empty"));
        } else {
            for (int index = 0; index < circle.executionOrder().size(); index++) {
                PlacedSigil sigil = circle.executionOrder().get(index);
                String parameters = sigil.parameters().isEmpty() ? "" : " " + sigil.parameters();
                player.sendSystemMessage(Component.literal(String.format("%d. r%d:s%d  %s%s", index + 1,
                        sigil.coordinate().ring(), sigil.coordinate().clockwiseSlot(),
                        sigil.type(), parameters)).withStyle(ChatFormatting.GRAY));
            }
        }
        showEditorPreview(player, circle);
    }

    public static boolean giveMedium(ServerPlayer player, SpellMedium medium) {
        AuthoringCompilation compilation = compile(player);
        if (compilation.hasErrors()) {
            return false;
        }
        MagicCircle circle = session(player).current();
        ItemStack blank = new ItemStack(switch (medium) {
            case SCROLL -> SpellMediaContent.spellScroll();
            case BOOK -> SpellMediaContent.spellBook();
            case ENGRAVING -> SpellMediaContent.engravedSpellCircleItem();
            case TABLET -> SpellMediaContent.carvedTabletItem();
        });
        if (!player.isCreative() && !consumeBlank(player, blank)) {
            player.sendSystemMessage(Component.translatable("message.vector_regnum.circle.need_blank", Component.translatable("message.vector_regnum.medium." + medium.name().toLowerCase(java.util.Locale.ROOT)))
                    .withStyle(ChatFormatting.RED));
            return false;
        }
        String id = "artifact-" + UUID.randomUUID();
        SpellArtifact artifact = switch (medium) {
            case SCROLL -> SpellArtifact.scroll(id, circle);
            case BOOK -> SpellArtifact.book(id, circle);
            case ENGRAVING -> SpellArtifact.engraving(id, circle);
            case TABLET -> SpellArtifact.tablet(id, circle);
        };
        ItemStack stack = createArtifactStack(artifact);
        var delivered = medium == SpellMedium.BOOK && TutorialProgress.isSurvivalPupil(player)
                ? stack.copy() : ItemStack.EMPTY;
        player.getInventory().placeItemBackInInventory(stack);
        if (!delivered.isEmpty() && player.getInventory().items.stream()
                .anyMatch(candidate -> ItemStack.matches(candidate, delivered))) {
            // Scope credit to the exact fresh artifact that reached this pupil's
            // inventory, not a creative copy, devkit, or item dropped on overflow.
            TutorialProgress.awardForSurvival(player, TutorialProgress.Step.BOUND_SPELLBOOK);
        }
        player.sendSystemMessage(Component.translatable("message.vector_regnum.circle.bound", circle.name(), Component.translatable("message.vector_regnum.medium." + medium.name().toLowerCase(java.util.Locale.ROOT)))
                .withStyle(ChatFormatting.GOLD));
        return true;
    }

    public enum CopyHeldResult {
        COPIED("Copied held design. Undo restores your draft."),
        MISSING_MEDIUM("Hold a spellbook or spell scroll in your main hand."),
        UNBOUND_MEDIUM("That medium does not hold a bound design."),
        UNREADABLE_MEDIUM("This bound design could not be read safely."),
        MISMATCHED_MEDIUM("The held item does not match its bound medium."),
        NOT_READY("This bound medium is no longer ready to copy."),
        EDITOR_UNAVAILABLE("You cannot edit your draft right now."),
        DRAFT_REFUSED("Your draft could not accept this design. It was not replaced.");

        private final String message;

        CopyHeldResult(String message) { this.message = message; }
        public String message() { return message; }
        public Component component() {
            return Component.translatable("message.vector_regnum.editor.copy." + name().toLowerCase(java.util.Locale.ROOT));
        }
    }

    /** Copies only an actual held spell design into the owner's editable draft, without casting. */
    public static boolean copyHeldArtifact(ServerPlayer player) {
        return copyHeldArtifactResult(player) == CopyHeldResult.COPIED;
    }

    /** Private status for the caller, derived only from the authoritative current hand and editor. */
    public static CopyHeldResult copyHeldArtifactResult(ServerPlayer player) {
        var held = heldDesign(player);
        if (held.problem() != null) return held.problem();
        return replaceWithCopy(player, held.circle()) ? CopyHeldResult.COPIED : CopyHeldResult.DRAFT_REFUSED;
    }

    private record HeldDesign(MagicCircle circle, CopyHeldResult problem) {
        static HeldDesign refused(CopyHeldResult problem) { return new HeldDesign(null, problem); }
    }

    private static HeldDesign heldDesign(ServerPlayer player) {
        if (!mayReplaceDraft(player)) return HeldDesign.refused(CopyHeldResult.EDITOR_UNAVAILABLE);
        ItemStack held = player.getMainHandItem();
        SpellMedium expected = portableMedium(held);
        if (expected == null) return HeldDesign.refused(CopyHeldResult.MISSING_MEDIUM);
        if (!hasArtifactData(held)) return HeldDesign.refused(CopyHeldResult.UNBOUND_MEDIUM);
        var artifact = readArtifact(held, MAX_COPY_ARTIFACT_CHARS);
        if (artifact.isEmpty()) return HeldDesign.refused(CopyHeldResult.UNREADABLE_MEDIUM);
        var decoded = artifact.orElseThrow();
        if (decoded.medium() != expected) return HeldDesign.refused(CopyHeldResult.MISMATCHED_MEDIUM);
        if (decoded.state() != SpellArtifact.State.READY) return HeldDesign.refused(CopyHeldResult.NOT_READY);
        return new HeldDesign(decoded.circle(), null);
    }

    /** Read only an intact, bounded portable design; no study, copying or casting. */
    static Optional<MagicCircle> readPortableDesign(ItemStack held) {
        return readReadyPortableArtifact(held).map(SpellArtifact::circle);
    }

    private static Optional<SpellArtifact> readReadyPortableArtifact(ItemStack held) {
        SpellMedium medium = portableMedium(held);
        if (medium == null) return Optional.empty();
        return readArtifact(held, MAX_COPY_ARTIFACT_CHARS)
                .filter(artifact -> artifact.medium() == medium && artifact.state() == SpellArtifact.State.READY);
    }

    /** An intact spellbook that a relay may read in place. */
    public static Optional<SpellArtifact> readReadyBook(ItemStack stack) {
        return stack.is(SpellMediaContent.spellBook()) ? readReadyPortableArtifact(stack) : Optional.empty();
    }

    private static SpellMedium portableMedium(ItemStack held) {
        if (held.is(SpellMediaContent.spellBook())) return SpellMedium.BOOK;
        if (held.is(SpellMediaContent.spellScroll())) return SpellMedium.SCROLL;
        return null;
    }

    /** Imports a server-provided admin template; authorization is checked on every call. */
    public static boolean installTemplate(ServerPlayer player, MagicCircle circle) {
        return circle != null && mayReplaceDraft(player) && player.hasPermissions(2)
                && replaceWithCopy(player, circle);
    }

    /** Called only after ResearchJournal validates the held book's visible design pages. */
    static boolean installStudiedDesign(ServerPlayer player, MagicCircle circle) {
        return circle != null && mayReplaceDraft(player) && replaceWithCopy(player, circle);
    }

    static boolean mayReplaceDraft(ServerPlayer player) {
        if (player == null || !player.isAlive() || player.isRemoved() || player.isSpectator()) return false;
        var server = player.serverLevel().getServer();
        return server.isSameThread() && server.getPlayerList().getPlayer(player.getUUID()) == player;
    }

    private static boolean replaceWithCopy(ServerPlayer player, MagicCircle original) {
        MagicCircle copy = new MagicCircle(original.schemaVersion(), "copy-" + UUID.randomUUID(),
                original.name(), original.ringCount(), original.slotsPerRing(), original.sigils());
        if (CirclePersistence.encode(copy).length() > MAX_COPY_SNAPSHOT_CHARS) return false;
        CircleEditorSession.EditResult result = session(player).replaceDraft(copy);
        finishEdit(player, result);
        return result.changed();
    }

    static InteractionResultHolder<ItemStack> useHandheldArtifact(
            Player player, Level world, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!stack.is(SpellMediaContent.spellScroll())
                && !stack.is(SpellMediaContent.spellBook())) {
            return InteractionResultHolder.pass(stack);
        }
        if (world.isClientSide) {
            return InteractionResultHolder.sidedSuccess(stack, true);
        }
        if (!(player instanceof ServerPlayer serverPlayer)
                || player.getCooldowns().isOnCooldown(stack.getItem())) {
            return InteractionResultHolder.fail(stack);
        }
        Optional<SpellArtifact> decoded = readReadyPortableArtifact(stack);
        if (decoded.isEmpty()) {
            serverPlayer.sendSystemMessage(Component.translatable("message.vector_regnum.cast.medium_not_ready")
                    .withStyle(ChatFormatting.RED), true);
            return InteractionResultHolder.fail(stack);
        }
        SpellArtifact artifact = decoded.orElseThrow();
        Item mediumItem = stack.getItem();
        CastingMethod method = artifact.medium() == SpellMedium.SCROLL
                ? CastingMethod.SCROLL : CastingMethod.SPELLBOOK;
        boolean pupil = method == CastingMethod.SPELLBOOK && TutorialProgress.isSurvivalPupil(serverPlayer);
        Consumer<ResourceEscrow.Outcome> terminal = outcome -> {
            if (outcome == ResourceEscrow.Outcome.SUCCESS && artifact.medium() == SpellMedium.BOOK) {
                var activated = artifact.recordSuccessfulActivation().artifact();
                writeArtifact(stack, activated);
                if (pupil && !stack.isEmpty()
                        && activated.successfulActivations() > artifact.successfulActivations()) {
                    TutorialProgress.awardForSurvival(serverPlayer, TutorialProgress.Step.PAID_SPELLBOOK);
                }
            }
            if (outcome.consumesResources() && artifact.medium() == SpellMedium.SCROLL) {
                serverPlayer.sendSystemMessage(Component.translatable(outcome == ResourceEscrow.Outcome.SUCCESS
                                ? "message.vector_regnum.cast.scroll_burned" : "message.vector_regnum.cast.scroll_fault")
                        .withStyle(ChatFormatting.GOLD));
            }
        };
        if (activateCircleAt(serverPlayer, artifact.circle(), true, serverPlayer.getEyePosition(),
                method, true, stack, terminal)) {
            player.getCooldowns().addCooldown(mediumItem, 20);
        }
        return InteractionResultHolder.sidedSuccess(stack, false);
    }

    public static boolean activateCircleAt(ServerPlayer player, MagicCircle circle,
            boolean chargeMana, Vec3 origin) {
        return activateCircleAt(player, circle, chargeMana, origin,
                CastingMethod.BARE, true, ItemStack.EMPTY, ignored -> { });
    }

    public static boolean activateCircleAt(ServerPlayer player, MagicCircle circle,
            boolean chargeMana, Vec3 origin, CastingMethod method, boolean useStaged,
            ItemStack mediumStack, Consumer<ResourceEscrow.Outcome> terminal) {
        return activateCircleAt(player, circle, chargeMana, origin, method, useStaged,
                mediumStack, circle.name(), terminal);
    }

    /** Starts one already-funded cooperative copy with a unique cancellation label. */
    public static boolean activateCooperativeCopy(ServerPlayer player, MagicCircle circle,
            Vec3 origin, String executionLabel, CastCost approvedCost, UUID effectId, vectorregnum.core.ritual.CooperativeRitual ritual,
            Consumer<NeoForgeVmService.CooperativeCopyResult> terminal) {
        if (Vm2CircleCompiler.isVm2Circle(circle)) {
            Vm2CircleCompilation compilation = Vm2CircleCompiler.compile(circle, vmContext(player, origin));
            if (compilation.hasErrors()) sendVmCompilation(player, compilation);
            SpellVisualManager.showAuthoredCircleAt(player, circle, compilation.diagnostics(),
                    RimCapacity.load(approvedCost, compilation.linework().slots()), origin);
            if (compilation.hasErrors()) {
                PonderTraceNetworking.publishCompilation(player, "server-compiler-fault",
                        circle.name() + " — compiler fault", compilation);
                return false;
            }
            return NeoForgeVmService.startCooperative(player, compilation, executionLabel,
                    approvedCost, effectId, ritual, origin, terminal);
        }
        // Compatibility circles execute synchronously. Their whole share arrives in that tick.
        var gathering = new RitualGathering(player, origin, ritual);
        var world = player.serverLevel();
        return activateCircleAt(player, circle, false, origin, CastingMethod.BARE, false,
                ItemStack.EMPTY, executionLabel, outcome -> {
                    if (outcome.consumesResources()) gathering.show(world, 0, 1);
                    terminal.accept(new NeoForgeVmService.CooperativeCopyResult(
                            player.getUUID(), outcome, null, 0.0, 0.0));
                });
    }

    private static boolean activateCircleAt(ServerPlayer player, MagicCircle circle,
            boolean chargeMana, Vec3 origin, CastingMethod method, boolean useStaged,
            ItemStack mediumStack, String executionLabel,
            Consumer<ResourceEscrow.Outcome> terminal) {
        if (Vm2CircleCompiler.isVm2Circle(circle)) {
            Vm2CircleCompilation compilation = Vm2CircleCompiler.compile(circle, vmContext(player, origin));
            if (compilation.hasErrors()) sendVmCompilation(player, compilation);
            // Keep topology on explicit authoring/show requests and failed diagnostics.
            // Paid execution for current clients uses compact and measured world cues;
            // this rule is independent of the circle name, shape, or operation sequence.
            boolean measuredPresentation = !compilation.hasErrors() && chargeMana
                    && (player instanceof RelayOperator || SpellCasters.receives(player, SettledImpactPayload.TYPE));
            if (!measuredPresentation)
                SpellVisualManager.showAuthoredCircleAt(player, circle, compilation.diagnostics(),
                        rimLoad(player, circle, compilation, method, useStaged), origin);
            if (compilation.hasErrors()) {
                PonderTraceNetworking.publishCompilation(player, "server-compiler-fault",
                        circle.name() + " — compiler fault", compilation);
            }
            return !compilation.hasErrors() && NeoForgeVmService.startAuthored(player,
                    compilation, chargeMana, executionLabel, method, useStaged,
                    mediumStack, terminal, method == CastingMethod.INSTALLED_CIRCLE
                            || method == CastingMethod.ENGRAVING
                            ? BlockPos.containing(origin.add(0, -.25, 0)) : null);
        }
        CircleCompilation compilation = CircleAuthoringCompiler.compile(circle);
        sendCompilation(player, compilation);
        SpellVisualManager.showAuthoredCircleAt(player, circle, compilation.diagnostics(), 0, origin);
        if (compilation.hasErrors()) return false;
        CastResult result = CastService.castAt(player, compilation.compatibilitySource(), chargeMana,
                origin, player.getViewVector(1.0F), method, useStaged, mediumStack);
        PonderTraceNetworking.publishCompatibility(player, "server-authored-compatibility-trace",
                circle.name() + " — authoritative result", compilation, result);
        ResourceEscrow.Outcome outcome = result instanceof CastResult.Success
                ? ResourceEscrow.Outcome.SUCCESS
                : result instanceof CastResult.SpellFailure
                        ? ResourceEscrow.Outcome.GENUINE_SPELL_FAULT
                        : ResourceEscrow.Outcome.ENGINE_FAILURE;
        terminal.accept(outcome);
        return !(result instanceof CastResult.EngineFailure);
    }

    static Element spellElement(List<PlacedSigil> sigils) {
        return sigils.stream().map(PlacedSigil::type)
                .map(type -> type.startsWith("VM_SEM_ELEMENT_")
                        ? type.substring("VM_SEM_".length()) : type)
                .filter(type -> type.startsWith("ELEMENT_"))
                .map(type -> type.substring("ELEMENT_".length()))
                .map(Element::fromId).flatMap(Optional::stream).findFirst()
                .orElseGet(() -> {
                    for (var sigil : sigils) {
                        if (sigil.type().equals("VM_HEAT")) return Element.FIRE;
                        if (sigil.type().equals("VM_PUMP")) return Element.ICE;
                        if (sigil.type().equals("VM_CURRENT") || sigil.type().equals("VM_DYNAMO")) return Element.LIGHTNING;
                        if (sigil.type().equals("VM_TEMPO")) return Element.TIME;
                    }
                    return Element.ARCANE;
                });
    }

    public static ItemStack createArtifactStack(SpellArtifact artifact) {
        ItemStack stack = switch (artifact.medium()) {
            case SCROLL -> new ItemStack(SpellMediaContent.spellScroll());
            case BOOK -> new ItemStack(SpellMediaContent.spellBook());
            case ENGRAVING -> new ItemStack(SpellMediaContent.engravedSpellCircleItem());
            case TABLET -> new ItemStack(SpellMediaContent.carvedTabletItem());
        };
        boolean damaged = artifact.state() == SpellArtifact.State.DAMAGED;
        stack.set(DataComponents.CUSTOM_NAME, Component.literal((damaged ? "Damaged " : "")
                + artifact.circle().name() + " "
                + switch (artifact.medium()) {
                    case SCROLL -> "Scroll";
                    case BOOK -> "Spellbook";
                    case ENGRAVING -> "Engraving";
                    case TABLET -> "Tablet";
                }).withStyle(damaged ? ChatFormatting.GRAY : ChatFormatting.LIGHT_PURPLE));
        if (damaged) {
            stack.set(DataComponents.LORE, new ItemLore(List.of(
                    Component.translatable("message.vector_regnum.damaged_tablet").withStyle(ChatFormatting.GRAY))));
        }
        writeArtifact(stack, artifact);
        if (artifact.medium().installationRequired()) {
            CompoundTag blockData = new CompoundTag();
            blockData.putString(SpellTabletBlockEntity.PAYLOAD_KEY,
                    SpellArtifactPersistence.encode(artifact));
            BlockItem.setBlockEntityData(stack, SpellMediaContent.tabletBlockEntity(), blockData);
        }
        return stack;
    }

    public static Optional<SpellArtifact> readArtifact(ItemStack stack) {
        return readArtifact(stack, Integer.MAX_VALUE);
    }

    private static Optional<SpellArtifact> readArtifact(ItemStack stack, int maxChars) {
        CustomData component = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY);
        if (!component.contains(ARTIFACT_KEY)) {
            return Optional.empty();
        }
        try {
            String encoded = component.copyTag().getString(ARTIFACT_KEY);
            if (encoded.length() > maxChars) return Optional.empty();
            return Optional.of(SpellArtifactPersistence.decode(encoded));
        } catch (RuntimeException exception) {
            VectorRegnumMod.LOGGER.warn("Rejected corrupt spell medium", exception);
            return Optional.empty();
        }
    }

    private static boolean hasArtifactData(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY)
                .contains(ARTIFACT_KEY);
    }

    private static void writeArtifact(ItemStack stack, SpellArtifact artifact) {
        CustomData.update(DataComponents.CUSTOM_DATA, stack,
                nbt -> nbt.putString(ARTIFACT_KEY, SpellArtifactPersistence.encode(artifact)));
    }

    private static boolean consumeBlank(ServerPlayer player, ItemStack expected) {
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            ItemStack candidate = player.getInventory().getItem(slot);
            if (candidate.is(expected.getItem()) && !hasArtifactData(candidate)) {
                candidate.shrink(1);
                return true;
            }
        }
        return false;
    }

    private static CircleEditorSession load(ServerPlayer player) {
        try {
            return new CircleEditorSession(CirclePersistence.decode(
                    player.getData(PlayerAttachmentContent.AUTHORED_CIRCLE)));
        } catch (RuntimeException exception) {
            VectorRegnumMod.LOGGER.warn("Reset corrupt saved circle for {}",
                    player.getGameProfile().getName(), exception);
            MagicCircle fallback = starterCircle();
            player.setData(PlayerAttachmentContent.AUTHORED_CIRCLE, CirclePersistence.encode(fallback));
            return new CircleEditorSession(fallback);
        }
    }

    private static void replace(ServerPlayer player, MagicCircle circle) {
        SESSIONS.put(player.getUUID(), new CircleEditorSession(circle));
        persist(player);
    }

    private static void finishEdit(ServerPlayer player, CircleEditorSession.EditResult result) {
        if (result.changed()) {
            persist(player);
            player.sendSystemMessage(Component.translatable("message.vector_regnum.circle.updated", result.circle().sigils().size())
                    .withStyle(ChatFormatting.AQUA), true);
            showEditorPreview(player, result.circle());
        } else {
            sendDiagnostics(player, result.diagnostics());
        }
    }

    private static void persist(ServerPlayer player) {
        player.setData(PlayerAttachmentContent.AUTHORED_CIRCLE,
                CirclePersistence.encode(session(player).current()));
    }

    private static void sendCompilation(ServerPlayer player, CircleCompilation compilation) {
        if (compilation.hasErrors()) {
            player.sendSystemMessage(Component.translatable("message.vector_regnum.circle.rejected", compilation.diagnostics().size()).withStyle(ChatFormatting.RED, ChatFormatting.BOLD));
            sendDiagnostics(player, compilation.diagnostics());
        } else {
            player.sendSystemMessage(Component.translatable("message.vector_regnum.circle.compiled", compilation.executionOrder().size())
                    .withStyle(ChatFormatting.GREEN, ChatFormatting.BOLD));
        }
    }

    private static void sendVmCompilation(
            ServerPlayer player, Vm2CircleCompilation compilation) {
        if (compilation.hasErrors()) {
            player.sendSystemMessage(Component.translatable("message.vector_regnum.circle.vm_rejected", compilation.diagnostics().size())
                    .withStyle(ChatFormatting.RED, ChatFormatting.BOLD));
            sendDiagnostics(player, compilation.diagnostics());
            return;
        }
        var cost = compilation.compiledProgram().orElseThrow().manaCost();
        player.sendSystemMessage(Component.translatable("message.vector_regnum.circle.vm_compiled",
                        compilation.executionOrder().size(), twoPlaces(cost.total()), twoPlaces(cost.physicalWork()),
                        twoPlaces(cost.range()), twoPlaces(cost.duration()), twoPlaces(cost.rarity()),
                        twoPlaces(cost.memory()), twoPlaces(cost.perception()), twoPlaces(cost.controlFlow()))
                .withStyle(ChatFormatting.GREEN));
    }

    private static String twoPlaces(double value) {
        return String.format(java.util.Locale.ROOT, "%.2f", value);
    }

    private static void sendDiagnostics(ServerPlayer player, List<CircleDiagnostic> diagnostics) {
        for (CircleDiagnostic diagnostic : diagnostics) {
            String location = diagnostic.location().map(coordinate ->
                    " r" + coordinate.ring() + ":s" + coordinate.clockwiseSlot()).orElse("");
            player.sendSystemMessage(Component.literal(diagnostic.code() + location + " — ")
                    .append(PlayerText.of(diagnostic.message()))
                    .withStyle(diagnostic.severity() == CircleDiagnostic.Severity.ERROR
                            ? ChatFormatting.RED : ChatFormatting.YELLOW));
        }
    }

    static MagicCircle starterCircle() {
        return new MagicCircle(MagicCircle.CURRENT_SCHEMA_VERSION,
                "starter-fire-aura", "Starter Fire Aura", 3, 8, List.of(
                new PlacedSigil(new CircleCoordinate(0, 0), "ORIGIN_SELF"),
                new PlacedSigil(new CircleCoordinate(0, 1), "ELEMENT_FIRE"),
                new PlacedSigil(new CircleCoordinate(0, 2), "SHAPE_AURA"),
                new PlacedSigil(new CircleCoordinate(1, 0), "EXPAND",
                        List.of(new CircleValue.NumberValue("2.5"))),
                new PlacedSigil(new CircleCoordinate(2, 0), "EXECUTE")));
    }

    private static MagicCircle vmStarterCircle() {
        return new MagicCircle(MagicCircle.CURRENT_SCHEMA_VERSION,
                "typed-vector-step", "Typed Vector Step", 3, 8, List.of(
                new PlacedSigil(new CircleCoordinate(0, 0), "VM_DURATION",
                        List.of(new CircleValue.NumberValue("1"))),
                new PlacedSigil(new CircleCoordinate(0, 1), "VM_DELAY",
                        List.of(new CircleValue.NumberValue("20"))),
                new PlacedSigil(new CircleCoordinate(0, 2), "VM_PUSH_SELF"),
                new PlacedSigil(new CircleCoordinate(0, 3), "VM_PUSH_LOOK"),
                new PlacedSigil(new CircleCoordinate(0, 4), "VM_PUSH_NUMBER",
                        List.of(new CircleValue.NumberValue("1.2"))),
                new PlacedSigil(new CircleCoordinate(0, 5), "VM_MULTIPLY"),
                new PlacedSigil(new CircleCoordinate(1, 0), "VM_IMPULSE", List.of(
                        new CircleValue.NumberValue("24"), new CircleValue.NumberValue("0"))),
                new PlacedSigil(new CircleCoordinate(2, 0), "EXECUTE")));
    }

    private static CircleValue parseValue(String raw) {
        if (raw.equalsIgnoreCase("true") || raw.equalsIgnoreCase("false")) {
            return new CircleValue.BooleanValue(Boolean.parseBoolean(raw));
        }
        if (raw.startsWith("text:")) {
            return new CircleValue.TextValue(raw.substring("text:".length()));
        }
        return new CircleValue.NumberValue(raw);
    }

    private static Optional<CircleEditorAnchor> validEditorAnchor(ServerPlayer player) {
        CircleEditorAnchor anchor = EDITOR_ANCHORS.get(player.getUUID());
        if (anchor == null) {
            return Optional.empty();
        }
        String currentDimension = player.serverLevel().dimension().location().toString();
        BlockPos position = new BlockPos(anchor.x(), anchor.y(), anchor.z());
        if (!anchor.dimension().equals(currentDimension)
                || !player.serverLevel().hasChunkAt(position)
                || player.serverLevel().getBlockState(position).isAir()) {
            EDITOR_ANCHORS.remove(player.getUUID(), anchor);
            return Optional.empty();
        }
        return Optional.of(anchor);
    }

    private static Vec3 editorOrigin(ServerPlayer player) {
        return validEditorAnchor(player).map(CircleAuthoringService::anchorCenter)
                .orElseGet(player::getEyePosition);
    }

    private static Vec3 anchorCenter(CircleEditorAnchor anchor) {
        return Vec3.atCenterOf(new BlockPos(anchor.x(), anchor.y(), anchor.z())).add(
                anchor.face().offsetX() * 0.505,
                anchor.face().offsetY() * 0.505,
                anchor.face().offsetZ() * 0.505);
    }

    private static void showEditorPreview(ServerPlayer player, MagicCircle circle) {
        showEditorPreview(player, circle, List.of(),
                rimLoad(player, circle, null, CastingMethod.BARE, true));
    }

    private static void showEditorPreview(ServerPlayer player, MagicCircle circle,
            List<CircleDiagnostic> diagnostics, double rimLoad) {
        Optional<CircleEditorAnchor> anchor = validEditorAnchor(player);
        if (anchor.isEmpty()) {
            SpellVisualManager.showAuthoredCircle(player, circle, diagnostics, rimLoad);
            return;
        }
        CircleEditorAnchor fixed = anchor.orElseThrow();
        SpellVisualManager.showAuthoredCircleOnFace(player, circle, diagnostics, rimLoad,
                anchorCenter(fixed), Direction.valueOf(fixed.face().name()));
    }

    /** Gates that the lines of a finished circle are made of, or 0 when it does not compile. */
    static long quantumSigils(ServerPlayer reader, MagicCircle circle) {
        if (Vm2CircleCompiler.isVm2Circle(circle)) {
            var compiled = Vm2CircleCompiler.compile(circle, vmContext(reader, reader.getEyePosition()));
            return compiled.hasErrors() ? 0 : vectorregnum.core.physics.QuantumSigils.in(
                    compiled.compiledProgram().orElseThrow().manaCost().total());
        }
        var compiled = CircleAuthoringCompiler.compile(circle);
        return compiled.hasErrors() ? 0 : vectorregnum.core.physics.QuantumSigils.in(compiled.compiledSpell().totalManaCost());
    }

    public static Vm2CircleCompiler.Context vmContext(ServerPlayer player, Vec3 origin) {
        Vec3 look = player.getViewVector(1.0F).normalize();
        return new Vm2CircleCompiler.Context(player.getStringUUID(),
                new Vector3(origin.x, origin.y, origin.z), new Vector3(look.x, look.y, look.z));
    }

    public record AuthoringCompilation(
            CircleCompilation compatibility, Vm2CircleCompilation vm2) {
        public AuthoringCompilation {
            if ((compatibility == null) == (vm2 == null)) {
                throw new IllegalArgumentException("exactly one compiler result is required");
            }
        }

        public boolean hasErrors() {
            return compatibility != null ? compatibility.hasErrors() : vm2.hasErrors();
        }

        public List<CircleDiagnostic> diagnostics() {
            return compatibility != null ? compatibility.diagnostics() : vm2.diagnostics();
        }
    }

    public record EditorAnchorResult(boolean accepted, Component message) {
        public EditorAnchorResult {
            if (message == null || message.getString().isBlank()) {
                throw new IllegalArgumentException("anchor result needs a bounded message");
            }
        }

        public static EditorAnchorResult accepted(Component message) {
            return new EditorAnchorResult(true, message);
        }

        public static EditorAnchorResult rejected(Component message) {
            return new EditorAnchorResult(false, message);
        }
    }

    private static String displayName(String id) {
        String[] words = id.replace('.', '-').replace('_', '-').split("-");
        StringBuilder result = new StringBuilder();
        for (String word : words) {
            if (word.isEmpty()) continue;
            if (!result.isEmpty()) result.append(' ');
            result.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }
        return result.isEmpty() ? "Untitled Circle" : result.toString();
    }
}
