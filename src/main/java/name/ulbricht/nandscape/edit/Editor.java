package name.ulbricht.nandscape.edit;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import name.ulbricht.nandscape.compile.CircuitLibrary;
import name.ulbricht.nandscape.compile.CompileException;
import name.ulbricht.nandscape.compile.Compiler;
import name.ulbricht.nandscape.model.Circuit;
import name.ulbricht.nandscape.model.Component;
import name.ulbricht.nandscape.model.Endpoint;
import name.ulbricht.nandscape.model.Junction;
import name.ulbricht.nandscape.model.Point;
import name.ulbricht.nandscape.model.PrimitiveType;
import name.ulbricht.nandscape.model.Project;
import name.ulbricht.nandscape.model.RomContent;
import name.ulbricht.nandscape.model.Wire;

/// Edits one circuit of a project. The model is immutable; every change replaces the circuit in the project.
/// Coordinates are in grid units; the hit tests take fractional coordinates, as the mouse gives them.
public final class Editor {

    /// How close the mouse has to be to a pad, a junction or a wire, in grid units.
    public static final double CATCH_DISTANCE = 0.45;

    /// The prefixes of the ids of new components, which are also their designators on the board.
    private static final Map<PrimitiveType, String> PREFIXES = Map.ofEntries(
            Map.entry(PrimitiveType.NOT, "u"), Map.entry(PrimitiveType.AND, "u"), Map.entry(PrimitiveType.OR, "u"),
            Map.entry(PrimitiveType.NAND, "u"), Map.entry(PrimitiveType.NOR, "u"), Map.entry(PrimitiveType.XOR, "u"),
            Map.entry(PrimitiveType.SWITCH, "sw"), Map.entry(PrimitiveType.BUTTON, "sw"),
            Map.entry(PrimitiveType.CLOCK, "y"), Map.entry(PrimitiveType.CONSTANT, "k"),
            Map.entry(PrimitiveType.LED, "d"), Map.entry(PrimitiveType.SEVEN_SEGMENT, "ds"),
            Map.entry(PrimitiveType.INPUT_PIN, "p"), Map.entry(PrimitiveType.OUTPUT_PIN, "p"),
            Map.entry(PrimitiveType.NOTE, "t"), Map.entry(PrimitiveType.PROBE, "tp"),
            Map.entry(PrimitiveType.TRAFFIC_LIGHT, "tl"), Map.entry(PrimitiveType.POWER_ON_RESET, "por"),
            Map.entry(PrimitiveType.ROM, "rom"), Map.entry(PrimitiveType.DOT_MATRIX, "ds"));
    private static final String INSTANCE_PREFIX = "x";
    private static final String JUNCTION_PREFIX = "j";
    private static final String PIN_NAME = "name";
    /// Where the moved parts of a new sub-circuit begin, leaving room for the input pins on the left.
    private static final int EXTRACT_LEFT = 10;
    private static final int EXTRACT_TOP = 2;
    /// The rows between two pins of a new sub-circuit.
    private static final int EXTRACT_PITCH = 4;
    /// The columns between the moved parts and the output pins of a new sub-circuit.
    private static final int EXTRACT_GAP = 4;

    /// The result of a change.
    public enum Outcome {

        /// The change was made.
        DONE,

        /// The change was refused: a component would overlap another one.
        OCCUPIED,

        /// The change was refused: two outputs would drive the same net.
        TWO_DRIVERS,

        /// The change was refused: a wire would connect a point with itself.
        SAME_END,

        /// The change was refused: the value is not allowed.
        INVALID,

        /// The change was refused: the circuit belongs to the library and cannot be changed.
        READ_ONLY
    }

    private final CircuitLibrary library;
    private final String circuitId;
    private Project project;

    /// Creates an editor.
    ///
    /// @param project   the project
    /// @param circuitId the id of the circuit to edit
    /// @param library   the built-in circuits
    public Editor(final Project project, final String circuitId, final CircuitLibrary library) {
        this.project = project;
        this.circuitId = circuitId;
        this.library = library;
        circuit();
    }

    /// Returns the project with all changes.
    ///
    /// @return the project
    public Project project() {
        return this.project;
    }

    /// Returns the edited circuit.
    ///
    /// @return the circuit
    public Circuit circuit() {
        return lookup(this.circuitId).orElseThrow(
                () -> new IllegalStateException("No circuit " + this.circuitId));
    }

    /// Tells whether the edited circuit belongs to the built-in library; such a circuit cannot be changed.
    ///
    /// @return `true` for a library circuit
    public boolean isReadOnly() {
        return isLibraryId(this.circuitId);
    }

    /// Finds a circuit of the project or, for an id starting with `lib:`, of the library.
    ///
    /// @param id the id of the circuit
    /// @return the circuit, or empty if there is none
    public Optional<Circuit> lookup(final String id) {
        return isLibraryId(id) ? this.library.find(id.substring(Component.LIBRARY_PREFIX.length()))
                : this.project.circuit(id);
    }

    /// Tells whether an id names a circuit of the built-in library.
    ///
    /// @param id the id of a circuit or the type of a component
    /// @return `true` if it starts with `lib:`
    public static boolean isLibraryId(final String id) {
        return id.startsWith(Component.LIBRARY_PREFIX);
    }

