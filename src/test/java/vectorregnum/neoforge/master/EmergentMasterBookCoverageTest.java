package vectorregnum.neoforge.master;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.core.circle.Vm2CircleCompilation;
import vectorregnum.core.circle.Vm2CircleCompiler;
import vectorregnum.core.physics.AmbientManaField;
import vectorregnum.core.physics.Energy;
import vectorregnum.core.physics.HeatEngine;
import vectorregnum.core.physics.FieldGeometry;
import vectorregnum.core.physics.Motion;
import vectorregnum.core.physics.Optics;
import vectorregnum.core.semantic.SemanticOpcode;
import vectorregnum.core.vm2.Instruction;
import vectorregnum.core.vm2.Program;
import vectorregnum.core.vm2.Vector3;
import vectorregnum.neoforge.guide.GuideDataLoader;
import vectorregnum.neoforge.guide.GuideElement;
import vectorregnum.neoforge.editor.SigilPalette;
import vectorregnum.neoforge.guide.GuideRecipeCatalog;
import vectorregnum.neoforge.progression.ManaAffinity;
import vectorregnum.neoforge.progression.ManaReservoir;

/** Verify documented recipes and executable examples without snapshotting explanatory prose. */
class EmergentMasterBookCoverageTest {
    private static final Vector3 EAST = new Vector3(1, 0, 0);
    private static final Pattern SIGIL = Pattern.compile("\\b(VM_[A-Z_]+) (\\d+)\\b");
    private static final Vm2CircleCompiler.Context CORE = new Vm2CircleCompiler.Context(
            "reference_fixture", new Vector3(.5, .5, .5), EAST);

    @Test
    void opticalReferenceReproducesTheWindowAndFilteredGlassReadings() {
        var pages = MasterBook.reference();
        var window = section(pages, "Light / window experiment");
        var tracing = section(pages, "Light / tracing a beam");
        var beam = examples(window).getFirst();
        assertEquals(new Energy.Step(Energy.Op.BEAM, 40), beam);
        assertTrue(window.body().contains("EXECUTE"));

        var oneWindow = Optics.trace(CORE.origin(), EAST, beam.amount(), (x, y, z) ->
                x == 2 ? Optics.Material.GLASS : x == 5 ? Optics.Material.OPAQUE : Optics.Material.AIR);
        assertEquals(Optics.Stop.OPAQUE, oneWindow.stop());
        assertEquals(4, oneWindow.x(), "the fourth cell is the endpoint, not the wall");
        assertEquals(35, oneWindow.remaining());
        assertNumber(window, oneWindow.remaining());
        assertNumber(window, Math.min(1200, oneWindow.remaining() * 10));

        int clear = transmission(beam.amount(), Optics.Material.GLASS).remaining();
        int stained = transmission(beam.amount(), Optics.Material.FILTERED_GLASS).remaining();
        assertEquals(34, clear);
        assertEquals(17, stained);
        assertNumber(tracing, clear);
        assertNumber(tracing, stained);
        assertEquals(1, Optics.trace(CORE.origin(), EAST, beam.amount(), (x, y, z) ->
                x == 2 ? Optics.Material.OPAQUE : Optics.Material.AIR).x(),
                "replacing the window stops the beam on the near side");

        Program stronger = compile(List.of(beam));
        Program weaker = compile(List.of(new Energy.Step(Energy.Op.BEAM, 1)));
        // Each added beam unit costs one base mana. The light it leaves is paid by that, not by the time it lasts.
        assertEquals(39.0, stronger.manaCost().rarity() - weaker.manaCost().rarity(), 1e-9);
        assertEquals(0, stronger.declaredCost().durationTicks() - weaker.declaredCost().durationTicks());
        assertEquals(39, stronger.manaCost().total() - weaker.manaCost().total(), 1e-9);
    }

    @Test
    void documentedIceExperimentRetainsThirtyThreeUnitsAndBendsAtEachInterface() {
        var page = section(MasterBook.reference(), "Light / clear ice and refraction");
        var trace = Optics.trace(CORE.origin(), new Vector3(1, .1, 0), 40, (x, y, z) -> switch (x) {
            case 1 -> Optics.Material.WATER;
            case 2 -> Optics.Material.ICE;
            case 3 -> Optics.Material.GLASS;
            case 5 -> Optics.Material.OPAQUE;
            default -> Optics.Material.AIR;
        });
        assertEquals(Optics.Stop.OPAQUE, trace.stop());
        assertEquals(4, trace.x());
        assertEquals(33, trace.remaining());
        assertNumber(page, trace.remaining());
        assertTrue(page.body().contains("1.31"));
        double water = slope(trace, Optics.Material.WATER);
        double ice = slope(trace, Optics.Material.ICE);
        double glass = slope(trace, Optics.Material.GLASS);
        assertTrue(water < .1 && ice > water && glass < ice);
    }

    @Test
    void paidMaterialAndMirroredRoutesProduceThePublishedTransfers() {
        var pages = MasterBook.reference();
        var materialTable = section(pages, "Thermal / paid material comparison");
        var materialSteps = examples(materialTable);
        assertTrue(compile(materialSteps).manaCost().total() > 0);
        var east = new Energy.Offset(Energy.Face.EAST, 1);
        var farEast = new Energy.Offset(Energy.Face.EAST, 2);
        var expected = Map.of(Energy.Material.IRON, List.of(64, 8, 56),
                Energy.Material.COPPER, List.of(128, 16, 128), Energy.Material.OBSIDIAN, List.of(0, 0, 0));
        for (var outcome : expected.entrySet()) {
            var trial = Energy.apply(0, Energy.Cell.ambient(0), Energy.Material.COPPER,
                    offset -> thermalContact(256, offset.equals(east) ? outcome.getKey() : Energy.Material.COPPER),
                    materialSteps);
            int moved = trial.flows().getOrDefault(new Energy.Edge(Energy.Offset.ZERO, east), 0);
            int held = trial.cells().get(east).heat() - 256;
            int gained = trial.cells().get(farEast).heat() - 256;
            assertEquals(outcome.getValue(), List.of(moved, held, gained), outcome.getKey().name());
            assertTrue(materialTable.body().contains("→ " + moved + " | " + held + " | " + gained));
        }

        var mirrorPage = section(pages, "Thermal / matching reversed installed link");
        var eastSteps = examples(mirrorPage);
        var westSteps = new ArrayList<>(eastSteps);
        westSteps.set(0, new Energy.Step(Energy.Op.LINK, 5));
        assertEquals(compile(eastSteps).manaCost().total(), compile(westSteps).manaCost().total());
        for (int direction : List.of(1, -1)) {
            var steps = direction == 1 ? eastSteps : westSteps;
            var result = Energy.apply(0, Energy.Cell.ambient(0).withHeat(512), Energy.Material.COPPER,
                    ignored -> thermalContact(256, Energy.Material.COPPER), steps);
            assertEquals(384, result.focus().heat());
            assertEquals(272, result.cells().get(new Energy.Offset(direction, 0, 0)).heat());
            assertEquals(368, result.cells().get(new Energy.Offset(direction * 2, 0, 0)).heat());
            assertEquals(2, result.cells().size());
            assertEquals(1_536, result.focus().heat() + result.cells().values().stream()
                    .mapToInt(Energy.Cell::heat).sum() + 2 * Energy.AMBIENT);
        }
    }

