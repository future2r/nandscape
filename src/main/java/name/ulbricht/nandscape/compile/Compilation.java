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
/// @param probes     the probes of the logic analyzer, in the order of the hierarchy
/// @param matrices   the dot matrix displays, in the order of the hierarchy
public record Compilation(Netlist netlist, Map<String, Net> pins, List<OpenInput> openInputs, List<Probe> probes,
        List<Matrix> matrices) {

    /// Copies the collections.
    public Compilation {
        pins = Map.copyOf(pins);
        openInputs = List.copyOf(openInputs);
        probes = List.copyOf(probes);
        matrices = List.copyOf(matrices);
    }

    /// Returns the net of a pin or junction.
    ///
    /// @param path the hierarchical path of the pin, `component.pin`, or of the junction
    /// @return the net, or empty if there is no such pin
    public Optional<Net> net(final String path) {
        return Optional.ofNullable(this.pins.get(path));
    }

    /// A probe: a net shown as a row of the logic analyzer.
    ///
    /// @param path  the hierarchical path of the probe component, for example `x1/tp2`
    /// @param name  its name, by default its id
    /// @param group the group whose number it is a bit of, or empty
    /// @param bit   the bit in the number of its group, 0 for the lowest
    /// @param net   the net it is attached to
    public record Probe(String path, String name, String group, int bit, Net net) {

        /// Returns the path of the circuit instance the probe is in.
        ///
        /// @return the path without the probe, for example `x1`; empty in the main circuit
        public String instance() {
            final var slash = this.path.lastIndexOf('/');
            return slash < 0 ? "" : this.path.substring(0, slash);
        }
    }

    /// A dot matrix display: a dot lights while its row and its column are 1.
    ///
    /// @param path    the hierarchical path of the display, for example `x1/ds2`
    /// @param rows    the nets of the rows, from the top
    /// @param columns the nets of the columns, `C0` (the right one) first
    public record Matrix(String path, List<Net> rows, List<Net> columns) {

        /// Copies the nets.
        public Matrix {
            rows = List.copyOf(rows);
            columns = List.copyOf(columns);
        }
    }

    /// An input pin that no output drives.
    ///
    /// @param component the hierarchical path of the component
    /// @param pin       the name of the pin
    public record OpenInput(String component, String pin) {
    }
}