    /// Returns the circuit a component is an instance of.
    ///
    /// @param component the component
    /// @return the circuit, or empty for primitives and unknown types
    public Optional<Circuit> definition(final Component component) {
        if (component.primitive().isPresent()) {
            return Optional.empty();
        }
        return lookup(component.type());
    }

    /// Returns the footprint of a component.
    ///
    /// @param component the component
    /// @return the footprint
    public Footprint footprint(final Component component) {
        return Footprint.of(component, definition(component));
    }

    // ---- hit tests ----

    /// Finds the component under a point.
    ///
    /// @param x the column
    /// @param y the row
    /// @return the topmost component whose area contains the point
    public Optional<Component> componentAt(final double x, final double y) {
        final var components = circuit().components();
        for (final var component : components.reversed()) {
            final var footprint = footprint(component);
            if (x >= component.x() && x <= component.x() + footprint.width() && y >= component.y()
                    && y <= component.y() + footprint.height()) {
                return Optional.of(component);
            }
        }
        return Optional.empty();
    }

    /// Finds the pad or junction under a point.
    ///
    /// @param x the column
    /// @param y the row
    /// @return the pin or junction within [#CATCH_DISTANCE]
    public Optional<Endpoint> endpointAt(final double x, final double y) {
        final var circuit = circuit();
        for (final var junction : circuit.junctions()) {
            if (near(junction.x(), junction.y(), x, y)) {
                return Optional.of(new Endpoint.JunctionEnd(junction.id()));
            }
        }
        for (final var component : circuit.components()) {
            for (final var pad : footprint(component).pads()) {
                if (near(component.x() + pad.x(), component.y() + pad.y(), x, y)) {
                    return Optional.of(new Endpoint.PinEnd(component.id(), pad.pin()));
                }
            }
        }
        return Optional.empty();
    }

    /// Finds the wire under a point.
    ///
    /// @param x the column
    /// @param y the row
    /// @return the topmost wire with a segment within [#CATCH_DISTANCE]
    public Optional<Wire> wireAt(final double x, final double y) {
        for (final var wire : circuit().wires().reversed()) {
            final var route = route(wire);
            for (var index = 1; index < route.size(); index++) {
                if (distance(route.get(index - 1), route.get(index), x, y) <= CATCH_DISTANCE) {
                    return Optional.of(wire);
                }
            }
        }
        return Optional.empty();
    }

    /// Returns the components and junctions that lie completely inside a rectangle.
    ///
    /// @param x1 one corner, column
    /// @param y1 one corner, row
    /// @param x2 the opposite corner, column
    /// @param y2 the opposite corner, row
    /// @return the ids
    public Set<String> idsInside(final double x1, final double y1, final double x2, final double y2) {
        final var left = Math.min(x1, x2);
        final var right = Math.max(x1, x2);
        final var top = Math.min(y1, y2);
        final var bottom = Math.max(y1, y2);
        final var ids = new HashSet<String>();
        for (final var component : circuit().components()) {
            final var footprint = footprint(component);
            if (component.x() >= left && component.x() + footprint.width() <= right && component.y() >= top
                    && component.y() + footprint.height() <= bottom) {
                ids.add(component.id());
            }
        }
        for (final var junction : circuit().junctions()) {
            if (junction.x() >= left && junction.x() <= right && junction.y() >= top && junction.y() <= bottom) {
                ids.add(junction.id());
            }
        }
        return ids;
    }

    // ---- geometry of wires ----

    /// Returns the grid point of a pad or junction.
    ///
    /// @param endpoint the endpoint
    /// @return the point, or empty if the component, pin or junction does not exist
    public Optional<Point> position(final Endpoint endpoint) {
        final var circuit = circuit();
        return switch (endpoint) {
            case final Endpoint.PinEnd pin -> circuit.component(pin.component()).flatMap(component ->
                    footprint(component).pad(pin.pin())
                            .map(pad -> new Point(component.x() + pad.x(), component.y() + pad.y())));
            case final Endpoint.JunctionEnd junction -> circuit.junction(junction.junction())
                    .map(j -> new Point(j.x(), j.y()));
        };
    }

    /// Returns the path of a wire on the board.
    ///
    /// @param wire the wire
    /// @return the points from one end to the other, with every segment horizontal or vertical; empty if an end
    ///         does not exist
    public List<Point> route(final Wire wire) {
        final var from = position(wire.from());
        final var to = position(wire.to());
        if (from.isEmpty() || to.isEmpty()) {
            return List.of();
        }
        return route(from.get(), wire.points(), to.get(), wire.from() instanceof Endpoint.PinEnd,
                wire.to() instanceof Endpoint.PinEnd);
    }

