package vectorregnum.neoforge;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import vectorregnum.core.Sigil;
import vectorregnum.neoforge.master.MasterAccess;
import vectorregnum.core.circle.SpellMedium;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.casting.ReagentKind;
import vectorregnum.core.effect.PersistentEffectContract;
import vectorregnum.core.ritual.CooperativeRitual;
import vectorregnum.core.automation.AutomationRule;
import vectorregnum.neoforge.automation.AutomationContent;
import vectorregnum.neoforge.automation.AutomationRelayBlockEntity;
import vectorregnum.neoforge.automation.RelayLinking;
import vectorregnum.neoforge.effect.PersistentEffectService;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;
import vectorregnum.neoforge.progression.ManaAffinity;
import vectorregnum.neoforge.progression.ProgressionContent;
import vectorregnum.neoforge.progression.ProgressionSpellLibrary;
import vectorregnum.neoforge.progression.SpellDefinition;
import vectorregnum.neoforge.ritual.CooperativeRitualService;

import java.util.List;
import java.util.Map;

public final class VectorRegnumCommands {
    private VectorRegnumCommands() {
    }

    public static void register(RegisterCommandsEvent event) {
        register(event.getDispatcher());
    }

    private static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        var root = Commands.literal("vectorregnum")
                .executes(context -> status(context.getSource()));

        // Ready-made spells and demonstrations skip the circle a player has to write, so they are for testing.
        var cast = Commands.literal("cast").requires(source -> source.hasPermission(2));
        for (Map.Entry<String, List<Sigil>> entry : SpellPresets.CASTABLE.entrySet()) {
            cast.then(Commands.literal(entry.getKey())
                    .executes(context -> cast(context.getSource(), entry.getValue(), true)));
        }

        var miscast = Commands.literal("miscast")
                .requires(source -> source.hasPermission(2));
        for (Map.Entry<String, List<Sigil>> entry : SpellPresets.MISCASTS.entrySet()) {
            miscast.then(Commands.literal(entry.getKey())
                    .executes(context -> cast(context.getSource(), entry.getValue(), true)));
        }