    @Test
    void tinyBottleneckExampleMovesOneRealUnitAndNoMore() {
        var page = section(MasterBook.reference(), "Thermal / one real unit through a bottleneck");
        var steps = examples(page);
        assertTrue(compile(steps).manaCost().total() > 0);
        var middle = new Energy.Offset(Energy.Face.EAST, 1);
        var sink = new Energy.Offset(Energy.Face.EAST, 2);
        java.util.function.Function<Energy.Offset, Energy.Contact> path = offset ->
                thermalContact(256, offset.equals(middle) ? Energy.Material.IRON : Energy.Material.COPPER);
        var one = Energy.apply(0, Energy.Cell.ambient(0).withHeat(258), Energy.Material.COPPER, path, steps);
        assertEquals(257, one.focus().heat());
        assertEquals(256, one.cells().get(middle).heat());
        assertEquals(257, one.cells().get(sink).heat());
        assertEquals(1, one.flows().get(new Energy.Edge(Energy.Offset.ZERO, middle)).intValue());
        assertEquals(1, one.flows().get(new Energy.Edge(middle, sink)).intValue());
        assertTrue(page.body().contains("257 / 256 / 257") && page.body().contains("1/128"));
        var noFlow = Energy.apply(0, Energy.Cell.ambient(0).withHeat(257), Energy.Material.COPPER, path, steps);
        assertTrue(noFlow.flows().isEmpty());
        assertEquals(257, noFlow.focus().heat());
    }

    @Test
    void documentedPersonalForceChangesAxisFromRestButNotAtTheSpeedCap() {
        var page = section(MasterBook.reference(), "Teaching / field lessons");
        var east = examples(page);
        assertEquals(List.of(new Energy.Step(Energy.Op.AXIS, 6), new Energy.Step(Energy.Op.FORCE, 36)), east);
        assertTrue(compile(east).manaCost().total() > 0);
        var up = List.of(new Energy.Step(Energy.Op.AXIS, 2), east.getLast());
        assertEquals(compile(east).manaCost().total(), compile(up).manaCost().total());
        var rest = new Motion.Frame(1, Vector3.ZERO, 0, Vector3.ZERO);
        var capped = new Motion.Frame(1, new Vector3(Motion.SPEED_LIMIT, 0, 0), 0, Vector3.ZERO);
        double momentum = east.getLast().amount() / 100.0;
        assertEquals(new Vector3(.36, 0, 0), rest.push(EAST, momentum, 36).velocity());
        assertEquals(new Vector3(0, .36, 0), rest.push(new Vector3(0, 1, 0), momentum, 36).velocity());
        assertEquals(capped.velocity(), capped.push(EAST, momentum, 36).velocity());
    }

    @Test
    void paidRefrigeratorTableMatchesPartialFullAndRecoveredSink() {
        var page = section(MasterBook.reference(), "Thermal / paid sink saturation and recovery");
        var steps = examples(page);
        assertTrue(compile(steps).manaCost().total() > 0);
        var east = new Energy.Offset(Energy.Face.EAST, 1);
        var west = new Energy.Offset(Energy.Face.WEST, 1);
        int[] startingSink = {1_019, 1_023, 900};
        int[] expectedSink = {1_023, 1_023, 926};
        int[] expectedPlates = {255, 255, 252};
        int[] expectedCold = {256, 256, 252};
        int plate = 256, cold = 256;
        for (int i = 0; i < startingSink.length; i++) {
            final int starting = plate, colder = cold, sink = startingSink[i];
            var result = Energy.apply(0, Energy.Cell.ambient(0).withHeat(starting), Energy.Material.COPPER,
                    offset -> thermalContact(offset.equals(east) ? sink : colder, Energy.Material.COPPER),
                    steps);
            plate = result.focus().heat();
            assertEquals(expectedPlates[i], plate);
            cold = result.cells().get(west).heat();
            assertEquals(expectedCold[i], cold);
            assertEquals(expectedSink[i], result.cells().get(east).heat());
            assertNumber(page, plate);
        }
    }

    private static Energy.Contact thermalContact(int heat, Energy.Material material) {
        return new Energy.Contact(Energy.Cell.ambient(0).withHeat(heat), material);
    }

    @Test
    void stationExampleGetsTheDocumentedHeatContrastFromTheActualLaws() {
        var page = section(MasterBook.reference(), "Field station / compare heat loss");
        var heater = examples(page);
        assertEquals(List.of(new Energy.Step(Energy.Op.HEAT, 64)), heater);
        assertTrue(page.body().contains("/place template vector_regnum:teaching/heat_loss_station"));
        assertTrue(page.body().contains("not generated"));
        assertTrue(compile(heater).manaCost().total() > 0);
        var ambient = Energy.Cell.ambient(0);
        var deposit = Energy.apply(0, ambient, Energy.Material.COPPER, ignored -> {
            throw new AssertionError("the example uses no active transfer");
        }, heater).focus();
        var held = Energy.contain(0, ambient, deposit, 1).at(60);
        var exposed = Energy.contain(0, ambient, deposit, 0).at(60);
        assertEquals(320, held.heat());
        assertTrue(exposed.heat() < held.heat());
        assertNumber(page, held.heat());
    }

    private static double slope(Optics.Trace trace, Optics.Material material) {
        var segment = trace.segments().stream().filter(s -> s.material() == material).findFirst().orElseThrow();
        var displacement = segment.to().minus(segment.from());
        return displacement.y() / displacement.x();
    }

