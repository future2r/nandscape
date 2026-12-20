package name.ulbricht.nandscape.edit;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import name.ulbricht.nandscape.model.Circuit;
import name.ulbricht.nandscape.model.Component;
import name.ulbricht.nandscape.model.PrimitiveType;

/// The area a component covers on the board and where its pads are, in grid units relative to its upper left
/// corner. The leads stick out of the body by one grid unit, and the pads sit at their ends: on the left edge
/// (`x = 0`) for inputs and on the right edge (`x = width`) for outputs.
///
/// @param width  the width, including the leads
/// @param height the height
/// @param pads   the pads, inputs first, each in the order from top to bottom
public record Footprint(int width, int height, List<Pad> pads) {

    /// The width of a gate: lead, body of four units, lead.
    private static final int GATE_WIDTH = 6;
    /// The width of a sub-circuit chip: lead, body of six units, lead.
    private static final int CHIP_WIDTH = 8;
    /// The distance between two pads on the same side.
    private static final int PITCH = 2;
    private static final int MAX_BITS = 8;
    private static final int DEFAULT_BITS = 4;
    private static final int LARGE_MATRIX = 8;
    private static final int SMALL_MATRIX_COLUMNS = 5;
    private static final int SMALL_MATRIX_ROWS = 7;
    /// The width of a dot matrix of 5×7 and of 8×8 dots, including the leads.
    private static final int SMALL_MATRIX_WIDTH = 10;
    private static final int LARGE_MATRIX_WIDTH = 17;

    /// Copies the pads.
    public Footprint {
        pads = List.copyOf(pads);
    }

    /// A pad: the point where a wire attaches to a pin.
    ///
    /// @param pin    the name of the pin
    /// @param x      the column relative to the component
    /// @param y      the row relative to the component
    /// @param output whether the pin is an output
    public record Pad(String pin, int x, int y, boolean output) {
    }

    /// Looks up the pad of a pin.
    ///
    /// @param pin the name of the pin
    /// @return the pad, or empty if the component has no such pin
    public Optional<Pad> pad(final String pin) {
        return this.pads.stream().filter(pad -> pad.pin().equals(pin)).findFirst();
    }

    /// Computes the footprint of a component.
    ///
    /// @param component  the component
    /// @param definition the circuit if the component is an instance of one; empty for primitives and for
    ///                   instances of unknown circuits
    /// @return the footprint
    public static Footprint of(final Component component, final Optional<Circuit> definition) {
        final var primitive = component.primitive();
        if (primitive.isPresent()) {
            return primitive(component, primitive.get());
        }
        if (definition.isEmpty()) {
            return new Footprint(CHIP_WIDTH, 2 * PITCH, List.of());
        }
        final var inputs = definition.get().inputPins().stream().map(Circuit::pinName).toList();
        final var outputs = definition.get().outputPins().stream().map(Circuit::pinName).toList();
        final var rows = Math.max(1, Math.max(inputs.size(), outputs.size()));
        return new Footprint(CHIP_WIDTH, PITCH * rows, pads(inputs, outputs, CHIP_WIDTH));
    }

    /// Returns the number of lamps a traffic light has.
    ///
    /// @param component the traffic light
    /// @return 2 or 3, from its property
    public static int lamps(final Component component) {
        return component.property("lamps").orElse("3").strip().equals("2") ? 2 : 3;
    }

    /// Returns the number of address bits of a ROM.
    ///
    /// @param component the ROM
    /// @return the number from its property, limited to 1 to 8; 4 if it is missing or invalid
    public static int addressBits(final Component component) {
        return bits(component, "address-bits");
    }

    /// Returns the number of data bits of a ROM.
    ///
    /// @param component the ROM
    /// @return the number from its property, limited to 1 to 8; 4 if it is missing or invalid
    public static int dataBits(final Component component) {
        return bits(component, "data-bits");
    }

    /// Returns the number of columns of a dot matrix.
    ///
    /// @param component the dot matrix
    /// @return 8 for the size `8x8`, otherwise 5
    public static int matrixColumns(final Component component) {
        return component.property("size").orElse("").strip().equals("8x8") ? LARGE_MATRIX : SMALL_MATRIX_COLUMNS;
    }

    /// Returns the number of rows of a dot matrix.
    ///
    /// @param component the dot matrix
    /// @return 8 for the size `8x8`, otherwise 7
    public static int matrixRows(final Component component) {
        return matrixColumns(component) == LARGE_MATRIX ? LARGE_MATRIX : SMALL_MATRIX_ROWS;
    }

