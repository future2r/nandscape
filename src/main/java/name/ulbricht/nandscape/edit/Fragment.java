package name.ulbricht.nandscape.edit;

import java.util.List;

import name.ulbricht.nandscape.model.Circuit;
import name.ulbricht.nandscape.model.Component;
import name.ulbricht.nandscape.model.Junction;
import name.ulbricht.nandscape.model.Wire;

/// A part of a circuit, as it is copied to the clipboard: components and junctions with the wires between them.
///
/// @param components the components
/// @param junctions  the junctions
/// @param wires      the wires; both of their ends are among the components and junctions
public record Fragment(List<Component> components, List<Junction> junctions, List<Wire> wires) {

    /// The id of the circuit that carries a fragment in the file format.
    public static final String CIRCUIT_ID = "clipboard";

    /// Copies the lists.
    public Fragment {
        components = List.copyOf(components);
        junctions = List.copyOf(junctions);
        wires = List.copyOf(wires);
    }

    /// Tells whether the fragment holds nothing.
    ///
    /// @return `true` without components and junctions
    public boolean isEmpty() {
        return this.components.isEmpty() && this.junctions.isEmpty();
    }

    /// Returns the fragment as a circuit, to write it in the file format.
    ///
    /// @return a circuit with the id [#CIRCUIT_ID]
    public Circuit toCircuit() {
        return new Circuit(CIRCUIT_ID, CIRCUIT_ID, this.components, this.junctions, this.wires);
    }

    /// Takes the content of a circuit as a fragment.
    ///
    /// @param circuit the circuit
    /// @return its components, junctions and wires
    public static Fragment of(final Circuit circuit) {
        return new Fragment(circuit.components(), circuit.junctions(), circuit.wires());
    }
}