    @Test
    void documentedFieldProfilesDifferAtHalfRadiusAndNotInTargetCount() {
        var page = section(MasterBook.reference(), "Field geometry / profile experiment");
        var profiled = new ArrayList<>(examples(page));
        assertEquals(List.of(new Energy.Step(Energy.Op.ANCHOR, 1),
                new Energy.Step(Energy.Op.FIELD_RADIUS, 8), new Energy.Step(Energy.Op.FIELD_PROFILE, 2)),
                profiled);
        profiled.add(new Energy.Step(Energy.Op.THRUST, 40));
        var ordinary = new ArrayList<>(profiled);
        ordinary.remove(2);
        assertEquals(2, compile(profiled).manaCost().rarity() - compile(ordinary).manaCost().rarity(), 1e-9);
        assertEquals(compile(profiled).declaredCost().durationTicks(),
                compile(ordinary).declaredCost().durationTicks());

        var definitions = List.of(FieldGeometry.Falloff.LINEAR, FieldGeometry.Falloff.QUADRATIC,
                FieldGeometry.Falloff.UNIFORM);
        var expected = List.of(.5, .25, 1.0);
        for (int i = 0; i < definitions.size(); i++) {
            var field = new FieldGeometry.Sphere(new UUID(0, i), Vector3.ZERO, 8,
                    new Vector3(0, .08, 0), definitions.get(i));
            assertEquals(expected.get(i), field.weightAt(new Vector3(4, 0, 0)), 1e-9);
            assertEquals(0, field.weightAt(new Vector3(9, 0, 0)), 1e-9);
        }
        var up = new FieldGeometry.Sphere(new UUID(0, 1), Vector3.ZERO, 8,
                new Vector3(0, .08, 0), FieldGeometry.Falloff.LINEAR);
        var down = new FieldGeometry.Sphere(new UUID(0, 2), Vector3.ZERO, 8,
                new Vector3(0, -.08, 0), FieldGeometry.Falloff.QUADRATIC);
        var net = FieldGeometry.sample(new Vector3(4, 0, 0), List.of(up, down));
        assertEquals(2, net.contributors());
        assertEquals(.02, net.force().y(), 1e-9);
    }

    @Test
    void documentedChannelWidthLimitsBothDirectionsWithoutChangingConservation() {
        var page = section(MasterBook.reference(), "Thermal / shared channel width");
        var narrowed = examples(page);
        assertEquals(List.of(new Energy.Step(Energy.Op.CHANNEL_WIDTH, 3),
                new Energy.Step(Energy.Op.LINK, 6), new Energy.Step(Energy.Op.CONDUCT, 16),
                new Energy.Step(Energy.Op.LINK, 5), new Energy.Step(Energy.Op.CONDUCT, 128)), narrowed);
        var unmodified = narrowed.subList(1, narrowed.size());
        assertEquals(3, compile(narrowed).manaCost().rarity() - compile(unmodified).manaCost().rarity(), 1e-9);

        var center = Energy.Cell.ambient(0).withHeat(512);
        var east = new Energy.Offset(Energy.Face.EAST, 1);
        var west = new Energy.Offset(Energy.Face.WEST, 1);
        java.util.function.Function<Energy.Offset, Energy.Contact> sample = offset ->
                thermalContact(offset.equals(east) ? 256 : 768, Energy.Material.COPPER);
        var result = Energy.apply(0, center, Energy.Material.COPPER, sample, narrowed);
        assertEquals(48, result.flows().values().stream().mapToInt(Math::abs).sum());
        assertEquals(528, result.focus().heat());
        assertEquals(272, result.cells().get(east).heat());
        assertEquals(736, result.cells().get(west).heat());
        assertEquals(1_536, result.focus().heat() + result.cells().values().stream()
                .mapToInt(Energy.Cell::heat).sum());
        var defaultResult = Energy.apply(0, center, Energy.Material.COPPER, sample, unmodified);
        assertEquals(128, defaultResult.flows().values().stream().mapToInt(Math::abs).sum());
        assertEquals(608, defaultResult.focus().heat());
        assertNumber(page, result.focus().heat());
    }

    @Test
    void counterspellingReferenceCompilesAndPaysWhileOpposedPulsesCancel() {
        var field = section(MasterBook.reference(), "Field geometry / counterspelling");
        assertTrue(field.body().contains("EXECUTE"));
        var shown = examples(field);
        assertEquals(List.of(
                new Energy.Step(Energy.Op.BODY, 3),
                new Energy.Step(Energy.Op.ANCHOR, 1),
                new Energy.Step(Energy.Op.FIELD_RADIUS, 8),
                new Energy.Step(Energy.Op.AXIS, 2),
                new Energy.Step(Energy.Op.THRUST, 40)), shown);
        assertTrue(Energy.validField(shown));
        var opposing = new ArrayList<>(shown);
        opposing.set(3, new Energy.Step(Energy.Op.AXIS, 1));
        assertTrue(Energy.validField(opposing));
        Program up = compile(shown);
        Program down = compile(opposing);
        assertEquals(up.manaCost().total(), down.manaCost().total(), 1e-9);
        assertTrue(up.manaCost().total() > 0, "cancellation is not a free cast");
        opposing.set(2, new Energy.Step(Energy.Op.FIELD_RADIUS, 1));
        assertEquals(63.0, up.manaCost().total() - compile(opposing).manaCost().total(), 1e-9,
                "8 squared minus 1 squared in ordinary base mana");

        var pulse = new Vector3(0, .08, 0);
        var a = sphere(1, 8, pulse);
        var b = sphere(2, 8, pulse.scaled(-1));
        var midpoint = new Vector3(4, 0, 0);
        assertEquals(.5, a.weightAt(midpoint), 1e-9);
        assertEquals(2, FieldGeometry.sample(midpoint, List.of(a, b)).contributors());
        assertEquals(Vector3.ZERO, FieldGeometry.sample(midpoint, List.of(a, b)).force());
        assertEquals(.04, FieldGeometry.sample(midpoint, List.of(a, sphere(2, 1, pulse.scaled(-1)))).force().y(), 1e-9);
        assertEquals(0, a.weightAt(new Vector3(8, 0, 0)), 1e-9);
    }

    @Test
    void operationalTopicsAndInstrumentRecipesCanBeFound() throws IOException {
        var pages = MasterBook.reference();
        for (String id : List.of("/vectorregnum journal record", "/vectorregnum journal study",
                "/vectorregnum journal inspect", "/vectorregnum journal compare",
                "/vectorregnum journal desk", "/vectorregnum journal desk held",
                "/vectorregnum lesson begin", "/vectorregnum lesson ask", "/vectorregnum lesson inspect",
                "/vectorregnum lesson listen", "/vectorregnum lesson listen stop", "/vectorregnum lesson show",
                "/vectorregnum lesson teach", "/vectorregnum experiment mark", "/vectorregnum experiment compare",
                "/vectorregnum experiment clear", "/vectorregnum library cast", "/vectorregnum library template",
                "/place template vector_regnum:teaching/heat_loss_station")) {
            assertTrue(pages.stream().anyMatch(page -> page.body().contains(id) && page.matches(id)), id);
        }
        var journal = section(pages, "Journals / sharing a design");
        assertTrue(journal.body().contains("journal inspect [page]"));
        assertTrue(journal.body().contains("Page 1 is the default") && journal.body().contains("eight sigils"));
        assertTrue(journal.body().contains("journal compare [page]"));
        assertTrue(journal.body().contains("Added means the draft has a sigil where the journal did not"));
        assertTrue(journal.body().contains("removed means the journal had one that the draft does not"));
        assertTrue(journal.body().contains("do not reveal either ID or any values"));

        var loader = getClass().getClassLoader();
        for (String language : List.of("en_us", "es_es")) {
            var guide = GuideDataLoader.loadForLocale(loader, language);
            var recipes = GuideRecipeCatalog.load(guide, loader);
            for (String item : List.of("mana_meter", "resonance_lens", "thaumometer", "elemental_prism",
                    "recording_crystal")) {
                String id = "vector_regnum:" + item;
                assertTrue(pages.stream().anyMatch(page -> page.title().equals("Recipe / " + item)), item);
                var context = guide.contextPage(id).orElseThrow();
                assertTrue(context.elements().stream().anyMatch(element ->
                        element.type() == GuideElement.Type.RECIPE && id.equals(element.metadata("recipe"))),
                        language + " points to the packaged recipe from " + id);
                var recipe = recipes.recipe(id).orElseThrow();
                assertEquals(id, recipe.result());
                assertEquals(1, recipe.resultCount());
            }
        }
    }

