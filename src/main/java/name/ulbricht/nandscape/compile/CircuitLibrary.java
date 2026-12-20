package name.ulbricht.nandscape.compile;

import java.util.Optional;

import name.ulbricht.nandscape.model.Circuit;

/// The built-in circuits that components refer to with `lib:<id>`.
@FunctionalInterface
public interface CircuitLibrary {

    /// A library without circuits.
    CircuitLibrary EMPTY = id -> Optional.empty();

    /// Looks up a library circuit.
    ///
    /// @param id the id without the prefix `lib:`
    /// @return the circuit, or empty if the library has none with that id
    Optional<Circuit> find(String id);
}
