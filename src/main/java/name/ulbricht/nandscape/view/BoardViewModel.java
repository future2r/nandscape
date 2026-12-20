package name.ulbricht.nandscape.view;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.beans.property.ReadOnlyLongProperty;
import javafx.beans.property.ReadOnlyLongWrapper;
import javafx.beans.property.ReadOnlyStringProperty;
import javafx.beans.property.ReadOnlyStringWrapper;

import name.ulbricht.nandscape.Messages;
import name.ulbricht.nandscape.compile.CircuitLibrary;
import name.ulbricht.nandscape.compile.CompileException;
import name.ulbricht.nandscape.compile.Compilation;
import name.ulbricht.nandscape.compile.Compiler;
import name.ulbricht.nandscape.edit.Editor;
import name.ulbricht.nandscape.edit.Fragment;
import name.ulbricht.nandscape.edit.History;
import name.ulbricht.nandscape.edit.Property;
import name.ulbricht.nandscape.model.Circuit;
import name.ulbricht.nandscape.model.Component;
import name.ulbricht.nandscape.model.Endpoint;
import name.ulbricht.nandscape.model.Point;
import name.ulbricht.nandscape.model.PrimitiveType;
import name.ulbricht.nandscape.model.Project;
import name.ulbricht.nandscape.model.Wire;
import name.ulbricht.nandscape.sim.Logic;
import name.ulbricht.nandscape.sim.Primitive;
import name.ulbricht.nandscape.sim.Scheduler;
import name.ulbricht.nandscape.sim.Simulation;

/// The state of the circuit board: the edited circuit, the selection, the action in progress with the mouse and
/// the simulation that runs alongside. The board view passes mouse positions in grid units and draws what this
/// class reports; it needs no running JavaFX.
public final class BoardViewModel {

    /// The seed for the random values at power-up.
    private static final long SEED = 1;
    /// How long a new simulation runs right away, so that the values of the switches have arrived.
    private static final long SETTLE_TICKS = 10_000;
    private static final String MAIN = "main";
    /// How far a pasted copy is moved from the original, in grid units per try.
    private static final int PASTE_OFFSET = 2;
    /// How often pasting tries a place further away.
    private static final int PASTE_TRIES = 20;

    /// What the mouse is doing.
    private enum Mode {
        NONE, MOVE, RUBBER_BAND, WIRE_DRAG, WIRE_CLICK, OPERATE
    }

    private final LongSupplier clock;
    private final CircuitLibrary library = CircuitLibrary.EMPTY;
    private final ReadOnlyStringWrapper hint =
            new ReadOnlyStringWrapper(this, "hint", Messages.format("status.ready"));
    private final ReadOnlyStringWrapper simulationStatus = new ReadOnlyStringWrapper(this, "simulationStatus");
    private final ReadOnlyBooleanWrapper running = new ReadOnlyBooleanWrapper(this, "running");
    private final ReadOnlyLongWrapper revision = new ReadOnlyLongWrapper(this, "revision");

    private Editor editor;
    private final Set<String> selectedIds = new HashSet<>();
    private final Set<Wire> selectedWires = new HashSet<>();

    private Optional<Compilation> compilation = Optional.empty();
    private Optional<Simulation> simulation = Optional.empty();
    private Optional<Scheduler> scheduler = Optional.empty();
    /// The values the user gave switches and buttons, by path; they survive recompiling.
    private final Map<String, Logic> sourceValues = new HashMap<>();

    private Mode mode = Mode.NONE;
    private double pointerX;
    private double pointerY;
    private double startX;
    private double startY;
    private Optional<Endpoint> wireStart = Optional.empty();
    private final List<Point> corners = new ArrayList<>();
    private Optional<String> pressedButton = Optional.empty();

    private final History history = new History();
    private final ReadOnlyBooleanWrapper canUndo = new ReadOnlyBooleanWrapper(this, "canUndo");
    private final ReadOnlyBooleanWrapper canRedo = new ReadOnlyBooleanWrapper(this, "canRedo");
    private final ReadOnlyBooleanWrapper hasSelection = new ReadOnlyBooleanWrapper(this, "hasSelection");
    private final PropertiesViewModel properties = new PropertiesViewModel(this::setProperty);
    /// What the properties panel shows: the project and the selection it was filled from.
    private Object propertiesSource = "";
    private Project propertiesProject;