    @Test
    void reservoirReferenceShowsNetChangeRatherThanConduitThroughput() {
        var page = section(MasterBook.reference(), "Mana meter / measurement");
        var baseline = new ManaReservoir(ManaReservoir.Tier.CRYSTAL_VIAL, ManaAffinity.ARCANE, 80);
        var next = baseline.withStored(76);
        int ticks = 5;
        double delta = next.stored() - baseline.stored();
        double ratePerGameSecond = delta * 20.0 / ticks;
        var example = String.format(java.util.Locale.ROOT,
                "a Crystal Vial holds %d μ. If its ordinary storage changes from %d to %d μ in %d server ticks, "
                        + "the net change is %+.2f μ and the average is %+.2f μ/s.",
                baseline.capacity(), baseline.stored(), next.stored(), ticks, delta, ratePerGameSecond);
        assertTrue(page.body().contains(example));
        assertTrue(page.matches("reservoir separate history visible permitted"));
        assertTrue(page.body().contains("a same-tick read shows the delta only")
                && page.body().contains("1 through 1,200 ticks")
                && page.body().contains("device replacement")
                && page.body().contains("not the transfer rate along any conduit"));
    }

    // ---- Inline "VM_..., EXECUTE" examples that were previously only quoted, never executed. ----

    private static final Pattern PROGRAM = Pattern.compile("VM_[A-Z_]+ \\w+(?:, VM_[A-Z_]+ \\w+)*, EXECUTE");
    private static final AmbientManaField.Sample QUIET = new AmbientManaField.Sample(0, Vector3.ZERO);

    @Test
    void manaCurrentExampleIsPricedOnceAndConvertsOnlyTheQuotedHeat() {
        var page = section(MasterBook.reference(), "Mana current / paid thermal conversion");
        var program = firstProgram(page);
        assertEquals(List.of(new Energy.Step(Energy.Op.MANA_COUPLING, 1), new Energy.Step(Energy.Op.HEAT, 64),
                new Energy.Step(Energy.Op.LINK, 6), new Energy.Step(Energy.Op.CONDUCT, 64)), steps(program));
        var coupled = compileProgram(program);
        var uncoupled = compileProgram(program.replace("VM_MANA_COUPLING 1, ", ""));
        var opposite = compileProgram(program.replace("VM_LINK 6", "VM_LINK 5"));
        assertEquals(1.0, coupled.manaCost().rarity() - uncoupled.manaCost().rarity(), 1e-9,
                "coupling itself costs one base mana and the original Heat stays priced");
        assertEquals(coupled.manaCost().total(), opposite.manaCost().total(), 1e-9,
                "the opposite Link is the same quote");
        assertEquals(uncoupled.declaredCost().durationTicks(), coupled.declaredCost().durationTicks());

        var prose = numbers(Pattern.compile("(?s)becomes (\\d+) heat; Conduct divides it into (\\d+) and (\\d+) "
                + ".*?uncoupled Heat route, at (\\d+) and (\\d+)\\."), page);
        var steps = steps(program);
        var quiet = settle(steps, QUIET);
        assertEquals(prose[0], quiet.manaCoupling().realizedHeat());
        assertEquals(64 - prose[0], quiet.manaCoupling().residualWaste());
        assertEquals(quiet.manaCoupling().residualWaste(), quiet.lost());
        assertEquals(prose[1], quiet.focus().heat());
        assertEquals(prose[2], neighborHeat(quiet, Energy.Face.EAST));
        var plain = settle(steps.subList(1, steps.size()), null);
        assertEquals(prose[3], plain.focus().heat());
        assertEquals(prose[4], neighborHeat(plain, Energy.Face.EAST));
        assertNull(plain.manaCoupling());

        // A normal component of zero, a perpendicular flow, and the two aligned extremes.
        var sideways = settle(steps, new AmbientManaField.Sample(1, new Vector3(0, 1, 0)));
        assertEquals(quiet.manaCoupling().realizedHeat(), sideways.manaCoupling().realizedHeat(),
                "zero normal component retains 87.5 percent");
        var aiding = settle(steps, new AmbientManaField.Sample(1, EAST));
        assertEquals(64, aiding.manaCoupling().realizedHeat(), "aiding flow never exceeds the uncoupled amount");
        assertEquals(plain.focus().heat(), aiding.focus().heat());
        var opposing = settle(steps(program.replace("VM_LINK 6", "VM_LINK 5")), new AmbientManaField.Sample(1, EAST));
        assertEquals(48, opposing.manaCoupling().realizedHeat(), "the 75 percent floor");
        assertEquals(opposing.focus().heat(), neighborHeat(opposing, Energy.Face.WEST));
        assertTrue(opposing.focus().heat() < quiet.focus().heat());
        assertTrue(page.body().contains("between 75 and 100 percent") && page.body().contains("87.5 percent"));

        assertThrows(Energy.InvalidRoute.class, () -> settle(steps, null),
                "unavailable current refuses publication");
        assertRejected(program.replace(", EXECUTE", ", VM_INSULATE 10, EXECUTE"), "INVALID_MANA_COUPLING");
        assertRejected(program.replace("VM_MANA_COUPLING 1, ", "VM_MANA_COUPLING 1, VM_MANA_COUPLING 1, "),
                "INVALID_MANA_COUPLING");
    }

