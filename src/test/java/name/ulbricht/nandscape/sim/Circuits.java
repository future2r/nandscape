package name.ulbricht.nandscape.sim;

/// Circuits built by hand from gates, for the tests.
public final class Circuits {

    private Circuits() {
    }

    /// Adds a D latch from NAND gates: transparent while `enable` is 1.
    ///
    /// @param builder the netlist
    /// @param path    the path of the latch
    /// @param d       the data input
    /// @param enable  the enable input
    /// @param q       the output
    /// @param nq      the negated output
    public static void dLatch(final Netlist.Builder builder, final String path, final String d,
            final String enable, final String q, final String nq) {
        builder.gate(path + "/not", GateType.NOT, 1, path + "/nd", d)
                .gate(path + "/nand1", GateType.NAND, 1, path + "/ns", d, enable)
                .gate(path + "/nand2", GateType.NAND, 1, path + "/nr", path + "/nd", enable)
                .gate(path + "/nand3", GateType.NAND, 1, q, path + "/ns", nq)
                .gate(path + "/nand4", GateType.NAND, 1, nq, path + "/nr", q);
    }

    /// Adds a T flip-flop with `T` = 1 that toggles on the falling edge of its clock: a master-slave D flip-flop
    /// whose `D` is its own negated output.
    ///
    /// @param builder the netlist
    /// @param path    the path of the flip-flop
    /// @param clock   the clock input
    /// @param q       the output
    public static void toggleFlipFlop(final Netlist.Builder builder, final String path, final String clock,
            final String q) {
        final var nq = path + "/nq";
        builder.gate(path + "/clock", GateType.NOT, 1, path + "/nc", clock);
        dLatch(builder, path + "/master", nq, clock, path + "/m", path + "/nm");
        dLatch(builder, path + "/slave", path + "/m", path + "/nc", q, nq);
    }

    /// Builds a ripple counter of `bits` T flip-flops; the output of one is the clock of the next. Its clock is
    /// the source `clk`, its outputs are the nets `q0`, `q1`, …
    ///
    /// @param bits the number of bits
    /// @return the netlist
    public static Netlist rippleCounter(final int bits) {
        return counterBits(Netlist.builder().source("clk", "clk", Logic.ZERO), bits);
    }

    /// Builds a ripple counter like [#rippleCounter(int)], driven by a clock of the given frequency instead of a
    /// source.
    ///
    /// @param bits      the number of bits
    /// @param frequency the clock frequency in Hz
    /// @return the netlist
    public static Netlist clockedCounter(final int bits, final double frequency) {
        return counterBits(Netlist.builder().clock("clk", "clk", frequency), bits);
    }

    private static Netlist counterBits(final Netlist.Builder builder, final int bits) {
        for (var bit = 0; bit < bits; bit++) {
            toggleFlipFlop(builder, "ff" + bit, bit == 0 ? "clk" : "q" + (bit - 1), "q" + bit);
        }
        return builder.build();
    }

    /// Reads the state of a counter built by [#rippleCounter(int)].
    ///
    /// @param simulation the simulation
    /// @param bits       the number of bits
    /// @return the state, or -1 if a bit is unknown
    public static int count(final Simulation simulation, final int bits) {
        var count = 0;
        for (var bit = bits - 1; bit >= 0; bit--) {
            final var value = simulation.value("q" + bit);
            if (value == Logic.UNKNOWN) {
                return -1;
            }
            count = 2 * count + (value == Logic.ONE ? 1 : 0);
        }
        return count;
    }
}