    /// Lays an orthogonal path through points. Where two points are not in a row or column, a corner is added:
    /// between two pads the path runs as a Z with its vertical segment in the middle (or, back to the left, around
    /// with its horizontal segment halfway between the rows), into a pad it arrives
    /// horizontally, and elsewhere it first runs horizontally.
    ///
    /// @param from      the start
    /// @param corners   the points to pass on the way
    /// @param to        the end
    /// @param fromPad   whether the start is a pad
    /// @param toPad     whether the end is a pad
    /// @return the path from `from` to `to` without points that lie in the middle of a straight run
    public static List<Point> route(final Point from, final List<Point> corners, final Point to,
            final boolean fromPad, final boolean toPad) {
        final var stops = new ArrayList<Point>();
        stops.add(from);
        stops.addAll(corners);
        stops.add(to);
        final var path = new ArrayList<Point>();
        path.add(from);
        for (var index = 1; index < stops.size(); index++) {
            final var a = stops.get(index - 1);
            final var b = stops.get(index);
            final var last = index == stops.size() - 1;
            if (a.x() != b.x() && a.y() != b.y()) {
                if (last && fromPad && toPad && corners.isEmpty() && b.x() <= a.x()) {
                    // back to the left: leave and enter horizontally, and turn halfway between the rows
                    final var row = a.y() + (b.y() - a.y()) / 2;
                    path.add(new Point(a.x() + 1, a.y()));
                    path.add(new Point(a.x() + 1, row));
                    path.add(new Point(b.x() - 1, row));
                    path.add(new Point(b.x() - 1, b.y()));
                } else if (last && fromPad && toPad && corners.isEmpty()) {
                    final var middle = Math.floorDiv(a.x() + b.x(), 2);
                    path.add(new Point(middle, a.y()));
                    path.add(new Point(middle, b.y()));
                } else if (last && toPad) {
                    path.add(new Point(a.x(), b.y()));
                } else {
                    path.add(new Point(b.x(), a.y()));
                }
            }
            path.add(b);
        }
        return simplify(path);
    }

    // ---- changes ----

    /// Places a new component.
    ///
    /// @param type the type: a primitive name or the id of a circuit
    /// @param x    the column of its upper left corner
    /// @param y    the row of its upper left corner
    /// @return the id of the new component, or empty if the place is occupied
    public Optional<String> place(final String type, final int x, final int y) {
        final var prefix = PrimitiveType.of(type).map(PREFIXES::get).orElse(INSTANCE_PREFIX);
        final var component = Component.of(newId(prefix), type, x, y);
        if (overlapsAny(component, Set.of())) {
            return Optional.empty();
        }
        final var circuit = circuit();
        final var components = new ArrayList<>(circuit.components());
        components.add(component);
        replace(new Circuit(circuit.id(), circuit.name(), components, circuit.junctions(), circuit.wires()));
        return Optional.of(component.id());
    }

    /// Moves components and junctions. The wires between two moved parts keep their shape; the others keep their
    /// corners and get new ones where needed.
    ///
    /// @param ids the ids of the components and junctions
    /// @param dx  the columns to move
    /// @param dy  the rows to move
    /// @return [Outcome#DONE], or [Outcome#OCCUPIED] if a component would overlap one that stays
    public Outcome move(final Set<String> ids, final int dx, final int dy) {
        final var circuit = circuit();
        final var components = new ArrayList<Component>();
        for (final var component : circuit.components()) {
            if (ids.contains(component.id())) {
                final var moved = new Component(component.id(), component.type(), component.x() + dx,
                        component.y() + dy, component.properties());
                if (overlapsAny(moved, ids)) {
                    return Outcome.OCCUPIED;
                }
                components.add(moved);
            } else {
                components.add(component);
            }
        }
        final var junctions = circuit.junctions().stream()
                .map(j -> ids.contains(j.id()) ? new Junction(j.id(), j.x() + dx, j.y() + dy) : j).toList();
        final var wires = circuit.wires().stream().map(wire -> ids.contains(owner(wire.from()))
                && ids.contains(owner(wire.to()))
                ? new Wire(wire.from(), wire.to(),
                        wire.points().stream().map(p -> new Point(p.x() + dx, p.y() + dy)).toList())
                : wire).toList();
        replace(new Circuit(circuit.id(), circuit.name(), components, junctions, wires));
        return Outcome.DONE;
    }

    /// Deletes components, junctions and wires. The wires attached to a deleted component or junction go too, and
    /// so do junctions that no wire reaches any more.
    ///
    /// @param ids   the ids of the components and junctions
    /// @param wires the wires
    public void delete(final Set<String> ids, final Set<Wire> wires) {
        final var circuit = circuit();
        final var keptWires = circuit.wires().stream().filter(wire -> !wires.contains(wire)
                && !ids.contains(owner(wire.from())) && !ids.contains(owner(wire.to()))).toList();
        final var reached = new HashSet<String>();
        for (final var wire : keptWires) {
            reached.add(owner(wire.from()));
            reached.add(owner(wire.to()));
        }
        replace(new Circuit(circuit.id(), circuit.name(),
                circuit.components().stream().filter(c -> !ids.contains(c.id())).toList(),
                circuit.junctions().stream().filter(j -> !ids.contains(j.id()) && reached.contains(j.id()))
                        .toList(),
                keptWires));
    }

    /// Connects two pads or junctions with a wire.
    ///
    /// @param from    the start
    /// @param corners the corners the user fixed on the way
    /// @param to      the end
    /// @return [Outcome#DONE], [Outcome#SAME_END] or [Outcome#TWO_DRIVERS]
    public Outcome connect(final Endpoint from, final List<Point> corners, final Endpoint to) {
        if (from.equals(to)) {
            return Outcome.SAME_END;
        }
        final var circuit = circuit();
        final var wires = new ArrayList<>(circuit.wires());
        wires.add(new Wire(from, to, corners));
        return replaceIfOneDriver(new Circuit(circuit.id(), circuit.name(), circuit.components(),
                circuit.junctions(), wires));
    }

