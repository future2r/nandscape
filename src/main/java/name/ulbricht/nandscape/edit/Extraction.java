package name.ulbricht.nandscape.edit;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import name.ulbricht.nandscape.model.Circuit;
import name.ulbricht.nandscape.model.Component;
import name.ulbricht.nandscape.model.Endpoint;
import name.ulbricht.nandscape.model.Point;
import name.ulbricht.nandscape.model.PrimitiveType;
import name.ulbricht.nandscape.model.Wire;

/// Splits a circuit for [Editor#extract]: some parts move into a new circuit, and an instance of it takes their
/// place. Every net that crosses the border between them becomes a pin, an output pin if its driver is inside.
final class Extraction {

    /// Where the moved parts begin in the new circuit, leaving room for the input pins on the left.
    private static final int LEFT = 10;
    private static final int TOP = 2;
    private static final int INPUT_PIN_COLUMN = 1;
    /// The rows between two pins of the new circuit.
    private static final int PIN_PITCH = 4;
    /// The columns between the moved parts and the output pins.
    private static final int OUTPUT_PIN_GAP = 4;

    private final Editor editor;
    private final Circuit circuit;
    private final List<Component> moved;
    /// The ids of the components and junctions that move.
    private final Set<String> inside = new HashSet<>();
    private final Nets nets = new Nets();
    /// The wires with one end inside.
    private final List<Wire> crossing;
    /// The pins of the new circuit by the net that crosses the border there: first the inputs, then the outputs.
    private final Map<String, Component> pins = new LinkedHashMap<>();

    private Extraction(final Editor editor, final List<Component> moved, final Set<String> ids) {
        this.editor = editor;
        this.circuit = editor.circuit();
        this.moved = moved;
        moved.forEach(component -> this.inside.add(component.id()));
        this.circuit.junctions().stream().filter(j -> ids.contains(j.id())).forEach(j -> this.inside.add(j.id()));
        this.circuit.wires().forEach(this.nets::join);
        this.crossing = this.circuit.wires().stream()
                .filter(wire -> isInside(wire.from()) != isInside(wire.to())).toList();
        createPins();
    }

    /// Prepares to move parts of the edited circuit.
    ///
    /// @param editor the editor of the circuit
    /// @param ids    the ids of the components and junctions to move; pins of the circuit stay where they are
    /// @return the extraction, or empty if there is no component to move
    static Optional<Extraction> of(final Editor editor, final Set<String> ids) {
        final var moved = editor.circuit().components().stream()
                .filter(component -> ids.contains(component.id()) && !component.isPin()).toList();
        return moved.isEmpty() ? Optional.empty() : Optional.of(new Extraction(editor, moved, ids));
    }

    /// Returns the new circuit: the moved parts and the pins, wired to the ends that were inside.
    ///
    /// @param id   its id
    /// @param name its name
    /// @return the circuit
    Circuit innerCircuit(final String id, final String name) {
        final var dx = LEFT - left();
        final var dy = TOP - top();
        final var components = new ArrayList<>(this.moved.stream().map(c -> c.movedBy(dx, dy)).toList());
        components.addAll(this.pins.values());
        final var junctions = this.circuit.junctions().stream().filter(j -> this.inside.contains(j.id()))
                .map(j -> j.movedBy(dx, dy)).toList();
        final var wires = new ArrayList<>(this.circuit.wires().stream()
                .filter(wire -> isInside(wire.from()) && isInside(wire.to()))
                .map(wire -> wire.withCornersMovedBy(dx, dy)).toList());
        for (final var wire : this.crossing) {
            final var pin = pinFor(wire);
            final var innerEnd = isInside(wire.from()) ? wire.from() : wire.to();
            addUnlessPresent(wires, pin.is(PrimitiveType.OUTPUT_PIN)
                    ? new Wire(innerEnd, new Endpoint.PinEnd(pin.id(), "A"), List.of())
                    : new Wire(new Endpoint.PinEnd(pin.id(), "Y"), innerEnd, List.of()));
        }
        return new Circuit(id, name, components, junctions, wires);
    }

    /// Returns the instance that takes the place of the moved parts.
    ///
    /// @param id   its id
    /// @param type the id of the new circuit
    /// @return the instance
    Component instance(final String id, final String type) {
        return Component.of(id, type, left(), top());
    }

