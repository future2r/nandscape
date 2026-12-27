package name.ulbricht.nandscape.edit;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import name.ulbricht.nandscape.model.Circuit;
import name.ulbricht.nandscape.model.Component;
import name.ulbricht.nandscape.model.Junction;
import name.ulbricht.nandscape.model.PrimitiveType;

/// Gives new components and junctions their ids, which are also their designators on the board: a prefix for the type
/// and the lowest free number.
final class Designators {

    /// The prefix of junctions.
    static final String JUNCTION = "j";
    /// The prefix of instances of sub-circuits.
    static final String INSTANCE = "x";

    private static final Map<PrimitiveType, String> PREFIXES = Map.ofEntries(
            Map.entry(PrimitiveType.NOT, "u"), Map.entry(PrimitiveType.AND, "u"), Map.entry(PrimitiveType.OR, "u"),
            Map.entry(PrimitiveType.NAND, "u"), Map.entry(PrimitiveType.NOR, "u"), Map.entry(PrimitiveType.XOR, "u"),
            Map.entry(PrimitiveType.SWITCH, "sw"), Map.entry(PrimitiveType.BUTTON, "sw"),
            Map.entry(PrimitiveType.CLOCK, "y"), Map.entry(PrimitiveType.CONSTANT, "k"),
            Map.entry(PrimitiveType.LED, "d"), Map.entry(PrimitiveType.SEVEN_SEGMENT, "ds"),
            Map.entry(PrimitiveType.INPUT_PIN, "p"), Map.entry(PrimitiveType.OUTPUT_PIN, "p"),
            Map.entry(PrimitiveType.NOTE, "t"), Map.entry(PrimitiveType.PROBE, "tp"),
            Map.entry(PrimitiveType.TRAFFIC_LIGHT, "tl"), Map.entry(PrimitiveType.POWER_ON_RESET, "por"),
            Map.entry(PrimitiveType.ROM, "rom"), Map.entry(PrimitiveType.DOT_MATRIX, "ds"));

    private final Set<String> taken;

    /// Starts with the ids that are taken already.
    ///
    /// @param taken the ids
    Designators(final Set<String> taken) {
        this.taken = new HashSet<>(taken);
    }

    /// Starts with the ids of a circuit.
    ///
    /// @param circuit the circuit
    /// @return the designators for its new parts
    static Designators of(final Circuit circuit) {
        final var designators = new Designators(Set.of());
        circuit.components().stream().map(Component::id).forEach(designators.taken::add);
        circuit.junctions().stream().map(Junction::id).forEach(designators.taken::add);
        return designators;
    }

    /// Returns the prefix for a type.
    ///
    /// @param type a primitive name or the id of a circuit
    /// @return the prefix; that of instances for anything but a primitive
    static String prefixFor(final String type) {
        return PrimitiveType.of(type).map(PREFIXES::get).orElse(INSTANCE);
    }

    /// Returns the prefix of an existing id.
    ///
    /// @param id the id
    /// @return the id without its number; the prefix of instances if nothing is left
    static String prefixOf(final String id) {
        var end = id.length();
        while (end > 0 && Character.isDigit(id.charAt(end - 1))) {
            end--;
        }
        return end == 0 ? INSTANCE : id.substring(0, end);
    }

    /// Takes the next free id.
    ///
    /// @param prefix the prefix
    /// @return the prefix with the lowest number that is not taken
    String next(final String prefix) {
        var number = 1;
        while (!this.taken.add(prefix + number)) {
            number++;
        }
        return prefix + number;
    }
}