    /// Connects a pad or junction with a point on a wire. The wire is split there by a new junction, unless the
    /// point is one of its ends.
    ///
    /// @param from    the start
    /// @param corners the corners the user fixed on the way
    /// @param wire    the wire to connect to
    /// @param x       the column of the point on the wire
    /// @param y       the row of the point on the wire
    /// @return [Outcome#DONE], [Outcome#SAME_END] or [Outcome#TWO_DRIVERS]
    public Outcome connectToWire(final Endpoint from, final List<Point> corners, final Wire wire, final double x,
            final double y) {
        final var route = route(wire);
        var segment = 1;
        var best = Double.MAX_VALUE;
        for (var index = 1; index < route.size(); index++) {
            final var distance = distance(route.get(index - 1), route.get(index), x, y);
            if (distance < best) {
                best = distance;
                segment = index;
            }
        }
        final var a = route.get(segment - 1);
        final var b = route.get(segment);
        final var at = new Point(
                Math.clamp(Math.round(x), Math.min(a.x(), b.x()), Math.max(a.x(), b.x())),
                Math.clamp(Math.round(y), Math.min(a.y(), b.y()), Math.max(a.y(), b.y())));
        if (at.equals(route.getFirst())) {
            return connect(from, corners, wire.from());
        }
        if (at.equals(route.getLast())) {
            return connect(from, corners, wire.to());
        }
        final var junction = new Junction(newId(JUNCTION_PREFIX), at.x(), at.y());
        final var end = new Endpoint.JunctionEnd(junction.id());
        if (from.equals(wire.from()) || from.equals(wire.to())) {
            return Outcome.SAME_END;
        }
        final var circuit = circuit();
        final var wires = new ArrayList<Wire>();
        for (final var existing : circuit.wires()) {
            if (existing.equals(wire)) {
                wires.add(new Wire(wire.from(), end, route.subList(1, segment)));
                wires.add(new Wire(end, wire.to(), route.subList(segment, route.size() - 1)));
            } else {
                wires.add(existing);
            }
        }
        wires.add(new Wire(from, end, corners));
        final var junctions = new ArrayList<>(circuit.junctions());
        junctions.add(junction);
        return replaceIfOneDriver(new Circuit(circuit.id(), circuit.name(), circuit.components(), junctions,
                wires));
    }

    /// Sets a property of a component. A value equal to the default removes the property. Wires to pins that the
    /// component loses, for example by fewer inputs, are removed.
    ///
    /// @param componentId the id of the component
    /// @param key         the name of the property, as in files
    /// @param text        the value entered by the user
    /// @return [Outcome#DONE], [Outcome#INVALID] for a value that is not allowed or a property the component does
    ///         not have, or [Outcome#OCCUPIED] if the component would grow into another one
    public Outcome setProperty(final String componentId, final String key, final String text) {
        final var circuit = circuit();
        final var component = circuit.component(componentId);
        final var property = Property.of(key);
        if (component.isEmpty() || property.isEmpty()
                || component.get().primitive().filter(property.get()::appliesTo).isEmpty()) {
            return Outcome.INVALID;
        }
        final var value = property.get().normalize(text);
        if (value.isEmpty()) {
            return Outcome.INVALID;
        }
        final var changed = fitContent(value.get().equals(property.get().defaultValue())
                ? component.get().without(key) : component.get().with(key, value.get()));
        final var pin = changed.primitive().filter(PrimitiveType::isPin).isPresent();
        if (property.get() == Property.NAME && circuit.components().stream()
                .filter(c -> !c.id().equals(componentId) && (pin ? c.primitive().filter(PrimitiveType::isPin)
                        : c.primitive().filter(PrimitiveType.PROBE::equals)).isPresent())
                .anyMatch(c -> Circuit.pinName(c).equals(Circuit.pinName(changed)))) {
            // the pins of a circuit are told apart by their names, and so are its probes in the analyzer
            return Outcome.INVALID;
        }
        var base = circuit;
        if (overlapsAny(circuit.components(), changed, Set.of())) {
            // a component that grows makes room: everything below it moves down by as many rows
            final var before = footprint(component.get()).height();
            final var growth = footprint(changed).height() - before;
            if (growth <= 0) {
                return Outcome.OCCUPIED;
            }
            base = shiftedBelow(circuit, component.get().y() + before, growth);
            if (overlapsAny(base.components(), changed, Set.of())) {
                return Outcome.OCCUPIED;
            }
        }
        final var footprint = footprint(changed);
        final var wires = base.wires().stream().filter(wire -> keeps(wire.from(), changed, footprint)
                && keeps(wire.to(), changed, footprint)).toList();
        replace(new Circuit(circuit.id(), circuit.name(), base.components().stream()
                .map(c -> c.id().equals(componentId) ? changed : c).toList(), base.junctions(), wires));
        return Outcome.DONE;
    }

    /// Cuts the content of a ROM to its address and data bits. If the content or one of the numbers of bits is not
    /// valid, everything stays as it is, so that the compiler reports it and nothing is lost.
    private static Component fitContent(final Component component) {
        if (component.primitive().filter(PrimitiveType.ROM::equals).isEmpty()
                || !isValid(component, Property.ADDRESS_BITS) || !isValid(component, Property.DATA_BITS)) {
            return component;
        }
        final RomContent parsed;
        try {
            parsed = RomContent.parse(component.property(RomContent.PROPERTY).orElse(""));
        } catch (IllegalArgumentException _) {
            return component;
        }
        final var content = parsed.fit(Footprint.addressBits(component), Footprint.dataBits(component)).format();
        return content.isEmpty() ? component.without(RomContent.PROPERTY)
                : component.with(RomContent.PROPERTY, content);
    }

