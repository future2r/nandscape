package name.ulbricht.nandscape.sim;

import java.util.List;

/// An element of a netlist that drives a net.
public sealed interface Primitive {

    /// Returns the hierarchical path of the primitive, for example `counter/ff2/nand3`.
    ///
    /// @return the path
    String path();

    /// Returns the net the primitive drives.
    ///
    /// @return the output net
    Net output();

    /// The shortest gate delay in ticks.
    int MIN_DELAY = 1;

    /// The longest gate delay in ticks.
    int MAX_DELAY = 1000;

    /// The lowest clock frequency in Hz.
    double MIN_FREQUENCY = 0.1;

    /// The highest clock frequency in Hz.
    double MAX_FREQUENCY = 1000;

    /// A logic gate.
    ///
    /// @param path   the hierarchical path
    /// @param type   the logic function
    /// @param inputs the input nets, in pin order
    /// @param output the output net
    /// @param delay  the ticks from an input change to the output change, from [#MIN_DELAY] to [#MAX_DELAY]
    record Gate(String path, GateType type, List<Net> inputs, Net output, int delay) implements Primitive {

        /// Checks the values.
        ///
        /// @throws IllegalArgumentException if the number of inputs does not fit the type or the delay is out of
        ///                                  range
        public Gate {
            inputs = List.copyOf(inputs);
            if (inputs.size() < type.minInputs() || inputs.size() > type.maxInputs()) {
                throw new IllegalArgumentException(path + ": " + type + " takes " + type.minInputs() + " to "
                        + type.maxInputs() + " inputs");
            }
            if (delay < MIN_DELAY || delay > MAX_DELAY) {
                throw new IllegalArgumentException(path + ": delay " + delay + " out of range");
            }
        }
    }

    /// A value the user or the circuit sets: a switch, a button or a constant.
    ///
    /// @param path    the hierarchical path
    /// @param output  the output net
    /// @param initial the value at power-up
    record Source(String path, Net output, Logic initial) implements Primitive {
    }

    /// A power-on reset: its output is 1 from power-up for a number of ticks, then 0.
    ///
    /// @param path     the hierarchical path
    /// @param output   the output net
    /// @param duration how long the output stays 1, in ticks, at least 1
    record Pulse(String path, Net output, long duration) implements Primitive {

        /// Checks the duration.
        public Pulse {
            if (duration < 1) {
                throw new IllegalArgumentException(path + ": duration " + duration + " out of range");
            }
        }
    }

    /// A clock that toggles its output every half period.
    ///
    /// @param path      the hierarchical path
    /// @param output    the output net
    /// @param frequency the frequency in Hz, from [#MIN_FREQUENCY] to [#MAX_FREQUENCY]
    record Clock(String path, Net output, double frequency) implements Primitive {

        /// Checks the frequency.
        ///
        /// @throws IllegalArgumentException if the frequency is out of range
        public Clock {
            if (!(frequency >= MIN_FREQUENCY && frequency <= MAX_FREQUENCY)) {
                throw new IllegalArgumentException(path + ": frequency " + frequency + " out of range");
            }
        }

        /// Returns the time between two edges.
        ///
        /// @return half the period in ticks
        public long halfPeriod() {
            return Math.max(1, Math.round(Simulation.TICKS_PER_SECOND / (2 * this.frequency)));
        }
    }
}
