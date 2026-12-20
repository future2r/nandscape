package name.ulbricht.nandscape.library;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.UnaryOperator;

import name.ulbricht.nandscape.compile.CircuitLibrary;
import name.ulbricht.nandscape.io.FormatException;
import name.ulbricht.nandscape.io.ProjectReader;
import name.ulbricht.nandscape.model.Circuit;
import name.ulbricht.nandscape.model.Component;

/// The circuits that come with the application. Each one is stored as a resource `library/<id>.nandscape` whose main
/// circuit is the library circuit. Inside the program a library circuit has the id `lib:<id>`, the same as the type
/// of its instances, so it can be looked up like a circuit of the project.
public final class BuiltInLibrary implements CircuitLibrary {

    /// The ids of the library circuits, in the order the palette shows them.
    public static final List<String> IDS = List.of("half-adder", "full-adder", "adder-4bit", "mux-2",
            "decoder-2to4", "decoder-3to8", "rs-latch-nor", "rs-latch-nand", "d-latch", "d-flipflop", "t-flipflop",
            "counter-4bit", "decade-counter", "bcd-to-7seg", "counter-3bit-sync", "register-5",
            "traffic-light-decoder");

    private final Map<String, Circuit> circuits;

    private BuiltInLibrary(final Map<String, Circuit> circuits) {
        this.circuits = circuits;
    }

    /// Reads the library circuits.
    ///
    /// @param names gives the name to show for an id (without `lib:`); the files only hold the English name
    /// @return the library
    /// @throws UncheckedIOException if a resource cannot be read; it is part of the application
    public static BuiltInLibrary load(final UnaryOperator<String> names) {
        final var circuits = new LinkedHashMap<String, Circuit>();
        for (final var id : IDS) {
            final var circuit = read(id);
            circuits.put(id, new Circuit(Component.LIBRARY_PREFIX + id, names.apply(id), circuit.components(),
                    circuit.junctions(), circuit.wires()));
        }
        return new BuiltInLibrary(Map.copyOf(circuits));
    }

    @Override
    public Optional<Circuit> find(final String id) {
        return Optional.ofNullable(this.circuits.get(id));
    }

    /// Returns the library circuits.
    ///
    /// @return the circuits in the order of [#IDS]
    public List<Circuit> circuits() {
        return IDS.stream().map(this.circuits::get).toList();
    }

    private static Circuit read(final String id) {
        final var name = id + ".nandscape";
        try (var input = BuiltInLibrary.class.getResourceAsStream(name)) {
            if (input == null) {
                throw new IOException("Missing library circuit " + name);
            }
            return new ProjectReader().read(input).mainCircuit().orElseThrow();
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        } catch (final FormatException e) {
            throw new IllegalStateException("Broken library circuit " + name, e);
        }
    }
}
