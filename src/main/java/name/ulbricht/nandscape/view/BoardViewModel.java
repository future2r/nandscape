package name.ulbricht.nandscape.view;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

import javafx.beans.property.ObjectProperty;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.beans.property.ReadOnlyLongProperty;
import javafx.beans.property.ReadOnlyLongWrapper;
import javafx.beans.property.ReadOnlyStringProperty;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.beans.property.SimpleObjectProperty;

import name.ulbricht.nandscape.Messages;
import name.ulbricht.nandscape.compile.CircuitLibrary;
import name.ulbricht.nandscape.compile.CompileException;
import name.ulbricht.nandscape.compile.Compiler;
import name.ulbricht.nandscape.edit.Editor;
import name.ulbricht.nandscape.edit.Footprint;
import name.ulbricht.nandscape.edit.Fragment;
import name.ulbricht.nandscape.edit.History;
import name.ulbricht.nandscape.edit.Property;
import name.ulbricht.nandscape.edit.WireRoute;
import name.ulbricht.nandscape.library.BuiltInLibrary;
import name.ulbricht.nandscape.model.Circuit;
import name.ulbricht.nandscape.model.Component;
import name.ulbricht.nandscape.model.Endpoint;
import name.ulbricht.nandscape.model.Junction;
import name.ulbricht.nandscape.model.Point;
import name.ulbricht.nandscape.model.PrimitiveType;
import name.ulbricht.nandscape.model.Project;
import name.ulbricht.nandscape.model.Wire;
import name.ulbricht.nandscape.sim.Logic;
import name.ulbricht.nandscape.sim.Simulation;

/// The state of the circuit board: the edited circuit, the selection, the action in progress with the mouse and
/// the simulation that runs alongside. The board view passes mouse positions in grid units and draws what this
/// class reports; it needs no running JavaFX.
public final class BoardViewModel {

    /// The speeds to choose from, in ticks per second: real time and three steps of slow motion.
    public static final List<Long> SPEEDS = List.of(Simulation.TICKS_PER_SECOND, 100L, 10L, 1L);

    /// The seed for the random values at power-up on a new board.
    private static final long SEED = 1;
    /// The largest random seed of a restart; small numbers are easy to note and enter again.
    private static final int MAX_RANDOM_SEED = 1_000_000;
    private static final String MAIN = "main";
    /// The current address of a ROM that has none.
    private static final int NO_ADDRESS = -1;
    private static final Map<Locale, BuiltInLibrary> LIBRARIES = new ConcurrentHashMap<>();
    /// How far a pasted copy is moved from the original, in grid units per try.
    private static final int PASTE_OFFSET = 2;
    /// How often pasting tries a place further away.
    private static final int PASTE_TRIES = 20;

    /// What the mouse is doing.
    private enum Mode {
        NONE, MOVE, RUBBER_BAND, WIRE_DRAG, WIRE_CLICK, OPERATE
    }

    private final CircuitLibrary library = library();
    private final ReadOnlyStringWrapper hint =
            new ReadOnlyStringWrapper(this, "hint", Messages.format("status.ready"));
    private final ReadOnlyStringWrapper simulationStatus = new ReadOnlyStringWrapper(this, "simulationStatus");
    private final ReadOnlyBooleanWrapper running = new ReadOnlyBooleanWrapper(this, "running");
    private final Set<String> glassBoxes = new LinkedHashSet<>();
    private Location location = Location.main(MAIN);
    private Consumer<Location> onOpen = _ -> { };
    private final ReadOnlyLongWrapper revision = new ReadOnlyLongWrapper(this, "revision");
    private final ObjectProperty<Long> speed = new SimpleObjectProperty<>(this, "speed", Simulation.TICKS_PER_SECOND);
    private final ReadOnlyLongWrapper seed = new ReadOnlyLongWrapper(this, "seed", SEED);

    private Editor editor;
    private final Set<String> selectedIds = new HashSet<>();
    private final Set<Wire> selectedWires = new HashSet<>();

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
    private final AnalyzerViewModel analyzer = new AnalyzerViewModel();
    private final LiveSimulation simulation;
    /// What the properties panel shows: the project and the selection it was filled from.
    private Project propertiesProject;
    private List<Set<?>> propertiesSelection = List.of();