    @Test
    void exposedLinkPageNumbersMatchTheStraightPaidRouteWithAndWithoutTheModifier() {
        var page = section(MasterBook.reference(), "Energy opcode / VM_EXPOSED_LINK");
        assertTrue(SigilPalette.defaults().entry("VM_EXPOSED_LINK").isPresent());
        // The page quotes numbers but no "VM_..., EXECUTE" line, so the route is rebuilt from those numbers.
        var n = numbers(Pattern.compile("(?s)copper focus at (\\d+) and three at (\\d+): Pump (\\d+) sends (\\d+), "
                + "(\\d+) and (\\d+), stores (\\d+)/(\\d+)/(\\d+)/(\\d+) after (\\d+) of pump work, and loses "
                + "(\\d+) heat\\..*?gives (\\d+)/(\\d+)/(\\d+)/(\\d+) and loses no heat"), page);
        var exposed = List.of(new Energy.Step(Energy.Op.EXPOSED_LINK, 1), new Energy.Step(Energy.Op.LINK, 6),
                new Energy.Step(Energy.Op.SPAN, 3), new Energy.Step(Energy.Op.PUMP, n[2]));
        var plain = exposed.subList(1, exposed.size());
        assertTrue(compile(exposed).manaCost().total() > 0);
        assertEquals(1.0, compile(exposed).manaCost().rarity() - compile(plain).manaCost().rarity(), 1e-9,
                "Exposed Link adds one base mana");
        assertEquals(HeatEngine.pump(n[0], n[1], n[2], Energy.pumpWork(n[2])).work(), n[10], "the work that this gap takes");

        var e1 = new Energy.Offset(Energy.Face.EAST, 1);
        var e2 = new Energy.Offset(Energy.Face.EAST, 2);
        var e3 = new Energy.Offset(Energy.Face.EAST, 3);
        var with = Energy.apply(0, Energy.Cell.ambient(0).withHeat(n[0]), Energy.Material.COPPER,
                offset -> thermalContact(n[1], Energy.Material.COPPER), exposed);
        var without = Energy.apply(0, Energy.Cell.ambient(0).withHeat(n[0]), Energy.Material.COPPER,
                offset -> thermalContact(n[1], Energy.Material.COPPER), plain);
        assertEquals(List.of(n[3], n[4], n[5]), List.of(
                with.flows().get(new Energy.Edge(Energy.Offset.ZERO, e1)),
                with.flows().get(new Energy.Edge(e1, e2)), with.flows().get(new Energy.Edge(e2, e3))));
        assertEquals(List.of(n[6], n[7], n[8], n[9]), List.of(with.focus().heat(),
                with.cells().get(e1).heat(), with.cells().get(e2).heat(), with.cells().get(e3).heat()));
        assertEquals(n[11], with.lost());
        assertEquals(List.of(n[12], n[13], n[14], n[15]), List.of(without.focus().heat(),
                without.cells().get(e1).heat(), without.cells().get(e2).heat(), without.cells().get(e3).heat()));
        assertEquals(0, without.lost());
        assertEquals(n[11], (n[12] + n[13] + n[14] + n[15]) - (n[6] + n[7] + n[8] + n[9]),
                "the only difference is the heat given up to ambient");

        // Compiler-side contract: "one straight paid Conduct or Pump", no mixed outputs.
        compileProgram("VM_EXPOSED_LINK 1, VM_LINK 6, VM_SPAN 3, VM_PUMP " + n[2] + ", EXECUTE");
        compileProgram("VM_EXPOSED_LINK 1, VM_LINK 6, VM_SPAN 3, VM_CONDUCT 64, EXECUTE");
        assertRejected("VM_EXPOSED_LINK 1, VM_PUMP 64, VM_PUMP 64, EXECUTE", "INVALID_EXPOSED_LINK");
        assertRejected("VM_EXPOSED_LINK 1, VM_PUMP 64, VM_RADIATE 8, EXECUTE", "INVALID_EXPOSED_LINK");
        assertRejected("VM_EXPOSED_LINK 1, VM_HEAT 8, EXECUTE", "INVALID_EXPOSED_LINK");
    }

    @Test
    void collimatingExampleIsPricedAtOneBaseManaAndOnlyReroutesTheRadiatedHeat() {
        var page = section(MasterBook.reference(), "Light / collimating waste heat");
        var program = firstProgram(page);
        assertEquals(List.of(new Energy.Step(Energy.Op.HEAT, 80), new Energy.Step(Energy.Op.RADIATE, 40),
                new Energy.Step(Energy.Op.COLLIMATE, 1)), steps(program));
        var collimated = compileProgram(program);
        var radiating = compileProgram(program.replace("VM_COLLIMATE 1, ", ""));
        assertEquals(1.0, collimated.manaCost().rarity() - radiating.manaCost().rarity(), 1e-9);
        assertEquals(radiating.declaredCost().durationTicks(), collimated.declaredCost().durationTicks());
        assertTrue(page.body().contains("up to " + Energy.Op.RADIATE.max + " already debited"));

        var steps = steps(program);
        var ray = Energy.apply(0, Energy.Cell.ambient(0), Energy.Material.COPPER, offset -> {
            throw new AssertionError("collimation uses no transfer");
        }, steps);
        var local = Energy.apply(0, Energy.Cell.ambient(0), Energy.Material.COPPER, offset -> {
            throw new AssertionError("collimation uses no transfer");
        }, steps.subList(0, 2));
        assertTrue(ray.collimated());
        assertFalse(local.collimated());
        assertEquals(40, ray.light());
        assertEquals(local.light(), ray.light(), "the same debited heat; no second source of energy");
        assertEquals(local.focus(), ray.focus());
        var capped = compileProgram("VM_HEAT 256, VM_RADIATE 120, VM_RADIATE 120, VM_COLLIMATE 1, EXECUTE");
        assertTrue(capped.manaCost().total() > 0);
        assertEquals(Energy.Op.RADIATE.max, Energy.apply(0, Energy.Cell.ambient(0), Energy.Material.COPPER,
                offset -> { throw new AssertionError("no transfer"); },
                steps("VM_HEAT 256, VM_RADIATE 120, VM_RADIATE 120, VM_COLLIMATE 1, EXECUTE")).light());
        var none = Energy.apply(0, Energy.Cell.ambient(0), Energy.Material.COPPER, offset -> {
            throw new AssertionError("no transfer");
        }, List.of(new Energy.Step(Energy.Op.RADIATE, 40), new Energy.Step(Energy.Op.COLLIMATE, 1)));
        assertEquals(0, none.light(), "from ambient with no surplus there is no ray");

        assertRejected(program.replace(", EXECUTE", ", VM_BEAM 10, EXECUTE"), "INVALID_COLLIMATION");
        assertRejected("VM_COLLIMATE 1, VM_HEAT 80, VM_RADIATE 40, EXECUTE", "INVALID_COLLIMATION");
        assertRejected(program.replace("VM_RADIATE 40", "VM_BELOW 400, VM_RADIATE 40"), "INVALID_COLLIMATION");
        assertRejected(program.replace("VM_COLLIMATE 1", "VM_COLLIMATE 1, VM_RADIATE 10"), "INVALID_COLLIMATION");
    }

