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

    /// A primitive whose output follows its inputs after a delay: a gate or one data bit of a ROM.
    sealed interface Combinational extends Primitive {

        /// Returns the nets the primitive reads.
        ///
        /// @return the input nets, in pin order
        List<Net> inputs();

        /// Returns the delay.
        ///
        /// @return the ticks from an input change to the output change
        int delay();

        /// Computes the output.
        ///
        /// @param values the values at the inputs, in pin order
        /// @return the value of the output
        Logic evaluate(List<Logic> values);
    }

    /// A logic gate.
    ///
    /// @param path   the hierarchical path
    /// @param type   the logic function
    /// @param inputs the input nets, in pin order
    /// @param output the output net
    /// @param delay  the ticks from an input change to the output change, from [#MIN_DELAY] to [#MAX_DELAY]
    record Gate(String path, GateType type, List<Net> inputs, Net output, int delay) implements Combinational {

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

        @Override
        public Logic evaluate(final List<Logic> values) {
            return this.type.evaluate(values);
        }
    }

    /// One data bit of a ROM. A ROM with several data bits becomes one such primitive per bit, all reading the same
    /// address nets and sharing the same words.
    ///
    /// @param path    the hierarchical path, the path of the ROM followed by `.` and the data pin
    /// @param inputs  the address nets, `A0` (the lowest bit) first
    /// @param output  the output net
    /// @param delay   the ticks from an address change to the output change, from [#MIN_DELAY] to [#MAX_DELAY]
    /// @param words   the content from address 0; missing words at the end are 0
    /// @param bit     the data bit this primitive puts out, 0 for `D0`
    record Rom(String path, List<Net> inputs, Net output, int delay, List<Integer> words, int bit)
            implements Combinational {

        /// The largest number of address bits.
        public static final int MAX_ADDRESS_BITS = 8;

        /// The largest number of data bits.
        public static final int MAX_DATA_BITS = 8;

        /// Checks the values.
        ///
        /// @throws IllegalArgumentException if the number of address bits, the delay, the bit or the number of
        ///                                  words is out of range
        public Rom {
            inputs = List.copyOf(inputs);
            words = List.copyOf(words);
            if (inputs.isEmpty() || inputs.size() > MAX_ADDRESS_BITS) {
                throw new IllegalArgumentException(path + ": " + inputs.size() + " address bits");
            }
            if (delay < MIN_DELAY || delay > MAX_DELAY) {
                throw new IllegalArgumentException(path + ": delay " + delay + " out of range");
            }
            if (bit < 0 || bit >= MAX_DATA_BITS) {
                throw new IllegalArgumentException(path + ": bit " + bit + " out of range");
            }
            if (words.size() > 1 << inputs.size()) {
                throw new IllegalArgumentException(path + ": " + words.size() + " words");
            }
        }

        /// Returns the bit of the word at the address, or unknown if an address bit is unknown.
        ///
        /// @param values the values at the address inputs, `A0` first
        /// @return the value of the output
        @Override
        public Logic evaluate(final List<Logic> values) {
            var address = 0;
            for (var index = 0; index < values.size(); index++) {
                final var value = values.get(index);
                if (value == Logic.UNKNOWN) {
                    return Logic.UNKNOWN;
                }
                if (value == Logic.ONE) {
                    address |= 1 << index;
                }
            }
            final int word = address < this.words.size() ? this.words.get(address) : 0;
            return Logic.of((word >> this.bit & 1) == 1);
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
