package vectorregnum.neoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import vectorregnum.core.balance.BalanceTuning;
import vectorregnum.core.casting.CastingPolicy;

class CastingConfigTest {
    @Test
    void loadedOverridesHonorTheStricterCapWithoutThrowing() throws ReflectiveOperationException {
        var config = com.electronwill.nightconfig.core.CommentedConfig.inMemory();
        CastingConfig.SPEC.correct(config);
        // NeoForge seals ILoadedConfig behind its package-private production record.
        var constructor = Class.forName("net.neoforged.fml.config.LoadedConfig")
                .getDeclaredConstructor(com.electronwill.nightconfig.core.CommentedConfig.class,
                        java.nio.file.Path.class, net.neoforged.fml.config.ModConfig.class);
        constructor.setAccessible(true);
        var loaded = (net.neoforged.fml.config.IConfigSpec.ILoadedConfig)
                constructor.newInstance(config, null, null);
        try {
            config.set("discount_caps.mana", 0.0);
            config.set("limits.reagents_per_kind", 0);
            CastingConfig.SPEC.acceptConfig(loaded);
            assertEquals(0.0, CastingConfig.tuning().reagentDiscount(
                    vectorregnum.core.casting.ReagentKind.MANA).mana());
            assertEquals(0, CastingConfig.tuning().maxTotalUnits());

            config.set("limits.reagents_per_kind", 8);
            config.set("limits.reagents_per_cast", 2);
            CastingConfig.SPEC.acceptConfig(loaded);
            assertEquals(2, CastingConfig.tuning().maxUnitsPerKind());
            assertEquals(2, CastingConfig.tuning().maxTotalUnits());

            config.set("limits.reagents_per_kind", 1);
            config.set("limits.reagents_per_cast", 128);
            CastingConfig.SPEC.acceptConfig(loaded);
            assertEquals(4, CastingConfig.tuning().maxTotalUnits());
        } finally {
            CastingConfig.SPEC.acceptConfig(null);
        }
    }

    @Test
    void liveConfigDefaultsMatchTheLoaderNeutralCanonicalPolicy() {
        BalanceTuning defaults = BalanceTuning.canonical();

        assertEquals(defaults.floors(), CastingConfig.tuning().floors());
        assertEquals(defaults.discountCaps(), CastingConfig.tuning().discountCaps());
        assertEquals(defaults.reagentDiscounts(), CastingConfig.tuning().reagentDiscounts());
        assertEquals(defaults.maxUnitsPerKind(), CastingConfig.tuning().maxUnitsPerKind());
        assertEquals(defaults.maxTotalUnits(), CastingConfig.tuning().maxTotalUnits());
        assertEquals(defaults.maxOfferingUnits(), CastingConfig.tuning().maxOfferingUnits());
        assertEquals(CastingPolicy.canonical(), CastingConfig.policy());
        assertEquals(defaults.floors().upkeep(), CastingConfig.DEFAULT_MINIMUM_UPKEEP);
    }
}
