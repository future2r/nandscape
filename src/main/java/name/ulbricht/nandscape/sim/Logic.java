package name.ulbricht.nandscape.sim;

/// The value of a net.
public enum Logic {

    /// Low.
    ZERO,

    /// High.
    ONE,

    /// Unknown, for example at an unconnected input.
    UNKNOWN;

    /// Returns the value of a boolean.
    ///
    /// @param value the boolean
    /// @return [#ONE] for `true`, [#ZERO] for `false`
    public static Logic of(final boolean value) {
        return value ? ONE : ZERO;
    }

    /// Returns the negated value; unknown stays unknown.
    ///
    /// @return the negation
    public Logic not() {
        return switch (this) {
            case ZERO -> ONE;
            case ONE -> ZERO;
            case UNKNOWN -> UNKNOWN;
        };
    }

    /// Returns the value as a character, as it is shown to the user.
    ///
    /// @return `0`, `1` or `X`
    public char symbol() {
        return switch (this) {
            case ZERO -> '0';
            case ONE -> '1';
            case UNKNOWN -> 'X';
        };
    }
}