    private static boolean isValid(final Component component, final Property property) {
        return property.normalize(component.property(property.key()).orElse(property.defaultValue())).isPresent();
    }

    /// Copies components and junctions with the wires between them.
    ///
    /// @param ids   the ids of the components and junctions
    /// @param wires selected wires; they are copied only if both of their ends are copied too
    /// @return the copy
    public Fragment copy(final Set<String> ids, final Set<Wire> wires) {
        final var circuit = circuit();
        return new Fragment(circuit.components().stream().filter(c -> ids.contains(c.id())).toList(),
                circuit.junctions().stream().filter(j -> ids.contains(j.id())).toList(),
                circuit.wires().stream().filter(w -> ids.contains(owner(w.from())) && ids.contains(owner(w.to())))
                        .toList());
    }

    /// Inserts a copy of a fragment. Its components and junctions get new ids with the same prefixes.
    ///
    /// @param fragment the fragment
    /// @param dx       the columns to move the fragment by
    /// @param dy       the rows to move the fragment by
    /// @return the ids of the inserted components and junctions, or empty if a component would overlap another;
    ///         wires at pins that an instance does not have in this project are left out
    public Optional<Set<String>> paste(final Fragment fragment, final int dx, final int dy) {
        final var circuit = circuit();
        final var ids = new HashMap<String, String>();
        final var taken = new HashSet<String>();
        circuit.components().forEach(c -> taken.add(c.id()));
        circuit.junctions().forEach(j -> taken.add(j.id()));
        final var components = new ArrayList<>(circuit.components());
        for (final var component : fragment.components()) {
            final var id = freeId(prefixOf(component.id()), taken);
            ids.put(component.id(), id);
            final var moved = new Component(id, component.type(), component.x() + dx, component.y() + dy,
                    component.properties());
            if (overlapsAny(moved, Set.of())) {
                return Optional.empty();
            }
            components.add(moved);
        }
        final var junctions = new ArrayList<>(circuit.junctions());
        for (final var junction : fragment.junctions()) {
            final var id = freeId(prefixOf(junction.id()), taken);
            ids.put(junction.id(), id);
            junctions.add(new Junction(id, junction.x() + dx, junction.y() + dy));
        }
        final var wires = new ArrayList<>(circuit.wires());
        for (final var wire : fragment.wires()) {
            // a circuit of the target project may have other pins than the one the fragment was copied from
            if (ids.containsKey(owner(wire.from())) && ids.containsKey(owner(wire.to()))
                    && hasPad(fragment, wire.from()) && hasPad(fragment, wire.to())) {
                wires.add(new Wire(rename(wire.from(), ids), rename(wire.to(), ids),
                        wire.points().stream().map(p -> new Point(p.x() + dx, p.y() + dy)).toList()));
            }
        }
        replace(new Circuit(circuit.id(), circuit.name(), components, junctions, wires));
        return Optional.of(Set.copyOf(ids.values()));
    }

    private boolean hasPad(final Fragment fragment, final Endpoint endpoint) {
        return !(endpoint instanceof final Endpoint.PinEnd pin) || fragment.components().stream()
                .filter(c -> c.id().equals(pin.component())).anyMatch(c -> footprint(c).pad(pin.pin()).isPresent());
    }

    // ---- hierarchy ----

    /// Adds an empty circuit to the project; the editor keeps editing its circuit.
    ///
    /// @param name the name of the new circuit
    /// @return the id of the new circuit, made from its name
    public String addCircuit(final String name) {
        final var id = newCircuitId(name);
        final var circuits = new ArrayList<>(this.project.circuits());
        circuits.add(new Circuit(id, name.strip(), List.of(), List.of(), List.of()));
        this.project = new Project(this.project.main(), circuits);
        return id;
    }

    /// Copies the library circuit of an instance into the project and makes the instance use the copy, so the copy
    /// can be changed. Only this instance changes; other instances keep using the library.
    ///
    /// @param componentId the id of the instance in the edited circuit
    /// @return the id of the copy, or empty if the component is no instance of a library circuit or the edited
    ///         circuit is itself a library circuit
    public Optional<String> copyIntoProject(final String componentId) {
        if (isReadOnly()) {
            return Optional.empty();
        }
        final var circuit = circuit();
        final var component = circuit.component(componentId).filter(c -> isLibraryId(c.type()));
        final var original = component.flatMap(this::definition);
        if (original.isEmpty()) {
            return Optional.empty();
        }
        final var id = newCircuitId(original.get().name());
        final var circuits = new ArrayList<>(this.project.circuits());
        circuits.add(new Circuit(id, original.get().name(), original.get().components(), original.get().junctions(),
                original.get().wires()));
        this.project = new Project(this.project.main(), circuits);
        final var retargeted = new Component(componentId, id, component.get().x(), component.get().y(),
                component.get().properties());
        replace(new Circuit(circuit.id(), circuit.name(), circuit.components().stream()
                .map(c -> c.id().equals(componentId) ? retargeted : c).toList(), circuit.junctions(),
                circuit.wires()));
        return Optional.of(id);
    }

    /// Tells whether an instance of a type in the edited circuit would make the circuit contain itself.
    ///
    /// @param type the type of the instance
    /// @return `true` if the type is the edited circuit or contains it, directly or deeper down
    public boolean wouldContainItself(final String type) {
        return contains(type, new HashSet<>());
    }