    /// Creates the board with an empty circuit.
    ///
    /// @param clock the wall-clock time in nanoseconds, as from [System#nanoTime()]
    public BoardViewModel(final LongSupplier clock) {
        this.clock = clock;
        setProject(new Project(MAIN, List.of(new Circuit(MAIN, "Main", List.of(), List.of(), List.of()))));
    }

    // ---- observable state ----

    /// The hint for the user in the status bar.
    ///
    /// @return the observable text
    public ReadOnlyStringProperty hintProperty() {
        return this.hint.getReadOnlyProperty();
    }

    /// The state of the simulation for the status bar: running or paused, time and number of primitives.
    ///
    /// @return the observable text
    public ReadOnlyStringProperty simulationStatusProperty() {
        return this.simulationStatus.getReadOnlyProperty();
    }

    /// Whether the simulation runs.
    ///
    /// @return the observable flag
    public ReadOnlyBooleanProperty runningProperty() {
        return this.running.getReadOnlyProperty();
    }

    /// Counts the changes that need the board to be drawn again.
    ///
    /// @return the observable counter
    public ReadOnlyLongProperty revisionProperty() {
        return this.revision.getReadOnlyProperty();
    }

    // ---- what the view draws ----

    /// Returns the editor with the circuit.
    ///
    /// @return the editor
    public Editor editor() {
        return this.editor;
    }

    /// Returns the circuit as it is to be drawn: while the selection is dragged, it shows where the selection
    /// would land.
    ///
    /// @return an editor with the circuit to draw
    public Editor displayed() {
        final var offset = dragOffset();
        if (offset.x() == 0 && offset.y() == 0) {
            return this.editor;
        }
        final var preview = new Editor(this.editor.project(), this.editor.circuit().id(), this.library);
        preview.move(this.selectedIds, offset.x(), offset.y());
        return preview;
    }

    /// Replaces the project and edits its main circuit.
    ///
    /// @param project the project
    public void setProject(final Project project) {
        this.editor = new Editor(project, project.main(), this.library);
        this.selectedIds.clear();
        this.selectedWires.clear();
        this.sourceValues.clear();
        this.history.clear();
        this.mode = Mode.NONE;
        recompile();
    }

    /// Tells whether a component or junction is selected.
    ///
    /// @param id the id
    /// @return `true` if selected
    public boolean isSelected(final String id) {
        return this.selectedIds.contains(id);
    }

    /// Tells whether a wire is selected.
    ///
    /// @param wire the wire
    /// @return `true` if selected
    public boolean isSelected(final Wire wire) {
        return this.selectedWires.contains(wire);
    }

    /// Returns how far the selection is dragged at the moment.
    ///
    /// @return the offset in grid units; (0, 0) when nothing is dragged
    public Point dragOffset() {
        return this.mode == Mode.MOVE ? new Point(snap(this.pointerX - this.startX), snap(this.pointerY - this.startY))
                : new Point(0, 0);
    }

    /// Returns the wire being drawn.
    ///
    /// @return its path from the start to the mouse, or an empty list if no wire is being drawn
    public List<Point> wirePreview() {
        if (this.mode != Mode.WIRE_DRAG && this.mode != Mode.WIRE_CLICK || this.wireStart.isEmpty()) {
            return List.of();
        }
        final var start = this.editor.position(this.wireStart.get());
        return start.map(point -> Editor.route(point, this.corners,
                new Point(snap(this.pointerX), snap(this.pointerY)),
                this.wireStart.get() instanceof Endpoint.PinEnd, false)).orElse(List.of());
    }

    /// Returns the rubber band.
    ///
    /// @return the corners `x1, y1, x2, y2` in grid units, or empty if none is drawn
    public Optional<double[]> rubberBand() {
        return this.mode == Mode.RUBBER_BAND
                ? Optional.of(new double[] {this.startX, this.startY, this.pointerX, this.pointerY})
                : Optional.empty();
    }

    /// Returns the pad or junction under the mouse.
    ///
    /// @return the endpoint, or empty if there is none
    public Optional<Endpoint> hoveredEndpoint() {
        return this.editor.endpointAt(this.pointerX, this.pointerY);
    }

    /// Returns the value of the net at a pad or junction.
    ///
    /// @param endpoint the pad or junction
    /// @return the value; unknown if the circuit cannot be compiled
    public Logic value(final Endpoint endpoint) {
        final var net = this.compilation.flatMap(c -> c.net(endpoint.text()));
        return net.flatMap(n -> this.simulation.map(s -> s.value(n))).orElse(Logic.UNKNOWN);
    }

