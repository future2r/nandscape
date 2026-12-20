package name.ulbricht.nandscape.model;

import java.util.ArrayList;
import java.util.List;

/// Projects built in code, for the tests.
public final class Projects {

    private Projects() {
    }

    /// A D latch from NAND gates, transparent while `E` is 1: inputs `D` and `E`, outputs `Q` and `nQ`.
    ///
    /// @return the circuit
    public static Circuit dLatch() {
        return new Circuit("d-latch", "D latch",
                List.of(Component.of("d", "input-pin", 1, 1).with("name", "D"),
                        Component.of("e", "input-pin", 1, 3).with("name", "E"),
                        Component.of("not", "not", 4, 6),
                        Component.of("nand1", "nand", 8, 0),
                        Component.of("nand2", "nand", 8, 6),
                        Component.of("nand3", "nand", 14, 0),
                        Component.of("nand4", "nand", 14, 6),
                        Component.of("q", "output-pin", 20, 1).with("name", "Q"),
                        Component.of("nq", "output-pin", 20, 7).with("name", "nQ")),
                List.of(),
                List.of(Wire.of("d.Y", "not.A"), Wire.of("d.Y", "nand1.A"), Wire.of("e.Y", "nand1.B"),
                        Wire.of("not.Y", "nand2.A"), Wire.of("e.Y", "nand2.B"),
                        Wire.of("nand1.Y", "nand3.A"), Wire.of("nand4.Y", "nand3.B"),
                        Wire.of("nand2.Y", "nand4.A"), Wire.of("nand3.Y", "nand4.B"),
                        Wire.of("nand3.Y", "q.A"), Wire.of("nand4.Y", "nq.A")));
    }

    /// A T flip-flop with `T` = 1 that toggles on the falling edge of `C`: two D latches, output `Q`.
    ///
    /// @return the circuit
    public static Circuit toggleFlipFlop() {
        return new Circuit("t-ff", "T flip-flop",
                List.of(Component.of("c", "input-pin", 1, 2).with("name", "C"),
                        Component.of("inv", "not", 4, 8),
                        Component.of("master", "d-latch", 8, 1),
                        Component.of("slave", "d-latch", 16, 1),
                        Component.of("q", "output-pin", 24, 2).with("name", "Q")),
                List.of(new Junction("j1", 6, 3)),
                List.of(Wire.of("c.Y", "j1"), Wire.of("j1", "master.E"), Wire.of("j1", "inv.A"),
                        Wire.of("slave.nQ", "master.D"), Wire.of("master.Q", "slave.D"),
                        Wire.of("inv.Y", "slave.E"), Wire.of("slave.Q", "q.A")));
    }

    /// A ripple counter of four T flip-flops: input `C`, outputs `Q0` to `Q3`.
    ///
    /// @return the circuit
    public static Circuit counter() {
        final var components = new ArrayList<Component>();
        final var wires = new ArrayList<Wire>();
        components.add(Component.of("c", "input-pin", 1, 1).with("name", "C"));
        for (var bit = 0; bit < 4; bit++) {
            components.add(Component.of("ff" + bit, "t-ff", 5 + 10 * bit, 1));
            components.add(Component.of("q" + bit, "output-pin", 45, 1 + 2 * bit).with("name", "Q" + bit));
            wires.add(Wire.of(bit == 0 ? "c.Y" : "ff" + (bit - 1) + ".Q", "ff" + bit + ".C"));
            wires.add(Wire.of("ff" + bit + ".Q", "q" + bit + ".A"));
        }
        return new Circuit("counter-4", "Counter 4 bit", components, List.of(), wires);
    }

    /// A project with a switch `clk` driving a counter `counter` and an LED on its lowest bit.
    ///
    /// @return the project
    public static Project counterProject() {
        final var main = new Circuit("main", "Counter",
                List.of(Component.of("clk", "switch", 1, 1),
                        Component.of("counter", "counter-4", 6, 1),
                        Component.of("led", "led", 20, 1).with("color", "red")),
                List.of(),
                List.of(Wire.of("clk.Y", "counter.C"), Wire.of("counter.Q0", "led.A")));
        return new Project("main", List.of(main, counter(), toggleFlipFlop(), dLatch()));
    }
}
