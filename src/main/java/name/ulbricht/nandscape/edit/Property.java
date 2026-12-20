package name.ulbricht.nandscape.edit;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

import name.ulbricht.nandscape.model.PrimitiveType;
import name.ulbricht.nandscape.model.RomContent;

/// The properties a user can set on a primitive, with their allowed values. A property that is set to its default
/// is not stored.
public enum Property {

    /// The number of inputs of a gate other than NOT: 2 to 4.
    INPUTS("inputs", "2", Set.of(PrimitiveType.AND, PrimitiveType.OR, PrimitiveType.NAND, PrimitiveType.NOR,
            PrimitiveType.XOR)),

    /// The delay of a gate in ticks: 1 to 1000.
    DELAY("delay", "1", Set.of(PrimitiveType.NOT, PrimitiveType.AND, PrimitiveType.OR, PrimitiveType.NAND,
            PrimitiveType.NOR, PrimitiveType.XOR, PrimitiveType.ROM)),

    /// The value of a switch at power-up: 0 or 1.
    INITIAL("initial", "0", Set.of(PrimitiveType.SWITCH)),

    /// The frequency of a clock in Hz: 0.1 to 1000.
    FREQUENCY("frequency", "1", Set.of(PrimitiveType.CLOCK)),

    /// The value of a constant: 0 or 1.
    VALUE("value", "0", Set.of(PrimitiveType.CONSTANT)),

    /// The color of an LED or a dot matrix: `red`, `green` or `yellow`.
    COLOR("color", "red", Set.of(PrimitiveType.LED, PrimitiveType.DOT_MATRIX)),

    /// The name of a pin of a circuit or of a probe; empty for the id of the component.
    NAME("name", "", Set.of(PrimitiveType.INPUT_PIN, PrimitiveType.OUTPUT_PIN, PrimitiveType.PROBE)),

    /// The group of a probe: probes of one circuit with the same group are also shown as one number.
    GROUP("group", "", Set.of(PrimitiveType.PROBE)),

    /// The bit of a probe in the number of its group: 0 (the lowest) to 15.
    BIT("bit", "0", Set.of(PrimitiveType.PROBE)),

    /// The number of lamps of a traffic light: 3 for cars, 2 (red and green) for pedestrians.
    LAMPS("lamps", "3", Set.of(PrimitiveType.TRAFFIC_LIGHT)),

    /// The text of a note.
    TEXT("text", "", Set.of(PrimitiveType.NOTE)),

    /// The number of address bits of a ROM: 1 to 8.
    ADDRESS_BITS("address-bits", "4", Set.of(PrimitiveType.ROM)),

    /// The number of data bits of a ROM: 1 to 8.
    DATA_BITS("data-bits", "4", Set.of(PrimitiveType.ROM)),

    /// The words of a ROM, as described in [RomContent].
    CONTENT(RomContent.PROPERTY, "", Set.of(PrimitiveType.ROM)),

    /// The size of a dot matrix: `5x7` or `8x8`.
    SIZE("size", "5x7", Set.of(PrimitiveType.DOT_MATRIX));

    /// The colors an LED can have.
    public static final List<String> COLORS = List.of("red", "green", "yellow");

    /// The sizes a dot matrix can have, columns × rows.
    public static final List<String> SIZES = List.of("5x7", "8x8");

    private static final double MIN_FREQUENCY = 0.1;
    private static final double MAX_FREQUENCY = 1000;
    private static final int MAX_DELAY = 1000;
    private static final int MAX_BIT = 15;
    private static final int MAX_BITS = 8;
    private static final Pattern WHOLE_DIGIT = Pattern.compile("\\d?");
    private static final Pattern TWO_DIGITS = Pattern.compile("\\d{0,2}");
    private static final Pattern WHOLE_NUMBER = Pattern.compile("\\d{0,4}");
    private static final Pattern DECIMAL_NUMBER = Pattern.compile("\\d{0,4}([.,]\\d{0,3})?");
    private static final Pattern NAME_PATTERN = Pattern.compile("[^.\\s]*");

    private final String key;
    private final String defaultValue;
    private final Set<PrimitiveType> types;

