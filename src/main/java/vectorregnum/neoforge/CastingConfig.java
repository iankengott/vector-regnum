package vectorregnum.neoforge;

import java.util.Map;
import net.neoforged.neoforge.common.ModConfigSpec;
import vectorregnum.core.balance.BalanceTuning;
import vectorregnum.core.casting.CastCost;
import vectorregnum.core.casting.CastingPolicy;
import vectorregnum.core.casting.ReagentKind;

/** Server-owned casting balance with loader-neutral Priority 28 defaults. */
public final class CastingConfig {
    private static final BalanceTuning DEFAULTS = BalanceTuning.canonical();
    public static final double DEFAULT_MINIMUM_UPKEEP = DEFAULTS.floors().upkeep();
    public static final ModConfigSpec SPEC;

    private static final ModConfigSpec.DoubleValue MINIMUM_MANA;
    private static final ModConfigSpec.DoubleValue MINIMUM_CASTING_TICKS;
    private static final ModConfigSpec.DoubleValue MINIMUM_UPKEEP;
    private static final ModConfigSpec.DoubleValue MINIMUM_INSTABILITY;
    private static final ModConfigSpec.DoubleValue MAXIMUM_MANA_DISCOUNT;
    private static final ModConfigSpec.DoubleValue MAXIMUM_CASTING_DISCOUNT;
    private static final ModConfigSpec.DoubleValue MAXIMUM_UPKEEP_DISCOUNT;
    private static final ModConfigSpec.DoubleValue MAXIMUM_INSTABILITY_DISCOUNT;
    private static final ModConfigSpec.DoubleValue MANA_PER_REAGENT;
    private static final ModConfigSpec.DoubleValue CASTING_TICKS_PER_REAGENT;
    private static final ModConfigSpec.DoubleValue UPKEEP_PER_REAGENT;
    private static final ModConfigSpec.DoubleValue INSTABILITY_PER_REAGENT;
    private static final ModConfigSpec.IntValue MAXIMUM_PER_KIND;
    private static final ModConfigSpec.IntValue MAXIMUM_TOTAL;
    private static final ModConfigSpec.IntValue MAXIMUM_RITUAL_OFFERING;
    private static final ModConfigSpec.BooleanValue LEY_WARMS_GROUND;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        builder.comment("Final cost floors. Reagents can never reduce a positive cast below these values.")
                .push("floors");
        MINIMUM_MANA = builder.defineInRange("mana", DEFAULTS.floors().mana(),
                DEFAULTS.floors().mana(), 10_000.0);
        MINIMUM_CASTING_TICKS = builder.defineInRange("casting_ticks",
                DEFAULTS.floors().castingTime(), DEFAULTS.floors().castingTime(), 1_200.0);
        MINIMUM_UPKEEP = builder.defineInRange("upkeep", DEFAULTS.floors().upkeep(),
                DEFAULTS.floors().upkeep(), 10_000.0);
        MINIMUM_INSTABILITY = builder.defineInRange("instability",
                DEFAULTS.floors().instability(), DEFAULTS.floors().instability(), 100.0);
        builder.pop();

        builder.comment("Maximum absolute reduction that one quote may receive.").push("discount_caps");
        MAXIMUM_MANA_DISCOUNT = builder.defineInRange("mana",
                DEFAULTS.discountCaps().mana(), 0.0, 10_000.0);
        MAXIMUM_CASTING_DISCOUNT = builder.defineInRange("casting_ticks",
                DEFAULTS.discountCaps().castingTime(), 0.0, 1_200.0);
        MAXIMUM_UPKEEP_DISCOUNT = builder.defineInRange("upkeep",
                DEFAULTS.discountCaps().upkeep(), 0.0, 10_000.0);
        MAXIMUM_INSTABILITY_DISCOUNT = builder.defineInRange("instability",
                DEFAULTS.discountCaps().instability(), 0.0, 100.0);
        builder.pop();