        root.then(cast);
        root.then(miscast);
        var mana = Commands.literal("mana")
                .executes(context -> status(context.getSource()))
                .then(Commands.literal("refill")
                        .requires(source -> source.hasPermission(2))
                        .executes(context -> refill(context.getSource())))
                .then(Commands.literal("give_source")
                        .requires(source -> source.hasPermission(2))
                        .executes(context -> giveSource(context.getSource())));
        var attune = Commands.literal("attune");
        for (ManaAffinity affinity : ManaAffinity.channelValues()) {
            attune.then(Commands.literal(affinity.name().toLowerCase())
                    .executes(context -> attune(context.getSource(), affinity)));
        }
        mana.then(attune);
        // Players are born with their element. Only whoever runs the server may change it.
        var nature = Commands.argument("player", EntityArgument.player());
        for (var element : vectorregnum.core.Element.values()) if (element.isNatural())
            nature.then(Commands.literal(element.id()).executes(context -> nature(context.getSource(), EntityArgument.getPlayer(context, "player"), element)));
        mana.then(Commands.literal("nature").requires(source -> source.hasPermission(2)).then(nature));
        root.then(mana);
        root.then(Commands.literal("effect")
                .executes(context -> effectStatus(context.getSource()))
                .then(Commands.literal("status")
                        .executes(context -> effectStatus(context.getSource()))));
        root.then(Commands.literal("give_tome")
                .requires(source -> source.hasPermission(2))
                .executes(context -> giveTome(context.getSource())));
        root.then(Commands.literal("master").requires(MasterAccess::allowed)
                .executes(ctx -> MasterAccess.open(ctx.getSource(), 0, ""))
                .then(Commands.argument("page", IntegerArgumentType.integer(0))
                        .executes(ctx -> MasterAccess.open(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "page"), ""))
                        .then(Commands.argument("query", StringArgumentType.greedyString())
                                .executes(ctx -> MasterAccess.open(ctx.getSource(),
                                        IntegerArgumentType.getInteger(ctx, "page"),
                                        StringArgumentType.getString(ctx, "query"))))));
        root.then(Commands.literal("guide")
                .executes(context -> giveGuide(context.getSource())));
        ExperimentBench.register(root);
        TeachingLessons.register(root);
        ResearchJournal.register(root);
        root.then(circleCommands());
        var casting = Commands.literal("casting").executes(context -> casting(context.getSource()))
                .then(Commands.literal("ask").executes(context -> {
                    vectorregnum.neoforge.channel.Channels.offer(context.getSource().getPlayerOrException());
                    return 1;
                }))
                .then(Commands.literal("take_off").executes(context -> {
                    vectorregnum.neoforge.channel.Channels.takeOff(context.getSource().getPlayerOrException());
                    return 1;
                }))
                .then(Commands.literal("forget").requires(source -> source.hasPermission(2)).executes(context -> {
                    vectorregnum.neoforge.channel.Channels.forget(context.getSource().getPlayerOrException());
                    return 1;
                }));
        for (var type : vectorregnum.core.casting.CastingType.values()) casting.then(Commands.literal("choose").then(Commands.literal(type.id()).executes(context -> {
            if (vectorregnum.neoforge.channel.Channels.choose(context.getSource().getPlayerOrException(), type)) return 1;
            context.getSource().sendFailure(Component.translatable("message.vector_regnum.casting_type.already"));
            return 0;
        })));
        root.then(casting);
        root.then(reagentCommands());
        root.then(ritualCommands());
        root.then(libraryCommands());
        root.then(vmCommands());
        root.then(automationCommands());
        root.then(Commands.literal("devkit")
                .requires(source -> source.hasPermission(2))
                .executes(context -> devkit(context.getSource())));
        root.then(Commands.literal("showcase")
                .requires(source -> source.hasPermission(2))
                .executes(context -> showcase(context.getSource()))
                .then(Commands.literal("signs").executes(context -> showSigns(context.getSource())))
                .then(Commands.literal("crowd").then(Commands.argument("stage", com.mojang.brigadier.arguments.IntegerArgumentType.integer(0, 3))
                        .executes(context -> showCrowd(context.getSource(), com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(context, "stage"))))));
        dispatcher.register(root);
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack>
            circleCommands() {
        var circle = Commands.literal("circle")
                .executes(context -> showCircle(context.getSource()));
        circle.then(Commands.literal("new")
                .then(Commands.argument("id", StringArgumentType.word())
                        .executes(context -> newCircle(context.getSource(),
                                StringArgumentType.getString(context, "id")))));
        circle.then(Commands.literal("starter")
                .executes(context -> starterCircle(context.getSource())));
        circle.then(Commands.literal("vm_starter")
                .executes(context -> vmStarterCircle(context.getSource())));
        circle.then(Commands.literal("show")
                .executes(context -> showCircle(context.getSource())));
        circle.then(Commands.literal("compile")
                .executes(context -> compileCircle(context.getSource())));
        circle.then(Commands.literal("cast")
                .executes(context -> castCircle(context.getSource())));
        circle.then(Commands.literal("ritual")
                .executes(context -> ritualCircle(context.getSource())));
        var quote = Commands.literal("quote");
        for (CastingMethod method : CastingMethod.values()) {
            quote.then(Commands.literal(method.stableId())
                    .executes(context -> quoteCircle(context.getSource(), method)));
        }
        circle.then(quote);
        circle.then(Commands.literal("undo")
                .executes(context -> undoCircle(context.getSource())));
        circle.then(Commands.literal("place")
                .then(Commands.argument("ring", IntegerArgumentType.integer(0, 15))
                        .then(Commands.argument("slot", IntegerArgumentType.integer(0, 63))
                                .then(Commands.argument("sigil", StringArgumentType.word())
                                        .executes(context -> placeSigil(context.getSource(),
                                                IntegerArgumentType.getInteger(context, "ring"),
                                                IntegerArgumentType.getInteger(context, "slot"),
                                                StringArgumentType.getString(context, "sigil")))))));
        circle.then(Commands.literal("parameter")
                .then(Commands.argument("ring", IntegerArgumentType.integer(0, 15))
                        .then(Commands.argument("slot", IntegerArgumentType.integer(0, 63))
                                .then(Commands.argument("number", StringArgumentType.word())
                                        .executes(context -> parameterize(context.getSource(),
                                                IntegerArgumentType.getInteger(context, "ring"),
                                                IntegerArgumentType.getInteger(context, "slot"),
                                                StringArgumentType.getString(context, "number")))))));
        circle.then(Commands.literal("params")
                .then(Commands.argument("ring", IntegerArgumentType.integer(0, 15))
                        .then(Commands.argument("slot", IntegerArgumentType.integer(0, 63))
                                .then(Commands.argument("values", StringArgumentType.greedyString())
                                        .executes(context -> parameterizeValues(context.getSource(),
                                                IntegerArgumentType.getInteger(context, "ring"),
                                                IntegerArgumentType.getInteger(context, "slot"),
                                                StringArgumentType.getString(context, "values")))))));
        circle.then(Commands.literal("remove")
                .then(Commands.argument("ring", IntegerArgumentType.integer(0, 15))
                        .then(Commands.argument("slot", IntegerArgumentType.integer(0, 63))
                                .executes(context -> removeSigil(context.getSource(),
                                        IntegerArgumentType.getInteger(context, "ring"),
                                        IntegerArgumentType.getInteger(context, "slot"))))));
        circle.then(Commands.literal("size")
                .then(Commands.argument("rings", IntegerArgumentType.integer(1, 16))
                        .then(Commands.argument("slots", IntegerArgumentType.integer(1, 64))
                                .executes(context -> resizeCircle(context.getSource(),
                                        IntegerArgumentType.getInteger(context, "rings"),
                                        IntegerArgumentType.getInteger(context, "slots"))))));
        circle.then(Commands.literal("open")
                .then(Commands.argument("ring", IntegerArgumentType.integer(0, 15))
                        .then(Commands.argument("slot", IntegerArgumentType.integer(0, 63))
                                .executes(context -> openNested(context.getSource(),
                                        IntegerArgumentType.getInteger(context, "ring"),
                                        IntegerArgumentType.getInteger(context, "slot"))))));
        var bind = Commands.literal("bind");
        for (SpellMedium medium : SpellMedium.values()) {
            bind.then(Commands.literal(medium.name().toLowerCase())
                    .executes(context -> bindMedium(context.getSource(), medium)));
        }
        circle.then(bind);
        circle.then(Commands.literal("carve")
                .then(Commands.argument("radius", IntegerArgumentType.integer(vectorregnum.core.casting.Carving.LEAST, vectorregnum.core.casting.Carving.MOST))
                        .executes(context -> carve(context.getSource(), IntegerArgumentType.getInteger(context, "radius")))));
        return circle;
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack>
            reagentCommands() {
        var reagents = Commands.literal("reagents")
                .executes(context -> reagentStatus(context.getSource()))
                .then(Commands.literal("clear")
                        .executes(context -> clearReagents(context.getSource())));
        var stage = Commands.literal("stage");
        for (ReagentKind kind : ReagentKind.values()) {
            stage.then(Commands.literal(kind.stableId())
                    .then(Commands.argument("count", IntegerArgumentType.integer(1, 64))
                            .executes(context -> stageReagent(context.getSource(), kind,
                                    IntegerArgumentType.getInteger(context, "count")))));
        }
        stage.then(Commands.literal("offering")
                .then(Commands.argument("count", IntegerArgumentType.integer(1, 64))
                        .executes(context -> stageOffering(context.getSource(),
                                IntegerArgumentType.getInteger(context, "count")))));
        reagents.then(stage);
        return reagents;
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack>
            ritualCommands() {
        var ritual = Commands.literal("ritual")
                .executes(context -> ritualStatus(context.getSource()));
        var create = Commands.literal("create");
        for (CooperativeRitual.Mode mode : CooperativeRitual.Mode.values()) {
            create.then(Commands.literal(mode.stableId())
                    .then(termsArguments(context -> createRitual(context.getSource(), mode,
                            DoubleArgumentType.getDouble(context, "max_mana"),
                            IntegerArgumentType.getInteger(context, "max_reagents"),
                            DoubleArgumentType.getDouble(context, "max_upkeep")))));
        }
        ritual.then(create);
        ritual.then(Commands.literal("invite")
                .then(Commands.argument("id", StringArgumentType.word())
                        .then(Commands.argument("player", EntityArgument.player())
                                .then(termsArguments(context -> inviteRitual(context.getSource(),
                                        StringArgumentType.getString(context, "id"),
                                        EntityArgument.getPlayer(context, "player"),
                                        DoubleArgumentType.getDouble(context, "max_mana"),
                                        IntegerArgumentType.getInteger(context, "max_reagents"),
                                        DoubleArgumentType.getDouble(context, "max_upkeep")))))));
        ritual.then(ritualIdCommand("approve", (player, id) ->
                CooperativeRitualService.approve(player, id)));
        ritual.then(ritualIdCommand("decline", (player, id) ->
                CooperativeRitualService.decline(player, id)));
        ritual.then(ritualIdCommand("cancel", (player, id) ->
                CooperativeRitualService.cancel(player, id)));
        ritual.then(ritualIdCommand("start", (player, id) ->
                CooperativeRitualService.start(player, id)));
        ritual.then(Commands.literal("status")
                .executes(context -> ritualStatus(context.getSource())));
        return ritual;
    }

    private static com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack, Double>
            termsArguments(com.mojang.brigadier.Command<CommandSourceStack> command) {
        return Commands.argument("max_mana", DoubleArgumentType.doubleArg(0.0,
                        CooperativeRitual.MAX_COMMITMENT_MANA))
                .then(Commands.argument("max_reagents", IntegerArgumentType.integer(0,
                                CooperativeRitual.MAX_COMMITMENT_REAGENTS))
                        .then(Commands.argument("max_upkeep", DoubleArgumentType.doubleArg(0.0,
                                        CooperativeRitual.MAX_COMMITMENT_MANA))
                                .executes(command)));
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack>
            ritualIdCommand(String literal, RitualCommand command) {
        return Commands.literal(literal)
                .then(Commands.argument("id", StringArgumentType.word())
                        .executes(context -> {
                            ServerPlayer player = targetPlayer(context.getSource());
                            if (player == null) return noPlayer(context.getSource());
                            return command.run(player, StringArgumentType.getString(context, "id"))
                                    ? 1 : 0;
                        }));
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack>
            libraryCommands() {
        var library = Commands.literal("library")
                .executes(context -> listLibrary(context.getSource()))
                .then(Commands.literal("list")
                        .executes(context -> listLibrary(context.getSource())));
        var cast = Commands.literal("cast");
        var template = Commands.literal("template").requires(MasterAccess::allowed);
        for (var spell : ProgressionSpellLibrary.ALL) {
            cast.then(Commands.literal(spell.id())
                    .executes(context -> castLibrary(context.getSource(), spell)));
            template.then(Commands.literal(spell.id())
                    .executes(context -> LibraryDesignAccess.installTemplate(context.getSource(), spell) ? 1 : 0));
        }
        return library.then(cast).then(template);
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack>
            vmCommands() {
        return Commands.literal("vm").requires(source -> source.hasPermission(2))
                .then(Commands.literal("demo")
                        .executes(context -> vmDemo(context.getSource())))
                .then(Commands.literal("probe")
                        .executes(context -> vmProbe(context.getSource())))
                .then(Commands.literal("control_demo")
                        .executes(context -> vmControlDemo(context.getSource())));
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack>
            automationCommands() {
        var automation = Commands.literal("automation")
                .then(Commands.literal("give")
                        .requires(source -> source.hasPermission(2))
                        .executes(context -> giveAutomationRelay(context.getSource())))
                .then(Commands.literal("program")
                        .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                .executes(context -> programAutomation(context.getSource(),
                                        BlockPosArgument.getBlockPos(context, "pos")))))
                .then(Commands.literal("trigger")
                        .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                .executes(context -> triggerAutomation(context.getSource(),
                                        BlockPosArgument.getBlockPos(context, "pos")))))
                .then(Commands.literal("inspect")
                        .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                .executes(context -> inspectAutomation(context.getSource(),
                                        BlockPosArgument.getBlockPos(context, "pos")))));
        automation.then(Commands.literal("link")
                        .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                .then(Commands.literal("held").executes(context -> relinkAutomation(context.getSource(),
                                        BlockPosArgument.getBlockPos(context, "pos"), (player, relay) ->
                                                RelayLinking.linkHeld(player, relay, player.getMainHandItem()))))
                                .then(Commands.argument("target", BlockPosArgument.blockPos())
                                        .executes(context -> {
                                            var target = BlockPosArgument.getBlockPos(context, "target");
                                            return relinkAutomation(context.getSource(),
                                                    BlockPosArgument.getBlockPos(context, "pos"), (player, relay) ->
                                                            RelayLinking.link(player, relay, target));
                                        }))))
                .then(Commands.literal("unlink")
                        .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                .executes(context -> relinkAutomation(context.getSource(),
                                        BlockPosArgument.getBlockPos(context, "pos"), RelayLinking::unlink))));
        var rule = Commands.literal("rule");
        for (AutomationRule.TriggerMode mode : AutomationRule.TriggerMode.values()) {
            rule.then(Commands.literal(mode.name().toLowerCase())
                    .then(Commands.argument("pos", BlockPosArgument.blockPos())
                            .then(Commands.argument("threshold",
                                    IntegerArgumentType.integer(1, 15))
                                    .then(Commands.argument("cooldown",
                                            IntegerArgumentType.integer(1,
                                                    AutomationRule.MAX_COOLDOWN_TICKS))
                                            .executes(context -> configureAutomationRule(
                                                    context.getSource(),
                                                    BlockPosArgument.getBlockPos(context, "pos"),
                                                    mode,
                                                    IntegerArgumentType.getInteger(context,
                                                            "threshold"),
                                                    IntegerArgumentType.getInteger(context,
                                                            "cooldown")))))));
        }
        automation.then(rule);
        return automation;
    }

    private static int cast(CommandSourceStack source, List<Sigil> spell, boolean chargeMana) {
        ServerPlayer player = targetPlayer(source);
        if (player == null) return noPlayer(source);
        return CastService.cast(player, spell, chargeMana) instanceof vectorregnum.core.CastResult.Success
                ? 1 : 0;
    }

    /** The quiet signs of the world in two rows on the floor ahead. Only a picture: no block changes. */
    private static int showSigns(CommandSourceStack source) {
        ServerPlayer player = targetPlayer(source);
        if (player == null) return noPlayer(source);
        var world = player.serverLevel();
        var ahead = player.getDirection();
        var kinds = vectorregnum.neoforge.presentation.WorldSignPayload.Kind.values();
        for (int i = 0; i < kinds.length; i++) {
            var kind = kinds[i];
            var floor = net.minecraft.world.phys.Vec3.atBottomCenterOf(player.blockPosition().relative(ahead, 3 + i / 4 * 2).relative(ahead.getClockWise(), i % 4 * 2 - 3));
            boolean whole = kind == vectorregnum.neoforge.presentation.WorldSignPayload.Kind.BOILED || kind == vectorregnum.neoforge.presentation.WorldSignPayload.Kind.MELTED;
            vectorregnum.neoforge.presentation.ServerTraces.sign(world, kind, kind.shown(), whole ? floor.add(0, .5, 0) : floor, net.minecraft.core.Direction.UP, whole ? 1 : .7);
        }
        return kinds.length;
    }

    /**
     * Every mob near the player seems to cast at once, to measure what a crowd costs to draw. Nothing is cast and nobody pays.
     *
     * @param stage 0 gathers mana, 1 lets the spells fly, 2 lets them strike
     */
    private static int showCrowd(CommandSourceStack source, int stage) {
        ServerPlayer player = targetPlayer(source);
        if (player == null) return noPlayer(source);
        var world = player.serverLevel();
        var elements = vectorregnum.core.presentation.PresentationElement.values();
        var bodies = world.getEntitiesOfClass(net.minecraft.world.entity.Mob.class, player.getBoundingBox().inflate(48));
        for (int i = 0; i < bodies.size(); i++) {
            var body = bodies.get(i);
            var element = elements[i % elements.length];
            var way = body.getLookAngle();
            long id = body.getUUID().getLeastSignificantBits() & Long.MAX_VALUE;
            java.util.function.BiConsumer<vectorregnum.neoforge.presentation.CastStagePayload.Stage, Integer> tell = (what, ticks) ->
                    vectorregnum.neoforge.presentation.ServerTraces.stage(world, new vectorregnum.neoforge.presentation.CastStagePayload(id, body.getUUID(), what, element,
                            what == vectorregnum.neoforge.presentation.CastStagePayload.Stage.LANDED ? body.getEyePosition().add(way.scale(8)) : body.getEyePosition(),
                            way.scale(.4), .8F, .3F, 0, ticks));
            switch (stage) {
                case 0 -> {
                    tell.accept(vectorregnum.neoforge.presentation.CastStagePayload.Stage.WIND_UP, 40);
                    if (i % 2 == 0) SpellAuras.barrier(body, 24, element, 100);
                }
                case 1 -> {
                    tell.accept(vectorregnum.neoforge.presentation.CastStagePayload.Stage.RELEASED, 0);
                    tell.accept(vectorregnum.neoforge.presentation.CastStagePayload.Stage.FLIGHT, 20);
                }
                case 3 -> linked(world, bodies, i, element);
                default -> {
                    tell.accept(vectorregnum.neoforge.presentation.CastStagePayload.Stage.LANDED, 0);
                    SpellBursts.escaped(id, world, body.getEyePosition().add(way.scale(8)), element, 2);
                }
            }
        }
        return bodies.size();
    }

    /** One tick of a body that holds the next one, shines a light and now and then strikes three others at once. Run it every tick. */
    private static void linked(net.minecraft.server.level.ServerLevel world, java.util.List<net.minecraft.world.entity.Mob> bodies, int i,
            vectorregnum.core.presentation.PresentationElement element) {
        var body = bodies.get(i);
        var next = bodies.get((i + 1) % bodies.size());
        if (next == body) return;
        vectorregnum.neoforge.presentation.ServerTraces.hold(world, body, next, next.getBoundingBox().getCenter(), .7, i % 3 == 2);
        if (world.getGameTime() % 5 != 0) return;
        var eye = body.getEyePosition();
        var end = eye.add(body.getLookAngle().scale(12));
        vectorregnum.neoforge.presentation.ServerTraces.optical(world, new vectorregnum.core.physics.Optics.Trace(java.util.List.of(
                new vectorregnum.core.physics.Optics.Segment(new vectorregnum.core.vm2.Vector3(eye.x, eye.y, eye.z), new vectorregnum.core.vm2.Vector3(end.x, end.y, end.z), 48,
                        vectorregnum.core.physics.Optics.Material.AIR)), 0, 0, 0, 0, 0, vectorregnum.core.physics.Optics.Stop.RANGE));
        if (world.getGameTime() % 20 != 0) return;
        var ends = new java.util.ArrayList<vectorregnum.neoforge.presentation.SpellLinkPayload.End>();
        for (int other = 2; other < 5; other++) {
            var struck = bodies.get((i + other) % bodies.size());
            ends.add(new vectorregnum.neoforge.presentation.SpellLinkPayload.End(struck.getId(), struck.getBoundingBox().getCenter(), .6F));
        }
        net.neoforged.neoforge.network.PacketDistributor.sendToPlayersInDimension(world, new vectorregnum.neoforge.presentation.SpellLinkPayload(
                vectorregnum.neoforge.presentation.ServerTraces.nextInstanceId(), vectorregnum.neoforge.presentation.SpellLinkPayload.Kind.STRUCK, element, body.getId(), eye, ends));
    }

    private static int showcase(CommandSourceStack source) {
        ServerPlayer player = targetPlayer(source);
        if (player == null) return noPlayer(source);
        SpellVisualManager.startShowcase(player);
        CastService.cast(player, SpellPresets.FIREBOLT, false);
        CastService.cast(player, SpellPresets.ICE_NOVA, false);
        player.sendSystemMessage(Component.literal("VECTOR-REGNUM • VISUAL COMPILATION")
                .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD), false);
        return 1;
    }

    private static int casting(CommandSourceStack source) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        var player = source.getPlayerOrException();
        var type = vectorregnum.neoforge.channel.Channels.of(player).type();
        var conduit = vectorregnum.neoforge.channel.Channels.conduit(player);
        player.sendSystemMessage(Component.translatable("message.vector_regnum.casting_type.status",
                Component.translatable("casting_type.vector_regnum." + type.map(vectorregnum.core.casting.CastingType::id).orElse("none")),
                String.format(java.util.Locale.ROOT, "%.1f", conduit.ticks(100) / 20), String.format(java.util.Locale.ROOT, "%.1f", conduit.ticks(2_500) / 20),
                String.format(java.util.Locale.ROOT, "%.0f", conduit.heat())).withStyle(ChatFormatting.AQUA), false);
        return 1;
    }

    private static int status(CommandSourceStack source) {
        ServerPlayer player = targetPlayer(source);
        if (player == null) {
            source.sendSuccess(() -> Component.literal("Vector-Regnum is loaded; use a live player to view mana"), false);
            return 1;
        }
        player.sendSystemMessage(Component.translatable("message.vector_regnum.status.mana",
                        String.format(java.util.Locale.ROOT, "%.2f", ManaData.available(player)),
                        String.format(java.util.Locale.ROOT, "%.2f", ManaData.capacity(player)),
                        Component.translatable("message.vector_regnum.element_word." + ManaData.naturalElement(player).id()),
                        Component.translatable("message.vector_regnum.element_word." + ManaData.channelAffinity(player).name().toLowerCase(java.util.Locale.ROOT)))
                .withStyle(ChatFormatting.AQUA), false);
        BlockPos crystal = ManaData.attunedSource(player);
        if (crystal != null) {
            player.sendSystemMessage(Component.translatable("message.vector_regnum.status.crystal",
                            String.valueOf(ManaData.attunedDimension(player)), crystal.toShortString())
                    .withStyle(ChatFormatting.GRAY), false);
        }
        return 1;
    }

    private static int effectStatus(CommandSourceStack source) {
        ServerPlayer player = targetPlayer(source);
        if (player == null) return noPlayer(source);
        List<PersistentEffectContract> effects = PersistentEffectService.ownedBy(player);
        if (effects.isEmpty()) {
            player.sendSystemMessage(Component.translatable("message.vector_regnum.effect.none")
                    .withStyle(ChatFormatting.GRAY), false);
            return 1;
        }
        long now = player.serverLevel().getGameTime();
        player.sendSystemMessage(Component.translatable("message.vector_regnum.effect.header", effects.size())
                .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD), false);
        for (PersistentEffectContract effect : effects) {
            long remaining = Math.max(0L, effect.effectiveDeadlineTick() - now);
            player.sendSystemMessage(Component.translatable("message.vector_regnum.effect.entry",
                            effect.effectId().toString().substring(0, 8),
                            effect.state().name().toLowerCase(java.util.Locale.ROOT),
                            effect.handles().size(), remaining,
                            String.format(java.util.Locale.ROOT, "%.2f", effect.prepaidUpkeep()))
                    .withStyle(effect.state() == PersistentEffectContract.State.ACTIVE
                            ? ChatFormatting.AQUA : ChatFormatting.LIGHT_PURPLE), false);
        }
        return effects.size();
    }

    private static int refill(CommandSourceStack source) {
        ServerPlayer player = targetPlayer(source);
        if (player == null) return noPlayer(source);
        ManaData.refill(player);
        player.sendSystemMessage(Component.literal("Development refill restored the channel to capacity")
                .withStyle(ChatFormatting.GREEN), false);
        return 1;
    }

    private static int giveSource(CommandSourceStack source) {
        ServerPlayer player = targetPlayer(source);
        if (player == null) return noPlayer(source);
        player.getInventory().placeItemBackInInventory(new ItemStack(ProgressionContent.manaCrystalNodeItem()));
        player.getInventory().placeItemBackInInventory(new ItemStack(ProgressionContent.manaCrystalShard(), 8));
        player.sendSystemMessage(Component.literal("Received an immovable source node and 8 capacity shards")
                .withStyle(ChatFormatting.GOLD), false);
        return 1;
    }

    private static int nature(CommandSourceStack source, ServerPlayer player, vectorregnum.core.Element element) {
        ManaData.setNaturalElement(player, element);
        source.sendSuccess(() -> Component.translatable("message.vector_regnum.nature.set", player.getDisplayName(),
                Component.translatable("message.vector_regnum.element_word." + element.id())), true);
        return 1;
    }

    private static int attune(CommandSourceStack source, ManaAffinity affinity) {
        ServerPlayer player = targetPlayer(source);
        if (player == null) return noPlayer(source);
        ManaData.setChannelAffinity(player, affinity);
        player.sendSystemMessage(Component.translatable("message.vector_regnum.attune.tuned", Component.translatable("message.vector_regnum.element_word." + affinity.name().toLowerCase(java.util.Locale.ROOT)))
                .withStyle(ChatFormatting.AQUA), false);
        return 1;
    }

    private static int newCircle(CommandSourceStack source, String id) {
        ServerPlayer player = targetPlayer(source);
        if (player == null) return noPlayer(source);
        try {
            CircleAuthoringService.newCircle(player, id);
            return 1;
        } catch (IllegalArgumentException exception) {
            player.sendSystemMessage(PlayerText.of(exception.getMessage()).copy().withStyle(ChatFormatting.RED), false);
            return 0;
        }
    }

    private static int starterCircle(CommandSourceStack source) {
        ServerPlayer player = targetPlayer(source);
        if (player == null) return noPlayer(source);
        CircleAuthoringService.loadStarter(player);
        return 1;
    }

    private static int vmStarterCircle(CommandSourceStack source) {
        ServerPlayer player = targetPlayer(source);
        if (player == null) return noPlayer(source);
        CircleAuthoringService.loadVmStarter(player);
        return 1;
    }

    private static int showCircle(CommandSourceStack source) {
        ServerPlayer player = targetPlayer(source);
        if (player == null) return noPlayer(source);
        CircleAuthoringService.show(player);
        return 1;
    }

    private static int compileCircle(CommandSourceStack source) {
        ServerPlayer player = targetPlayer(source);
        if (player == null) return noPlayer(source);
        return CircleAuthoringService.compile(player).hasErrors() ? 0 : 1;
    }

    private static int castCircle(CommandSourceStack source) {
        ServerPlayer player = targetPlayer(source);
        return player != null && CircleAuthoringService.cast(player) ? 1 : noPlayerIfNull(source, player);
    }

    private static int ritualCircle(CommandSourceStack source) {
        ServerPlayer player = targetPlayer(source);
        return player != null && CircleAuthoringService.ritual(player)
                ? 1 : noPlayerIfNull(source, player);
    }

    private static int quoteCircle(CommandSourceStack source, CastingMethod method) {
        ServerPlayer player = targetPlayer(source);
        return player != null && CircleAuthoringService.quote(player, method).isPresent()
                ? 1 : noPlayerIfNull(source, player);
    }

    private static int reagentStatus(CommandSourceStack source) {
        ServerPlayer player = targetPlayer(source);
        if (player == null) return noPlayer(source);
        CastingResourceService.reportStaged(player);
        return 1;
    }

    private static int stageReagent(CommandSourceStack source, ReagentKind kind, int count) {
        ServerPlayer player = targetPlayer(source);
        return player != null && CastingResourceService.stage(player, kind, count)
                ? 1 : noPlayerIfNull(source, player);
    }

    private static int stageOffering(CommandSourceStack source, int count) {
        ServerPlayer player = targetPlayer(source);
        return player != null && CastingResourceService.stageOffering(player, count)
                ? 1 : noPlayerIfNull(source, player);
    }

    private static int clearReagents(CommandSourceStack source) {
        ServerPlayer player = targetPlayer(source);
        if (player == null) return noPlayer(source);
        CastingResourceService.clearStaged(player);
        return 1;
    }

    private static int createRitual(CommandSourceStack source, CooperativeRitual.Mode mode,
            double maxMana, int maxReagents, double maxUpkeep) {
        ServerPlayer player = targetPlayer(source);
        if (player == null) return noPlayer(source);
        try {
            return CooperativeRitualService.create(player, mode,
                    new CooperativeRitual.Terms(maxMana, maxReagents, maxUpkeep)).isPresent() ? 1 : 0;
        } catch (IllegalArgumentException exception) {
            source.sendFailure(PlayerText.of(exception.getMessage()));
            return 0;
        }
    }

    private static int inviteRitual(CommandSourceStack source, String id,
            ServerPlayer contributor, double maxMana, int maxReagents, double maxUpkeep) {
        ServerPlayer leader = targetPlayer(source);
        if (leader == null) return noPlayer(source);
        try {
            return CooperativeRitualService.invite(leader, id, contributor,
                    new CooperativeRitual.Terms(maxMana, maxReagents, maxUpkeep)) ? 1 : 0;
        } catch (IllegalArgumentException exception) {
            source.sendFailure(PlayerText.of(exception.getMessage()));
            return 0;
        }
    }

    private static int ritualStatus(CommandSourceStack source) {
        ServerPlayer player = targetPlayer(source);
        return player == null ? noPlayer(source) : CooperativeRitualService.status(player);
    }

    private static int undoCircle(CommandSourceStack source) {
        ServerPlayer player = targetPlayer(source);
        return player != null && CircleAuthoringService.undo(player) ? 1 : noPlayerIfNull(source, player);
    }

    private static int placeSigil(CommandSourceStack source, int ring, int slot, String sigil) {
        ServerPlayer player = targetPlayer(source);
        return player != null && CircleAuthoringService.place(player, ring, slot, sigil)
                ? 1 : noPlayerIfNull(source, player);
    }

    private static int parameterize(CommandSourceStack source, int ring, int slot, String number) {
        ServerPlayer player = targetPlayer(source);
        return player != null && CircleAuthoringService.parameterize(player, ring, slot, number)
                ? 1 : noPlayerIfNull(source, player);
    }

    private static int parameterizeValues(
            CommandSourceStack source, int ring, int slot, String values) {
        ServerPlayer player = targetPlayer(source);
        return player != null && CircleAuthoringService.parameterizeValues(player, ring, slot, values)
                ? 1 : noPlayerIfNull(source, player);
    }

    private static int removeSigil(CommandSourceStack source, int ring, int slot) {
        ServerPlayer player = targetPlayer(source);
        return player != null && CircleAuthoringService.remove(player, ring, slot)
                ? 1 : noPlayerIfNull(source, player);
    }

    private static int resizeCircle(CommandSourceStack source, int rings, int slots) {
        ServerPlayer player = targetPlayer(source);
        if (player == null) return noPlayer(source);
        player.sendSystemMessage(CircleAuthoringService.resize(player, rings, slots), false);
        return 1;
    }

    private static int openNested(CommandSourceStack source, int ring, int slot) {
        ServerPlayer player = targetPlayer(source);
        return player != null && CircleAuthoringService.openNested(player, ring, slot)
                ? 1 : noPlayerIfNull(source, player);
    }

    private static int bindMedium(CommandSourceStack source, SpellMedium medium) {
        ServerPlayer player = targetPlayer(source);
        return player != null && CircleAuthoringService.giveMedium(player, medium)
                ? 1 : noPlayerIfNull(source, player);
    }

    private static int carve(CommandSourceStack source, int radius) {
        ServerPlayer player = targetPlayer(source);
        if (player == null) return noPlayer(source);
        return player.pick(player.blockInteractionRange(), 1, false) instanceof net.minecraft.world.phys.BlockHitResult hit
                && GreatCarvings.carve(player, hit.getBlockPos(), radius) ? 1 : 0;
    }

    private static int listLibrary(CommandSourceStack source) {
        ServerPlayer player = targetPlayer(source);
        if (player == null) return noPlayer(source);
        LibrarySpellService.list(player);
        return 1;
    }

    private static int castLibrary(CommandSourceStack source, SpellDefinition spell) {
        ServerPlayer player = targetPlayer(source);
        if (player == null) return noPlayer(source);
        return LibraryDesignAccess.castCurrent(player, spell) ? 1 : 0;
    }

    private static int vmDemo(CommandSourceStack source) {
        ServerPlayer player = targetPlayer(source);
        return player != null && NeoForgeVmService.launchVectorStep(player, true, 20, 1.0)
                ? 1 : noPlayerIfNull(source, player);
    }

    private static int vmProbe(CommandSourceStack source) {
        ServerPlayer player = targetPlayer(source);
        if (player == null) return noPlayer(source);
        var report = NeoForgeVmService.perceptionProbe(player, 16.0);
        player.sendSystemMessage(Component.literal(String.format(
                        "vm2 probe: %d entities • %.2f μ (range %.2f, perception %.2f)",
                        report.entityCount(), report.cost().total(), report.cost().range(),
                        report.cost().perception())).withStyle(ChatFormatting.AQUA), false);
        return 1;
    }

    private static int vmControlDemo(CommandSourceStack source) {
        ServerPlayer player = targetPlayer(source);
        if (player == null) return noPlayer(source);
        boolean accepted = NeoForgeVmService.launchPriority24Demo(player);
        player.sendSystemMessage(Component.literal(accepted
                        ? "Priority 24 shared-control demo queued"
                        : "Priority 24 shared-control demo was rejected")
                .withStyle(accepted ? ChatFormatting.AQUA : ChatFormatting.RED), false);
        return accepted ? 1 : 0;
    }

    private static int giveAutomationRelay(CommandSourceStack source) {
        ServerPlayer player = targetPlayer(source);
        if (player == null) return noPlayer(source);
        player.getInventory().placeItemBackInInventory(new ItemStack(AutomationContent.automationRelayItem()));
        player.sendSystemMessage(Component.literal("Received one programmable automation relay")
                .withStyle(ChatFormatting.GOLD), false);
        return 1;
    }

    private static int programAutomation(CommandSourceStack source, BlockPos pos) {
        ServerPlayer player = automationActor(source);
        if (player == null) return 0;
        AutomationRelayBlockEntity relay = automationRelay(source, pos);
        if (relay == null) return 0;
        if (!SpellSecurityPolicy.canModifyBlock(player, pos, relay.getBlockState())) {
            player.sendSystemMessage(Component.translatable("message.vector_regnum.automation.protected_program")
                    .withStyle(ChatFormatting.RED), false);
            return 0;
        }
        if (CircleAuthoringService.compile(player).hasErrors()) {
            player.sendSystemMessage(Component.translatable("message.vector_regnum.automation.fix_circle")
                    .withStyle(ChatFormatting.RED), false);
            return 0;
        }
        if (!relay.configure(player, CircleAuthoringService.session(player).current(),
                AutomationRule.risingEdge())) {
            player.sendSystemMessage(Component.translatable("message.vector_regnum.automation.owner_only")
                    .withStyle(ChatFormatting.RED), false);
            return 0;
        }
        player.sendSystemMessage(Component.translatable("message.vector_regnum.automation.programmed")
                .withStyle(ChatFormatting.GREEN), false);
        return 1;
    }

    private static int relinkAutomation(CommandSourceStack source, BlockPos pos,
            java.util.function.BiPredicate<ServerPlayer, AutomationRelayBlockEntity> change) {
        ServerPlayer player = automationActor(source);
        if (player == null) return 0;
        AutomationRelayBlockEntity relay = automationRelay(source, pos);
        return relay != null && change.test(player, relay) ? 1 : 0;
    }

    private static int configureAutomationRule(CommandSourceStack source, BlockPos pos,
            AutomationRule.TriggerMode mode, int threshold, int cooldown) {
        ServerPlayer player = automationActor(source);
        if (player == null) return 0;
        AutomationRelayBlockEntity relay = automationRelay(source, pos);
        if (relay == null) return 0;
        if (!SpellSecurityPolicy.canModifyBlock(player, pos, relay.getBlockState())) {
            player.sendSystemMessage(Component.translatable("message.vector_regnum.automation.protected_change")
                    .withStyle(ChatFormatting.RED), false);
            return 0;
        }
        if (!relay.reconfigureRule(player, new AutomationRule(mode, threshold, cooldown))) {
            player.sendSystemMessage(Component.translatable("message.vector_regnum.automation.program_first")
                    .withStyle(ChatFormatting.RED), false);
            return 0;
        }
        player.sendSystemMessage(Component.translatable("message.vector_regnum.automation.rule_updated", mode.name().toLowerCase(java.util.Locale.ROOT), threshold, cooldown)
                .withStyle(ChatFormatting.GREEN), false);
        return 1;
    }

    private static int triggerAutomation(CommandSourceStack source, BlockPos pos) {
        ServerPlayer player = automationActor(source);
        if (player == null) return 0;
        AutomationRelayBlockEntity relay = automationRelay(source, pos);
        if (relay == null) return 0;
        if (!SpellSecurityPolicy.canModifyBlock(player, pos, relay.getBlockState())) {
            player.sendSystemMessage(Component.translatable("message.vector_regnum.automation.protected_trigger")
                    .withStyle(ChatFormatting.RED), false);
            return 0;
        }
        if (!relay.requestRemote(player)) {
            player.sendSystemMessage(Component.translatable("message.vector_regnum.automation.remote_rejected")
                    .withStyle(ChatFormatting.RED), false);
            return 0;
        }
        player.sendSystemMessage(Component.translatable("message.vector_regnum.automation.remote_queued", pos.toShortString())
                .withStyle(ChatFormatting.AQUA), false);
        return 1;
    }

    private static int inspectAutomation(CommandSourceStack source, BlockPos pos) {
        // The parsed coordinate is not checked by Brigadier's loaded-position lookup:
        // lookup failures, wrong dimensions and refusals deliberately share one reply.
        ServerPlayer player = source.getPlayer();
        var world = source.getLevel();
        if (AutomationRelayBlockEntity.isDiagnosticRecipient(player, world)
                && !world.isOutsideBuildHeight(pos) && world.getWorldBorder().isWithinBounds(pos)) {
            var chunk = world.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
            if (chunk != null && chunk.getBlockEntity(pos) instanceof AutomationRelayBlockEntity relay
                    && relay.sendAuthorizedStatus(player)) return 1;
        }
        if (player == null || AutomationRelayBlockEntity.isDiagnosticRecipient(player, player.serverLevel())) {
            source.sendFailure(AutomationRelayBlockEntity.privateDiagnostics());
        }
        return 0;
    }

    private static ServerPlayer automationActor(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        if (AutomationRelayBlockEntity.isDiagnosticRecipient(player, source.getLevel())) return player;
        // Do not send to an already detached player or substitute the first online player.
        if (player == null || AutomationRelayBlockEntity.isDiagnosticRecipient(player, player.serverLevel())) {
            source.sendFailure(Component.translatable("message.vector_regnum.automation.need_player"));
        }
        return null;
    }

    private static AutomationRelayBlockEntity automationRelay(CommandSourceStack source, BlockPos pos) {
        var world = source.getLevel();
        if (world.isOutsideBuildHeight(pos) || !world.getWorldBorder().isWithinBounds(pos)) {
            source.sendFailure(Component.translatable("message.vector_regnum.automation.out_of_bounds"));
            return null;
        }
        var chunk = world.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null) {
            source.sendFailure(Component.translatable("message.vector_regnum.automation.unloaded"));
            return null;
        }
        if (!(chunk.getBlockEntity(pos) instanceof AutomationRelayBlockEntity relay)) {
            source.sendFailure(Component.translatable("message.vector_regnum.automation.no_relay", pos.toShortString()));
            return null;
        }
        return relay;
    }

    private static int devkit(CommandSourceStack source) {
        ServerPlayer player = targetPlayer(source);
        if (player == null) return noPlayer(source);
        ManaData.refill(player);
        player.getInventory().placeItemBackInInventory(new ItemStack(ProgressionContent.manaCrystalNodeItem()));
        player.getInventory().placeItemBackInInventory(new ItemStack(ProgressionContent.manaCrystalShard(), 8));
        CircleAuthoringService.loadStarter(player);
        CircleAuthoringService.giveMedium(player, SpellMedium.SCROLL);
        CircleAuthoringService.giveMedium(player, SpellMedium.BOOK);
        CircleAuthoringService.giveMedium(player, SpellMedium.ENGRAVING);
        CircleAuthoringService.giveMedium(player, SpellMedium.TABLET);
        for (ReagentKind kind : ReagentKind.values()) {
            player.getInventory().placeItemBackInInventory(
                    new ItemStack(CastingResourceService.reagentItem(kind), 16));
        }
        player.getInventory().placeItemBackInInventory(
                new ItemStack(CastingResourceService.offeringItem(), 16));
        player.sendSystemMessage(Component.literal("Vector-Regnum priority-22 development kit equipped")
                .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD), false);
        return 1;
    }

    private static int noPlayerIfNull(CommandSourceStack source, ServerPlayer player) {
        return player == null ? noPlayer(source) : 0;
    }

    private static int noPlayer(CommandSourceStack source) {
        source.sendFailure(Component.translatable("message.vector_regnum.command.need_player"));
        return 0;
    }

    private static int giveTome(CommandSourceStack source) {
        ServerPlayer player = targetPlayer(source);
        if (player == null) return noPlayer(source);
        player.getInventory().placeItemBackInInventory(new ItemStack(VectorRegnumContent.SIGIL_TOME.get()));
        player.sendSystemMessage(Component.literal("Received a Firebolt Sigil Tome")
                .withStyle(ChatFormatting.GOLD), false);
        return 1;
    }

    private static int giveGuide(CommandSourceStack source) {
        ServerPlayer player = targetPlayer(source);
        if (player == null) return noPlayer(source);
        TutorialGuide.give(player);
        return 1;
    }

    /** A bare console command is not a connected player's consent to edit, pay, or cast. */
    private static ServerPlayer targetPlayer(CommandSourceStack source) {
        var actor = source.getPlayer();
        var server = source.getServer();
        if (actor == null || !server.isSameThread() || actor.serverLevel() != source.getLevel()
                || !actor.isAlive() || actor.isRemoved() || actor.hasDisconnected()
                || server.getPlayerList().getPlayer(actor.getUUID()) != actor) return null;
        return actor;
    }

    @FunctionalInterface
    private interface RitualCommand {
        boolean run(ServerPlayer player, String id);
    }
}
