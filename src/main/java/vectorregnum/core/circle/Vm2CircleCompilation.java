package vectorregnum.core.circle;

import vectorregnum.core.vm2.Program;

import java.util.List;
import java.util.Optional;

/** Result of lowering a clockwise authored circle directly into vm2 bytecode. {@code linework} is empty when no page was drawn. */
public record Vm2CircleCompilation(
        List<PlacedSigil> executionOrder, Program program, List<CircleDiagnostic> diagnostics, vectorregnum.core.casting.Linework linework) {
    public Vm2CircleCompilation {
        executionOrder = List.copyOf(executionOrder);
        diagnostics = List.copyOf(diagnostics);
    }

    public Vm2CircleCompilation(List<PlacedSigil> executionOrder, Program program, List<CircleDiagnostic> diagnostics) {
        this(executionOrder, program, diagnostics, vectorregnum.core.casting.Linework.NONE);
    }

    public boolean hasErrors() {
        return diagnostics.stream().anyMatch(diagnostic ->
                diagnostic.severity() == CircleDiagnostic.Severity.ERROR);
    }

    public Optional<Program> compiledProgram() {
        return Optional.ofNullable(program);
    }
}
