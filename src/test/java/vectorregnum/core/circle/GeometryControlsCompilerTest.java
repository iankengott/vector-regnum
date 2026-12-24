package vectorregnum.core.circle;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import vectorregnum.core.physics.Energy;
import vectorregnum.core.vm2.Vector3;

final class GeometryControlsCompilerTest {
    private static Vm2CircleCompilation compile(String... instructions) {
        var sigils = new ArrayList<PlacedSigil>();
        for (String text : instructions) {
            var parts = text.split(" ");
            sigils.add(new PlacedSigil(new CircleCoordinate(0, sigils.size()), "VM_" + parts[0],
                    List.of(new CircleValue.NumberValue(parts[1]))));
        }
        sigils.add(new PlacedSigil(new CircleCoordinate(0, sigils.size()), "EXECUTE"));
        return Vm2CircleCompiler.compile(new MagicCircle(1, "geometry", "Geometry", 1, 12, sigils),
                new Vm2CircleCompiler.Context("caster", Vector3.ZERO, new Vector3(1, 0, 0)));
    }

    private static double price(String... instructions) {
        var result = compile(instructions);
        assertFalse(result.hasErrors(), () -> result.diagnostics().toString());
        return result.compiledProgram().orElseThrow().manaCost().total();
    }

    @Test
    void chargesEveryAdditionalNotchWithoutChangingUnmodifiedPlans() {
        var first = price("ANCHOR 1", "FIELD_RADIUS 4", "FIELD_PROFILE 1", "GRAVITY 20");
        var last = price("ANCHOR 1", "FIELD_RADIUS 4", "FIELD_PROFILE 3", "GRAVITY 20");
        assertEquals(2, last - first, 1e-8);
        assertTrue(first > price("ANCHOR 1", "FIELD_RADIUS 4", "GRAVITY 20"));
        assertEquals(7, price("CHANNEL_WIDTH 8", "LINK 6", "CONDUCT 128")
                - price("CHANNEL_WIDTH 1", "LINK 6", "CONDUCT 128"), 1e-8);
        assertTrue(price("CHANNEL_WIDTH 1", "LINK 6", "CONDUCT 128") > price("LINK 6", "CONDUCT 128"));
        assertFalse(Energy.Op.CHANNEL_WIDTH.motion());
        assertTrue(Energy.Op.CHANNEL_WIDTH.thermal());
        assertTrue(Energy.Op.FIELD_PROFILE.motion());
        assertFalse(Energy.Op.FIELD_PROFILE.thermal());
    }

    @Test
    void aFieldThatSelectsNobodyMustBeAShapedThrust() {
        assertTrue(compile("BODY 4", "ANCHOR 1", "FIELD_RADIUS 8", "AXIS 1", "THRUST 40").diagnostics().isEmpty());
        for (var result : List.of(compile("BODY 4", "FORCE 10"), compile("BODY 4", "ANCHOR 1", "THRUST 40"),
                compile("BODY 4", "ANCHOR 1", "FIELD_RADIUS 8", "GRAVITY 40")))
            assertEquals("INVALID_EMPTY_FIELD", result.diagnostics().getFirst().code());
    }

    @Test
    void requiresASingleProfileBetweenRadiusAndFinalForce() {
        for (var result : List.of(compile("FIELD_PROFILE 1", "THRUST 1"),
                compile("ANCHOR 1", "FIELD_PROFILE 1", "FIELD_RADIUS 2", "THRUST 2"),
                compile("ANCHOR 1", "FIELD_RADIUS 2", "FIELD_PROFILE 2", "FIELD_PROFILE 3", "THRUST 2"),
                compile("ANCHOR 1", "FIELD_RADIUS 3", "ABOVE 250", "FIELD_PROFILE 1", "GRAVITY 20"),
                compile("ANCHOR 1", "FIELD_RADIUS 3", "FIELD_PROFILE 1", "FORCE 10"))) {
            var fault = result.diagnostics().getFirst();
            assertEquals("INVALID_FIELD_SHAPE", fault.code());
            assertEquals("VM_FIELD_PROFILE", result.executionOrder().get(fault.sourceIndex()).type());
            assertTrue(result.compiledProgram().isEmpty());
        }
    }

    @Test
    void widthCannotBeConditionalDuplicatedOrPlacedAfterAWithdrawal() {
        for (var result : List.of(compile("CHANNEL_WIDTH 1", "HEAT 2"),
                compile("ABOVE 250", "CHANNEL_WIDTH 3", "PUMP 128"),
                compile("CHANNEL_WIDTH 1", "CHANNEL_WIDTH 2", "PUMP 60"),
                compile("CONDUCT 12", "CHANNEL_WIDTH 2", "PUMP 120"))) {
            var fault = result.diagnostics().getFirst();
            assertEquals("INVALID_CHANNEL_WIDTH", fault.code());
            assertEquals("VM_CHANNEL_WIDTH", result.executionOrder().get(fault.sourceIndex()).type());
            assertTrue(result.compiledProgram().isEmpty());
        }
        assertTrue(compile("CHANNEL_WIDTH 9", "PUMP 1").hasErrors());
        assertTrue(compile("ANCHOR 1", "FIELD_RADIUS 2", "FIELD_PROFILE 4", "THRUST 2").hasErrors());
    }

    @Test
    void cannotBypassOrReplayDeclaredGeometryButOtherBranchesStillWork() {
        for (var bypass : List.of(
                compile("HEAT 128", "JUMP 3", "CHANNEL_WIDTH 2", "LINK 6", "SPAN 2", "PUMP 128"),
                compile("ANCHOR 1", "FIELD_RADIUS 2", "JUMP 4", "FIELD_PROFILE 2", "THRUST 20"),
                compile("HEAT 16", "RADIATE 16", "JUMP 4", "COLLIMATE 1"),
                compile("CHANNEL_WIDTH 3", "CONDUCT 12", "JUMP 0"))) {
            var diagnostic = bypass.diagnostics().getFirst();
            assertEquals("GEOMETRY_CONTROL_FLOW", diagnostic.code());
            assertEquals("VM_JUMP", bypass.executionOrder().get(diagnostic.sourceIndex()).type());
            assertTrue(bypass.compiledProgram().isEmpty());
        }
        assertFalse(compile("JUMP 2", "HEAT 80", "CHANNEL_WIDTH 2", "CONDUCT 64").hasErrors());
        assertFalse(compile("JUMP 2", "HEAT 80", "HEAT 16").hasErrors());
    }

    @Test
    void optionalWidthAndProfileCoexistWithThermalGuardsAndPreserveCoordinates() {
        var result = compile("CHANNEL_WIDTH 4", "ABOVE 256", "CONDUCT 64",
                "ANCHOR 1", "FIELD_RADIUS 4", "FIELD_PROFILE 2", "AXIS 2", "THRUST 8");
        assertFalse(result.hasErrors(), () -> result.diagnostics().toString());
        var list = result.compiledProgram().orElseThrow().instructions();
        assertEquals(9, list.size());
        assertEquals(Energy.Op.CHANNEL_WIDTH, Energy.Step.read(list.getFirst().semantic()).op());
        assertEquals(Energy.Op.FIELD_PROFILE, Energy.Step.read(list.get(5).semantic()).op());
        assertEquals(5, list.get(5).source().sourceIndex());
    }
}
