package vectorregnum.core.balance;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import vectorregnum.core.casting.CastCost;
import vectorregnum.core.casting.ReagentKind;

/**
 * Immutable loader-neutral defaults for the server casting economy.
 *
 * <p>The NeoForge config mirrors this value when it creates its default
 * entries, while the pure casting contract uses it for its canonical policy.
 * Keeping the values here prevents a default config and a loader-neutral test
 * from silently describing different games.</p>
 */
public record BalanceTuning(
        CastCost floors,
        CastCost discountCaps,
        Map<ReagentKind, CastCost> reagentDiscounts,
        int maxUnitsPerKind,
        int maxTotalUnits,
        int maxOfferingUnits) {

    /** The accepted Priority 28 alpha defaults. */
    public static final BalanceTuning CANONICAL = new BalanceTuning(
            new CastCost(1.0, 5.0, 0.25, 0.25),
            new CastCost(100.0, 100.0, 50.0, 1.0),
            Map.of(
                    ReagentKind.MANA, CastCost.forKind(ReagentKind.MANA, 5.0),
                    ReagentKind.CASTING_TIME, CastCost.forKind(ReagentKind.CASTING_TIME, 4.0),
                    ReagentKind.UPKEEP, CastCost.forKind(ReagentKind.UPKEEP, 1.0),
                    ReagentKind.INSTABILITY, CastCost.forKind(ReagentKind.INSTABILITY, 0.15)),
            8, 16, 64);

    /** Alias for callers that use the usual defaults terminology. */
    public static final BalanceTuning DEFAULT = CANONICAL;

    public BalanceTuning {
        floors = Objects.requireNonNull(floors, "floors");
        discountCaps = Objects.requireNonNull(discountCaps, "discountCaps");
        reagentDiscounts = immutableDiscounts(reagentDiscounts);
        if (maxUnitsPerKind < 0 || maxTotalUnits < 0 || maxOfferingUnits < 1) {
            throw new IllegalArgumentException("balance caps are outside their supported bounds");
        }
        if (maxUnitsPerKind > maxTotalUnits) {
            throw new IllegalArgumentException("per-kind reagent cap cannot exceed total cap");
        }
        long maximumRepresentableTotal = (long) maxUnitsPerKind * ReagentKind.values().length;
        if (maxTotalUnits > maximumRepresentableTotal) {
            throw new IllegalArgumentException("total reagent cap exceeds the per-kind envelope");
        }
        for (ReagentKind kind : ReagentKind.values()) {
            if (!reagentDiscounts.get(kind).atMost(discountCaps)) {
                throw new IllegalArgumentException("reagent discount for " + kind
                        + " exceeds its aggregate discount cap");
            }
        }
    }

    /** Returns the immutable canonical tuning used by fresh servers and pure tests. */
    public static BalanceTuning canonical() {
        return CANONICAL;
    }

    /** Alias matching the terminology used by {@code CastingPolicy}. */
    public CastCost minimumCosts() {
        return floors;
    }

    /** Alias matching the terminology used by {@code CastingPolicy}. */
    public CastCost maximumDiscounts() {
        return discountCaps;
    }

    /** Returns one typed reagent's absolute cost-vector reduction. */
    public CastCost reagentDiscount(ReagentKind kind) {
        return reagentDiscounts.get(Objects.requireNonNull(kind, "reagent kind"));
    }

    private static Map<ReagentKind, CastCost> immutableDiscounts(
            Map<ReagentKind, CastCost> discounts) {
        Objects.requireNonNull(discounts, "reagentDiscounts");
        EnumMap<ReagentKind, CastCost> copy = new EnumMap<>(ReagentKind.class);
        for (Map.Entry<ReagentKind, CastCost> entry : discounts.entrySet()) {
            ReagentKind kind = Objects.requireNonNull(entry.getKey(), "reagent kind");
            CastCost value = Objects.requireNonNull(entry.getValue(), "discount for " + kind);
            copy.put(kind, value);
        }
        for (ReagentKind kind : ReagentKind.values()) {
            copy.putIfAbsent(kind, CastCost.ZERO);
        }
        return Collections.unmodifiableMap(copy);
    }
}
