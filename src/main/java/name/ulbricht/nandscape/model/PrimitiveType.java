package name.ulbricht.nandscape.model;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/// The components that are implemented in Java and cannot be opened, with their pins.
///
/// Properties, all optional: `inputs` (gates, 2 to 4, default 2), `delay` (gates, 1 to 1000 ticks, default 1),
/// `initial` (switch, 0 or 1, default 0), `frequency` (clock, 0.1 to 1000 Hz, default 1), `value` (constant, 0 or
/// 1, default 0), `color` (LED and dot matrix), `name` (input and output pins), `text` (note), `address-bits`,
/// `data-bits` and `content` (ROM) and `size` (dot matrix).
public enum PrimitiveType {

    /// Negation; input `A`, output `Y`.
    NOT("not"),

    /// Conjunction; inputs `A` to `D`, output `Y`.
    AND("and"),

    /// Disjunction; inputs `A` to `D`, output `Y`.
    OR("or"),

    /// Negated conjunction; inputs `A` to `D`, output `Y`.
    NAND("nand"),

    /// Negated disjunction; inputs `A` to `D`, output `Y`.
    NOR("nor"),

    /// Parity; inputs `A` to `D`, output `Y`.
    XOR("xor"),

    /// A switch the user toggles; output `Y`.
    SWITCH("switch"),

    /// A button that is 1 while pressed; output `Y`.
    BUTTON("button"),

    /// A clock; output `Y`.
    CLOCK("clock"),

    /// A fixed value; output `Y`.
    CONSTANT("constant"),

    /// A light; input `A`.
    LED("led"),

    /// A 7-segment display; inputs `a` to `g` and `dp`.
    SEVEN_SEGMENT("seven-segment"),

    /// An input of the circuit; inside the circuit it drives `Y`, outside it is a pin of the instance.
    INPUT_PIN("input-pin"),

    /// An output of the circuit; inside the circuit it reads `A`, outside it is a pin of the instance.
    OUTPUT_PIN("output-pin"),

    /// A text on the board; no pins.
    NOTE("note"),

    /// A measuring point of the logic analyzer: reads `A` and shows its net as a row in the analyzer.
    PROBE("probe"),

    /// A traffic light: one housing with the lamps `R`, `Y` and `G`, or `R` and `G` with two lamps.
    TRAFFIC_LIGHT("traffic-light"),

    /// A power-on reset: drives `Y` with 1 for the first 100 ticks after power-up, then with 0.
    POWER_ON_RESET("power-on-reset"),

    /// A read-only memory: address inputs `A0` to `An`, data outputs `D0` to `Dm`.
    ROM("rom"),

    /// A dot matrix display of 5×7 or 8×8 dots: row inputs `R0` (top) to `R6` or `R7`, column inputs `C0` (right)
    /// to `C4` or `C7`.
    DOT_MATRIX("dot-matrix");

    /// The names of the gate inputs, in order.
    private static final List<String> GATE_INPUTS = List.of("A", "B", "C", "D");

    /// The inputs of the traffic light.
    private static final List<String> LAMPS = List.of("R", "Y", "G");
    private static final List<String> TWO_LAMPS = List.of("R", "G");
    private static final List<String> SEGMENTS = List.of("a", "b", "c", "d", "e", "f", "g", "dp");
    private static final int SMALL_COLUMNS = 5;
    private static final int SMALL_ROWS = 7;
    private static final int LARGE_SIZE = 8;

    private final String id;

    PrimitiveType(final String id) {
        this.id = id;
    }

    /// Looks up a primitive type.
    ///
    /// @param id the name used in files, for example `nand`
    /// @return the type, or empty if there is none of that name
    public static Optional<PrimitiveType> of(final String id) {
        return Arrays.stream(values()).filter(type -> type.id.equals(id)).findFirst();
    }

    /// Returns the name used in files.
    ///
    /// @return the name, for example `seven-segment`
    public String id() {
        return this.id;
    }

    /// Tells whether this is a logic gate.
    ///
    /// @return `true` for NOT, AND, OR, NAND, NOR and XOR
    public boolean isGate() {
        return this.ordinal() <= XOR.ordinal();
    }

    /// Tells whether this is a pin of a circuit.
    ///
    /// @return `true` for input and output pins
    public boolean isPin() {
        return this == INPUT_PIN || this == OUTPUT_PIN;
    }

    /// Returns the input pins of a component of this type.
    ///
    /// @param inputs the number of inputs of a gate, of lamps of a traffic light, of address bits of a ROM or of
    ///               columns of a dot matrix (5 or 8); ignored for other types
    /// @return the pin names, from top to bottom
    public List<String> inputs(final int inputs) {
        return switch (this) {
            case NOT, LED, OUTPUT_PIN, PROBE -> List.of("A");
            case AND, OR, NAND, NOR, XOR -> GATE_INPUTS.subList(0, Math.clamp(inputs, 2, GATE_INPUTS.size()));
            case SEVEN_SEGMENT -> SEGMENTS;
            case TRAFFIC_LIGHT -> inputs == 2 ? TWO_LAMPS : LAMPS;
            case ROM -> numbered("A", Math.clamp(inputs, 1, LARGE_SIZE));
            case DOT_MATRIX -> {
                final var large = inputs == LARGE_SIZE;
                final var pins = new ArrayList<>(numbered("R", large ? LARGE_SIZE : SMALL_ROWS));
                pins.addAll(numbered("C", large ? LARGE_SIZE : SMALL_COLUMNS));
                yield List.copyOf(pins);
            }
            case SWITCH, BUTTON, CLOCK, CONSTANT, INPUT_PIN, NOTE, POWER_ON_RESET -> List.of();
        };
    }

    /// Returns the output pins of a component of this type.
    ///
    /// @param outputs the number of data bits of a ROM; ignored for other types
    /// @return the pin names, from top to bottom
    public List<String> outputs(final int outputs) {
        return switch (this) {
            case NOT, AND, OR, NAND, NOR, XOR, SWITCH, BUTTON, CLOCK, CONSTANT, INPUT_PIN, POWER_ON_RESET ->
                List.of("Y");
            case LED, SEVEN_SEGMENT, OUTPUT_PIN, NOTE, PROBE, TRAFFIC_LIGHT, DOT_MATRIX -> List.of();
            case ROM -> numbered("D", Math.clamp(outputs, 1, LARGE_SIZE));
        };
    }

    private static List<String> numbered(final String prefix, final int count) {
        final var pins = new ArrayList<String>(count);
        for (var index = 0; index < count; index++) {
            pins.add(prefix + index);
        }
        return List.copyOf(pins);
    }
}
