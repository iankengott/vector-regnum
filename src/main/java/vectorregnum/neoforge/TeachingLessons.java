package vectorregnum.neoforge;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Predicate;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChiseledBookShelfBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import vectorregnum.core.physics.Energy;
import vectorregnum.core.semantic.SemanticInstruction;
import vectorregnum.core.semantic.SemanticOpcode;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;

/** Optional personal fieldwork. This state is never consulted to admit a cast. */
@EventBusSubscriber(modid = VectorRegnumMod.MOD_ID, bus = EventBusSubscriber.Bus.GAME)
public final class TeachingLessons {
    private static final String DATA_KEY = "vector_regnum.teaching_v1";
    // The original counters were once intent-only. Keep them visible, but never
    // treat legacy comparisons as observations for an advancement.
    private static final String PUBLISHED = "published_comparisons_v1";
    private static final String REPORTED = "reported_to_mentor";
    private static final int MAX_TRACE_STEPS = 64;
    private static final int MAX_MENTORS = 16;
    private static final double CLUE_RANGE = 5;
    private static final int CONSENT_TICKS = 600;
    private static final int SHOW_COOLDOWN = 40;
    private static final int MAX_LIVE_LISTENERS = 128;
    private static final Map<ServerPlayer, Consent> LISTENERS = new WeakHashMap<>();
    private static final Map<ServerPlayer, Long> LAST_SHOWN = new WeakHashMap<>();

    private record Consent(ResourceKey<Level> dimension, long expires) {}

    private TeachingLessons() {}

    public static void register(LiteralArgumentBuilder<CommandSourceStack> root) {
        var lesson = Commands.literal("lesson").requires(source -> source.getEntity() instanceof ServerPlayer)
                .executes(context -> show(context.getSource().getPlayerOrException()))
                .then(Commands.literal("begin")
                        .executes(context -> begin(context.getSource().getPlayerOrException())))
                .then(Commands.literal("ask")
                        .executes(context -> ask(context.getSource().getPlayerOrException())))
                .then(Commands.literal("report")
                        .executes(context -> report(context.getSource().getPlayerOrException())))
                .then(Commands.literal("inspect")
                        .executes(context -> inspect(context.getSource().getPlayerOrException())))
                .then(Commands.literal("listen")
                        .executes(context -> listen(context.getSource().getPlayerOrException()))
                        .then(Commands.literal("stop").executes(context ->
                                stopListening(context.getSource().getPlayerOrException()))))
                .then(Commands.literal("show")
                        .executes(context -> showToLearner(context.getSource().getPlayerOrException())));
        var teach = Commands.literal("teach").executes(context -> {
            var player = context.getSource().getPlayerOrException();
            player.sendSystemMessage(Component.translatable("message.vector_regnum.lesson.choose"));
            return 1;
        });
        for (Lesson value : Lesson.values()) {
            teach.then(Commands.literal(value.key)
                    .executes(context -> teach(context.getSource().getPlayerOrException(), value)));
        }
        root.then(lesson.then(teach));
    }

    private static int begin(ServerPlayer player) {
        var state = read(player);
        if (!state.getBoolean("enrolled")) {
            state.putBoolean("enrolled", true);
            write(player, state);
        }
        return show(player);
    }