    /// Creates the board with an empty circuit.
    ///
    /// @param clock the wall-clock time in nanoseconds, as from [System#nanoTime()]
    public BoardViewModel(final LongSupplier clock) {
        this.simulation = new LiveSimulation(clock, this.analyzer);
        this.speed.subscribe(this.simulation::setTicksPerSecond);
        setProject(emptyProject());
    }

    /// Returns the built-in library with the circuit names in the language of the user interface. It is read once
    /// per language.
    ///
    /// @return the library
    static BuiltInLibrary library() {
        return LIBRARIES.computeIfAbsent(Locale.getDefault(),
                _ -> BuiltInLibrary.load(id -> Messages.format("library." + id)));
    }

    /// Creates a project with an empty main circuit, named in the language of the user interface.
    ///
    /// @return the project
    static Project emptyProject() {
        return new Project(MAIN, List.of(new Circuit(MAIN, Messages.format("circuit.mainName"), List.of(), List.of(),
                List.of())));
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

    /// Opens or closes the glass box of a sub-circuit instance in the displayed circuit.
    ///
    /// @param componentId the id of the instance; anything else is ignored
    public void toggleGlassBox(final String componentId) {
        final var component = this.editor.circuit().component(componentId);
        if (component.isPresent() && this.editor.definition(component.get()).isPresent()) {
            toggle(this.glassBoxes, componentId);
            redraw();
        }
    }

    /// Returns the instances whose glass box is open.
    ///
    /// @return the ids of the instances in the displayed circuit, in the order they were opened
    public List<String> openGlassBoxes() {
        return this.glassBoxes.stream().filter(id -> this.editor.circuit().component(id).isPresent()).toList();
    }

    /// Returns an editor for the inside of an instance, to draw its glass box.
    ///
    /// @param componentId the id of the instance
    /// @return the editor on the instance's circuit, or empty if the component is no instance
    public Optional<Editor> inside(final String componentId) {
        return this.editor.circuit().component(componentId).flatMap(this.editor::definition)
                .map(definition -> new Editor(this.editor.project(), definition.id(), this.library));
    }

    // ---- hierarchy ----

    /// Returns where the board looks.
    ///
    /// @return the shown circuit and the path of instances to it
    public Location location() {
        return this.location;
    }

    /// Shows another circuit; the selection and open glass boxes are cleared.
    ///
    /// @param target where to look; a location that does not exist (any more) shows the main circuit
    public void open(final Location target) {
        show(this.editor.project(), target);
        redraw();
    }

    /// Shows a circuit of a project; the main circuit if the location does not exist there.
    private void show(final Project project, final Location target) {
        final var editorOn = resolve(project, target);
        this.location = editorOn.isPresent() ? target : Location.main(project.main());
        this.editor = editorOn.orElseGet(() -> new Editor(project, project.main(), this.library));
        this.mode = Mode.NONE;
        this.glassBoxes.clear();
        selectOnly(Set.of(), Set.of());
    }

    /// Tells whether a location exists in the current project.
    ///
    /// @param target the location
    /// @return `true` if its circuit exists and its path leads to it
    public boolean exists(final Location target) {
        return resolve(this.editor.project(), target).isPresent();
    }

    /// Sets what happens when the user asks to open an instance in a tab of its own.
    ///
    /// @param action called with the location of the instance
    public void setOnOpen(final Consumer<Location> action) {
        this.onOpen = action;
    }

    /// Handles a double-click: on a sub-circuit instance it opens or closes its glass box, or, with Ctrl, opens it
    /// in a tab of its own.
    ///
    /// @param x    the column
    /// @param y    the row
    /// @param ctrl whether Ctrl is held
    public void doubleClicked(final double x, final double y, final boolean ctrl) {
        final var component = this.editor.componentAt(x, y);
        final var definition = component.flatMap(this.editor::definition);
        if (definition.isEmpty()) {
            return;
        }
        this.mode = Mode.NONE;
        if (ctrl) {
            this.onOpen.accept(this.location.child(component.get().id(), definition.get().id()));
        } else {
            toggleGlassBox(component.get().id());
        }
    }

    /// Opens an instance inside an open glass box in a tab of its own.
    ///
    /// @param instanceId the id of the instance in the displayed circuit
    /// @param innerId    the id of the instance inside it
    public void openInside(final String instanceId, final String innerId) {
        final var outer = this.editor.circuit().component(instanceId);
        final var outerDefinition = outer.flatMap(this.editor::definition);
        if (outerDefinition.isEmpty()) {
            return;
        }
        final var inside = new Editor(this.editor.project(), outerDefinition.get().id(), this.library);
        inside.circuit().component(innerId).flatMap(inside::definition).ifPresent(definition -> this.onOpen.accept(
                this.location.child(instanceId, outerDefinition.get().id()).child(innerId, definition.id())));
    }

    /// Opens the selected instance in a tab of its own.
    ///
    /// @return `true` if exactly one instance is selected
    public boolean openSelection() {
        final var component = selectedComponent();
        final var definition = component.flatMap(this.editor::definition);
        definition.ifPresent(d -> this.onOpen.accept(this.location.child(component.get().id(), d.id())));
        return definition.isPresent();
    }

    /// Adds an empty circuit to the project.
    ///
    /// @param name the name of the circuit
    /// @return the id of the new circuit
    public String newCircuit(final String name) {
        final var id = record(() -> this.editor.addCircuit(name));
        changed();
        return id;
    }

    /// Moves the selection into a new circuit and puts an instance of it in its place, which is then selected.
    ///
    /// @param name the name of the new circuit
    /// @return the id of the new circuit, or empty if nothing could be moved or the instance does not fit
    public Optional<String> extractSelection(final String name) {
        if (refusedAsReadOnly()) {
            return Optional.empty();
        }
        final var instance = record(() -> this.editor.extract(this.selectedIds, name));
        if (instance.isEmpty()) {
            setHint(this.selectedIds.isEmpty() ? "status.nothingSelected" : "status.occupied");
            return Optional.empty();
        }
        selectOnly(Set.of(instance.get()), Set.of());
        setHint("status.ready");
        changed();
        return this.editor.circuit().component(instance.get()).map(Component::type);
    }

    /// Copies a library circuit into the project, so it can be changed, and opens the copy. The circuit is that of
    /// the selected instance or, while a library circuit is shown, that of the instance it is shown through. Only
    /// this instance uses the copy; other instances keep using the library.
    ///
    /// @return the id of the copy, or empty if there is nothing to copy; the reason is shown as a hint
    public Optional<String> copyIntoProject() {
        final var instance = instanceToCopy();
        if (instance.isEmpty()) {
            setHint("status.nothingToCopy");
            return Optional.empty();
        }
        final var parent = instance.get().parent();
        final var before = this.editor.project();
        final var parentEditor = resolve(before, parent).filter(e -> !e.isReadOnly());
        if (parentEditor.isEmpty()) {
            setHint("status.readOnly");
            return Optional.empty();
        }
        final var copy = parentEditor.get().copyIntoProject(instance.get().id());
        if (copy.isEmpty()) {
            setHint("status.nothingToCopy");
            return Optional.empty();
        }
        this.history.record(before);
        show(parentEditor.get().project(), parent);
        setHint("status.ready");
        changed();
        this.onOpen.accept(parent.child(instance.get().id(), copy.get()));
        return copy;
    }

    /// Finds the instance whose library circuit is to be copied: the selected one, or the one the shown library
    /// circuit is shown through.
    private Optional<Instance> instanceToCopy() {
        if (this.editor.isReadOnly()) {
            return this.location.path().filter(path -> !path.isEmpty())
                    .map(path -> new Instance(parentOf(path), path.getLast()));
        }
        return selectedComponent().filter(component -> Editor.isLibraryId(component.type()))
                .map(component -> new Instance(this.location, component.id()));
    }

    /// An instance and the location of the circuit it is in.
    private record Instance(Location parent, String id) {
    }

    /// Tells whether the shown circuit belongs to the library and cannot be changed.
    ///
    /// @return `true` for a library circuit
    public boolean isReadOnly() {
        return this.editor.isReadOnly();
    }

    /// Finds a circuit of the project or of the library.
    ///
    /// @param circuitId the id of the circuit
    /// @return the circuit, or empty if there is none
    public Optional<Circuit> circuit(final String circuitId) {
        return this.editor.lookup(circuitId);
    }

    /// Returns the location of the instance that contains the last instance of a path.
    private Location parentOf(final List<String> path) {
        final var project = this.editor.project();
        var location = Location.main(project.main());
        var current = new Editor(project, project.main(), this.library);
        for (final var id : path.subList(0, path.size() - 1)) {
            final var definition = current.circuit().component(id).flatMap(current::definition).orElseThrow();
            location = location.child(id, definition.id());
            current = new Editor(project, definition.id(), this.library);
        }
        return location;
    }

    /// Returns an editor on a circuit of the project, to look into it.
    ///
    /// @param circuitId the id of the circuit
    /// @return the editor
    public Editor editorOn(final String circuitId) {
        return new Editor(this.editor.project(), circuitId, this.library);
    }

    /// Finds the circuit a location shows.
    ///
    /// @return an editor on the circuit, or empty if the location does not exist in the project
    private Optional<Editor> resolve(final Project project, final Location target) {
        final var root = new Editor(project, project.main(), this.library);
        if (root.lookup(target.circuitId()).isEmpty()) {
            return Optional.empty();
        }
        if (target.path().isEmpty()) {
            return Optional.of(new Editor(project, target.circuitId(), this.library));
        }
        var current = root;
        for (final var id : target.path().get()) {
            final var definition = current.circuit().component(id).flatMap(current::definition);
            if (definition.isEmpty()) {
                return Optional.empty();
            }
            current = new Editor(project, definition.get().id(), this.library);
        }
        return current.circuit().id().equals(target.circuitId()) ? Optional.of(current) : Optional.empty();
    }

    /// Replaces the project and edits its main circuit.
    ///
    /// @param project the project
    public void setProject(final Project project) {
        this.seed.set(SEED);
        this.simulation.clearSources();
        this.history.clear();
        show(project, Location.main(project.main()));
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
        final var start = this.wireStart.get();
        final var pointer = new Point(snap(this.pointerX), snap(this.pointerY));
        return this.editor.position(start).map(point -> WireRoute.between(point, WireRoute.End.of(start),
                this.corners, pointer, WireRoute.End.FREE)).orElse(List.of());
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
        return value("", endpoint);
    }

    /// Returns the value of the net at a pad or junction inside an instance.
    ///
    /// @param prefix   the path of the instance from the displayed circuit, followed by `/`; empty for the displayed
    ///                 circuit
    /// @param endpoint the pad or junction inside the instance
    /// @return the value; unknown if the circuit cannot be compiled
    public Logic value(final String prefix, final Endpoint endpoint) {
        if (!this.location.hasValues()) {
            return Logic.ZERO;
        }
        return this.simulation.value(this.location.prefix() + prefix + endpoint.text());
    }

    /// Tells whether the net at a pad or junction oscillates.
    ///
    /// @param endpoint the pad or junction
    /// @return `true` if the simulation halted because of this net
    public boolean isOscillating(final Endpoint endpoint) {
        return isOscillating("", endpoint);
    }

    /// Tells whether the net at a pad or junction inside an instance oscillates.
    ///
    /// @param prefix   the path of the instance from the displayed circuit, followed by `/`; empty for the displayed
    ///                 circuit
    /// @param endpoint the pad or junction inside the instance
    /// @return `true` if the simulation halted because of this net
    public boolean isOscillating(final String prefix, final Endpoint endpoint) {
        return this.location.hasValues()
                && this.simulation.isOscillating(this.location.prefix() + prefix + endpoint.text());
    }

    /// Tells whether a dot of a dot matrix display is lit or still glows on.
    ///
    /// @param prefix    the path of the instance from the displayed circuit, followed by `/`; empty for the
    ///                  displayed circuit
    /// @param component the id of the display inside the instance
    /// @param row       the row, 0 at the top
    /// @param column    the column, 0 at the right
    /// @return `true` if the dot lights
    public boolean glows(final String prefix, final String component, final int row, final int column) {
        return this.location.hasValues()
                && this.simulation.glows(this.location.prefix() + prefix + component, row, column);
    }

    /// Tells whether an input reads nothing.
    ///
    /// @param component the id of the component
    /// @param pin       the name of the pin
    /// @return `true` if no output drives the input
    public boolean isOpenInput(final String component, final String pin) {
        return isOpenInput("", component, pin);
    }

    /// Tells whether an input inside an instance reads nothing.
    ///
    /// @param prefix    the path of the instance from the displayed circuit, followed by `/`; empty for the
    ///                  displayed circuit
    /// @param component the id of the component inside the instance
    /// @param pin       the name of the pin
    /// @return `true` if no output drives the input
    public boolean isOpenInput(final String prefix, final String component, final String pin) {
        return this.location.hasValues()
                && this.simulation.isOpenInput(this.location.prefix() + prefix + component, pin);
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
            if (!connectWireAt(x, y)) {
                addCorner(x, y);
            }
            return;
        }
        if (this.running.get() && operate(x, y)) {
            return;
        }
        final var endpoint = this.editor.endpointAt(x, y);
        final var part = partAt(x, y);
        final var wire = this.editor.wireAt(x, y);
        if (endpoint.isPresent() && !this.editor.isReadOnly()) {
            this.mode = Mode.WIRE_DRAG;
            this.wireStart = endpoint;
            this.corners.clear();
        } else if (part.isPresent()) {
            pressedPart(part.get(), shift);
        } else if (wire.isPresent()) {
            pressedWire(wire.get(), shift);
        } else {
            if (!shift) {
                selectOnly(Set.of(), Set.of());
            }
            startDrag(Mode.RUBBER_BAND);
        }
        redraw();
    }

