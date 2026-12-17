package vectorregnum.neoforge.master;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.core.circle.Vm2CircleCompiler;
import vectorregnum.core.physics.Energy;
import vectorregnum.core.physics.FieldGeometry;
import vectorregnum.core.physics.Motion;
import vectorregnum.core.physics.Optics;
import vectorregnum.core.vm2.Program;
import vectorregnum.core.vm2.Vector3;
import vectorregnum.neoforge.guide.GuideDataLoader;
import vectorregnum.neoforge.guide.GuideElement;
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
        // Each added beam unit costs one base mana; the timed output is a separate duration contribution.
        assertEquals(39.0, stronger.manaCost().rarity() - weaker.manaCost().rarity(), 1e-9);
        assertEquals(390, stronger.declaredCost().durationTicks() - weaker.declaredCost().durationTicks());
        assertEquals(39 + 390 * .025, stronger.manaCost().total() - weaker.manaCost().total(), 1e-9);
        assertEquals(1200, compile(List.of(new Energy.Step(Energy.Op.BEAM, 256))).declaredCost().durationTicks());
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
        var expected = Map.of(Energy.Material.IRON, List.of(64, 8, 72),
                Energy.Material.COPPER, List.of(128, 16, 144), Energy.Material.OBSIDIAN, List.of(0, 0, 0));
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
        int[] startingSink = {1_019, 1_024, 900};
        int[] expectedSink = {1_024, 1_024, 1_000};
        int[] expectedPlates = {254, 254, 214};
        int plate = 256;
        for (int i = 0; i < startingSink.length; i++) {
            final int starting = plate, sink = startingSink[i];
            var result = Energy.apply(0, Energy.Cell.ambient(0).withHeat(starting), Energy.Material.COPPER,
                    offset -> thermalContact(offset.equals(east) ? sink : starting, Energy.Material.COPPER),
                    steps);
            plate = result.focus().heat();
            assertEquals(expectedPlates[i], plate);
            assertEquals(plate, result.cells().get(west).heat());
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