    private static int show(ServerPlayer player) {
        var state = read(player);
        if (!state.getBoolean("enrolled")) {
            player.sendSystemMessage(Component.translatable("message.vector_regnum.lesson.intro"));
            return 1;
        }
        int complete = 0;
        for (Lesson lesson : Lesson.values()) {
            if (count(state, lesson) == 2) ++complete;
        }
        Lesson next = currentLesson(state);
        var verified = state.getCompound(PUBLISHED);
        int proved = 0;
        for (Lesson lesson : Lesson.values()) {
            if (count(verified, lesson) == 2) ++proved;
        }
        if (fieldworker(player)) awardComparisons(player, verified);
        player.sendSystemMessage(Component.translatable("lesson.vector_regnum.fieldwork.verified",
                proved, Lesson.values().length));
        if (proved == Lesson.values().length) {
            player.sendSystemMessage(Component.translatable("lesson.vector_regnum.fieldwork.report_prompt"));
        }
        player.sendSystemMessage(Component.translatable("message.vector_regnum.lesson.progress", complete, Lesson.values().length)
                .withStyle(ChatFormatting.AQUA));
        if (next == null) {
            player.sendSystemMessage(Component.translatable("message.vector_regnum.lesson.invent"));
        } else {
            int shownCount = count(complete == Lesson.values().length ? verified : state, next);
            player.sendSystemMessage(Component.translatable("message.vector_regnum.lesson.current", next.titleText(), shownCount, next.clueText()));
            player.sendSystemMessage(Component.translatable("message.vector_regnum.lesson.share"));
        }
        if (complete > 0) {
            var completed = Component.translatable("message.vector_regnum.lesson.copy_menu");
            boolean first = true;
            for (Lesson lesson : Lesson.values()) {
                if (count(state, lesson) != 2) continue;
                if (!first) completed.append(", ");
                first = false;
                completed.append(Component.literal(lesson.key).withStyle(style -> style
                        .withColor(ChatFormatting.AQUA)
                        .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND,
                                "/vectorregnum lesson teach " + lesson.key))));
            }
            player.sendSystemMessage(completed);
        }
        return 1;
    }

    private static int ask(ServerPlayer player) {
        Villager mentor = aimedMentor(player);
        if (mentor == null) {
            player.sendSystemMessage(Component.translatable("message.vector_regnum.lesson.no_mentor"));
            return 0;
        }
        return giveClue(player, Component.translatable("message.vector_regnum.lesson.source.mentor"), "heard_clues");
    }

    private static boolean fieldworker(ServerPlayer player) {
        return activePlayer(player) && !player.isCreative();
    }

    private static void awardComparisons(ServerPlayer player, CompoundTag verified) {
        for (Lesson lesson : Lesson.values()) {
            if (count(verified, lesson) == 2) {
                TutorialProgress.award(player, TutorialProgress.Step.FIELDWORK, lesson.key);
            }
        }
    }

    private static boolean readyToReport(CompoundTag verified) {
        for (Lesson lesson : Lesson.values()) {
            if (count(verified, lesson) != 2) return false;
        }
        return true;
    }

    private static int report(ServerPlayer player) {
        if (!fieldworker(player)) return 0;
        var state = read(player);
        var verified = state.getCompound(PUBLISHED);
        if (!state.getBoolean("enrolled") || !readyToReport(verified)) {
            player.sendSystemMessage(Component.translatable("lesson.vector_regnum.fieldwork.incomplete"));
            return 0;
        }
        if (aimedMentor(player) == null) {
            player.sendSystemMessage(Component.translatable("lesson.vector_regnum.fieldwork.no_mentor"));
            return 0;
        }
        boolean already = verified.getBoolean(REPORTED);
        if (!already) {
            verified.putBoolean(REPORTED, true);
            state.put(PUBLISHED, verified);
            write(player, state);
        }
        awardComparisons(player, verified);
        TutorialProgress.award(player, TutorialProgress.Step.FIELD_REPORT);
        player.sendSystemMessage(Component.translatable(already
                ? "lesson.vector_regnum.fieldwork.already_reported"
                : "lesson.vector_regnum.fieldwork.reported"));
        return 1;
    }

    private static int inspect(ServerPlayer player) {
        var ray = clueRay(player);
        BlockState target = ray == null || ray.hit().getType() != HitResult.Type.BLOCK
                ? null : permittedSurface(player, ray.hit().getBlockPos());
        if (!clueShelf(target)) {
            player.sendSystemMessage(Component.translatable("message.vector_regnum.lesson.no_shelf"));
            return 0;
        }
        return giveClue(player, Component.translatable("message.vector_regnum.lesson.source.library"), "found_clues");
    }

    private static int listen(ServerPlayer player) {
        if (!activePlayer(player)) return 0;
        long now = clock(player);
        LISTENERS.entrySet().removeIf(entry -> !listening(entry.getKey(), entry.getValue(), now));
        if (!LISTENERS.containsKey(player) && LISTENERS.size() >= MAX_LIVE_LISTENERS) {
            player.sendSystemMessage(Component.translatable("message.vector_regnum.lesson.busy"), true);
            return 0;
        }
        LISTENERS.put(player, new Consent(player.serverLevel().dimension(), now + CONSENT_TICKS));
        player.sendSystemMessage(Component.translatable("message.vector_regnum.lesson.listening"), true);
        return 1;
    }

    private static int stopListening(ServerPlayer player) {
        LISTENERS.remove(player);
        player.sendSystemMessage(Component.translatable("message.vector_regnum.lesson.not_listening"), true);
        return 1;
    }

    private static int showToLearner(ServerPlayer teacher) {
        if (!activePlayer(teacher)) return 0;
        var study = read(teacher);
        Lesson lesson = study.getBoolean("enrolled") ? currentLesson(study) : null;
        if (lesson == null) {
            teacher.sendSystemMessage(Component.translatable("message.vector_regnum.lesson.start_first"), true);
            return 0;
        }
        long now = clock(teacher);
        Long last = LAST_SHOWN.get(teacher);
        if (last != null && now >= last && now - last < SHOW_COOLDOWN) return 0;
        ServerPlayer learner = aimedCandidate(teacher, ServerPlayer.class,
                target -> target != teacher && activePlayer(target) && !target.isInvisibleTo(teacher));
        if (learner == null || !listening(learner, LISTENERS.get(learner), now)
                || permittedSurface(teacher, learner.blockPosition()) == null
                || permittedSurface(learner, learner.blockPosition()) == null) {
            teacher.sendSystemMessage(Component.translatable("message.vector_regnum.lesson.no_listener"), true);
            return 0;
        }

        // The receiver opted in before any clue was sent. Share only fixed public
        // instructional prose, without identity, coordinates, draft, or earned progress.
        LISTENERS.remove(learner);
        LAST_SHOWN.put(teacher, now);
        learner.sendSystemMessage(Component.translatable("message.vector_regnum.lesson.fieldwork_clue", lesson.clueText(), lesson.questionText()));
        teacher.sendSystemMessage(Component.translatable("message.vector_regnum.lesson.shared"), true);
        return 1;
    }

    private static long clock(ServerPlayer player) {
        return player.serverLevel().getServer().overworld().getGameTime();
    }

    private static boolean listening(ServerPlayer player, Consent consent, long now) {
        return player != null && consent != null && now < consent.expires()
                && activePlayer(player) && player.serverLevel().dimension().equals(consent.dimension());
    }

    @SubscribeEvent
    public static void onTeachingLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        LISTENERS.remove(event.getEntity());
        LAST_SHOWN.remove(event.getEntity());
    }

    @SubscribeEvent
    public static void onTeachingDimensionChange(PlayerEvent.PlayerChangedDimensionEvent event) {
        LISTENERS.remove(event.getEntity());
    }

    private static boolean clueShelf(BlockState state) {
        return state != null && (state.is(Blocks.BOOKSHELF)
                || state.is(Blocks.CHISELED_BOOKSHELF) && ChiseledBookShelfBlock.SLOT_OCCUPIED_PROPERTIES
                        .stream().anyMatch(state::getValue));
    }

    private static int giveClue(ServerPlayer player, Component source, String key) {
        CompoundTag state = read(player);
        Lesson next = currentLesson(state);
        if (next == null) {
            player.sendSystemMessage(Component.translatable("message.vector_regnum.lesson.different", source));
            return 1;
        }

        // Store only a bounded clue bit, not an identity, container contents, or location.
        int previous = state.getInt(key);
        int heard = previous | next.clueBit;
        if (heard != previous) {
            state.putInt(key, heard);
            write(player, state);
        }
        player.sendSystemMessage(Component.translatable("message.vector_regnum.lesson.labelled", source, next.clueText(), next.questionText()));
        if (!state.getBoolean("enrolled")) {
            player.sendSystemMessage(Component.translatable("message.vector_regnum.lesson.begin_button").withStyle(style -> style
                    .withColor(ChatFormatting.AQUA)
                    .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/vectorregnum lesson begin"))));
        }
        return 1;
    }

    private static Lesson currentLesson(CompoundTag state) {
        Lesson legacy = nextLesson(state);
        return legacy != null ? legacy : nextLesson(state.getCompound(PUBLISHED));
    }

    private static Lesson nextLesson(CompoundTag state) {
        for (Lesson lesson : Lesson.values()) {
            if (count(state, lesson) != 2) return lesson;
        }
        return null;
    }

    private static boolean activePlayer(ServerPlayer player) {
        var server = player.serverLevel().getServer();
        return server.isSameThread() && player.isAlive() && !player.isRemoved() && !player.isSpectator()
                && !player.hasDisconnected() && server.getPlayerList().getPlayer(player.getUUID()) == player;
    }

    private record ClueRay(Vec3 eye, Vec3 end, BlockHitResult hit) {}

    private static ClueRay clueRay(ServerPlayer viewer) {
        var level = viewer.serverLevel();
        if (!activePlayer(viewer)) return null;
        var eye = viewer.getEyePosition();
        var end = eye.add(viewer.getViewVector(1F).scale(CLUE_RANGE));
        var from = BlockPos.containing(eye);
        var to = BlockPos.containing(end);
        if (level.isOutsideBuildHeight(from) || level.isOutsideBuildHeight(to)
                || !level.getWorldBorder().isWithinBounds(from)
                || !level.getWorldBorder().isWithinBounds(to)) return null;
        // Check the clip and query envelope with getChunkNow before touching level data.
        int minX = (Math.min(from.getX(), to.getX()) - 1) >> 4;
        int maxX = (Math.max(from.getX(), to.getX()) + 1) >> 4;
        int minZ = (Math.min(from.getZ(), to.getZ()) - 1) >> 4;
        int maxZ = (Math.max(from.getZ(), to.getZ()) + 1) >> 4;
        for (int x = minX; x <= maxX; ++x) {
            for (int z = minZ; z <= maxZ; ++z) {
                if (level.getChunkSource().getChunkNow(x, z) == null) return null;
            }
        }

        var obstacle = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, viewer));
        return new ClueRay(eye, obstacle.getType() == HitResult.Type.MISS ? end : obstacle.getLocation(), obstacle);
    }

    private static Villager aimedMentor(ServerPlayer viewer) {
        var aimed = aimedCandidate(viewer, Villager.class,
                candidate -> candidate.isAlive() && !candidate.isBaby() && !candidate.isInvisibleTo(viewer));
        return aimed != null && eligibleMentor(viewer, aimed) ? aimed : null;
    }

    private static <T extends LivingEntity> T aimedCandidate(ServerPlayer viewer, Class<T> type,
            Predicate<? super T> eligible) {
        ClueRay ray = clueRay(viewer);
        if (ray == null) return null;
        var level = viewer.serverLevel();
        var eye = ray.eye();
        var rayEnd = ray.end();
        var residents = new ArrayList<T>();
        level.getEntities(EntityTypeTest.forClass(type), new AABB(eye, rayEnd).inflate(.25),
                eligible, residents, MAX_MENTORS);
        return residents.stream()
                .flatMap(candidate -> candidate.getBoundingBox().clip(eye, rayEnd).stream()
                        .map(hit -> Map.entry(candidate, hit.distanceToSqr(eye))))
                .min(Comparator.<Map.Entry<T, Double>>comparingDouble(Map.Entry::getValue)
                        .thenComparing(entry -> entry.getKey().getUUID()))
                .map(Map.Entry::getKey)
                .orElse(null);
    }

    private static boolean eligibleMentor(ServerPlayer player, Villager candidate) {
        var profession = candidate.getVillagerData().getProfession();
        if (profession != VillagerProfession.LIBRARIAN && profession != VillagerProfession.CARTOGRAPHER
                && profession != VillagerProfession.CLERIC) return false;
        return permittedSurface(player, candidate.blockPosition()) != null;
    }

    private static BlockState permittedSurface(ServerPlayer player, BlockPos pos) {
        var level = player.serverLevel();
        var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null || !level.getWorldBorder().isWithinBounds(pos) || level.isOutsideBuildHeight(pos))
            return null;
        var state = chunk.getBlockState(pos);
        return SpellSecurityPolicy.canModifyBlock(player, pos, state) ? state : null;
    }

    private static int teach(ServerPlayer player, Lesson lesson) {
        if (count(read(player), lesson) != 2) {
            player.sendSystemMessage(Component.translatable("message.vector_regnum.lesson.try_both"));
            return 0;
        }
        // Only this fixed clue is shareable. No names, location or observations are included.
        String language = player.clientInformation().language();
        String key = "message.vector_regnum.lesson." + lesson.key;
        String clue = PlayerText.in(language, "message.vector_regnum.lesson.clipboard", PlayerText.in(language, key + ".title"),
                PlayerText.in(language, key + ".clue"), PlayerText.in(language, key + ".question"));
        player.sendSystemMessage(Component.translatable("message.vector_regnum.lesson.copy_button").withStyle(style -> style
                .withColor(ChatFormatting.AQUA)
                .withClickEvent(new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, clue)))
                .append(Component.literal(" ").append(Component.translatable("message.vector_regnum.lesson.labelled",
                        lesson.titleText(), lesson.clueText(), lesson.questionText()))));
        return 1;
    }

    /** Outcome summary only; it cannot identify any block, actor, trace or destination. */
    public record Evidence(boolean warmed, boolean transferred, boolean lit, int motionAxis) {
        public static final Evidence NONE = new Evidence(false, false, false);

        public Evidence(boolean warmed, boolean transferred, boolean lit) {
            this(warmed, transferred, lit, 0);
        }

        public Evidence {
            if (motionAxis < -1 || motionAxis > 6) throw new IllegalArgumentException("Invalid lesson motion axis");
        }

        public Evidence merge(Evidence other) {
            // -1 retains ambiguity even if a third observation later agrees with one.
            int axis = motionAxis == 0 ? other.motionAxis : other.motionAxis == 0 || motionAxis == other.motionAxis
                    ? motionAxis : -1;
            return new Evidence(warmed || other.warmed, transferred || other.transferred, lit || other.lit, axis);
        }
    }

    /** Record a successfully settled paid personal experiment. Installed and unpaid casts are excluded by the caller. */
    static void recordExperiment(ServerPlayer player, List<SemanticInstruction> steps, Evidence evidence) {
        if (player == null || !fieldworker(player)) return;
        CompoundTag state = read(player);
        if (!state.getBoolean("enrolled")) return;
        Map<Lesson, Integer> observations = observations(steps, evidence);
        CompoundTag verified = state.getCompound(PUBLISHED);
        boolean changed = false;
        for (var sample : observations.entrySet()) {
            Lesson lesson = sample.getKey();
            int previous = state.getInt(lesson.key);
            int next = progress(previous, sample.getValue());
            if (previous != next) {
                state.putInt(lesson.key, next);
                changed = true;
            }
            int priorProof = verified.getInt(lesson.key);
            int nextProof = progress(priorProof, sample.getValue());
            if (nextProof != priorProof) {
                verified.putInt(lesson.key, nextProof);
                changed = true;
            }
        }
        if (changed) {
            state.put(PUBLISHED, verified);
            write(player, state);
            awardComparisons(player, verified);
        }
    }

    // Compare one unambiguous setup per law per settlement. Repeating an
    // identical cast or packing different steps into one cast is not a second trial.
    static Map<Lesson, Integer> observations(List<SemanticInstruction> steps, Evidence evidence) {
        var values = new EnumMap<Lesson, Integer>(Lesson.class);
        if (steps.isEmpty() || steps.size() > MAX_TRACE_STEPS) return values;
        int link = 0, axis = 0, heats = 0, transfers = 0, lights = 0, axes = 0, pushes = 0;
        boolean conditional = false;
        for (SemanticInstruction instruction : steps) {
            if (instruction.opcode() != SemanticOpcode.ENERGY) continue;
            Energy.Step step = Energy.Step.read(instruction);
            switch (step.op()) {
                case ABOVE, BELOW -> { conditional = true; continue; }
                case LINK -> { link = conditional ? 0 : step.amount(); }
                case AXIS -> { axes++; axis = conditional ? 0 : step.amount(); }
                case HEAT -> {
                    heats++;
                    if (!conditional && evidence.warmed()) values.putIfAbsent(Lesson.HEAT, step.amount());
                }
                case CONDUCT, PUMP -> {
                    transfers++;
                    if (!conditional && evidence.transferred() && link != 0) values.putIfAbsent(Lesson.FLOW, link);
                }
                case BEAM, RADIATE -> {
                    lights++;
                    if (!conditional && evidence.lit()) values.putIfAbsent(Lesson.LIGHT, step.amount());
                }
                case FORCE, THRUST, GRAVITY -> {
                    pushes++;
                    if (!conditional && axis > 0 && axis == evidence.motionAxis())
                        values.putIfAbsent(Lesson.MOTION, axis);
                }
                case DRAG, SPIN, CAPTURE, DRIVE -> pushes++;
                default -> {}
            }
            conditional = false;
        }
        // Aggregate publication evidence cannot assign output to any one operation
        // in an ambiguous design. A transfer may itself change the focus heat.
        if (heats != 1 || transfers > 0) values.remove(Lesson.HEAT);
        if (transfers != 1) values.remove(Lesson.FLOW);
        if (lights != 1) values.remove(Lesson.LIGHT);
        if (pushes != 1 || axes != 1) values.remove(Lesson.MOTION);
        return values;
    }

    // Zero = no trial; positive = first setting; -1 = comparison complete.
    static int progress(int previous, int sample) {
        if (sample < 1 || sample > Energy.Op.BEAM.max || previous == -1) return previous;
        if (previous < 1 || previous > Energy.Op.BEAM.max) return sample;
        return previous == sample ? previous : -1;
    }

    private static int count(CompoundTag state, Lesson lesson) {
        int value = state.getInt(lesson.key);
        return value == -1 ? 2 : (value > 0 && value <= Energy.Op.BEAM.max ? 1 : 0);
    }

    private static CompoundTag read(ServerPlayer player) {
        return player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getCompound(DATA_KEY);
    }

    private static void write(ServerPlayer player, CompoundTag state) {
        var root = player.getPersistentData();
        var persisted = root.getCompound(Player.PERSISTED_NBT_TAG);
        persisted.put(DATA_KEY, state);
        root.put(Player.PERSISTED_NBT_TAG, persisted);
    }

    enum Lesson {
        HEAT(1, "heat", "Warm a sample",
                "Aim at a solid plate you can change. Run a heat circle, let it cool, then change the input and repeat.",
                "What stays the same when you only change the input?"),
        FLOW(2, "flow", "Make heat take another route",
                "Warm a plate beside two receiving blocks. Send heat down one link, then change the link to its other side.",
                "What changed when the destination changed?"),
        LIGHT(4, "light", "Compare two light outputs",
                "Try a beam or release stored heat as light. Leave an empty permitted face and vary the requested budget.",
                "How might you test a piece of glass without changing the budget?"),
        MOTION(8, "motion", "Move yourself in two directions",
                "Clear space around yourself. Try one immediate self push on a fixed axis, then another. Count only a push that actually changes your motion.",
                "How could you show a friend that the axis, not the name, determines the push?");

        final int clueBit;
        final String key, title, clue, question;

        Lesson(int clueBit, String key, String title, String clue, String question) {
            this.clueBit = clueBit;
            this.key = key;
            this.title = title;
            this.clue = clue;
            this.question = question;
        }

        Component titleText() {
            return Component.translatable("message.vector_regnum.lesson." + key + ".title");
        }

        Component clueText() {
            return Component.translatable("message.vector_regnum.lesson." + key + ".clue");
        }

        Component questionText() {
            return Component.translatable("message.vector_regnum.lesson." + key + ".question");
        }
    }
}
