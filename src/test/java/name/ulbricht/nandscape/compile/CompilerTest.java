package name.ulbricht.nandscape.compile;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import name.ulbricht.nandscape.compile.CompileException.Problem;
import name.ulbricht.nandscape.model.Circuit;
import name.ulbricht.nandscape.model.Component;
import name.ulbricht.nandscape.model.Project;
import name.ulbricht.nandscape.model.Projects;
import name.ulbricht.nandscape.model.Wire;
import name.ulbricht.nandscape.sim.Circuits;
import name.ulbricht.nandscape.sim.GateType;
import name.ulbricht.nandscape.sim.Logic;
import name.ulbricht.nandscape.sim.Net;
import name.ulbricht.nandscape.sim.Primitive;
import name.ulbricht.nandscape.sim.Simulation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CompilerTest {

    private static final Compiler COMPILER = new Compiler(CircuitLibrary.EMPTY);

    @Test
    void primitivesKeepTheirHierarchicalPath() throws CompileException {
        final var compilation = COMPILER.compile(Projects.counterProject());
        final var netlist = compilation.netlist();

        // 4 flip-flops × (1 inverter + 2 latches × 5 gates) + the switch
        assertEquals(4 * 11 + 1, netlist.primitives().size());
        final var gate = assertInstanceOf(Primitive.Gate.class, netlist.primitive("counter/ff2/master/nand3"));
        assertEquals(GateType.NAND, gate.type());
        assertInstanceOf(Primitive.Source.class, netlist.primitive("clk"));
        // the pins of an instance and of the circuit inside are the same net
        assertEquals(compilation.net("counter.Q2").orElseThrow(),
                compilation.net("counter/ff2/slave/nand3.Y").orElseThrow());
        assertEquals("counter/ff2/slave/nand3.Y", compilation.net("counter.Q2").orElseThrow().name());
        assertEquals(compilation.net("counter.Q0"), compilation.net("led.A"));
        assertTrue(compilation.openInputs().isEmpty());
    }

    @Test
    void flattenedCounterSimulatesLikeTheHandBuiltOne() throws CompileException {
        final var compilation = COMPILER.compile(Projects.counterProject());
        final var flattened = new Simulation(compilation.netlist(), 42);
        final var flattenedBits = List.of(net(compilation, "counter.Q0"), net(compilation, "counter.Q1"),
                net(compilation, "counter.Q2"), net(compilation, "counter.Q3"));

        final var handBuilt = new Simulation(Circuits.rippleCounter(4), 42);
        final var netlist = handBuilt.netlist();
        final var handBuiltBits = List.of(netlist.net("q0"), netlist.net("q1"), netlist.net("q2"),
                netlist.net("q3"));

        final var expected = transitionFromThreeToFour(handBuilt, handBuiltBits);
        assertEquals(List.of(List.of(4L, 2L), List.of(8L, 0L), List.of(11L, 4L)), expected);
        assertEquals(expected, transitionFromThreeToFour(flattened, flattenedBits));
    }

    @Test
    void openInputsAreReportedAndReadUnknown() throws CompileException {
        final var main = new Circuit("main", "Main",
                List.of(Component.of("s", "switch", 0, 0).with("initial", "1"),
                        Component.of("g", "and", 4, 0),
                        Component.of("led", "led", 8, 0)),
                List.of(),
                List.of(Wire.of("s.Y", "g.A"), Wire.of("g.Y", "led.A")));
        final var compilation = COMPILER.compile(new Project("main", List.of(main)));

        assertEquals(List.of(new Compilation.OpenInput("g", "B")), compilation.openInputs());
        final var simulation = new Simulation(compilation.netlist(), 1);
        simulation.runUntilSettled();
        assertEquals(Logic.ONE, simulation.value(net(compilation, "g.A")));
        assertEquals(Logic.UNKNOWN, simulation.value(net(compilation, "led.A")));
    }

    @Test
    void anInputPinOfTheMainCircuitIsOpen() throws CompileException {
        final var main = new Circuit("main", "Main",
                List.of(Component.of("a", "input-pin", 0, 0), Component.of("n", "not", 4, 0)),
                List.of(), List.of(Wire.of("a.Y", "n.A")));
        assertEquals(List.of(new Compilation.OpenInput("n", "A")),
                COMPILER.compile(new Project("main", List.of(main))).openInputs());
    }

    @Test
    void propertiesAreTakenOver() throws CompileException {
        final var main = new Circuit("main", "Main",
                List.of(Component.of("c", "clock", 0, 0).with("frequency", "2.5"),
                        Component.of("k", "constant", 0, 4).with("value", "1"),
                        Component.of("g", "nor", 4, 0).with("inputs", "3").with("delay", "7")),
                List.of(),
                List.of(Wire.of("c.Y", "g.A"), Wire.of("k.Y", "g.B"), Wire.of("k.Y", "g.C")));
        final var netlist = COMPILER.compile(new Project("main", List.of(main))).netlist();

        assertEquals(2.5, ((Primitive.Clock) netlist.primitive("c")).frequency());
        assertEquals(Logic.ONE, ((Primitive.Source) netlist.primitive("k")).initial());
        final var gate = (Primitive.Gate) netlist.primitive("g");
        assertEquals(3, gate.inputs().size());
        assertEquals(7, gate.delay());
    }

    @Test
    void libraryCircuitsAreFound() throws CompileException {
        final var main = new Circuit("main", "Main",
                List.of(Component.of("s", "switch", 0, 0), Component.of("latch", "lib:d-latch", 4, 0)),
                List.of(), List.of(Wire.of("s.Y", "latch.D"), Wire.of("s.Y", "latch.E")));
        final var library = (CircuitLibrary) id -> id.equals("d-latch") ? Optional.of(Projects.dLatch())
                : Optional.empty();

        final var netlist = new Compiler(library).compile(new Project("main", List.of(main))).netlist();

        assertInstanceOf(Primitive.Gate.class, netlist.primitive("latch/nand4"));
    }

    @Test
    void twoDriversAreRejected() {
        final var main = new Circuit("main", "Main",
                List.of(Component.of("a", "switch", 0, 0), Component.of("b", "button", 0, 4),
                        Component.of("led", "led", 4, 0)),
                List.of(), List.of(Wire.of("a.Y", "led.A"), Wire.of("b.Y", "led.A")));
        final var e = assertThrows(CompileException.class,
                () -> COMPILER.compile(new Project("main", List.of(main))));
        assertEquals(Problem.TWO_DRIVERS, e.problem());
        assertEquals(List.of("a.Y", "b.Y"), e.arguments());
    }

    @Test
    void twoDriversThroughAnInstanceAreRejected() {
        final var main = new Circuit("main", "Main",
                List.of(Component.of("s", "switch", 0, 0), Component.of("ff", "t-ff", 4, 0)),
                List.of(), List.of(Wire.of("s.Y", "ff.Q")));
        final var project = new Project("main", List.of(main, Projects.toggleFlipFlop(), Projects.dLatch()));
        assertEquals(Problem.TWO_DRIVERS, assertThrows(CompileException.class, () -> COMPILER.compile(project))
                .problem());
    }

    @Test
    void unknownTypesAreRejected() {
        final var main = new Circuit("main", "Main", List.of(Component.of("x", "lib:missing", 0, 0)), List.of(),
                List.of());
        final var e = assertThrows(CompileException.class,
                () -> COMPILER.compile(new Project("main", List.of(main))));
        assertEquals(Problem.UNKNOWN_TYPE, e.problem());
        assertEquals(List.of("x", "lib:missing"), e.arguments());
    }

    @Test
    void recursionIsRejected() {
        final var a = new Circuit("a", "A", List.of(Component.of("inner", "b", 0, 0)), List.of(), List.of());
        final var b = new Circuit("b", "B", List.of(Component.of("inner", "a", 0, 0)), List.of(), List.of());
        final var main = new Circuit("main", "Main", List.of(Component.of("x", "a", 0, 0)), List.of(), List.of());
        final var e = assertThrows(CompileException.class,
                () -> COMPILER.compile(new Project("main", List.of(main, a, b))));
        assertEquals(Problem.RECURSION, e.problem());
        assertEquals(List.of("a → b → a"), e.arguments());

        final var self = new Circuit("main", "Main", List.of(Component.of("x", "main", 0, 0)), List.of(),
                List.of());
        assertEquals(Problem.RECURSION, assertThrows(CompileException.class,
                () -> COMPILER.compile(new Project("main", List.of(self)))).problem());
    }

    @Test
    void wiresToUnknownPartsAreRejected() {
        assertProblem(Problem.UNKNOWN_COMPONENT, Wire.of("s.Y", "nothing.A"));
        assertProblem(Problem.UNKNOWN_PIN, Wire.of("s.Y", "n.B"));
        assertProblem(Problem.UNKNOWN_PIN, Wire.of("s.A", "n.A"));
        assertProblem(Problem.UNKNOWN_JUNCTION, Wire.of("s.Y", "j9"));
    }

    @Test
    void invalidPropertiesAreRejected() {
        for (final var property : List.of(Map.entry("delay", "0"), Map.entry("delay", "fast"),
                Map.entry("inputs", "5"))) {
            final var main = new Circuit("main", "Main",
                    List.of(Component.of("g", "and", 0, 0).with(property.getKey(), property.getValue())),
                    List.of(), List.of());
            final var e = assertThrows(CompileException.class,
                    () -> COMPILER.compile(new Project("main", List.of(main))));
            assertEquals(Problem.INVALID_PROPERTY, e.problem());
        }
        final var clock = new Circuit("main", "Main",
                List.of(Component.of("c", "clock", 0, 0).with("frequency", "5000")), List.of(), List.of());
        assertEquals(Problem.INVALID_PROPERTY, assertThrows(CompileException.class,
                () -> COMPILER.compile(new Project("main", List.of(clock)))).problem());
    }

    @Test
    void duplicatePinNamesAreRejected() {
        final var inner = new Circuit("inner", "Inner",
                List.of(Component.of("a", "input-pin", 0, 0).with("name", "X"),
                        Component.of("b", "output-pin", 4, 0).with("name", "X")),
                List.of(), List.of());
        final var main = new Circuit("main", "Main", List.of(Component.of("i", "inner", 0, 0)), List.of(),
                List.of());
        assertEquals(Problem.DUPLICATE_PIN, assertThrows(CompileException.class,
                () -> COMPILER.compile(new Project("main", List.of(main, inner)))).problem());
    }

    @Test
    void aMissingMainCircuitIsRejected() {
        assertEquals(Problem.NO_MAIN, assertThrows(CompileException.class,
                () -> COMPILER.compile(new Project("main", List.of()))).problem());
    }

    private static void assertProblem(final Problem problem, final Wire wire) {
        final var main = new Circuit("main", "Main",
                List.of(Component.of("s", "switch", 0, 0), Component.of("n", "not", 4, 0)), List.of(),
                List.of(wire));
        assertEquals(problem, assertThrows(CompileException.class,
                () -> COMPILER.compile(new Project("main", List.of(main)))).problem(), wire.toString());
    }

    private static Net net(final Compilation compilation, final String pin) {
        return compilation.net(pin).orElseThrow();
    }

    private static int count(final Simulation simulation, final List<Net> bits) {
        var count = 0;
        for (var bit = bits.size() - 1; bit >= 0; bit--) {
            count = 2 * count + (simulation.value(bits.get(bit)) == Logic.ONE ? 1 : 0);
        }
        return count;
    }

    /// Clocks the counter to 3, then records the states on the way to 4 with their ticks after the falling edge.
    private static List<List<Long>> transitionFromThreeToFour(final Simulation simulation, final List<Net> bits) {
        final var clock = (Primitive.Source) simulation.netlist().driver(
                simulation.netlist().primitive("clk").output()).orElseThrow();
        simulation.runUntilSettled();
        for (var edge = 0; edge < 16 && count(simulation, bits) != 3; edge++) {
            pulse(simulation, clock);
        }
        assertEquals(3, count(simulation, bits));
        simulation.set(clock, Logic.ONE);
        simulation.runUntilSettled();
        final var states = new ArrayList<List<Long>>();
        final var edge = simulation.time() + 50;
        simulation.addListener((net, tick, value) -> {
            if (bits.contains(net)) {
                states.add(List.of(tick - edge, (long) count(simulation, bits)));
            }
        });
        simulation.runUntil(edge);
        simulation.set(clock, Logic.ZERO);
        simulation.runUntilSettled();
        return states;
    }

    @Test
    void aRomBecomesOneBitPerDataPinAndAMatrixListsItsNets() throws CompileException {
        final var main = new Circuit("main", "Main", List.of(
                Component.of("s0", "switch", 0, 0), Component.of("s1", "switch", 0, 2),
                Component.of("rom1", "rom", 4, 0).with("address-bits", "2").with("data-bits", "3")
                        .with("delay", "7").with("content", "01 06 FF"),
                Component.of("ds1", "dot-matrix", 14, 0)), List.of(),
                List.of(Wire.of("s0.Y", "rom1.A0"), Wire.of("s1.Y", "rom1.A1"), Wire.of("rom1.D0", "ds1.C0"),
                        Wire.of("rom1.D1", "ds1.R0")));
        final var compilation = COMPILER.compile(new Project("main", List.of(main)));
        final var bit = assertInstanceOf(Primitive.Rom.class, compilation.netlist().primitive("rom1.D2"));
        assertEquals(7, bit.delay());
        assertEquals(2, bit.bit());
        // the words are cut to three data bits
        assertEquals(List.of(1, 6, 7), bit.words());
        assertEquals(net(compilation, "rom1.D2"), bit.output());
        assertEquals(List.of(net(compilation, "s0.Y"), net(compilation, "s1.Y")), bit.inputs());

        final var matrix = compilation.matrices().getFirst();
        assertEquals("ds1", matrix.path());
        assertEquals(7, matrix.rows().size());
        assertEquals(5, matrix.columns().size());
        assertEquals(net(compilation, "rom1.D0"), matrix.columns().getFirst());
        assertEquals(net(compilation, "rom1.D1"), matrix.rows().getFirst());
        assertTrue(compilation.openInputs().contains(new Compilation.OpenInput("ds1", "R6")));

        final var invalid = new Circuit("main", "Main",
                List.of(Component.of("rom1", "rom", 0, 0).with("content", "1 2 x")), List.of(), List.of());
        assertEquals(Problem.INVALID_PROPERTY, assertThrows(CompileException.class,
                () -> COMPILER.compile(new Project("main", List.of(invalid)))).problem());
    }

    private static void pulse(final Simulation simulation, final Primitive.Source clock) {
        simulation.set(clock, Logic.ONE);
        simulation.runUntilSettled();
        simulation.runUntil(simulation.time() + 20);
        simulation.set(clock, Logic.ZERO);
        simulation.runUntilSettled();
        simulation.runUntil(simulation.time() + 20);
    }
}