    @Test
    void contourExampleChangesNothingExceptTheCosmeticRing() {
        var page = section(MasterBook.reference(), "Energy / cosmetic contour");
        var program = firstProgram(page);
        assertEquals(List.of(new Energy.Step(Energy.Op.HEAT, 40)), steps(program));
        var styles = Pattern.compile("text parameter is (\\w+), (\\w+) or (\\w+)\\.").matcher(page.body());
        assertTrue(styles.find(), "the page lists its styles");
        for (int i = 1; i <= styles.groupCount(); i++) {
            compileProgram("VM_HEAT 40, VM_CONTOUR " + styles.group(i) + ", EXECUTE");
        }
        var contoured = compileProgram(program);
        var bare = compileProgram(program.replace("VM_CONTOUR ward, ", ""));
        assertEquals(energyOf(bare), energyOf(contoured), "the executable energy is unchanged");
        assertEquals(bare.declaredCost().rarity(), contoured.declaredCost().rarity(), 1e-9);
        assertEquals(bare.declaredCost().physicalWork(), contoured.declaredCost().physicalWork(), 1e-9);
        assertEquals(bare.declaredCost().durationTicks(), contoured.declaredCost().durationTicks());
        assertTrue(contoured.instructions().stream().anyMatch(i ->
                i.semantic() != null && i.semantic().opcode() == SemanticOpcode.RENDER));
        assertTrue(bare.instructions().stream().noneMatch(i ->
                i.semantic() != null && i.semantic().opcode() == SemanticOpcode.RENDER));
        var settled = Energy.apply(0, Energy.Cell.ambient(0), Energy.Material.COPPER, offset -> {
            throw new AssertionError("no transfer");
        }, energyOf(contoured));
        assertEquals(Energy.AMBIENT + 40, settled.focus().heat());

        assertRejected("VM_HEAT 40, VM_CONTOUR sparkle, EXECUTE", "INVALID_CONTOUR_STYLE");
        assertRejected("VM_CONTOUR ward, VM_HEAT 40, EXECUTE", "MISPLACED_CONTOUR");
        assertRejected("VM_HEAT 40, VM_CONTOUR ward, VM_CONTOUR ward, EXECUTE", "DUPLICATE_CONTOUR");
        assertRejected("VM_BELOW 300, VM_CONTOUR ward, EXECUTE", "CONTOUR_NEEDS_ENERGY");
    }

    @Test
    void thermalExperimentsExampleReproducesTheQuotedThreeWaySplit() {
        var page = section(MasterBook.reference(), "Thermal experiments");
        var program = firstProgram(page);
        assertEquals(List.of(new Energy.Step(Energy.Op.HEAT, 200), new Energy.Step(Energy.Op.LINK, 5),
                new Energy.Step(Energy.Op.CONDUCT, 128), new Energy.Step(Energy.Op.LINK, 6),
                new Energy.Step(Energy.Op.CONDUCT, 128)), steps(program));
        assertTrue(compileProgram(program).manaCost().total() > 0);
        var gains = numbers(Pattern.compile("iron gains (\\d+), wood gains (\\d+) and copper keeps (\\d+)"), page);
        var west = new Energy.Offset(Energy.Face.WEST, 1);
        var east = new Energy.Offset(Energy.Face.EAST, 1);
        var result = Energy.apply(0, Energy.Cell.ambient(0), Energy.Material.COPPER, offset ->
                thermalContact(Energy.AMBIENT, offset.equals(west) ? Energy.Material.IRON : Energy.Material.WOOD),
                steps(program));
        assertEquals(gains[0], result.cells().get(west).heat() - Energy.AMBIENT);
        assertEquals(gains[1], result.cells().get(east).heat() - Energy.AMBIENT);
        assertEquals(gains[2], result.focus().heat() - Energy.AMBIENT);
        assertEquals(200, gains[0] + gains[1] + gains[2], "all authored heat is accounted for");

        // The throughput table and the direction key quoted on the same page.
        var table = numbers(Pattern.compile("copper and gold pass (\\d+), netherite (\\d+), iron (\\d+), "
                + "diamond (\\d+), ordinary solids (\\d+), logs or planks (\\d+), obsidian (\\d+)"), page);
        assertEquals(List.of(Energy.Material.COPPER, Energy.Material.GOLD, Energy.Material.NETHERITE,
                Energy.Material.IRON, Energy.Material.DIAMOND, Energy.Material.STONE, Energy.Material.WOOD,
                Energy.Material.OBSIDIAN).stream().map(m -> m.throughput).toList(),
                List.of(table[0], table[0], table[1], table[2], table[3], table[4], table[5], table[6]));
        assertEquals(List.of(Energy.Face.DOWN, Energy.Face.UP, Energy.Face.NORTH, Energy.Face.SOUTH,
                Energy.Face.WEST, Energy.Face.EAST), List.of(Energy.Face.values()));
        assertTrue(page.body().contains("1 down (default), 2 up, 3 north, 4 south, 5 west or 6 east"));
        assertTrue(page.body().contains("Values range from 0 to " + Energy.CAPACITY)
                && page.body().contains("Ambient is " + Energy.AMBIENT));
    }

    @Test
    void heatOverDistanceExampleMatchesTheQuotedBlockHeatsAndArcs() {
        var page = section(MasterBook.reference(), "Heat over distance");
        var program = firstProgram(page);
        assertEquals(List.of(new Energy.Step(Energy.Op.HEAT, 256), new Energy.Step(Energy.Op.LINK, 6),
                new Energy.Step(Energy.Op.SPAN, 3), new Energy.Step(Energy.Op.CONDUCT, 128)), steps(program));
        var spanThree = compileProgram(program);
        var spanOne = compileProgram(program.replace("VM_SPAN 3", "VM_SPAN 1"));
        assertEquals(2.0, spanThree.manaCost().rarity() - spanOne.manaCost().rarity(), 1e-9,
                "one base mana per block beyond the first");

        var finish = numbers(Pattern.compile("finish at (\\d+), (\\d+), (\\d+) and (\\d+) before cooling"), page);
        var arcs = numbers(Pattern.compile("arcs show (\\d+), (\\d+) and (\\d+) units"), page);
        var e1 = new Energy.Offset(Energy.Face.EAST, 1);
        var e2 = new Energy.Offset(Energy.Face.EAST, 2);
        var e3 = new Energy.Offset(Energy.Face.EAST, 3);
        var result = Energy.apply(0, Energy.Cell.ambient(0), Energy.Material.COPPER,
                offset -> thermalContact(Energy.AMBIENT, Energy.Material.COPPER), steps(program));
        assertEquals(List.of(finish[0], finish[1], finish[2], finish[3]), List.of(result.focus().heat(),
                result.cells().get(e1).heat(), result.cells().get(e2).heat(), result.cells().get(e3).heat()));
        assertEquals(List.of(arcs[0], arcs[1], arcs[2]), List.of(
                result.flows().get(new Energy.Edge(Energy.Offset.ZERO, e1)),
                result.flows().get(new Energy.Edge(e1, e2)), result.flows().get(new Energy.Edge(e2, e3))));
        assertEquals(4 * Energy.AMBIENT + 256, finish[0] + finish[1] + finish[2] + finish[3],
                "the authored heat is conserved across the four blocks");

        // "Obsidian is a valid insulator and passes zero."
        var blocked = Energy.apply(0, Energy.Cell.ambient(0), Energy.Material.COPPER, offset -> thermalContact(
                Energy.AMBIENT, offset.equals(e2) ? Energy.Material.OBSIDIAN : Energy.Material.COPPER), steps(program));
        assertTrue(blocked.flows().isEmpty());
        assertEquals(Energy.AMBIENT + 256, blocked.focus().heat());
    }