    /// Tells whether the net at a pad or junction oscillates.
    ///
    /// @param endpoint the pad or junction
    /// @return `true` if the simulation halted because of this net
    public boolean isOscillating(final Endpoint endpoint) {
        final var net = this.compilation.flatMap(c -> c.net(endpoint.text()));
        return net.isPresent() && this.simulation.map(s -> s.oscillatingNets().contains(net.get())).orElse(false);
    }

    /// Tells whether an input reads nothing.
    ///
    /// @param component the id of the component
    /// @param pin       the name of the pin
    /// @return `true` if no output drives the input
    public boolean isOpenInput(final String component, final String pin) {
        return this.compilation.map(c -> c.openInputs().contains(new Compilation.OpenInput(component, pin)))
                .orElse(false);
    }

    // ---- mouse and keyboard ----

    /// Places a component from the palette.
    ///
    /// @param type the type of the component
    /// @param x    the column of the mouse, which becomes the center of the component
    /// @param y    the row of the mouse
    /// @return `true` if placed, `false` if the place is occupied
    public boolean drop(final String type, final double x, final double y) {
        final var footprint = this.editor.footprint(Component.of("", type, 0, 0));
        return place(type, snap(x - footprint.width() / 2.0), snap(y - footprint.height() / 2.0)).isPresent();
    }

    /// Handles a press of the primary mouse button.
    ///
    /// @param x     the column
    /// @param y     the row
    /// @param shift whether Shift is held, to add to or remove from the selection
    public void pressed(final double x, final double y, final boolean shift) {
        this.pointerX = x;
        this.pointerY = y;
        if (this.mode == Mode.WIRE_CLICK) {
            finishWire(x, y, false);
            return;
        }
        if (this.running.get() && operate(x, y)) {
            return;
        }
        final var endpoint = this.editor.endpointAt(x, y);
        if (endpoint.isPresent()) {
            this.mode = Mode.WIRE_DRAG;
            this.wireStart = endpoint;
            this.corners.clear();
            redraw();
            return;
        }
        final var component = this.editor.componentAt(x, y).map(Component::id)
                .or(() -> this.editor.circuit().junctions().stream()
                        .filter(j -> Math.hypot(j.x() - x, j.y() - y) <= Editor.CATCH_DISTANCE)
                        .map(j -> j.id()).findFirst());
        if (component.isPresent()) {
            if (shift) {
                toggle(this.selectedIds, component.get());
            } else if (!this.selectedIds.contains(component.get())) {
                selectOnly(Set.of(component.get()), Set.of());
            }
            if (this.selectedIds.contains(component.get())) {
                this.mode = Mode.MOVE;
                this.startX = x;
                this.startY = y;
            }
            redraw();
            return;
        }
        final var wire = this.editor.wireAt(x, y);
        if (wire.isPresent()) {
            if (shift) {
                toggle(this.selectedWires, wire.get());
            } else {
                selectOnly(Set.of(), Set.of(wire.get()));
            }
            redraw();
            return;
        }
        if (!shift) {
            selectOnly(Set.of(), Set.of());
        }
        this.mode = Mode.RUBBER_BAND;
        this.startX = x;
        this.startY = y;
        redraw();
    }

    /// Handles a mouse move with the button held.
    ///
    /// @param x the column
    /// @param y the row
    public void dragged(final double x, final double y) {
        moved(x, y);
    }

    /// Handles a mouse move; while a wire is drawn the preview follows.
    ///
    /// @param x the column
    /// @param y the row
    public void moved(final double x, final double y) {
        this.pointerX = x;
        this.pointerY = y;
        redraw();
    }

    /// Handles the release of the primary mouse button.
    ///
    /// @param x the column
    /// @param y the row
    public void released(final double x, final double y) {
        this.pointerX = x;
        this.pointerY = y;
        switch (this.mode) {
            case MOVE -> {
                final var offset = dragOffset();
                this.mode = Mode.NONE;
                if (offset.x() != 0 || offset.y() != 0) {
                    report(change(() -> this.editor.move(this.selectedIds, offset.x(), offset.y())));
                }
            }
            case RUBBER_BAND -> {
                this.mode = Mode.NONE;
                this.selectedIds.addAll(this.editor.idsInside(this.startX, this.startY, x, y));
            }
            case WIRE_DRAG -> {
                if (this.editor.endpointAt(x, y).equals(this.wireStart) && this.corners.isEmpty()) {
                    this.mode = Mode.WIRE_CLICK;
                    setHint("status.wire");
                } else {
                    finishWire(x, y, true);
                }
            }
            case OPERATE -> {
                this.mode = Mode.NONE;
                this.pressedButton.ifPresent(path -> setSource(path, Logic.ZERO));
                this.pressedButton = Optional.empty();
            }
            case NONE, WIRE_CLICK -> {
                // nothing in progress, or the wire waits for the next click
            }
            default -> throw new IllegalStateException(this.mode.name());
        }
        redraw();
    }

