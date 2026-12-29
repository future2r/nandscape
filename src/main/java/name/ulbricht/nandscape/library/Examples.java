package name.ulbricht.nandscape.library;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;

import name.ulbricht.nandscape.io.FormatException;
import name.ulbricht.nandscape.io.ProjectReader;
import name.ulbricht.nandscape.model.Circuit;
import name.ulbricht.nandscape.model.Project;

/// The example projects that come with the application, stored as resources `examples/<id>.nandscape`. They use the
/// circuits of the [BuiltInLibrary].
public final class Examples {

    /// The ids of the examples, in the order the menu shows them.
    public static final List<String> IDS = List.of("xor-from-nand", "adder-with-switches", "adder-subtractor",
            "hex-display", "hex-display-rom", "rom-matrix",
            "nor-latch", "shift-register", "counter-with-display",
            "traffic-light", "dice", "staircase-light", "combination-lock",
            "glitch-ripple", "glitch-synchronous", "glitch-register");

    private static final String FOLDER = "/name/ulbricht/nandscape/examples/";

    private Examples() {
    }

    /// Reads an example.
    ///
    /// @param id   the id of the example
    /// @param name the name for its main circuit; the files only hold the English name
    /// @return the project
    /// @throws IllegalArgumentException if there is no example with this id
    /// @throws UncheckedIOException     if the resource cannot be read; it is part of the application
    public static Project load(final String id, final String name) {
        if (!IDS.contains(id)) {
            throw new IllegalArgumentException("No example " + id);
        }
        final var file = FOLDER + id + ".nandscape";
        try (var input = Examples.class.getResourceAsStream(file)) {
            if (input == null) {
                throw new IOException("Missing example " + file);
            }
            final var project = new ProjectReader().read(input);
            return new Project(project.main(), project.circuits().stream()
                    .map(c -> c.id().equals(project.main())
                            ? new Circuit(c.id(), name, c.components(), c.junctions(), c.wires()) : c)
                    .toList());
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        } catch (final FormatException e) {
            throw new IllegalStateException("Broken example " + file, e);
        }
    }
}