    @Test
    void recoveringAFallExamplesCaptureDriveAndLiftReproduceTheQuotedHeat() {
        var page = section(MasterBook.reference(), "Motion / recovering a fall");
        var programs = programs(page);
        assertEquals(3, programs.size(), "capture, drive and lift examples");
        var capture = programs.get(0);
        var drive = programs.get(1);
        var lift = programs.get(2);
        assertEquals(List.of(new Energy.Step(Energy.Op.CAPTURE, 100), new Energy.Step(Energy.Op.INSULATE, 200)),
                steps(capture));
        assertEquals(List.of(new Energy.Step(Energy.Op.AXIS, 2), new Energy.Step(Energy.Op.DRIVE, 64)), steps(drive));
        assertEquals(List.of(new Energy.Step(Energy.Op.HEAT, 32), new Energy.Step(Energy.Op.BODY, 3),
                new Energy.Step(Energy.Op.AXIS, 2), new Energy.Step(Energy.Op.DRIVE, 16),
                new Energy.Step(Energy.Op.INSULATE, 100)), steps(lift));
        for (var program : programs) assertTrue(compileProgram(program).manaCost().total() > 0, program);

        // Mass one at speed two onto a fixed support: 16 * 1 * 2^2 = 64, all of it returned.
        var prose = numbers(Pattern.compile("kinetic energy is (\\d+) units\\. Capture returns (\\d+)\\. "
                + "Ambient (\\d+) becomes (\\d+)\\."), page);
        var falling = new Motion.Frame[] {new Motion.Frame(1, new Vector3(2, 0, 0), 0, Vector3.ZERO)};
        assertEquals(prose[0], falling[0].energy(), 1e-9);
        var caught = Energy.apply(0, Energy.Cell.ambient(0).withHeat(prose[2]), Energy.Material.COPPER,
                offset -> { throw new AssertionError("no transfer"); }, steps(capture), motionOf(falling));
        assertEquals(prose[3], caught.focus().heat());
        assertEquals(prose[1], caught.focus().heat() - prose[2]);
        assertEquals(0, falling[0].velocity().length(), 1e-9, "capture stops relative motion");
        assertTrue(page.body().contains("ten seconds"));
        assertEquals(10 * 20, caught.focus().insulatedUntil());
        assertEquals(prose[3], caught.focus().at(200).heat(), "held against passive loss for ten seconds");
        assertEquals(prose[3] - 10, Energy.Cell.ambient(0).withHeat(prose[3]).at(200).heat(),
                "an uninsulated deposit would have cooled");
        assertEquals(Energy.CAPACITY, new Motion.Frame(1, new Vector3(2, 0, 0), 0, Vector3.ZERO)
                .capture(100, 1_000).heat(), "overflow above 1024 is vented");

        // Another caster drives the stored surplus into a body at rest.
        var rise = Pattern.compile("rise at up to ([\\d.]+) blocks per tick from rest").matcher(page.body());
        assertTrue(rise.find());
        var resting = new Motion.Frame[] {new Motion.Frame(1, Vector3.ZERO, 0, Vector3.ZERO)};
        var driven = Energy.apply(0, Energy.Cell.ambient(0).withHeat(prose[3]), Energy.Material.COPPER,
                offset -> { throw new AssertionError("no transfer"); }, steps(drive), motionOf(resting));
        assertEquals(Double.parseDouble(rise.group(1)), resting[0].velocity().y(), 1e-3);
        assertEquals(0, resting[0].velocity().x(), 1e-9);
        assertEquals(Energy.AMBIENT, driven.focus().heat(), "the whole 64 surplus was spent");

        // Lift: heat 32 on a fresh support, drive budget 16, 16 surplus remains.
        var surplus = numbers(Pattern.compile("fresh support retains (\\d+) surplus"), page);
        var body = new Motion.Frame[] {new Motion.Frame(1, Vector3.ZERO, 0, Vector3.ZERO)};
        var lifted = Energy.apply(0, Energy.Cell.ambient(0), Energy.Material.COPPER,
                offset -> { throw new AssertionError("no transfer"); }, steps(lift), motionOf(body));
        assertEquals(surplus[0], lifted.focus().heat() - Energy.AMBIENT);
        assertTrue(body[0].velocity().y() > 0 && body[0].velocity().y() < 1.5, "budget-limited impulse");
        assertEquals(100, lifted.focus().insulatedUntil());
    }

    @Test
    void everySigilInEveryInlineBookExampleIsARegisteredSigilWithAnInRangeAmount() {
        var palette = SigilPalette.defaults();
        int checked = 0;
        for (var page : MasterBook.reference()) {
            for (String program : programs(page)) {
                checked++;
                for (String token : program.split(", ")) {
                    String id = token.split(" ")[0];
                    assertTrue(palette.entry(id).isPresent(), id + " is not registered (" + page.title() + ")");
                    var op = Arrays.stream(Energy.Op.values()).filter(o -> ("VM_" + o.name()).equals(id)).findFirst();
                    if (op.isPresent() && token.split(" ")[1].matches("\\d+")) {
                        int amount = Integer.parseInt(token.split(" ")[1]);
                        assertTrue(amount >= 1 && amount <= op.get().max, token + " in " + page.title());
                    }
                }
            }
        }
        assertTrue(checked >= 15, "the book should still carry its inline examples; found " + checked);
        for (String title : List.of("Mana current / paid thermal conversion", "Light / collimating waste heat",
                "Energy / cosmetic contour", "Thermal experiments", "Heat over distance",
                "Motion / recovering a fall")) {
            assertFalse(programs(section(MasterBook.reference(), title)).isEmpty(), title);
        }
    }

    /** An administrator copies these. One that stops short or doesn't compile is worse than none. */
    @Test
    void everyWorkedCircleInTheBookEndsAndCompiles() {
        var words = "(?: -?\\.?\\d[\\d.]*| [a-z_]+)";
        var circle = Pattern.compile("VM_[A-Z_]+" + words + "+(?:, VM_[A-Z_]+" + words + "*)*(, EXECUTE)?");
        var wrong = new ArrayList<String>();
        int checked = 0;
        for (var page : MasterBook.reference()) {
            var found = circle.matcher(page.body());
            while (found.find()) {
                boolean ends = found.group(1) != null;
                // One or two sigils without an end are a mention. A longer run is meant to be drawn.
                if (!ends && found.group().split(", ").length < 3) continue;
                checked++;
                if (!ends) wrong.add(page.title() + " has no EXECUTE: " + found.group());
                else if (compilation(found.group()).hasErrors())
                    wrong.add(page.title() + ": " + found.group() + " -> " + compilation(found.group()).diagnostics());
            }
        }
        assertTrue(wrong.isEmpty(), String.join("\n", wrong));
        assertTrue(checked >= 25, "worked circles found: " + checked);
    }

