package name.ulbricht.nandscape.model;

import java.util.List;
import java.util.Optional;

/// The content of a project file: one or more circuits, one of them the main circuit.
///
/// @param main     the id of the main circuit
/// @param circuits the circuits
public record Project(String main, List<Circuit> circuits) {

    /// Copies the circuits.
    public Project {
        circuits = List.copyOf(circuits);
    }

    /// Looks up a circuit.
    ///
    /// @param id the id of the circuit
    /// @return the circuit, or empty if the project has none with that id
    public Optional<Circuit> circuit(final String id) {
        return this.circuits.stream().filter(c -> c.id().equals(id)).findFirst();
    }

    /// Returns the main circuit.
    ///
    /// @return the circuit, or empty if the project has none with the id of the main circuit
    public Optional<Circuit> mainCircuit() {
        return circuit(this.main);
    }
}
