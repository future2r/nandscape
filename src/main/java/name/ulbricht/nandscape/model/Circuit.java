package name.ulbricht.nandscape.model;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/// A circuit: components, junctions and the wires between them. Its components of the types `input-pin` and
/// `output-pin` are the connection points of its instances.
///
/// @param id         the id, unique in its project
/// @param name       the name shown to the user
/// @param components the components
/// @param junctions  the junctions
/// @param wires      the wires
public record Circuit(String id, String name, List<Component> components, List<Junction> junctions,
        List<Wire> wires) {

    /// Copies the lists.
    public Circuit {
        components = List.copyOf(components);
        junctions = List.copyOf(junctions);
        wires = List.copyOf(wires);
    }

    /// Returns a copy with other parts.
    ///
    /// @param newComponents the components
    /// @param newJunctions  the junctions
    /// @param newWires      the wires
    /// @return the copy, with the same id and name
    public Circuit withParts(final List<Component> newComponents, final List<Junction> newJunctions,
            final List<Wire> newWires) {
        return new Circuit(this.id, this.name, newComponents, newJunctions, newWires);
    }

    /// Looks up a component.
    ///
    /// @param componentId the id of the component
    /// @return the component, or empty if there is none with that id
    public Optional<Component> component(final String componentId) {
        return this.components.stream().filter(c -> c.id().equals(componentId)).findFirst();
    }

    /// Looks up a junction.
    ///
    /// @param junctionId the id of the junction
    /// @return the junction, or empty if there is none with that id
    public Optional<Junction> junction(final String junctionId) {
        return this.junctions.stream().filter(j -> j.id().equals(junctionId)).findFirst();
    }

    /// Returns the components of type `input-pin`, in the order of the pins of an instance: from top to bottom,
    /// then from left to right.
    ///
    /// @return the input pins
    public List<Component> inputPins() {
        return pins(PrimitiveType.INPUT_PIN);
    }

    /// Returns the components of type `output-pin`, in the order of the pins of an instance.
    ///
    /// @return the output pins
    public List<Component> outputPins() {
        return pins(PrimitiveType.OUTPUT_PIN);
    }

    /// Returns the name of a pin component as it appears on an instance.
    ///
    /// @param pin a component of type `input-pin` or `output-pin`
    /// @return its `name` property, or its id if it has none
    public static String pinName(final Component pin) {
        return pin.property("name").orElse(pin.id());
    }

    private List<Component> pins(final PrimitiveType type) {
        return this.components.stream().filter(c -> c.is(type))
                .sorted(Comparator.comparingInt(Component::y).thenComparingInt(Component::x)).toList();
    }
}