    private static int bits(final Component component, final String key) {
        try {
            return Math.clamp(Integer.parseInt(component.property(key).orElse("4").strip()), 1, MAX_BITS);
        } catch (NumberFormatException _) {
            return DEFAULT_BITS;
        }
    }

    /// Returns the number of inputs a gate has.
    ///
    /// @param component the gate
    /// @return the number of inputs from its property, limited to 2 to 4; 1 for NOT
    public static int gateInputs(final Component component) {
        if (component.primitive().filter(type -> type == PrimitiveType.NOT).isPresent()) {
            return 1;
        }
        try {
            return Math.clamp(Integer.parseInt(component.property("inputs").orElse("2").strip()), 2, 4);
        } catch (NumberFormatException _) {
            return 2;
        }
    }

    private static Footprint primitive(final Component component, final PrimitiveType type) {
        return switch (type) {
            case NOT -> new Footprint(GATE_WIDTH, 4, List.of(new Pad("A", 0, 2, false),
                    new Pad("Y", GATE_WIDTH, 2, true)));
            case AND, OR, NAND, NOR, XOR -> {
                final var inputs = type.inputs(gateInputs(component));
                yield new Footprint(GATE_WIDTH, PITCH * inputs.size(), pads(inputs, List.of("Y"), GATE_WIDTH));
            }
            case SWITCH, BUTTON, INPUT_PIN -> new Footprint(4, 2, List.of(new Pad("Y", 4, 1, true)));
            case CLOCK -> new Footprint(5, 4, List.of(new Pad("Y", 5, 2, true)));
            case CONSTANT -> new Footprint(3, 2, List.of(new Pad("Y", 3, 1, true)));
            case LED -> new Footprint(3, 2, List.of(new Pad("A", 0, 1, false)));
            case PROBE -> new Footprint(3, 2, List.of(new Pad("A", 0, 1, false)));
            case POWER_ON_RESET -> new Footprint(4, 2, List.of(new Pad("Y", 4, 1, true)));
            case TRAFFIC_LIGHT -> {
                final var lamps = type.inputs(lamps(component));
                final var pads = new ArrayList<Pad>();
                for (var index = 0; index < lamps.size(); index++) {
                    pads.add(new Pad(lamps.get(index), 0, 1 + PITCH * index, false));
                }
                yield new Footprint(4, PITCH * lamps.size(), pads);
            }
            case OUTPUT_PIN -> new Footprint(4, 2, List.of(new Pad("A", 0, 1, false)));
            case SEVEN_SEGMENT -> {
                final var inputs = type.inputs(0);
                final var pads = new ArrayList<Pad>();
                for (var index = 0; index < inputs.size(); index++) {
                    pads.add(new Pad(inputs.get(index), 0, 1 + index, false));
                }
                yield new Footprint(6, inputs.size() + 1, pads);
            }
            case ROM -> {
                final var inputs = type.inputs(addressBits(component));
                final var outputs = type.outputs(dataBits(component));
                yield new Footprint(CHIP_WIDTH, PITCH * Math.max(inputs.size(), outputs.size()),
                        pads(inputs, outputs, CHIP_WIDTH));
            }
            case DOT_MATRIX -> {
                final var columns = matrixColumns(component);
                final var inputs = type.inputs(columns);
                final var pads = new ArrayList<Pad>();
                for (var index = 0; index < inputs.size(); index++) {
                    pads.add(new Pad(inputs.get(index), 0, 1 + index, false));
                }
                yield new Footprint(columns == LARGE_MATRIX ? LARGE_MATRIX_WIDTH : SMALL_MATRIX_WIDTH,
                        inputs.size() + 1, pads);
            }
            case NOTE -> {
                final var text = component.property("text").orElse("");
                yield new Footprint(Math.max(2, (int) Math.ceil(text.length() * 0.6) + 1), 2, List.of());
            }
        };
    }

    /// Places inputs on the left and outputs on the right, both centered in the height.
    private static List<Pad> pads(final List<String> inputs, final List<String> outputs, final int width) {
        final var rows = Math.max(inputs.size(), outputs.size());
        final var pads = new ArrayList<Pad>();
        for (var index = 0; index < inputs.size(); index++) {
            pads.add(new Pad(inputs.get(index), 0, 1 + (rows - inputs.size()) + PITCH * index, false));
        }
        for (var index = 0; index < outputs.size(); index++) {
            pads.add(new Pad(outputs.get(index), width, 1 + (rows - outputs.size()) + PITCH * index, true));
        }
        return pads;
    }
}