    /// Finds the component or junction under a point.
    ///
    /// @return its id
    private Optional<String> partAt(final double x, final double y) {
        return this.editor.componentAt(x, y).map(Component::id)
                .or(() -> this.editor.circuit().junctions().stream()
                        .filter(j -> Math.hypot(j.x() - x, j.y() - y) <= Editor.CATCH_DISTANCE)
                        .map(Junction::id).findFirst());
    }

    private void pressedPart(final String id, final boolean shift) {
        if (shift) {
            toggle(this.selectedIds, id);
        } else if (!this.selectedIds.contains(id)) {
            selectOnly(Set.of(id), Set.of());
        }
        if (this.selectedIds.contains(id) && !this.editor.isReadOnly()) {
            startDrag(Mode.MOVE);
        }
    }

    private void pressedWire(final Wire wire, final boolean shift) {
        if (shift) {
            toggle(this.selectedWires, wire);
        } else {
            selectOnly(Set.of(), Set.of(wire));
        }
    }

    private void startDrag(final Mode dragMode) {
        this.mode = dragMode;
        this.startX = this.pointerX;
        this.startY = this.pointerY;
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
                } else if (!connectWireAt(x, y)) {
                    cancel();
                }
            }
            case OPERATE -> {
                this.mode = Mode.NONE;
                this.pressedButton.ifPresent(path -> this.simulation.setSource(path, Logic.ZERO));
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
        if (refusedAsReadOnly() || this.selectedIds.isEmpty() && this.selectedWires.isEmpty()) {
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
        if (this.editor.wouldContainItself(type)) {
            setHint("status.containsItself");
            return Optional.empty();
        }
        if (refusedAsReadOnly()) {
            return Optional.empty();
        }
        final var placed = record(() -> this.editor.place(type, x, y));
        if (placed.isPresent()) {
            selectOnly(Set.of(placed.get()), Set.of());
        }
        report(placed.isPresent() ? Editor.Outcome.DONE : Editor.Outcome.OCCUPIED);
        return placed;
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
        if (refusedAsReadOnly() || fragment.isEmpty()) {
            return false;
        }
        final var types = fragment.components().stream().map(Component::type).distinct().toList();
        if (types.stream().anyMatch(type -> PrimitiveType.of(type).isEmpty()
                && this.editor.lookup(type).isEmpty())) {
            setHint("status.unknownCircuit");
            return false;
        }
        if (types.stream().anyMatch(this.editor::wouldContainItself)) {
            setHint("status.containsItself");
            return false;
        }
        for (var step = 1; step <= PASTE_TRIES; step++) {
            final var offset = PASTE_OFFSET * step;
            final var pasted = record(() -> this.editor.paste(fragment, offset, offset));
            if (pasted.isPresent()) {
                selectOnly(pasted.get(), new HashSet<>(this.editor.copy(pasted.get(), Set.of()).wires()));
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

    /// Returns the logic analyzer.
    ///
    /// @return the view model of the analyzer
    public AnalyzerViewModel analyzer() {
        return this.analyzer;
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
        this.simulation.toggleRunning();
        updateSimulationStatus();
        redraw();
    }

    /// How fast signals travel, in ticks per second; one of [#SPEEDS]. Real time is the default.
    ///
    /// @return the property
    public ObjectProperty<Long> speedProperty() {
        return this.speed;
    }

    /// The seed for the random values at power-up; the same seed gives the same start.
    ///
    /// @return the observable seed
    public ReadOnlyLongProperty seedProperty() {
        return this.seed.getReadOnlyProperty();
    }

    /// Restarts the simulation with another seed; switches keep their values.
    ///
    /// @param newSeed the seed
    public void setSeed(final long newSeed) {
        this.seed.set(newSeed);
        recompile();
    }

    /// Restarts the simulation with a random seed, which is shown in the Simulation menu.
    public void restart() {
        setSeed(ThreadLocalRandom.current().nextInt(1, MAX_RANDOM_SEED));
    }

    /// Advances to the next clock edge (F6).
    public void step() {
        if (!this.simulation.step()) {
            setHint("status.noClock");
        }
        updateSimulationStatus();
        redraw();
    }

    /// Lets the simulation follow the wall-clock time; the view calls this once per frame.
    public void frame() {
        if (!this.simulation.isRunning()) {
            if (this.simulation.fade()) {
                redraw();
            }
            return;
        }
        this.simulation.followClock();
        if (!this.simulation.isRunning()) {
            setHint("status.oscillation");
        }
        updateSimulationStatus();
        redraw();
    }

    /// Operates a switch or button under the mouse.
    ///
    /// @return `true` if there was one
    private boolean operate(final double x, final double y) {
        final var component = this.editor.componentAt(x, y).orElse(null);
        if (component == null || !this.location.hasValues()) {
            return false;
        }
        final var path = this.location.prefix() + component.id();
        if (component.is(PrimitiveType.SWITCH)) {
            final var value = value(new Endpoint.PinEnd(component.id(), "Y"));
            this.simulation.setSource(path, value == Logic.ONE ? Logic.ZERO : Logic.ONE);
        } else if (component.is(PrimitiveType.BUTTON)) {
            this.simulation.setSource(path, Logic.ONE);
            this.pressedButton = Optional.of(path);
            this.mode = Mode.OPERATE;
        } else {
            return false;
        }
        redraw();
        return true;
    }

    // ---- helpers ----

    /// Ends the wire being drawn at the pad, junction or wire under a point.
    ///
    /// @return `false` if there is none
    private boolean connectWireAt(final double x, final double y) {
        final var start = this.wireStart.orElseThrow();
        final var end = this.editor.endpointAt(x, y);
        if (end.isPresent()) {
            finished(change(() -> this.editor.connect(start, List.copyOf(this.corners), end.get())));
            return true;
        }
        final var wire = this.editor.wireAt(x, y);
        if (wire.isPresent()) {
            finished(change(() -> this.editor.connectToWire(start, List.copyOf(this.corners), wire.get(), x, y)));
            return true;
        }
        return false;
    }

    /// Fixes a corner of the wire being drawn, unless it is there already.
    private void addCorner(final double x, final double y) {
        final var corner = new Point(snap(x), snap(y));
        final var previous = this.corners.isEmpty() ? this.editor.position(this.wireStart.orElseThrow()).orElse(corner)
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
            case READ_ONLY -> setHint("status.readOnly");
            default -> throw new IllegalStateException(outcome.name());
        }
    }

    /// Compiles the changed circuit and starts a new simulation; switches keep their values.
    private void changed() {
        this.selectedWires.retainAll(this.editor.circuit().wires());
        recompile();
    }

    private void recompile() {
        try {
            this.simulation.restart(new Compiler(this.library).compile(this.editor.project()), this.seed.get());
        } catch (final CompileException e) {
            this.simulation.stop();
            this.hint.set(Messages.format("compile." + e.problem().name(), e.arguments().toArray()));
        }
        updateSimulationStatus();
        redraw();
    }

    private void updateSimulationStatus() {
        this.analyzer.frame();
        this.running.set(this.simulation.isRunning());
        this.simulationStatus.set(this.simulation.simulation().map(s -> Messages.format(
                this.running.get() ? "status.running" : "status.paused",
                s.time() / (double) Simulation.TICKS_PER_SECOND, s.netlist().primitives().size()))
                .orElse(Messages.format("status.noSimulation")));
    }

    /// Returns the selected component if no other component or junction is selected.
    private Optional<Component> selectedComponent() {
        return this.selectedIds.size() == 1
                ? this.editor.circuit().component(this.selectedIds.iterator().next()) : Optional.empty();
    }

    /// Returns the selected component if nothing else is selected, not even a wire.
    private Optional<Component> onlySelectedComponent() {
        return this.selectedWires.isEmpty() ? selectedComponent() : Optional.empty();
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
        updateCurrentAddress();
        this.revision.set(this.revision.get() + 1);
    }

    /// Fills the properties panel again if the project or the selection changed.
    private void updateProperties() {
        this.properties.setEditable(!this.editor.isReadOnly());
        // the project is compared by identity: every change makes a new one
        final List<Set<?>> selection = List.of(Set.copyOf(this.selectedIds), Set.copyOf(this.selectedWires));
        if (this.editor.project() == this.propertiesProject && selection.equals(this.propertiesSelection)) {
            return;
        }
        this.propertiesProject = this.editor.project();
        this.propertiesSelection = selection;
        final var component = onlySelectedComponent();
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

    /// Tells the content editor the address at the inputs of the selected ROM.
    private void updateCurrentAddress() {
        this.properties.rom().setCurrentAddress(onlySelectedComponent()
                .filter(component -> component.is(PrimitiveType.ROM) && this.location.hasValues())
                .map(this::addressOf).orElse(NO_ADDRESS));
    }

    /// Returns the address at the inputs of a ROM, or [#NO_ADDRESS] if one of them is unknown.
    private int addressOf(final Component rom) {
        var address = 0;
        for (var bit = 0; bit < Footprint.addressBits(rom); bit++) {
            final var value = value(new Endpoint.PinEnd(rom.id(), "A" + bit));
            if (value == Logic.UNKNOWN) {
                return NO_ADDRESS;
            }
            if (value == Logic.ONE) {
                address |= 1 << bit;
            }
        }
        return address;
    }

    /// Makes a change of the edited circuit and records it for undo; a library circuit is not changed.
    private Editor.Outcome change(final Supplier<Editor.Outcome> action) {
        if (this.editor.isReadOnly()) {
            setHint("status.readOnly");
            return Editor.Outcome.READ_ONLY;
        }
        return record(action);
    }

    /// Does something that may change the project and records it for undo if it did.
    private <T> T record(final Supplier<T> action) {
        final var before = this.editor.project();
        final var result = action.get();
        if (!before.equals(this.editor.project())) {
            this.history.record(before);
        }
        return result;
    }

    /// Tells whether the edited circuit belongs to the library and shows a hint then.
    private boolean refusedAsReadOnly() {
        if (this.editor.isReadOnly()) {
            setHint("status.readOnly");
            return true;
        }
        return false;
    }

    /// Shows a project from the history.
    private void restore(final Project project) {
        show(project, this.location);
        setHint("status.ready");
        changed();
    }

    private static int snap(final double value) {
        return (int) Math.round(value);
    }
}