    /// Cancels the action in progress (Esc).
    public void cancel() {
        this.mode = Mode.NONE;
        this.wireStart = Optional.empty();
        this.corners.clear();
        setHint("status.ready");
        redraw();
    }

    /// Deletes the selection (Del).
    public void deleteSelection() {
        if (this.selectedIds.isEmpty() && this.selectedWires.isEmpty()) {
            return;
        }
        change(() -> {
            this.editor.delete(this.selectedIds, this.selectedWires);
            return Editor.Outcome.DONE;
        });
        selectOnly(Set.of(), Set.of());
        changed();
    }

    // ---- commands ----

    /// Places a component.
    ///
    /// @param type the type of the component
    /// @param x    the column of its upper left corner
    /// @param y    the row of its upper left corner
    /// @return the id of the new component, which is selected, or empty if the place is occupied
    public Optional<String> place(final String type, final int x, final int y) {
        final var placed = new ArrayList<String>();
        final var outcome = change(() -> {
            final var id = this.editor.place(type, x, y);
            id.ifPresent(placed::add);
            return id.isPresent() ? Editor.Outcome.DONE : Editor.Outcome.OCCUPIED;
        });
        if (placed.isEmpty()) {
            report(outcome);
            return Optional.empty();
        }
        selectOnly(Set.of(placed.getFirst()), Set.of());
        report(outcome);
        return Optional.of(placed.getFirst());
    }

    /// Connects two pads or junctions with a wire without corners.
    ///
    /// @param from the start
    /// @param to   the end
    /// @return the outcome; a refusal is also shown as a hint
    public Editor.Outcome connect(final Endpoint from, final Endpoint to) {
        final var outcome = change(() -> this.editor.connect(from, List.of(), to));
        report(outcome);
        return outcome;
    }

    /// Sets a property of the selected component; called by the properties panel.
    ///
    /// @param property the property
    /// @param text     the entered value
    public void setProperty(final Property property, final String text) {
        if (this.selectedIds.size() != 1) {
            return;
        }
        final var id = this.selectedIds.iterator().next();
        final var outcome = change(() -> this.editor.setProperty(id, property.key(), text));
        if (outcome == Editor.Outcome.INVALID) {
            setHint("status.invalidValue");
            // show the stored value again
            this.propertiesProject = null;
            redraw();
        } else {
            report(outcome);
        }
    }

    /// Takes back the last change (Ctrl+Z).
    public void undo() {
        this.history.undo(this.editor.project()).ifPresent(this::restore);
    }

    /// Makes the last undone change again (Ctrl+Y).
    public void redo() {
        this.history.redo(this.editor.project()).ifPresent(this::restore);
    }

    /// Copies the selection with the wires between the selected parts.
    ///
    /// @return the copy; empty if nothing is selected
    public Fragment copySelection() {
        return this.editor.copy(this.selectedIds, this.selectedWires);
    }

    /// Inserts a fragment next to where it was copied from, at the first free place to the lower right, and selects
    /// it.
    ///
    /// @param fragment the fragment
    /// @return `true` if inserted, `false` if no free place was found
    public boolean paste(final Fragment fragment) {
        if (fragment.isEmpty()) {
            return false;
        }
        for (var step = 1; step <= PASTE_TRIES; step++) {
            final var offset = PASTE_OFFSET * step;
            final var pasted = new ArrayList<Set<String>>();
            change(() -> {
                final var ids = this.editor.paste(fragment, offset, offset);
                ids.ifPresent(pasted::add);
                return ids.isPresent() ? Editor.Outcome.DONE : Editor.Outcome.OCCUPIED;
            });
            if (!pasted.isEmpty()) {
                selectOnly(pasted.getFirst(), new HashSet<>(this.editor.copy(pasted.getFirst(), Set.of()).wires()));
                setHint("status.ready");
                changed();
                return true;
            }
        }
        setHint("status.occupied");
        return false;
    }

    /// Returns the project with all changes.
    ///
    /// @return the project
    public Project project() {
        return this.editor.project();
    }

