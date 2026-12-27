package name.ulbricht.nandscape.edit;

import java.util.ArrayList;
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
            if (WireRoute.distance(route(wire), x, y) <= CATCH_DISTANCE) {
                return Optional.of(wire);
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
                            .map(pad -> component.position().movedBy(pad.x(), pad.y())));
            case final Endpoint.JunctionEnd junction -> circuit.junction(junction.junction())
                    .map(Junction::position);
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
        return WireRoute.between(from.get(), WireRoute.End.of(wire.from()), wire.points(), to.get(),
                WireRoute.End.of(wire.to()));
    }

    // ---- changes ----

    /// Places a new component.
    ///
    /// @param type the type: a primitive name or the id of a circuit
    /// @param x    the column of its upper left corner
    /// @param y    the row of its upper left corner
    /// @return the id of the new component, or empty if the place is occupied
    public Optional<String> place(final String type, final int x, final int y) {
        final var circuit = circuit();
        final var id = Designators.of(circuit).next(Designators.prefixFor(type));
        final var component = Component.of(id, type, x, y);
        if (overlapsAny(component, Set.of())) {
            return Optional.empty();
        }
        final var components = new ArrayList<>(circuit.components());
        components.add(component);
        replace(circuit.withParts(components, circuit.junctions(), circuit.wires()));
        return Optional.of(id);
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
        final var components = circuit.components().stream()
                .map(c -> ids.contains(c.id()) ? c.movedBy(dx, dy) : c).toList();
        if (components.stream().filter(c -> ids.contains(c.id())).anyMatch(c -> overlapsAny(c, ids))) {
            return Outcome.OCCUPIED;
        }
        final var junctions = circuit.junctions().stream()
                .map(j -> ids.contains(j.id()) ? j.movedBy(dx, dy) : j).toList();
        final var wires = circuit.wires().stream()
                .map(w -> isBetween(w, ids) ? w.withCornersMovedBy(dx, dy) : w).toList();
        replace(circuit.withParts(components, junctions, wires));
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
                && !ids.contains(wire.from().owner()) && !ids.contains(wire.to().owner())).toList();
        final var reached = new HashSet<String>();
        for (final var wire : keptWires) {
            reached.add(wire.from().owner());
            reached.add(wire.to().owner());
        }
        replace(circuit.withParts(
                circuit.components().stream().filter(c -> !ids.contains(c.id())).toList(),
                circuit.junctions().stream().filter(j -> !ids.contains(j.id()) && reached.contains(j.id())).toList(),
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
        return replaceIfOneDriver(circuit.withParts(circuit.components(), circuit.junctions(), wires));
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
        final var segment = WireRoute.nearestSegment(route, x, y);
        final var at = nearestGridPoint(route.get(segment - 1), route.get(segment), x, y);
        if (at.equals(route.getFirst())) {
            return connect(from, corners, wire.from());
        }
        if (at.equals(route.getLast())) {
            return connect(from, corners, wire.to());
        }
        if (from.equals(wire.from()) || from.equals(wire.to())) {
            return Outcome.SAME_END;
        }
        final var circuit = circuit();
        final var junction = new Junction(Designators.of(circuit).next(Designators.JUNCTION), at.x(), at.y());
        final var junctions = new ArrayList<>(circuit.junctions());
        junctions.add(junction);
        final var end = new Endpoint.JunctionEnd(junction.id());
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
        return replaceIfOneDriver(circuit.withParts(circuit.components(), junctions, wires));
    }

    /// Returns the grid point on a horizontal or vertical segment that is nearest to a point.
    private static Point nearestGridPoint(final Point a, final Point b, final double x, final double y) {
        return new Point(Math.clamp(Math.round(x), Math.min(a.x(), b.x()), Math.max(a.x(), b.x())),
                Math.clamp(Math.round(y), Math.min(a.y(), b.y()), Math.max(a.y(), b.y())));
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
        final var component = circuit.component(componentId).orElse(null);
        final var property = Property.of(key).orElse(null);
        if (component == null || property == null
                || component.primitive().filter(property::appliesTo).isEmpty()) {
            return Outcome.INVALID;
        }
        final var value = property.normalize(text);
        if (value.isEmpty()) {
            return Outcome.INVALID;
        }
        final var changed = fitContent(value.get().equals(property.defaultValue())
                ? component.without(key) : component.with(key, value.get()));
        if (property == Property.NAME && isNameTaken(changed)) {
            return Outcome.INVALID;
        }
        final var withRoom = makeRoom(component, changed);
        if (withRoom.isEmpty()) {
            return Outcome.OCCUPIED;
        }
        final var base = withRoom.get();
        final var footprint = footprint(changed);
        final var wires = base.wires().stream().filter(wire -> keeps(wire.from(), changed, footprint)
                && keeps(wire.to(), changed, footprint)).toList();
        replace(base.withParts(withReplaced(base.components(), changed), base.junctions(), wires));
        return Outcome.DONE;
    }

    /// Tells whether another pin has the name of a pin, or another probe that of a probe: the pins of a circuit are
    /// told apart by their names, and so are its probes in the analyzer.
    private boolean isNameTaken(final Component named) {
        final var name = Circuit.pinName(named);
        return circuit().components().stream().filter(c -> !c.id().equals(named.id()))
                .filter(named.isPin() ? Component::isPin : c -> c.is(PrimitiveType.PROBE))
                .anyMatch(c -> Circuit.pinName(c).equals(name));
    }

    /// Makes room for a component that grows: everything below it moves down by as many rows, but only if the
    /// component would overlap another one otherwise.
    ///
    /// @return the circuit with the room, still with the unchanged component; empty if there is no room
    private Optional<Circuit> makeRoom(final Component component, final Component changed) {
        final var circuit = circuit();
        if (!overlapsAny(changed, Set.of())) {
            return Optional.of(circuit);
        }
        final var height = footprint(component).height();
        final var growth = footprint(changed).height() - height;
        if (growth <= 0) {
            return Optional.empty();
        }
        final var shifted = shiftedBelow(circuit, component.y() + height, growth);
        return overlapsAny(shifted.components(), changed, Set.of()) ? Optional.empty() : Optional.of(shifted);
    }

    private static List<Component> withReplaced(final List<Component> components, final Component changed) {
        return components.stream().map(c -> c.id().equals(changed.id()) ? changed : c).toList();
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
                circuit.wires().stream().filter(w -> isBetween(w, ids)).toList());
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
        final var newIds = new HashMap<String, String>();
        final var designators = Designators.of(circuit);
        final var components = new ArrayList<>(circuit.components());
        for (final var component : fragment.components()) {
            final var id = designators.next(Designators.prefixOf(component.id()));
            newIds.put(component.id(), id);
            final var pasted = component.withId(id).movedBy(dx, dy);
            if (overlapsAny(pasted, Set.of())) {
                return Optional.empty();
            }
            components.add(pasted);
        }
        final var junctions = new ArrayList<>(circuit.junctions());
        for (final var junction : fragment.junctions()) {
            final var id = designators.next(Designators.prefixOf(junction.id()));
            newIds.put(junction.id(), id);
            junctions.add(new Junction(id, junction.x() + dx, junction.y() + dy));
        }
        final var wires = new ArrayList<>(circuit.wires());
        for (final var wire : fragment.wires()) {
            // a circuit of the target project may have other pins than the one the fragment was copied from
            if (isBetween(wire, newIds.keySet()) && hasPad(fragment, wire.from()) && hasPad(fragment, wire.to())) {
                wires.add(new Wire(rename(wire.from(), newIds), rename(wire.to(), newIds), wire.points())
                        .withCornersMovedBy(dx, dy));
            }
        }
        replace(circuit.withParts(components, junctions, wires));
        return Optional.of(Set.copyOf(newIds.values()));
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
        this.project = this.project.with(new Circuit(id, name.strip(), List.of(), List.of(), List.of()));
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
        final var instance = circuit.component(componentId).filter(c -> isLibraryId(c.type()));
        final var definition = instance.flatMap(this::definition);
        if (definition.isEmpty()) {
            return Optional.empty();
        }
        final var original = definition.get();
        final var id = newCircuitId(original.name());
        this.project = this.project.with(new Circuit(id, original.name(), original.components(),
                original.junctions(), original.wires()));
        replace(circuit.withParts(withReplaced(circuit.components(), instance.get().withType(id)),
                circuit.junctions(), circuit.wires()));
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
        final var extraction = Extraction.of(this, ids).orElse(null);
        if (extraction == null) {
            return Optional.empty();
        }
        final var newCircuitId = newCircuitId(name);
        final var instance = extraction.instance(Designators.of(circuit()).next(Designators.INSTANCE), newCircuitId);
        final var before = this.project;
        this.project = this.project.with(extraction.innerCircuit(newCircuitId, name.strip()));
        replace(extraction.remainder());
        if (overlapsAny(instance, Set.of())) {
            this.project = before;
            return Optional.empty();
        }
        replace(extraction.outerCircuit(instance));
        return Optional.of(instance.id());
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
        final var pinChanges = PinChanges.between(this.project.circuit(circuit.id()).orElse(circuit), circuit);
        this.project = new Project(this.project.main(), this.project.circuits().stream()
                .map(c -> c.id().equals(circuit.id()) ? circuit : pinChanges.applyTo(c)).toList());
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
        final var components = circuit.components().stream().map(c -> c.y() > row ? c.movedBy(0, rows) : c).toList();
        final var junctions = circuit.junctions().stream().map(j -> j.y() > row ? j.movedBy(0, rows) : j).toList();
        final var wires = circuit.wires().stream().map(w -> new Wire(w.from(), w.to(),
                w.points().stream().map(p -> p.y() > row ? p.movedBy(0, rows) : p).toList())).toList();
        return circuit.withParts(components, junctions, wires);
    }

    /// Tells whether both ends of a wire are at some of the given components and junctions.
    private static boolean isBetween(final Wire wire, final Set<String> ids) {
        return ids.contains(wire.from().owner()) && ids.contains(wire.to().owner());
    }

    private static boolean near(final int px, final int py, final double x, final double y) {
        return Math.hypot(px - x, py - y) <= CATCH_DISTANCE;
    }
}