        builder.comment("Absolute reduction supplied by one staged vanilla reagent.").push("potency");
        MANA_PER_REAGENT = builder.defineInRange("amethyst_mana",
                DEFAULTS.reagentDiscounts().get(ReagentKind.MANA).mana(), 0.0, 1_000.0);
        CASTING_TICKS_PER_REAGENT = builder.defineInRange("sugar_casting_ticks",
                DEFAULTS.reagentDiscounts().get(ReagentKind.CASTING_TIME).castingTime(), 0.0, 200.0);
        UPKEEP_PER_REAGENT = builder.defineInRange("glowstone_upkeep",
                DEFAULTS.reagentDiscounts().get(ReagentKind.UPKEEP).upkeep(), 0.0, 1_000.0);
        INSTABILITY_PER_REAGENT = builder.defineInRange("fermented_eye_instability",
                DEFAULTS.reagentDiscounts().get(ReagentKind.INSTABILITY).instability(), 0.0, 10.0);
        builder.pop();

        builder.comment("Hard reservation bounds.").push("limits");
        MAXIMUM_PER_KIND = builder.defineInRange("reagents_per_kind",
                DEFAULTS.maxUnitsPerKind(), 0, 64);
        MAXIMUM_TOTAL = builder.defineInRange("reagents_per_cast",
                DEFAULTS.maxTotalUnits(), 0, 128);
        MAXIMUM_RITUAL_OFFERING = builder.defineInRange("ritual_offering_units",
                DEFAULTS.maxOfferingUnits(), 1, 64);
        builder.pop();

        builder.comment("Natural mana outside of casts.").push("world");
        LEY_WARMS_GROUND = builder.comment("Strong natural currents warm the open ground near players. Off, that ground cools within minutes.")
                .define("ley_warms_ground", true);
        builder.pop();
        SPEC = builder.build();
    }

    private CastingConfig() {
    }

    public static boolean leyWarmsGround() { return !SPEC.isLoaded() || LEY_WARMS_GROUND.get(); }

    public static CastingPolicy policy() {
        BalanceTuning tuning = tuning();
        return new CastingPolicy(tuning.floors(), tuning.discountCaps(), tuning.maxUnitsPerKind(),
                tuning.maxTotalUnits(), tuning.maxOfferingUnits(), tuning.reagentDiscounts());
    }

    /** Returns the validated live server tuning, including any config overrides. */
    public static BalanceTuning tuning() {
        // Pure contract tests and data generation run before NeoForge attaches a
        // loaded config. In that lifecycle state the only legitimate values are
        // the exact defaults used to build the spec.
        if (!SPEC.isLoaded()) return DEFAULTS;
        CastCost caps = new CastCost(MAXIMUM_MANA_DISCOUNT.get(), MAXIMUM_CASTING_DISCOUNT.get(),
                MAXIMUM_UPKEEP_DISCOUNT.get(), MAXIMUM_INSTABILITY_DISCOUNT.get());
        // Each config entry is valid independently. Intersect their envelopes so
        // disabling a discount or tightening one item cap remains a valid policy.
        int perKind = Math.min(MAXIMUM_PER_KIND.get(), MAXIMUM_TOTAL.get());
        int total = Math.min(MAXIMUM_TOTAL.get(), perKind * ReagentKind.values().length);
        return new BalanceTuning(
                new CastCost(MINIMUM_MANA.get(), MINIMUM_CASTING_TICKS.get(),
                        MINIMUM_UPKEEP.get(), MINIMUM_INSTABILITY.get()),
                caps,
                Map.of(
                        ReagentKind.MANA, CastCost.forKind(ReagentKind.MANA, MANA_PER_REAGENT.get()).min(caps),
                        ReagentKind.CASTING_TIME, CastCost.forKind(ReagentKind.CASTING_TIME,
                                CASTING_TICKS_PER_REAGENT.get()).min(caps),
                        ReagentKind.UPKEEP, CastCost.forKind(ReagentKind.UPKEEP, UPKEEP_PER_REAGENT.get()).min(caps),
                        ReagentKind.INSTABILITY, CastCost.forKind(ReagentKind.INSTABILITY,
                                INSTABILITY_PER_REAGENT.get()).min(caps)),
                perKind, total, MAXIMUM_RITUAL_OFFERING.get());
    }
}