    Property(final String key, final String defaultValue, final Set<PrimitiveType> types) {
        this.key = key;
        this.defaultValue = defaultValue;
        this.types = types;
    }

    /// Looks up a property by the name used in files.
    ///
    /// @param key the name, for example `delay`
    /// @return the property, or empty if there is none of that name
    public static Optional<Property> of(final String key) {
        return Arrays.stream(values()).filter(p -> p.key.equals(key)).findFirst();
    }

    /// Returns the name used in files.
    ///
    /// @return the name
    public String key() {
        return this.key;
    }

    /// Returns the value a component has when the property is not set.
    ///
    /// @return the default; empty for the name of a pin, whose default is the id of its component
    public String defaultValue() {
        return this.defaultValue;
    }

    /// Tells whether components of a type have this property.
    ///
    /// @param type the type
    /// @return `true` if the property applies
    public boolean appliesTo(final PrimitiveType type) {
        return this.types.contains(type);
    }

    /// Tells whether a text could be the start of a valid value, so a field can refuse other keys while the user
    /// types: digits only for whole numbers, one decimal separator for a frequency, no spaces or dots in a name.
    /// Whether the value is in range is checked by [#normalize(String)] when it is entered.
    ///
    /// @param text the text of the field after a key press
    /// @return `true` if the text may stand in the field
    public boolean accepts(final String text) {
        return switch (this) {
            case INPUTS, LAMPS, ADDRESS_BITS, DATA_BITS -> WHOLE_DIGIT.matcher(text).matches();
            case DELAY -> WHOLE_NUMBER.matcher(text).matches();
            case FREQUENCY -> DECIMAL_NUMBER.matcher(text).matches();
            case NAME, GROUP -> NAME_PATTERN.matcher(text).matches();
            case BIT -> TWO_DIGITS.matcher(text).matches();
            case INITIAL, VALUE, COLOR, TEXT, CONTENT, SIZE -> true;
        };
    }

    /// Checks a value entered by the user and brings it into the form stored in files.
    ///
    /// @param text the entered value
    /// @return the value to store, or empty if it is not allowed
    public Optional<String> normalize(final String text) {
        final var value = text.strip();
        return switch (this) {
            case INPUTS -> integer(value, 2, 4);
            case LAMPS -> integer(value, 2, 3);
            case DELAY -> integer(value, 1, MAX_DELAY);
            case INITIAL, VALUE -> value.equals("0") || value.equals("1") ? Optional.of(value) : Optional.empty();
            case FREQUENCY -> frequency(value);
            case COLOR -> COLORS.contains(value) ? Optional.of(value) : Optional.empty();
            case BIT -> integer(value, 0, MAX_BIT);
            case ADDRESS_BITS, DATA_BITS -> integer(value, 1, MAX_BITS);
            case SIZE -> SIZES.contains(value) ? Optional.of(value) : Optional.empty();
            case CONTENT -> content(value);
            case NAME, GROUP -> value.contains(".") || value.chars().anyMatch(Character::isWhitespace)
                    ? Optional.empty()
                    : Optional.of(value);
            case TEXT -> Optional.of(value);
        };
    }

    private static Optional<String> integer(final String value, final int min, final int max) {
        try {
            final var number = Integer.parseInt(value);
            return number >= min && number <= max ? Optional.of(String.valueOf(number)) : Optional.empty();
        } catch (NumberFormatException _) {
            return Optional.empty();
        }
    }

    private static Optional<String> content(final String value) {
        try {
            return Optional.of(RomContent.parse(value).format());
        } catch (IllegalArgumentException _) {
            return Optional.empty();
        }
    }

    private static Optional<String> frequency(final String value) {
        try {
            final var number = new BigDecimal(value.replace(',', '.'));
            final var asDouble = number.doubleValue();
            return asDouble >= MIN_FREQUENCY && asDouble <= MAX_FREQUENCY
                    ? Optional.of(number.stripTrailingZeros().toPlainString()) : Optional.empty();
        } catch (NumberFormatException _) {
            return Optional.empty();
        }
    }
}