    private boolean contains(final String type, final Set<String> visited) {
        if (type.equals(this.circuitId)) {
            return true;
        }
        if (!visited.add(type)) {
            return false;
        }
        final var definition = definition(Component.of("", type, 0, 0));
        return definition.isPresent() && definition.get().components().stream()
                .filter(c -> c.primitive().isEmpty()).anyMatch(c -> contains(c.type(), visited));
    }

    /// Moves components and junctions into a new circuit and puts an instance of it where they were. Every net that
    /// crosses the border of the selection becomes a pin: an output pin if its driver is inside, otherwise an input
    /// pin. The wires across the border then end at the pins of the instance.
    ///
    /// @param ids  the ids of the components and junctions to move; input and output pins of the edited circuit
    ///             stay where they are
    /// @param name the name of the new circuit
    /// @return the id of the new instance, or empty if nothing can be moved or the instance would overlap another
    ///         component
    public Optional<String> extract(final Set<String> ids, final String name) {
        final var circuit = circuit();
        final var moved = circuit.components().stream()
                .filter(c -> ids.contains(c.id()) && c.primitive().filter(PrimitiveType::isPin).isEmpty()).toList();
        if (moved.isEmpty()) {
            return Optional.empty();
        }
        final var inside = new HashSet<String>();
        moved.forEach(c -> inside.add(c.id()));
        circuit.junctions().stream().filter(j -> ids.contains(j.id())).forEach(j -> inside.add(j.id()));

        // the nets of the circuit, to find out which side drives a net that crosses the border
        final var nets = new HashMap<String, String>();
        for (final var wire : circuit.wires()) {
            union(nets, wire.from().text(), wire.to().text());
        }
        final var drivenInside = new HashMap<String, Boolean>();
        for (final var wire : circuit.wires()) {
            for (final var end : List.of(wire.from(), wire.to())) {
                if (isOutput(end)) {
                    drivenInside.put(root(nets, end.text()), inside.contains(owner(end)));
                }
            }
        }
        final var crossing = circuit.wires().stream()
                .filter(w -> inside.contains(owner(w.from())) != inside.contains(owner(w.to()))).toList();

        // the pins, in the order of the outer ends from top to bottom
        final var pinOfNet = new HashMap<String, String>();
        final var inputs = new ArrayList<String>();
        final var outputs = new ArrayList<String>();
        crossing.stream().sorted(Comparator.comparingInt(w -> outerRow(w, inside))).forEach(wire -> {
            final var net = root(nets, wire.from().text());
            if (!pinOfNet.containsKey(net)) {
                final var output = drivenInside.getOrDefault(net, false);
                final var list = output ? outputs : inputs;
                list.add(net);
                pinOfNet.put(net, (output ? "O" : "I") + list.size());
            }
        });

        // the new circuit: the moved parts, shifted so that the input pins fit on the left
        var minX = Integer.MAX_VALUE;
        var minY = Integer.MAX_VALUE;
        var maxX = Integer.MIN_VALUE;
        for (final var component : moved) {
            minX = Math.min(minX, component.x());
            minY = Math.min(minY, component.y());
            maxX = Math.max(maxX, component.x() + footprint(component).width());
        }
        final var dx = EXTRACT_LEFT - minX;
        final var dy = EXTRACT_TOP - minY;
        final var innerComponents = new ArrayList<Component>();
        moved.forEach(c -> innerComponents.add(new Component(c.id(), c.type(), c.x() + dx, c.y() + dy,
                c.properties())));
        final var innerJunctions = circuit.junctions().stream().filter(j -> inside.contains(j.id()))
                .map(j -> new Junction(j.id(), j.x() + dx, j.y() + dy)).toList();
        final var innerWires = new ArrayList<Wire>();
        circuit.wires().stream().filter(w -> inside.contains(owner(w.from())) && inside.contains(owner(w.to())))
                .forEach(w -> innerWires.add(new Wire(w.from(), w.to(),
                        w.points().stream().map(p -> new Point(p.x() + dx, p.y() + dy)).toList())));
        final var taken = new HashSet<>(inside);
        final var pinComponent = new HashMap<String, String>();
        for (var index = 0; index < inputs.size(); index++) {
            final var id = freeId(PREFIXES.get(PrimitiveType.INPUT_PIN), taken);
            pinComponent.put(inputs.get(index), id);
            innerComponents.add(Component.of(id, PrimitiveType.INPUT_PIN.id(), 1, EXTRACT_TOP + EXTRACT_PITCH * index)
                    .with(PIN_NAME, pinOfNet.get(inputs.get(index))));
        }
        for (var index = 0; index < outputs.size(); index++) {
            final var id = freeId(PREFIXES.get(PrimitiveType.OUTPUT_PIN), taken);
            pinComponent.put(outputs.get(index), id);
            innerComponents.add(Component.of(id, PrimitiveType.OUTPUT_PIN.id(), maxX + dx + EXTRACT_GAP,
                    EXTRACT_TOP + EXTRACT_PITCH * index).with(PIN_NAME, pinOfNet.get(outputs.get(index))));
        }
        for (final var wire : crossing) {
            final var net = root(nets, wire.from().text());
            final var innerEnd = inside.contains(owner(wire.from())) ? wire.from() : wire.to();
            final var output = outputs.contains(net);
            final var pin = new Endpoint.PinEnd(pinComponent.get(net), output ? "A" : "Y");
            final var added = output ? new Wire(innerEnd, pin, List.of()) : new Wire(pin, innerEnd, List.of());
            if (!innerWires.contains(added)) {
                innerWires.add(added);
            }
        }
        final var newId = newCircuitId(name);
        final var newCircuit = new Circuit(newId, name.strip(), innerComponents, innerJunctions, innerWires);

        // the edited circuit: the instance instead of the moved parts
        final var instance = Component.of(newId(INSTANCE_PREFIX), newId, minX, minY);
        final var outer = new Circuit(circuit.id(), circuit.name(),
                circuit.components().stream().filter(c -> !inside.contains(c.id())).toList(),
                circuit.junctions().stream().filter(j -> !inside.contains(j.id())).toList(), List.of());
        final var before = this.project;
        final var circuits = new ArrayList<>(this.project.circuits());
        circuits.add(newCircuit);
        this.project = new Project(this.project.main(), circuits);
        replace(outer);
        if (overlapsAny(instance, Set.of())) {
            this.project = before;
            return Optional.empty();
        }
        final var components = new ArrayList<>(outer.components());
        components.add(instance);
        final var wires = new ArrayList<Wire>();
        circuit.wires().stream().filter(w -> !inside.contains(owner(w.from())) && !inside.contains(owner(w.to())))
                .forEach(wires::add);
        for (final var wire : crossing) {
            final var pin = new Endpoint.PinEnd(instance.id(), pinOfNet.get(root(nets, wire.from().text())));
            final var added = inside.contains(owner(wire.from())) ? new Wire(pin, wire.to(), List.of())
                    : new Wire(wire.from(), pin, List.of());
            if (!wires.contains(added)) {
                wires.add(added);
            }
        }
        replace(new Circuit(circuit.id(), circuit.name(), components, outer.junctions(), wires));
        return Optional.of(instance.id());
    }

