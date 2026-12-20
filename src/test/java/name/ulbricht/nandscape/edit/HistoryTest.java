package name.ulbricht.nandscape.edit;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import name.ulbricht.nandscape.model.Circuit;
import name.ulbricht.nandscape.model.Project;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HistoryTest {

    private static final Project A = project("a");
    private static final Project B = project("b");
    private static final Project C = project("c");

    @Test
    void undoAndRedoWalkThroughTheSteps() {
        final var history = new History();
        assertFalse(history.canUndo());
        history.record(A);
        history.record(B);

        assertEquals(Optional.of(B), history.undo(C));
        assertEquals(Optional.of(A), history.undo(B));
        assertEquals(Optional.empty(), history.undo(A));
        assertTrue(history.canRedo());
        assertEquals(Optional.of(B), history.redo(A));
        assertEquals(Optional.of(C), history.redo(B));
        assertEquals(Optional.empty(), history.redo(C));
    }

    @Test
    void aNewChangeForgetsWhatWasUndone() {
        final var history = new History();
        history.record(A);
        history.undo(B);
        history.record(A);
        assertFalse(history.canRedo());
    }

    @Test
    void theOldestStepsAreForgotten() {
        final var history = new History();
        for (var step = 0; step < History.LIMIT + 5; step++) {
            history.record(project("p" + step));
        }
        var steps = 0;
        var current = C;
        while (history.canUndo()) {
            current = history.undo(current).orElseThrow();
            steps++;
        }
        assertEquals(History.LIMIT, steps);
        assertEquals(project("p5"), current);
    }

    private static Project project(final String name) {
        return new Project("m", List.of(new Circuit("m", name, List.of(), List.of(), List.of())));
    }
}
