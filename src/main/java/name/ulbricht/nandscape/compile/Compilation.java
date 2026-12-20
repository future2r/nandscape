package name.ulbricht.nandscape.compile;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import name.ulbricht.nandscape.sim.Net;
import name.ulbricht.nandscape.sim.Netlist;

/// The result of compiling a project.
///
/// @param netlist    the flat circuit
/// @param pins       the net of every pin and junction, keyed by its hierarchical path, for example `u1/ff2/g3.A`
///                   for a pin or `u1/j4` for a junction; the pins of circuit instances are included
/// @param openInputs the inputs that no output drives; they read unknown
public record Compilation(Netlist netlist, Map<String, Net> pins, List<OpenInput> openInputs) {

    /// Copies the collections.
    public Compilation {
        pins = Map.copyOf(pins);
        openInputs = List.copyOf(openInputs);
    }

    /// Returns the net of a pin or junction.
    ///
    /// @param path the hierarchical path of the pin, `component.pin`, or of the junction
    /// @return the net, or empty if there is no such pin
    public Optional<Net> net(final String path) {
        return Optional.ofNullable(this.pins.get(path));
    }

    /// An input pin that no output drives.
    ///
    /// @param component the hierarchical path of the component
    /// @param pin       the name of the pin
    public record OpenInput(String component, String pin) {
    }
}