    private static List<String> programs(MasterBook.Page page) {
        return PROGRAM.matcher(page.body()).results().map(MatchResult::group).toList();
    }

    private static String firstProgram(MasterBook.Page page) {
        var found = programs(page);
        assertFalse(found.isEmpty(), "no inline example left on " + page.title());
        return found.getFirst();
    }

    /** Numeric sigils only; text sigils such as VM_CONTOUR ward and EXECUTE are not energy steps. */
    private static List<Energy.Step> steps(String program) {
        return Arrays.stream(program.split(", ")).filter(token -> token.matches("VM_[A-Z_]+ \\d+")).map(token -> {
            String[] part = token.split(" ");
            return new Energy.Step(Energy.Op.valueOf(part[0].substring(3)), Integer.parseInt(part[1]));
        }).toList();
    }

    private static List<PlacedSigil> sigils(String program) {
        List<PlacedSigil> placed = new ArrayList<>();
        for (String token : program.split(", ")) {
            var coordinate = new CircleCoordinate(0, placed.size());
            if (token.equals("EXECUTE")) {
                placed.add(new PlacedSigil(coordinate, "EXECUTE"));
                continue;
            }
            String[] part = token.split(" ");
            var values = Arrays.stream(part).skip(1).<CircleValue>map(word -> word.matches("-?[\\d.]+") ? new CircleValue.NumberValue(word)
                    : word.equals("true") || word.equals("false") ? new CircleValue.BooleanValue(Boolean.parseBoolean(word))
                    : new CircleValue.TextValue(word)).toList();
            placed.add(new PlacedSigil(coordinate, part[0], values));
        }
        return placed;
    }

    private static Vm2CircleCompilation compilation(String program) {
        return Vm2CircleCompiler.compile(new MagicCircle(1, "reference-fixture", "Reference fixture", 1, 8,
                sigils(program)), CORE);
    }

    private static Program compileProgram(String program) {
        var compiled = compilation(program);
        assertFalse(compiled.hasErrors(), program + " -> " + compiled.diagnostics());
        return compiled.compiledProgram().orElseThrow();
    }

    private static void assertRejected(String program, String code) {
        var compiled = compilation(program);
        assertTrue(compiled.hasErrors(), "should not compile: " + program);
        assertTrue(compiled.diagnostics().stream().anyMatch(diagnostic -> diagnostic.code().equals(code)),
                program + " -> " + compiled.diagnostics());
    }

    private static List<Energy.Step> energyOf(Program program) {
        return program.instructions().stream().map(Instruction::semantic)
                .filter(step -> step != null && step.opcode() == SemanticOpcode.ENERGY)
                .map(Energy.Step::read).toList();
    }

    private static int[] numbers(Pattern pattern, MasterBook.Page page) {
        var matcher = pattern.matcher(page.body());
        assertTrue(matcher.find(), "the prose on " + page.title() + " no longer matches " + pattern.pattern());
        return IntStream.rangeClosed(1, matcher.groupCount()).map(i -> Integer.parseInt(matcher.group(i))).toArray();
    }

    /** Copper focus at ambient with copper neighbors; a null sample means no coupling is requested. */
    private static Energy.Result settle(List<Energy.Step> steps, AmbientManaField.Sample sample) {
        return Energy.apply(0, Energy.Cell.ambient(0), Energy.Material.COPPER,
                offset -> thermalContact(Energy.AMBIENT, Energy.Material.COPPER), steps,
                (step, heat) -> { throw new AssertionError("no motion expected for " + step); }, sample);
    }

    private static int neighborHeat(Energy.Result result, Energy.Face face) {
        return result.cells().get(new Energy.Offset(face, 1)).heat();
    }

    /** A fixed-support body whose capture and drive follow the same Motion laws the casting adapter uses. */
    private static Energy.MechanicalExchange motionOf(Motion.Frame[] frame) {
        int[] axis = {1};
        return (step, heat) -> switch (step.op()) {
            case BODY -> heat;
            case AXIS -> {
                axis[0] = step.amount();
                yield heat;
            }
            case CAPTURE -> {
                var exchange = frame[0].capture(step.amount(), heat);
                frame[0] = exchange.frame();
                yield exchange.heat();
            }
            case DRIVE -> {
                var exchange = frame[0].drive(axisVector(axis[0]), step.amount(), heat);
                frame[0] = exchange.frame();
                yield exchange.heat();
            }
            default -> throw new AssertionError("unexpected motion step " + step);
        };
    }

    private static Vector3 axisVector(int axis) {
        return switch (axis) {
            case 1 -> new Vector3(0, -1, 0);
            case 2 -> new Vector3(0, 1, 0);
            case 3 -> new Vector3(0, 0, -1);
            case 4 -> new Vector3(0, 0, 1);
            case 5 -> new Vector3(-1, 0, 0);
            case 6 -> EAST;
            default -> throw new AssertionError("axis " + axis);
        };
    }

    private static Optics.Trace transmission(int energy, Optics.Material glass) {
        return Optics.trace(CORE.origin(), EAST, energy, (x, y, z) -> switch (x) {
            case 2, 3 -> glass;
            case 5 -> Optics.Material.OPAQUE;
            default -> Optics.Material.AIR;
        });
    }

    private static FieldGeometry.Sphere sphere(long id, double radius, Vector3 direction) {
        return new FieldGeometry.Sphere(new UUID(0, id), Vector3.ZERO, radius, direction, FieldGeometry.Falloff.LINEAR);
    }

    private static MasterBook.Page section(List<MasterBook.Page> pages, String title) {
        return pages.stream().filter(page -> page.title().equals(title)).findFirst().orElseThrow();
    }

    private static List<Energy.Step> examples(MasterBook.Page page) {
        return SIGIL.matcher(page.body()).results().map(match -> new Energy.Step(
                Energy.Op.valueOf(match.group(1).substring(3)), Integer.parseInt(match.group(2)))).toList();
    }

    private static void assertNumber(MasterBook.Page page, int n) {
        assertTrue(Pattern.compile("\\b" + n + "\\b").matcher(page.body()).find(),
                "missing executable example's result " + n + " in " + page.title());
    }

    private static Program compile(List<Energy.Step> example) {
        List<PlacedSigil> steps = new ArrayList<>();
        for (Energy.Step step : example) {
            steps.add(new PlacedSigil(new CircleCoordinate(0, steps.size()), "VM_" + step.op().name(),
                    List.of(new CircleValue.NumberValue(Integer.toString(step.amount())))));
        }
        steps.add(new PlacedSigil(new CircleCoordinate(0, steps.size()), "EXECUTE"));
        var compiled = Vm2CircleCompiler.compile(new MagicCircle(1, "reference-fixture",
                "Reference fixture", 1, 8, steps), CORE);
        assertFalse(compiled.hasErrors(), compiled.diagnostics().toString());
        return compiled.compiledProgram().orElseThrow();
    }
}
