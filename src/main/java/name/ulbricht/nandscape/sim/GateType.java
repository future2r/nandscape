package name.ulbricht.nandscape.sim;

import java.util.List;

/// The logic function of a gate.
public enum GateType {

    /// Negation, one input.
    NOT(1, 1),

    /// Conjunction: any 0 gives 0, otherwise any X gives X, otherwise 1.
    AND(2, 4),

    /// Disjunction: any 1 gives 1, otherwise any X gives X, otherwise 0.
    OR(2, 4),

    /// Negated conjunction.
    NAND(2, 4),

    /// Negated disjunction.
    NOR(2, 4),

    /// Parity: any X gives X, otherwise 1 for an odd number of ones.
    XOR(2, 4);

    private final int minInputs;
    private final int maxInputs;

    GateType(final int minInputs, final int maxInputs) {
        this.minInputs = minInputs;
        this.maxInputs = maxInputs;
    }

    /// Returns the smallest number of inputs.
    ///
    /// @return the number
    public int minInputs() {
        return this.minInputs;
    }

    /// Returns the largest number of inputs.
    ///
    /// @return the number
    public int maxInputs() {
        return this.maxInputs;
    }

    /// Computes the output.
    ///
    /// @param inputs the values at the inputs
    /// @return the value of the output
    /// @throws IllegalArgumentException if the number of inputs does not fit the type
    public Logic evaluate(final List<Logic> inputs) {
        if (inputs.size() < this.minInputs || inputs.size() > this.maxInputs) {
            throw new IllegalArgumentException(name() + " takes " + this.minInputs + " to " + this.maxInputs
                    + " inputs, not " + inputs.size());
        }
        return switch (this) {
            case NOT -> inputs.getFirst().not();
            case AND -> and(inputs);
            case OR -> or(inputs);
            case NAND -> and(inputs).not();
            case NOR -> or(inputs).not();
            case XOR -> xor(inputs);
        };
    }

    private static Logic and(final List<Logic> inputs) {
        if (inputs.contains(Logic.ZERO)) {
            return Logic.ZERO;
        }
        return inputs.contains(Logic.UNKNOWN) ? Logic.UNKNOWN : Logic.ONE;
    }

    private static Logic or(final List<Logic> inputs) {
        if (inputs.contains(Logic.ONE)) {
            return Logic.ONE;
        }
        return inputs.contains(Logic.UNKNOWN) ? Logic.UNKNOWN : Logic.ZERO;
    }

    private static Logic xor(final List<Logic> inputs) {
        if (inputs.contains(Logic.UNKNOWN)) {
            return Logic.UNKNOWN;
        }
        return Logic.of(inputs.stream().filter(Logic.ONE::equals).count() % 2 == 1);
    }
}