    /// Returns the edited circuit without the moved parts and without wires.
    ///
    /// @return the parts that stay
    Circuit remainder() {
        return this.circuit.withParts(
                this.circuit.components().stream().filter(c -> !this.inside.contains(c.id())).toList(),
                this.circuit.junctions().stream().filter(j -> !this.inside.contains(j.id())).toList(), List.of());
    }

    /// Returns the edited circuit with the instance, wired to the ends that stay outside.
    ///
    /// @param instance the instance
    /// @return the circuit
    Circuit outerCircuit(final Component instance) {
        final var remainder = remainder();
        final var components = new ArrayList<>(remainder.components());
        components.add(instance);
        final var wires = new ArrayList<>(this.circuit.wires().stream()
                .filter(wire -> !isInside(wire.from()) && !isInside(wire.to())).toList());
        for (final var wire : this.crossing) {
            final var pin = new Endpoint.PinEnd(instance.id(), Circuit.pinName(pinFor(wire)));
            addUnlessPresent(wires, isInside(wire.from()) ? new Wire(pin, wire.to(), List.of())
                    : new Wire(wire.from(), pin, List.of()));
        }
        return remainder.withParts(components, remainder.junctions(), wires);
    }

    /// Creates a pin for every net that crosses the border, in the order of the outer ends from top to bottom.
    private void createPins() {
        final var drivenInside = new HashMap<String, Boolean>();
        for (final var wire : this.circuit.wires()) {
            for (final var end : List.of(wire.from(), wire.to())) {
                if (isOutput(end)) {
                    drivenInside.put(this.nets.of(end), isInside(end));
                }
            }
        }
        final var crossingNets = this.crossing.stream().sorted(Comparator.comparingInt(this::outerRow))
                .map(wire -> this.nets.of(wire.from())).distinct().toList();
        final var inputs = crossingNets.stream().filter(net -> !drivenInside.getOrDefault(net, false)).toList();
        final var outputs = crossingNets.stream().filter(net -> drivenInside.getOrDefault(net, false)).toList();

        final var right = this.moved.stream().mapToInt(c -> c.x() + this.editor.footprint(c).width()).max()
                .orElseThrow();
        final var designators = new Designators(this.inside);
        createPins(inputs, PrimitiveType.INPUT_PIN, "I", INPUT_PIN_COLUMN, designators);
        createPins(outputs, PrimitiveType.OUTPUT_PIN, "O", LEFT + right - left() + OUTPUT_PIN_GAP, designators);
    }

    private void createPins(final List<String> pinNets, final PrimitiveType type, final String namePrefix,
            final int column, final Designators designators) {
        for (var index = 0; index < pinNets.size(); index++) {
            final var id = designators.next(Designators.prefixFor(type.id()));
            this.pins.put(pinNets.get(index), Component.of(id, type.id(), column, TOP + PIN_PITCH * index)
                    .with(Property.NAME.key(), namePrefix + (index + 1)));
        }
    }

    private Component pinFor(final Wire wire) {
        return this.pins.get(this.nets.of(wire.from()));
    }

    private boolean isInside(final Endpoint end) {
        return this.inside.contains(end.owner());
    }

    private boolean isOutput(final Endpoint end) {
        return end instanceof final Endpoint.PinEnd pin && this.circuit.component(pin.component())
                .flatMap(component -> this.editor.footprint(component).pad(pin.pin()))
                .filter(Footprint.Pad::output).isPresent();
    }

    private int outerRow(final Wire wire) {
        final var outerEnd = isInside(wire.from()) ? wire.to() : wire.from();
        return this.editor.position(outerEnd).map(Point::y).orElse(0);
    }

    private int left() {
        return this.moved.stream().mapToInt(Component::x).min().orElseThrow();
    }

    private int top() {
        return this.moved.stream().mapToInt(Component::y).min().orElseThrow();
    }

    /// Adds a wire, unless two wires across the border have become the same one.
    private static void addUnlessPresent(final List<Wire> wires, final Wire wire) {
        if (!wires.contains(wire)) {
            wires.add(wire);
        }
    }

    /// The nets of a circuit as a union-find: endpoints joined by wires have the same representative.
    private static final class Nets {

        private final Map<String, String> parents = new HashMap<>();

        void join(final Wire wire) {
            final var from = of(wire.from());
            final var to = of(wire.to());
            if (!from.equals(to)) {
                this.parents.put(from, to);
            }
        }

        /// Returns the representative of the net at an endpoint.
        String of(final Endpoint end) {
            var current = end.text();
            while (this.parents.containsKey(current)) {
                current = this.parents.get(current);
            }
            return current;
        }
    }
}
