package name.ulbricht.nandscape.edit;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import name.ulbricht.nandscape.model.Circuit;
import name.ulbricht.nandscape.model.Component;
import name.ulbricht.nandscape.model.Endpoint;
import name.ulbricht.nandscape.model.Wire;

/// The pins of a circuit that a change renamed or removed, so that the wires at its instances can follow.
///
/// @param circuitId the id of the changed circuit
/// @param newNames  the new name by old name, or empty if the pin is gone
record PinChanges(String circuitId, Map<String, Optional<String>> newNames) {

    /// Compares two versions of a circuit.
    ///
    /// @param before the circuit before the change
    /// @param after  the circuit after the change
    /// @return the pins that differ
    static PinChanges between(final Circuit before, final Circuit after) {
        final var newNames = new HashMap<String, Optional<String>>();
        Stream.concat(before.inputPins().stream(), before.outputPins().stream()).forEach(pin -> {
            final var oldName = Circuit.pinName(pin);
            final var newName = after.component(pin.id()).filter(c -> c.type().equals(pin.type()))
                    .map(Circuit::pinName);
            if (!newName.equals(Optional.of(oldName))) {
                newNames.put(oldName, newName);
            }
        });
        return new PinChanges(after.id(), newNames);
    }

    /// Moves the wires at the instances of the changed circuit to the new names of its pins; wires at pins that are
    /// gone go.
    ///
    /// @param user a circuit that may have such instances
    /// @return the circuit with the wires that remain
    Circuit applyTo(final Circuit user) {
        final var instances = user.components().stream().filter(c -> c.type().equals(this.circuitId))
                .map(Component::id).collect(Collectors.toSet());
        if (this.newNames.isEmpty() || instances.isEmpty()) {
            return user;
        }
        final List<Wire> wires = user.wires().stream().map(wire -> {
            final var from = follow(wire.from(), instances);
            final var to = follow(wire.to(), instances);
            return from.isPresent() && to.isPresent() ? new Wire(from.get(), to.get(), wire.points()) : null;
        }).filter(Objects::nonNull).toList();
        return user.withParts(user.components(), user.junctions(), wires);
    }

    private Optional<Endpoint> follow(final Endpoint endpoint, final Set<String> instances) {
        if (endpoint instanceof final Endpoint.PinEnd pin && instances.contains(pin.component())
                && this.newNames.containsKey(pin.pin())) {
            return this.newNames.get(pin.pin()).map(name -> new Endpoint.PinEnd(pin.component(), name));
        }
        return Optional.of(endpoint);
    }
}