    /// Whether there is a change to undo.
    ///
    /// @return the observable flag
    public ReadOnlyBooleanProperty canUndoProperty() {
        return this.canUndo.getReadOnlyProperty();
    }

    /// Whether there is an undone change to make again.
    ///
    /// @return the observable flag
    public ReadOnlyBooleanProperty canRedoProperty() {
        return this.canRedo.getReadOnlyProperty();
    }

    /// Whether anything is selected.
    ///
    /// @return the observable flag
    public ReadOnlyBooleanProperty hasSelectionProperty() {
        return this.hasSelection.getReadOnlyProperty();
    }

    /// Returns the properties panel.
    ///
    /// @return the view model of the panel
    public PropertiesViewModel properties() {
        return this.properties;
    }

    /// Selects every component, junction and wire (Ctrl+A).
    public void selectAll() {
        final var circuit = this.editor.circuit();
        final var ids = new HashSet<String>();
        circuit.components().forEach(c -> ids.add(c.id()));
        circuit.junctions().forEach(j -> ids.add(j.id()));
        selectOnly(ids, new HashSet<>(circuit.wires()));
        redraw();
    }

    // ---- simulation ----

    /// Starts or pauses the simulation (F5).
    public void toggleRunning() {
        this.scheduler.ifPresent(s -> {
            if (s.isRunning()) {
                s.pause();
            } else {
                s.start(this.clock.getAsLong());
            }
        });
        updateSimulationStatus();
        redraw();
    }

    /// Advances to the next clock edge (F6).
    public void step() {
        this.scheduler.ifPresent(s -> {
            if (!s.step(this.clock.getAsLong())) {
                setHint("status.noClock");
            }
        });
        updateSimulationStatus();
        redraw();
    }

    /// Lets the simulation follow the wall-clock time; the view calls this once per frame.
    public void frame() {
        if (this.scheduler.isEmpty() || !this.scheduler.get().isRunning()) {
            return;
        }
        this.scheduler.get().frame(this.clock.getAsLong());
        if (!this.scheduler.get().isRunning()) {
            setHint("status.oscillation");
        }
        updateSimulationStatus();
        redraw();
    }

    /// Operates a switch or button under the mouse.
    ///
    /// @return `true` if there was one
    private boolean operate(final double x, final double y) {
        final var component = this.editor.componentAt(x, y);
        final var type = component.flatMap(Component::primitive);
        if (type.isEmpty() || type.get() != PrimitiveType.SWITCH && type.get() != PrimitiveType.BUTTON) {
            return false;
        }
        final var path = component.get().id();
        if (type.get() == PrimitiveType.SWITCH) {
            final var value = value(new Endpoint.PinEnd(path, "Y"));
            setSource(path, value == Logic.ONE ? Logic.ZERO : Logic.ONE);
        } else {
            setSource(path, Logic.ONE);
            this.pressedButton = Optional.of(path);
            this.mode = Mode.OPERATE;
        }
        redraw();
        return true;
    }

    private void setSource(final String path, final Logic value) {
        this.sourceValues.put(path, value);
        this.simulation.ifPresent(s -> s.set(path, value));
    }

    // ---- helpers ----

    private void finishWire(final double x, final double y, final boolean cancelOnEmpty) {
        final var start = this.wireStart.orElseThrow();
        final var end = this.editor.endpointAt(x, y);
        if (end.isPresent()) {
            finished(change(() -> this.editor.connect(start, List.copyOf(this.corners), end.get())));
            return;
        }
        final var wire = this.editor.wireAt(x, y);
        if (wire.isPresent()) {
            finished(change(() -> this.editor.connectToWire(start, List.copyOf(this.corners), wire.get(), x,
                    y)));
            return;
        }
        if (cancelOnEmpty) {
            cancel();
            return;
        }
        final var corner = new Point(snap(x), snap(y));
        final var previous = this.corners.isEmpty() ? this.editor.position(start).orElse(corner)
                : this.corners.getLast();
        if (!corner.equals(previous)) {
            this.corners.add(corner);
        }
        redraw();
    }

    private void finished(final Editor.Outcome outcome) {
        this.mode = Mode.NONE;
        this.wireStart = Optional.empty();
        this.corners.clear();
        report(outcome);
    }

    private void report(final Editor.Outcome outcome) {
        switch (outcome) {
            case DONE -> {
                setHint("status.ready");
                changed();
            }
            case OCCUPIED -> setHint("status.occupied");
            case TWO_DRIVERS -> setHint("status.twoDrivers");
            case SAME_END -> setHint("status.sameEnd");
            default -> throw new IllegalStateException(outcome.name());
        }
    }

