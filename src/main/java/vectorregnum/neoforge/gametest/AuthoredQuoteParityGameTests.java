package vectorregnum.neoforge.gametest;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.api.v1.CastContext;
import vectorregnum.api.v1.CastModifier;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.ritual.CooperativeRitual;
import vectorregnum.neoforge.CircleAuthoringService;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.api.v1.VectorRegnumApi;
import vectorregnum.neoforge.ritual.CooperativeRitualService;

@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class AuthoredQuoteParityGameTests {
    @GameTest(template = "empty", batch = "authored_quote_registry_isolated")
    public void idSensitiveCompanionSeesSameTypedAndCompatibilityQuoteContextsAsEscrow(GameTestHelper t) {
        var typed = player(t);
        var legacy = player(t);
        var seen = new ArrayList<CastContext>();
        try (var modifier = VectorRegnumApi.registry().registerCastModifierProvider(
                "test:authored_quote_parity", context -> {
                    if (!context.playerId().equals(typed.getUUID()) && !context.playerId().equals(legacy.getUUID())) {
                        return CastModifier.IDENTITY;
                    }
                    seen.add(context);
                    return switch (context.spellId()) {
                        case "vector_regnum:typed_vector_step", "vector_regnum:compatibility" ->
                            new CastModifier(1.75, 1.0, 1.0, 1.0);
                        default -> CastModifier.IDENTITY;
                    };
                })) {
            CircleAuthoringService.loadVmStarter(typed);
            var typedQuote = CircleAuthoringService.quote(typed, CastingMethod.BARE).orElseThrow();
            t.assertTrue(CircleAuthoringService.cast(typed), "typed engine admits a funded cast");
            double typedSpent = 5000 - ManaData.available(typed);
            t.assertTrue(Math.abs(typedSpent - (typedQuote.finalCost().mana() + typedQuote.finalCost().upkeep())) < 1e-6,
                    "typed quote exactly matches the reservation");

            CircleAuthoringService.loadStarter(legacy);
            var legacyQuote = CircleAuthoringService.quote(legacy, CastingMethod.BARE).orElseThrow();
            t.assertTrue(CircleAuthoringService.cast(legacy), "compatibility engine admits a funded cast");
            double legacySpent = 5000 - ManaData.available(legacy);
            t.assertTrue(Math.abs(legacySpent - legacyQuote.finalCost().mana()) < 1e-6,
                    "compatibility quote exactly matches immediate settled cost");

            t.assertValueEqual(List.of("vector_regnum:typed_vector_step", "vector_regnum:typed_vector_step",
                    "vector_regnum:compatibility", "vector_regnum:compatibility"),
                    seen.stream().map(CastContext::spellId).toList(), "modifier sees exact quote/run identifiers");
            t.assertValueEqual(seen.get(0), seen.get(1), "typed identity, element, method and cost context agree");
            t.assertValueEqual(seen.get(2), seen.get(3), "legacy identity, element, method and cost context agree");
        } finally {
            t.getLevel().getServer().getPlayerList().remove(legacy);
            t.getLevel().getServer().getPlayerList().remove(typed);
        }
        t.succeed();
    }

    @GameTest(template = "empty")
    public void paidEnergyRemainsQuotableButCannotOpenAReplicatedRitual(GameTestHelper t) {
        var p = player(t);
        try {
            CircleAuthoringService.loadVmStarter(p);
            t.assertTrue(CircleAuthoringService.cooperativeBaseline(p,
                    CircleAuthoringService.session(p).current(), false).isPresent(), "ordinary VM ritual still supported");
            CircleAuthoringService.newCircle(p, "pooled-heater");
            t.assertTrue(CircleAuthoringService.place(p, 0, 0, "VM_HEAT"), "author a heat operation");
            t.assertTrue(CircleAuthoringService.parameterize(p, 0, 0, "24"), "set the paid operation amount");
            t.assertTrue(CircleAuthoringService.place(p, 0, 1, "EXECUTE"), "release circle");
            t.assertTrue(CircleAuthoringService.quote(p, CastingMethod.BARE).isPresent(),
                    "a paid individual heat quote remains available");
            t.assertTrue(CircleAuthoringService.quote(p, CastingMethod.RITUAL).isEmpty(),
                    "a ritual quote without an offering says so and does not fail");
            t.assertTrue(CircleAuthoringService.cooperativeBaseline(p,
                    CircleAuthoringService.session(p).current(), false).isEmpty(), "no misleading quote for copies of heat");
            t.assertTrue(CooperativeRitualService.create(p, CooperativeRitual.Mode.REPLICATE,
                    new CooperativeRitual.Terms(500, 0, 10)).isEmpty(), "no unsupported proposal or commitment");
            t.assertValueEqual(5000.0, ManaData.available(p), "no resources reserved by rejected proposal");
        } finally {
            t.getLevel().getServer().getPlayerList().remove(p);
        }
        t.succeed();
    }

    private static ServerPlayer player(GameTestHelper t) {
        var p = t.makeMockServerPlayerInLevel();
        p.setGameMode(GameType.SURVIVAL);
        ManaData.setForTesting(p, 5000, 5000);
        return p;
    }
}
