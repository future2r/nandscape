package name.ulbricht.nandscape.edit;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Optional;

import name.ulbricht.nandscape.model.Project;

/// The undo and redo stacks. Since the model is immutable, every step is the whole project before a change; the
/// unchanged circuits and components are shared between the steps, so a step costs little.
public final class History {

    /// How many steps can be undone.
    public static final int LIMIT = 200;

    private final Deque<Project> undo = new ArrayDeque<>();
    private final Deque<Project> redo = new ArrayDeque<>();

    /// Creates an empty history.
    public History() {
        // both stacks start empty
    }

    /// Records a change.
    ///
    /// @param before the project before the change
    public void record(final Project before) {
        this.undo.push(before);
        if (this.undo.size() > LIMIT) {
            this.undo.removeLast();
        }
        this.redo.clear();
    }

    /// Steps back.
    ///
    /// @param current the project as it is
    /// @return the project before the last change, or empty if there is nothing to undo
    public Optional<Project> undo(final Project current) {
        if (this.undo.isEmpty()) {
            return Optional.empty();
        }
        this.redo.push(current);
        return Optional.of(this.undo.pop());
    }

    /// Steps forward again.
    ///
    /// @param current the project as it is
    /// @return the project after the last undone change, or empty if there is nothing to redo
    public Optional<Project> redo(final Project current) {
        if (this.redo.isEmpty()) {
            return Optional.empty();
        }
        this.undo.push(current);
        return Optional.of(this.redo.pop());
    }

    /// Tells whether there is something to undo.
    ///
    /// @return `true` if [#undo(Project)] would step back
    public boolean canUndo() {
        return !this.undo.isEmpty();
    }

    /// Tells whether there is something to redo.
    ///
    /// @return `true` if [#redo(Project)] would step forward
    public boolean canRedo() {
        return !this.redo.isEmpty();
    }

    /// Forgets all steps, for example when another project is opened.
    public void clear() {
        this.undo.clear();
        this.redo.clear();
    }
}