    /// Compiles the changed circuit and starts a new simulation; switches keep their values.
    private void changed() {
        this.selectedWires.retainAll(this.editor.circuit().wires());
        recompile();
    }

    private void recompile() {
        final var wasRunning = this.scheduler.map(Scheduler::isRunning).orElse(false);
        try {
            final var result = new Compiler(this.library).compile(this.editor.project());
            final var newSimulation = new Simulation(result.netlist(), SEED);
            this.sourceValues.keySet().removeIf(path -> result.netlist().primitives().stream()
                    .noneMatch(p -> p instanceof Primitive.Source && p.path().equals(path)));
            this.sourceValues.forEach(newSimulation::set);
            newSimulation.runUntil(newSimulation.time() + SETTLE_TICKS);
            final var newScheduler = new Scheduler(newSimulation);
            if (wasRunning) {
                newScheduler.start(this.clock.getAsLong());
            }
            this.compilation = Optional.of(result);
            this.simulation = Optional.of(newSimulation);
            this.scheduler = Optional.of(newScheduler);
        } catch (final CompileException e) {
            this.compilation = Optional.empty();
            this.simulation = Optional.empty();
            this.scheduler = Optional.empty();
            this.hint.set(Messages.format("compile." + e.problem().name(), e.arguments().toArray()));
        }
        updateSimulationStatus();
        redraw();
    }

    private void updateSimulationStatus() {
        final var isRunning = this.scheduler.map(Scheduler::isRunning).orElse(false);
        this.running.set(isRunning);
        this.simulationStatus.set(this.simulation.map(s -> Messages.format(
                isRunning ? "status.running" : "status.paused", s.time() / (double) Simulation.TICKS_PER_SECOND,
                s.netlist().primitives().size())).orElse(Messages.format("status.noSimulation")));
    }

    private void selectOnly(final Set<String> ids, final Set<Wire> wires) {
        this.selectedIds.clear();
        this.selectedIds.addAll(ids);
        this.selectedWires.clear();
        this.selectedWires.addAll(wires);
    }

    private static <T> void toggle(final Set<T> set, final T element) {
        if (!set.remove(element)) {
            set.add(element);
        }
    }

    private void setHint(final String key) {
        this.hint.set(Messages.format(key));
    }

    private void redraw() {
        this.canUndo.set(this.history.canUndo());
        this.canRedo.set(this.history.canRedo());
        this.hasSelection.set(!this.selectedIds.isEmpty() || !this.selectedWires.isEmpty());
        updateProperties();
        this.revision.set(this.revision.get() + 1);
    }

    /// Fills the properties panel again if the project or the selection changed.
    private void updateProperties() {
        // the project is compared by identity: every change makes a new one
        final var source = List.of(Set.copyOf(this.selectedIds), Set.copyOf(this.selectedWires));
        if (this.editor.project() == this.propertiesProject && source.equals(this.propertiesSource)) {
            return;
        }
        this.propertiesProject = this.editor.project();
        this.propertiesSource = source;
        final var component = this.selectedIds.size() == 1 && this.selectedWires.isEmpty()
                ? this.editor.circuit().component(this.selectedIds.iterator().next()) : Optional.<Component>empty();
        if (component.isEmpty()) {
            this.properties.showSelection(this.selectedIds.size() + this.selectedWires.size());
            return;
        }
        final var type = component.get().primitive();
        if (type.isPresent()) {
            this.properties.show(component.get(), PropertiesViewModel.typeName(type.get()), "");
            return;
        }
        final var definition = this.editor.definition(component.get());
        final var footprint = this.editor.footprint(component.get());
        this.properties.show(component.get(), definition.map(Circuit::name).orElse(component.get().type()),
                Messages.format("properties.pins", footprint.pads().size()));
    }

    /// Makes a change that can be undone.
    private Editor.Outcome change(final Supplier<Editor.Outcome> action) {
        final var before = this.editor.project();
        final var outcome = action.get();
        if (outcome == Editor.Outcome.DONE && !before.equals(this.editor.project())) {
            this.history.record(before);
        }
        return outcome;
    }

    /// Shows a project from the history.
    private void restore(final Project project) {
        this.editor = new Editor(project, this.editor.circuit().id(), this.library);
        this.mode = Mode.NONE;
        selectOnly(Set.of(), Set.of());
        setHint("status.ready");
        changed();
    }

    private static int snap(final double value) {
        return (int) Math.round(value);
    }
}