    private boolean isOutput(final Endpoint endpoint) {
        if (!(endpoint instanceof final Endpoint.PinEnd pin)) {
            return false;
        }
        final var component = circuit().component(pin.component());
        return component.isPresent()
                && footprint(component.get()).pad(pin.pin()).map(Footprint.Pad::output).orElse(false);
    }

    private int outerRow(final Wire wire, final Set<String> inside) {
        final var outerEnd = inside.contains(owner(wire.from())) ? wire.to() : wire.from();
        return position(outerEnd).map(Point::y).orElse(0);
    }

    private static void union(final Map<String, String> nets, final String a, final String b) {
        final var rootA = root(nets, a);
        final var rootB = root(nets, b);
        if (!rootA.equals(rootB)) {
            nets.put(rootA, rootB);
        }
    }

    private static String root(final Map<String, String> nets, final String key) {
        var current = key;
        while (nets.containsKey(current) && !nets.get(current).equals(current)) {
            current = nets.get(current);
        }
        return current;
    }

    private String newCircuitId(final String name) {
        var base = name.strip().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
        if (base.isEmpty() || PrimitiveType.of(base).isPresent() || Character.isDigit(base.charAt(0))) {
            base = "circuit-" + base;
        }
        var id = base.replaceAll("-+$", "");
        var number = 2;
        while (this.project.circuit(id).isPresent() || id.equals(Fragment.CIRCUIT_ID)) {
            id = base + "-" + number;
            number++;
        }
        return id;
    }

    private static boolean keeps(final Endpoint endpoint, final Component component, final Footprint footprint) {
        return !(endpoint instanceof final Endpoint.PinEnd pin) || !pin.component().equals(component.id())
                || footprint.pad(pin.pin()).isPresent();
    }

    private static Endpoint rename(final Endpoint endpoint, final Map<String, String> ids) {
        return switch (endpoint) {
            case final Endpoint.PinEnd pin -> new Endpoint.PinEnd(ids.get(pin.component()), pin.pin());
            case final Endpoint.JunctionEnd junction -> new Endpoint.JunctionEnd(ids.get(junction.junction()));
        };
    }

    private static String prefixOf(final String id) {
        var end = id.length();
        while (end > 0 && Character.isDigit(id.charAt(end - 1))) {
            end--;
        }
        return end == 0 ? INSTANCE_PREFIX : id.substring(0, end);
    }

    private static String freeId(final String prefix, final Set<String> taken) {
        var number = 1;
        while (taken.contains(prefix + number)) {
            number++;
        }
        taken.add(prefix + number);
        return prefix + number;
    }

    private Outcome replaceIfOneDriver(final Circuit changed) {
        final var previous = this.project;
        replace(changed);
        // the edited circuit is checked on its own, as the main circuit, so that it counts also while no other
        // circuit uses it, and then the whole project, where a changed pin may join nets outside
        for (final var main : new LinkedHashSet<>(List.of(this.circuitId, this.project.main()))) {
            try {
                new Compiler(this.library).compile(new Project(main, this.project.circuits()));
            } catch (final CompileException e) {
                if (e.problem() == CompileException.Problem.TWO_DRIVERS) {
                    this.project = previous;
                    return Outcome.TWO_DRIVERS;
                }
            }
        }
        return Outcome.DONE;
    }

    private void replace(final Circuit circuit) {
        if (isReadOnly()) {
            throw new IllegalStateException("The library circuit " + this.circuitId + " cannot be changed");
        }
        final var renamed = pinChanges(this.project.circuit(circuit.id()).orElse(circuit), circuit);
        this.project = new Project(this.project.main(), this.project.circuits().stream()
                .map(c -> c.id().equals(circuit.id()) ? circuit : followPins(c, circuit.id(), renamed)).toList());
    }

