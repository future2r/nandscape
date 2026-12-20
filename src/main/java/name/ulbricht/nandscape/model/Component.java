package name.ulbricht.nandscape.model;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/// A component placed in a circuit: a primitive or an instance of another circuit.
///
/// @param id         the id, unique among the components and junctions of its circuit
/// @param type       a primitive name ([PrimitiveType#id()]), `lib:<id>` for a library circuit or the id of a
///                   circuit in the same project
/// @param x          the column of the upper left corner, in grid units
/// @param y          the row of the upper left corner, in grid units
/// @param properties the properties that differ from their defaults, in the order they were given
public record Component(String id, String type, int x, int y, Map<String, String> properties) {

    /// The prefix of the types that refer to a built-in library circuit.
    public static final String LIBRARY_PREFIX = "lib:";

    /// Copies the properties.
    public Component {
        properties = Collections.unmodifiableMap(new LinkedHashMap<>(properties));
    }

    /// Creates a component without properties.
    ///
    /// @param id   the id
    /// @param type the type
    /// @param x    the column
    /// @param y    the row
    /// @return the component
    public static Component of(final String id, final String type, final int x, final int y) {
        return new Component(id, type, x, y, Map.of());
    }

    /// Returns a copy with one more property.
    ///
    /// @param name  the name of the property
    /// @param value its value
    /// @return the copy
    public Component with(final String name, final String value) {
        final var copy = new LinkedHashMap<>(this.properties);
        copy.put(name, value);
        return new Component(this.id, this.type, this.x, this.y, copy);
    }

    /// Returns a copy without a property.
    ///
    /// @param name the name of the property
    /// @return the copy
    public Component without(final String name) {
        final var copy = new LinkedHashMap<>(this.properties);
        copy.remove(name);
        return new Component(this.id, this.type, this.x, this.y, copy);
    }

    /// Returns a property.
    ///
    /// @param name the name of the property
    /// @return the value, or empty if it is not set
    public Optional<String> property(final String name) {
        return Optional.ofNullable(this.properties.get(name));
    }

    /// Returns the primitive type of the component.
    ///
    /// @return the type, or empty if the component is a circuit instance or of an unknown type
    public Optional<PrimitiveType> primitive() {
        return PrimitiveType.of(this.type);
    }
}
