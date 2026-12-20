package name.ulbricht.nandscape.view;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/// Where the board looks: a circuit, reached from the main circuit through a path of instances, or a circuit
/// opened without an instance, which shows no signal values.
///
/// @param circuitId the id of the shown circuit
/// @param path      the ids of the instances from the main circuit down to the shown circuit, empty for the main
///                  circuit; empty if the circuit is opened without an instance
public record Location(String circuitId, Optional<List<String>> path) {

    /// Checks and copies the path.
    public Location {
        path = path.map(List::copyOf);
    }

    /// Creates the location of the main circuit.
    ///
    /// @param mainId the id of the main circuit
    /// @return the location
    public static Location main(final String mainId) {
        return new Location(mainId, Optional.of(List.of()));
    }

    /// Creates the location of a circuit without an instance.
    ///
    /// @param circuitId the id of the circuit
    /// @return the location
    public static Location withoutInstance(final String circuitId) {
        return new Location(circuitId, Optional.empty());
    }

    /// Returns the location of an instance inside this one.
    ///
    /// @param instanceId the id of the instance in the shown circuit
    /// @param circuitId  the id of the instance's circuit
    /// @return the location; without an instance if this location has none
    public Location child(final String instanceId, final String circuitId) {
        return new Location(circuitId, this.path.map(p -> {
            final var list = new ArrayList<>(p);
            list.add(instanceId);
            return list;
        }));
    }

    /// Returns the start of the hierarchical paths in the shown circuit, as the compiler names them.
    ///
    /// @return the ids of the instances, each followed by `/`; empty for the main circuit and without an instance
    public String prefix() {
        return this.path.map(p -> p.isEmpty() ? "" : String.join("/", p) + "/").orElse("");
    }

    /// Tells whether the shown circuit has signal values.
    ///
    /// @return `true` if the location has an instance path
    public boolean hasValues() {
        return this.path.isPresent();
    }
}
