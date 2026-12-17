package vectorregnum.neoforge.gametest;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.api.v1.IntegrationRegistry;
import vectorregnum.api.v1.StoryEvent;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.circle.SpellArtifact;
import vectorregnum.neoforge.CastingResourceService;
import vectorregnum.neoforge.CircleAuthoringService;
import vectorregnum.neoforge.LibraryEditableCircles;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.NeoForgeVmService;
import vectorregnum.neoforge.SpellMediaContent;
import vectorregnum.neoforge.api.v1.VectorRegnumApi;
import vectorregnum.neoforge.editor.CircleEditorInteraction;
import vectorregnum.neoforge.effect.PersistentEffectSavedData;
import vectorregnum.neoforge.effect.PersistentEffectService;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;
import vectorregnum.neoforge.progression.ProgressionSpellLibrary;

/** Ordinary author, physical loan, ordinary borrower, normal paid draft command. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class CombatLibrarySurvivalGameTests {
    private static final double INITIAL_MANA = 5_000;
    private static final double EPS = 1e-7;
    private static final BlockPos BREAKABLE_WITNESS = new BlockPos(6, 3, 4);
    private enum Effect { DAMAGE, SLOW, DOWN, BLAST }

    @GameTest(template = "empty", timeoutTicks = 100, batch = "survival_ember_lance")
    public void borrowedEmberLanceReproducesAimedDamage(GameTestHelper test) {
        reproduce(test, "ember_lance", 1, Effect.DAMAGE);
    }

    @GameTest(template = "empty", timeoutTicks = 100, batch = "survival_chain_ice")
    public void borrowedChainIceReproducesSlowAndDamageOnMultipleHostiles(GameTestHelper test) {
        reproduce(test, "chain_ice", 2, Effect.DAMAGE, Effect.SLOW);
    }

    @GameTest(template = "empty", timeoutTicks = 100, batch = "survival_gravity_slam")
    public void borrowedGravitySlamReproducesDownwardMotionAndDamage(GameTestHelper test) {
        reproduce(test, "gravity_slam", 1, Effect.DAMAGE, Effect.DOWN);
    }

    @GameTest(template = "empty", timeoutTicks = 100, batch = "survival_fireball")
    public void borrowedFireballReproducesImpactAndNonDestructiveBlast(GameTestHelper test) {
        reproduce(test, "fireball", 2, Effect.DAMAGE, Effect.BLAST);
    }

    @GameTest(template = "empty", timeoutTicks = 100, batch = "survival_storm_arc")
    public void borrowedStormArcReproducesHostileAreaDamage(GameTestHelper test) {
        reproduce(test, "storm_arc", 2, Effect.DAMAGE);
    }

    @GameTest(template = "empty", timeoutTicks = 100, batch = "survival_tidal_prison")
    public void borrowedTidalPrisonReproducesHostileAreaSlowWithoutDamage(GameTestHelper test) {
        reproduce(test, "tidal_prison", 2, Effect.SLOW);
    }

    private static void reproduce(GameTestHelper test, String id, int count, Effect first, Effect... more) {
        var effects = EnumSet.of(first, more);
        var level = test.getLevel();
        var server = level.getServer();
        var teacher = survival(test, new BlockPos(1, 2, 6));
        var borrower = survival(test, new BlockPos(2, 2, 3));
        List<LivingEntity> mobs = new ArrayList<>();
        List<StoryEvent> events = new ArrayList<>();
        IntegrationRegistry.RegistrationHandle listener = VectorRegnumApi.registry().registerStoryListener(
                "vector_regnum:survival_combat_" + borrower.getUUID().toString().substring(0, 12),
                event -> {
                    if (event.actorId().equals(borrower.getUUID())
                            && event.kind().equals("vector_regnum:spell_terminal")) events.add(event);
                });
        Runnable cleanup = () -> {
            listener.close();
            var active = PersistentEffectSavedData.get(level).ledger().entries().values().stream()
                    .filter(effect -> effect.ownerId().equals(borrower.getUUID())).toList();
            active.forEach(effect -> PersistentEffectService.cancelCommitted(server, effect.effectId()));
            mobs.forEach(LivingEntity::discard);
            server.getPlayerList().remove(borrower);
            server.getPlayerList().remove(teacher);
        };
        boolean waiting = false;
        try {
            test.assertTrue(!teacher.hasPermissions(2) && !teacher.isCreative()
                    && !borrower.hasPermissions(2) && !borrower.isCreative()
                    && server.getPlayerList().getPlayer(borrower.getUUID()) == borrower,
                    "two authenticated survivors, no operator or creative access");
            ManaData.setForTesting(borrower, INITIAL_MANA, INITIAL_MANA);
            var expected = LibraryEditableCircles.copy(ProgressionSpellLibrary.BY_ID.get(id));
            // The fixture supplies the written exercise and blank book. The teacher actually authors
            // the sigils, types their values, and uses the normal survival binding command.
            CircleAuthoringService.newCircle(teacher, "field_notes");
            for (var sigil : expected.executionOrder()) {
                int ring = sigil.coordinate().ring(), slot = sigil.coordinate().clockwiseSlot();
                test.assertTrue(CircleAuthoringService.place(teacher, ring, slot, sigil.type()), id + ": write " + sigil.type());
                if (!sigil.parameters().isEmpty()) {
                    String entered = sigil.parameters().stream().map(CircleEditorInteraction::formatParameter)
                            .collect(Collectors.joining(" "));
                    test.assertTrue(CircleAuthoringService.parameterizeValues(teacher, ring, slot, entered),
                            id + ": type parameters for " + sigil.type());
                }
            }
            var written = CircleAuthoringService.session(teacher).current();
            test.assertValueEqual(expected.executionOrder(), written.executionOrder(), "teacher authored the exact typed sequence");
            int teacherSlot = teacher.getInventory().selected;
            teacher.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(SpellMediaContent.spellBook()));
            run(teacher, "vectorregnum circle bind book");
            int boundSlot = findBook(test, teacher);
            test.assertTrue(teacher.getInventory().getItem(teacherSlot).isEmpty() || boundSlot == teacherSlot,
                    "the blank book was consumed by survival binding");
            var physicalBook = teacher.getInventory().removeItem(boundSlot, 1);
            SpellArtifact bound = CircleAuthoringService.readArtifact(physicalBook).orElseThrow();
            test.assertTrue(bound.state() == SpellArtifact.State.READY && bound.circle().equals(written),
                    "the real bound book contains the lender's exact authored draft");
            var originalBook = physicalBook.copy();
            var dropped = teacher.drop(physicalBook, false, true);
            test.assertTrue(dropped != null && dropped.isAlive(), "voluntary handoff uses a real dropped item");
            dropped.setTarget(borrower.getUUID());
            dropped.setNoPickUpDelay();
            dropped.setPos(borrower.getX(), borrower.getY(), borrower.getZ());
            dropped.playerTouch(borrower);
            test.assertTrue(dropped.isRemoved(), "vanilla pickup moved the loan to the borrower");
            borrower.getInventory().selected = findBook(test, borrower);
            var loan = borrower.getMainHandItem();
            CircleAuthoringService.newCircle(borrower, "borrower_blank");
            test.assertTrue(CircleAuthoringService.copyHeldArtifact(borrower), "normal Copy held authorized this book");
            var copied = CircleAuthoringService.session(borrower).current();
            test.assertTrue(!copied.id().equals(written.id()) && copied.executionOrder().equals(expected.executionOrder()),
                    "borrower has an independent exact draft");
            test.assertTrue(ItemStack.matches(originalBook, loan), "copy leaves the physical loan unchanged");
            assertMana(test, borrower, INITIAL_MANA, "copy must not cast or charge");
            int borrowedSlot = borrower.getInventory().selected;
            // Return the item to its lender before firing, so the test cannot activate the loan.
            teacher.setItemInHand(InteractionHand.MAIN_HAND, borrower.getInventory().removeItem(borrowedSlot, 1));
            test.assertTrue(borrower.getMainHandItem().isEmpty(), "subsequent cast uses only the copied draft");

            int height = effects.contains(Effect.DOWN) ? 4 : 3;
            var primary = test.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(5, height, 3));
            primary.setNoGravity(true);
            mobs.add(primary);
            if (count == 2) {
                var companion = test.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(5, height, 4));
                companion.setNoGravity(true);
                mobs.add(companion);
            }
            var hostiles = List.copyOf(mobs);
            // The blast enumerates an AABB including intersecting entity bounds,
            // so keep its control outside that box, not merely outside the radius.
            var controlPosition = effects.contains(Effect.BLAST) ? new BlockPos(1, 3, 6) : new BlockPos(4, 3, 6);
            var witness = test.spawnWithNoFreeWill(EntityType.PIG, controlPosition);
            witness.setNoGravity(true);
            mobs.add(witness);
            test.setBlock(BREAKABLE_WITNESS, Blocks.OAK_PLANKS);
            borrower.lookAt(EntityAnchorArgument.Anchor.EYES, primary.getBoundingBox().getCenter());
            test.assertTrue(hostiles.stream().allMatch(mob -> SpellSecurityPolicy.canAffectEntity(borrower, mob, 24)),
                    "the live targets are eligible under server policy");
            var baseline = hostiles.stream().map(LivingEntity::getHealth).toList();
            float witnessHealth = witness.getHealth();
            Vec3 primaryStart = primary.position();

            var quote = CircleAuthoringService.quote(borrower, CastingMethod.BARE).orElseThrow().finalCost();
            test.assertTrue(quote.mana() > 0, "the ordinary server quote is not free");
            assertMana(test, borrower, INITIAL_MANA, "a quote is not a payment");
            run(borrower, "vectorregnum circle cast");
            test.assertTrue(NeoForgeVmService.hasActiveSpell(borrower.getUUID())
                    && CastingResourceService.activeCount(borrower.getUUID()) == 1,
                    id + ": normal draft command acquired paid escrow");
            assertMana(test, borrower, INITIAL_MANA - quote.mana() - quote.upkeep(), "reservation matches full quote");
            int observedAfter = Math.max(1, (int) Math.ceil(quote.castingTime())) + 19;
            test.runAfterDelay(observedAfter, () -> {
                try {
                    test.assertTrue(events.size() == 1 && events.getFirst().outcome().equals("success"),
                            id + ": one successful authoritative terminal outcome, got " + events);
                    test.assertTrue(!NeoForgeVmService.hasActiveSpell(borrower.getUUID())
                            && CastingResourceService.activeCount(borrower.getUUID()) == 0,
                            "no reservation remains open");
                    assertMana(test, borrower, INITIAL_MANA - quote.mana()
                            - (effects.contains(Effect.SLOW) ? quote.upkeep() : 0),
                            "settled charge matches quote, retaining upkeep only for continuing casts");
                    for (int i = 0; i < hostiles.size(); i++) {
                        var mob = hostiles.get(i);
                        test.assertTrue(mob.isAlive(), "measure the intended living target");
                        test.assertTrue(effects.contains(Effect.DAMAGE) ? mob.getHealth() < baseline.get(i)
                                : mob.getHealth() == baseline.get(i), id + ": intended damage behavior on each target");
                        var slow = mob.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
                        test.assertTrue(effects.contains(Effect.SLOW)
                                ? slow != null && slow.getAmplifier() == 2 : slow == null,
                                id + ": intended slow behavior on each target");
                    }
                    test.assertTrue(witness.getHealth() == witnessHealth && !witness.hasEffect(MobEffects.MOVEMENT_SLOWDOWN),
                            "the neutral control remains untouched");
                    if (effects.contains(Effect.DOWN)) {
                        test.assertTrue(primary.getY() < primaryStart.y - .25,
                                "the same target actually moved down as well as taking damage");
                    }
                    if (effects.contains(Effect.BLAST)) {
                        test.assertTrue(primary.position().distanceToSqr(primaryStart) > .04,
                                "the impact gave the aimed body a physical push");
                        test.assertBlockPresent(Blocks.OAK_PLANKS, BREAKABLE_WITNESS);
                    }
                    test.assertTrue(ItemStack.matches(originalBook, teacher.getMainHandItem())
                            && CircleAuthoringService.session(teacher).current().equals(written),
                            "the loan was returned intact; the teacher's draft was not changed");
                } finally {
                    cleanup.run();
                }
                test.succeed();
            });
            waiting = true;
        } finally {
            if (!waiting) cleanup.run();
        }
    }

    private static int findBook(GameTestHelper test, ServerPlayer p) {
        for (int slot = 0; slot < p.getInventory().getContainerSize(); slot++) {
            var stack = p.getInventory().getItem(slot);
            if (stack.is(SpellMediaContent.spellBook()) && CircleAuthoringService.readArtifact(stack).isPresent()) {
                return slot;
            }
        }
        test.fail("the paid survival binder or item pickup did not produce a physical bound spellbook");
        throw new IllegalStateException("GameTest failure must stop the trial");
    }

    private static void assertMana(GameTestHelper test, ServerPlayer p, double expected, String message) {
        double actual = ManaData.available(p);
        test.assertTrue(Math.abs(actual - expected) <= EPS, message + ": expected " + expected + ", got " + actual);
    }

    private static void run(ServerPlayer p, String command) {
        p.serverLevel().getServer().getCommands().performPrefixedCommand(p.createCommandSourceStack(), command);
    }

    private static ServerPlayer survival(GameTestHelper test, BlockPos feet) {
        var level = test.getLevel();
        var server = level.getServer();
        UUID uuid = UUID.randomUUID();
        var cookie = CommonListenerCookie.createInitial(new GameProfile(uuid, "cb" + uuid.toString().substring(0, 8)), false);
        var p = new ServerPlayer(server, level, cookie.gameProfile(), cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, p, cookie);
        p.setGameMode(GameType.SURVIVAL);
        test.setBlock(feet.below(), Blocks.STONE);
        var at = Vec3.atBottomCenterOf(test.absolutePos(feet));
        p.setNoGravity(true);
        p.moveTo(at.x, at.y, at.z, 0, 0);
        p.setDeltaMovement(Vec3.ZERO);
        p.setKnownMovement(Vec3.ZERO);
        return p;
    }
}