    /// Finds the pins whose name changed or that are gone: old name to new name, or to empty if the pin is gone.
    private static Map<String, Optional<String>> pinChanges(final Circuit before, final Circuit after) {
        final var changes = new HashMap<String, Optional<String>>();
        final var pins = new ArrayList<>(before.inputPins());
        pins.addAll(before.outputPins());
        for (final var pin : pins) {
            final var now = after.component(pin.id()).filter(c -> c.type().equals(pin.type())).map(Circuit::pinName);
            if (!now.equals(Optional.of(Circuit.pinName(pin)))) {
                changes.put(Circuit.pinName(pin), now);
            }
        }
        return changes;
    }

    /// Moves the wires at instances of a circuit to the new names of its pins; wires at pins that are gone go.
    private static Circuit followPins(final Circuit circuit, final String type,
            final Map<String, Optional<String>> changes) {
        if (changes.isEmpty()) {
            return circuit;
        }
        final var instances = new HashSet<String>();
        circuit.components().stream().filter(c -> c.type().equals(type)).forEach(c -> instances.add(c.id()));
        if (instances.isEmpty()) {
            return circuit;
        }
        final var wires = new ArrayList<Wire>();
        for (final var wire : circuit.wires()) {
            final var from = follow(wire.from(), instances, changes);
            final var to = follow(wire.to(), instances, changes);
            if (from.isPresent() && to.isPresent()) {
                wires.add(new Wire(from.get(), to.get(), wire.points()));
            }
        }
        return new Circuit(circuit.id(), circuit.name(), circuit.components(), circuit.junctions(), wires);
    }

    private static Optional<Endpoint> follow(final Endpoint endpoint, final Set<String> instances,
            final Map<String, Optional<String>> changes) {
        if (endpoint instanceof final Endpoint.PinEnd pin && instances.contains(pin.component())
                && changes.containsKey(pin.pin())) {
            return changes.get(pin.pin()).map(name -> new Endpoint.PinEnd(pin.component(), name));
        }
        return Optional.of(endpoint);
    }

    private boolean overlapsAny(final Component component, final Set<String> ignored) {
        return overlapsAny(circuit().components(), component, ignored);
    }

    private boolean overlapsAny(final List<Component> components, final Component component,
            final Set<String> ignored) {
        final var footprint = footprint(component);
        for (final var other : components) {
            if (other.id().equals(component.id()) || ignored.contains(other.id())) {
                continue;
            }
            final var otherFootprint = footprint(other);
            if (component.x() <= other.x() + otherFootprint.width()
                    && other.x() <= component.x() + footprint.width()
                    && component.y() <= other.y() + otherFootprint.height()
                    && other.y() <= component.y() + footprint.height()) {
                return true;
            }
        }
        return false;
    }

    /// Moves everything below a row down, as if rows were inserted there: components, junctions and corners whose
    /// row is greater. Wires that cross the row get longer.
    private static Circuit shiftedBelow(final Circuit circuit, final int row, final int rows) {
        final var components = circuit.components().stream().map(c -> c.y() > row
                ? new Component(c.id(), c.type(), c.x(), c.y() + rows, c.properties()) : c).toList();
        final var junctions = circuit.junctions().stream()
                .map(j -> j.y() > row ? new Junction(j.id(), j.x(), j.y() + rows) : j).toList();
        final var wires = circuit.wires().stream().map(w -> new Wire(w.from(), w.to(), w.points().stream()
                .map(p -> p.y() > row ? new Point(p.x(), p.y() + rows) : p).toList())).toList();
        return new Circuit(circuit.id(), circuit.name(), components, junctions, wires);
    }

    private String newId(final String prefix) {
        final var circuit = circuit();
        var number = 1;
        while (circuit.component(prefix + number).isPresent() || circuit.junction(prefix + number).isPresent()) {
            number++;
        }
        return prefix + number;
    }

    private static String owner(final Endpoint endpoint) {
        return switch (endpoint) {
            case final Endpoint.PinEnd pin -> pin.component();
            case final Endpoint.JunctionEnd junction -> junction.junction();
        };
    }

    private static boolean near(final int px, final int py, final double x, final double y) {
        return Math.hypot(px - x, py - y) <= CATCH_DISTANCE;
    }

    /// Returns the distance of a point from a horizontal or vertical segment.
    private static double distance(final Point a, final Point b, final double x, final double y) {
        final var cx = Math.clamp(x, Math.min(a.x(), b.x()), Math.max(a.x(), b.x()));
        final var cy = Math.clamp(y, Math.min(a.y(), b.y()), Math.max(a.y(), b.y()));
        return Math.hypot(x - cx, y - cy);
    }

    private static List<Point> simplify(final List<Point> path) {
        final var result = new ArrayList<Point>();
        for (final var point : path) {
            if (!result.isEmpty() && result.getLast().equals(point)) {
                continue;
            }
            if (result.size() >= 2) {
                final var a = result.get(result.size() - 2);
                final var b = result.getLast();
                if (a.x() == b.x() && b.x() == point.x() || a.y() == b.y() && b.y() == point.y()) {
                    result.removeLast();
                }
            }
            result.add(point);
        }
        return result;
    }
}
