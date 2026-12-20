package name.ulbricht.nandscape.library;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import name.ulbricht.nandscape.compile.CompileException;
import name.ulbricht.nandscape.compile.Compiler;
import name.ulbricht.nandscape.edit.Footprint;
import name.ulbricht.nandscape.model.Circuit;
import name.ulbricht.nandscape.model.Component;
import name.ulbricht.nandscape.model.Endpoint;
import name.ulbricht.nandscape.model.Point;
import name.ulbricht.nandscape.model.Project;
import name.ulbricht.nandscape.model.Wire;
import name.ulbricht.nandscape.sim.Logic;
import name.ulbricht.nandscape.sim.Simulation;

class BuiltInLibraryTest {

    private static final BuiltInLibrary LIBRARY = BuiltInLibrary.load(id -> "Name of " + id);

    static Stream<Circuit> circuits() {
        return LIBRARY.circuits().stream();
    }

    static Stream<Circuit> layouts() {
        return Stream.concat(circuits(),
                Examples.IDS.stream().map(id -> Examples.load(id, id).mainCircuit().orElseThrow()));
    }

    @Test
    void everyCircuitHasItsLibraryIdAndTheGivenName() {
        assertEquals(BuiltInLibrary.IDS.size(), LIBRARY.circuits().size());
        for (final var id : BuiltInLibrary.IDS) {
            final var circuit = LIBRARY.find(id).orElseThrow();
            assertEquals("lib:" + id, circuit.id());
            assertEquals("Name of " + id, circuit.name());
        }
        assertTrue(LIBRARY.find("nothing").isEmpty());
    }

    @ParameterizedTest
    @MethodSource("layouts")
    void componentsNeitherOverlapNorTouch(final Circuit circuit) {
        final var boxes = boxes(circuit);
        for (var i = 0; i < boxes.size(); i++) {
            for (var k = i + 1; k < boxes.size(); k++) {
                final var a = boxes.get(i);
                final var b = boxes.get(k);
                final var apart = a.right() < b.x() || b.right() < a.x() || a.bottom() < b.y()
                        || b.bottom() < a.y();
                assertTrue(apart, circuit.id() + ": " + a.id() + " and " + b.id());
            }
        }
    }

    @ParameterizedTest
    @MethodSource("layouts")
    void wiresRunStraightAndAroundComponents(final Circuit circuit) {
        final var boxes = boxes(circuit);
        for (final var wire : circuit.wires()) {
            final var points = points(circuit, wire);
            for (var i = 0; i + 1 < points.size(); i++) {
                final var a = points.get(i);
                final var b = points.get(i + 1);
                assertTrue(a.x() == b.x() || a.y() == b.y(), circuit.id() + ": slanted " + text(wire));
                for (final var p : cells(a, b)) {
                    for (final var box : boxes) {
                        final var inside = p.x() > box.x() && p.x() < box.right() && p.y() > box.y()
                                && p.y() < box.bottom();
                        assertFalse(inside, circuit.id() + ": " + text(wire) + " crosses " + box.id());
                    }
                }
            }
        }
    }

    @ParameterizedTest
    @MethodSource("layouts")
    void differentNetsOnlyCrossEachOther(final Circuit circuit) {
        final var nets = nets(circuit);
        final var cellsOf = new HashMap<Integer, Set<Point>>();
        final var verticesOf = new HashMap<Integer, Set<Point>>();
        final var edgesOf = new HashMap<Integer, Set<List<Point>>>();
        for (final var wire : circuit.wires()) {
            final var net = nets.get(wire.from().text());
            final var points = points(circuit, wire);
            verticesOf.computeIfAbsent(net, _ -> new HashSet<>()).addAll(points);
            for (var i = 0; i + 1 < points.size(); i++) {
                final var cells = cells(points.get(i), points.get(i + 1));
                cellsOf.computeIfAbsent(net, _ -> new HashSet<>()).addAll(cells);
                for (var k = 0; k + 1 < cells.size(); k++) {
                    edgesOf.computeIfAbsent(net, _ -> new HashSet<>()).add(edge(cells.get(k), cells.get(k + 1)));
                }
            }
        }
        for (final var a : cellsOf.keySet()) {
            for (final var b : cellsOf.keySet()) {
                if (a.equals(b)) {
                    continue;
                }
                for (final var vertex : verticesOf.get(a)) {
                    assertFalse(cellsOf.get(b).contains(vertex), circuit.id() + ": nets touch at " + vertex);
                }
                for (final var edge : edgesOf.getOrDefault(a, Set.of())) {
                    assertFalse(edgesOf.getOrDefault(b, Set.of()).contains(edge),
                            circuit.id() + ": nets overlap at " + edge);
                }
            }
        }
    }

    @Test
    void halfAndFullAdderAdd() throws CompileException {
        for (var a = 0; a < 2; a++) {
            for (var b = 0; b < 2; b++) {
                final var half = run("half-adder", Map.of("A", a, "B", b));
                assertEquals((a + b) % 2, half.get("S"));
                assertEquals((a + b) / 2, half.get("C"));
                for (var c = 0; c < 2; c++) {
                    final var full = run("full-adder", Map.of("A", a, "B", b, "Ci", c));
                    assertEquals((a + b + c) % 2, full.get("S"));
                    assertEquals((a + b + c) / 2, full.get("Co"));
                }
            }
        }
    }

    @Test
    void fourBitAdderAddsEveryPair() throws CompileException {
        final var tester = new Tester("adder-4bit");
        for (var a = 0; a < 16; a++) {
            for (var b = 0; b < 16; b++) {
                for (var c = 0; c < 2; c++) {
                    final var inputs = new HashMap<String, Integer>();
                    for (var bit = 0; bit < 4; bit++) {
                        inputs.put("A" + bit, a >> bit & 1);
                        inputs.put("B" + bit, b >> bit & 1);
                    }
                    inputs.put("Ci", c);
                    final var outputs = tester.apply(inputs);
                    var sum = outputs.get("Co") << 4;
                    for (var bit = 0; bit < 4; bit++) {
                        sum |= outputs.get("S" + bit) << bit;
                    }
                    assertEquals(a + b + c, sum, a + " + " + b + " + " + c);
                }
            }
        }
    }

    @Test
    void multiplexerAndDecoderSelect() throws CompileException {
        for (var s = 0; s < 2; s++) {
            for (var a = 0; a < 2; a++) {
                for (var b = 0; b < 2; b++) {
                    assertEquals(s == 0 ? a : b, run("mux-2", Map.of("S", s, "A", a, "B", b)).get("Y"));
                }
            }
        }
        for (var n = 0; n < 4; n++) {
            final var outputs = run("decoder-2to4", Map.of("A0", n & 1, "A1", n >> 1));
            for (var k = 0; k < 4; k++) {
                assertEquals(k == n ? 1 : 0, outputs.get("Y" + k));
            }
        }
        for (var n = 0; n < 8; n++) {
            final var outputs = run("decoder-3to8", Map.of("A0", n & 1, "A1", n >> 1 & 1, "A2", n >> 2));
            for (var k = 0; k < 8; k++) {
                assertEquals(k == n ? 1 : 0, outputs.get("Y" + k));
            }
        }
    }

    @Test
    void latchesKeepTheirState() throws CompileException {
        final var nor = new Tester("rs-latch-nor");
        assertEquals(Map.of("Q", 1, "nQ", 0), nor.apply(Map.of("S", 1, "R", 0)));
        assertEquals(Map.of("Q", 1, "nQ", 0), nor.apply(Map.of("S", 0, "R", 0)));
        assertEquals(Map.of("Q", 0, "nQ", 1), nor.apply(Map.of("S", 0, "R", 1)));
        assertEquals(Map.of("Q", 0, "nQ", 1), nor.apply(Map.of("S", 0, "R", 0)));

        final var nand = new Tester("rs-latch-nand");
        assertEquals(Map.of("Q", 1, "nQ", 0), nand.apply(Map.of("nS", 0, "nR", 1)));
        assertEquals(Map.of("Q", 1, "nQ", 0), nand.apply(Map.of("nS", 1, "nR", 1)));
        assertEquals(Map.of("Q", 0, "nQ", 1), nand.apply(Map.of("nS", 1, "nR", 0)));
        assertEquals(Map.of("Q", 0, "nQ", 1), nand.apply(Map.of("nS", 1, "nR", 1)));

        final var latch = new Tester("d-latch");
        assertEquals(Map.of("Q", 1, "nQ", 0), latch.apply(Map.of("D", 1, "E", 1)));
        assertEquals(Map.of("Q", 1, "nQ", 0), latch.apply(Map.of("D", 0, "E", 0)));
        assertEquals(Map.of("Q", 0, "nQ", 1), latch.apply(Map.of("D", 0, "E", 1)));
    }

    @Test
    void theFlipFlopTakesDOnTheRisingEdgeAndResets() throws CompileException {
        final var flipFlop = new Tester("d-flipflop");
        assertEquals(Map.of("Q", 0, "nQ", 1), flipFlop.apply(Map.of("D", 1, "C", 0, "R", 1)));
        assertEquals(0, flipFlop.apply(Map.of("D", 1, "C", 0, "R", 0)).get("Q"));
        assertEquals(1, flipFlop.apply(Map.of("D", 1, "C", 1, "R", 0)).get("Q"));
        assertEquals(1, flipFlop.apply(Map.of("D", 0, "C", 1, "R", 0)).get("Q"));
        assertEquals(1, flipFlop.apply(Map.of("D", 0, "C", 0, "R", 0)).get("Q"));
        assertEquals(Map.of("Q", 0, "nQ", 1), flipFlop.apply(Map.of("D", 0, "C", 1, "R", 0)));
        assertEquals(0, flipFlop.apply(Map.of("D", 1, "C", 0, "R", 0)).get("Q"));
        assertEquals(1, flipFlop.apply(Map.of("D", 1, "C", 1, "R", 0)).get("Q"));
        assertEquals(0, flipFlop.apply(Map.of("D", 1, "C", 1, "R", 1)).get("Q"));
    }

    @Test
    void theToggleFlipFlopTogglesOnTheFallingEdge() throws CompileException {
        final var flipFlop = new Tester("t-flipflop");
        assertEquals(0, flipFlop.apply(Map.of("T", 1, "C", 1, "R", 1)).get("Q"));
        assertEquals(0, flipFlop.apply(Map.of("T", 1, "C", 1, "R", 0)).get("Q"));
        assertEquals(1, flipFlop.apply(Map.of("T", 1, "C", 0, "R", 0)).get("Q"));
        assertEquals(1, flipFlop.apply(Map.of("T", 1, "C", 1, "R", 0)).get("Q"));
        assertEquals(0, flipFlop.apply(Map.of("T", 1, "C", 0, "R", 0)).get("Q"));
        assertEquals(0, flipFlop.apply(Map.of("T", 0, "C", 1, "R", 0)).get("Q"));
        assertEquals(0, flipFlop.apply(Map.of("T", 0, "C", 0, "R", 0)).get("Q"));
    }

    @Test
    void theCountersCountPulses() throws CompileException {
        final var binary = new Tester("counter-4bit");
        final var decade = new Tester("decade-counter");
        binary.apply(Map.of("C", 0, "R", 1));
        decade.apply(Map.of("C", 0, "R", 1));
        for (var pulse = 0; pulse < 20; pulse++) {
            assertEquals(pulse % 16, count(binary.apply(Map.of("C", 0, "R", 0))), "binary " + pulse);
            assertEquals(pulse % 10, count(decade.apply(Map.of("C", 0, "R", 0))), "decade " + pulse);
            binary.apply(Map.of("C", 1, "R", 0));
            decade.apply(Map.of("C", 1, "R", 0));
        }
        assertEquals(0, count(binary.apply(Map.of("C", 0, "R", 1))));
    }

    @Test
    void theSynchronousCounterCountsWhileEnabled() throws CompileException {
        final var counter = new Tester("counter-3bit-sync");
        counter.apply(Map.of("C", 0, "E", 1, "R", 1));
        for (var pulse = 0; pulse < 10; pulse++) {
            final var outputs = counter.apply(Map.of("C", 1, "E", 1, "R", 0));
            assertEquals(pulse % 8, outputs.get("Q0") | outputs.get("Q1") << 1 | outputs.get("Q2") << 2,
                    "pulse " + pulse);
            // it counts on the falling edge
            counter.apply(Map.of("C", 0, "E", 1, "R", 0));
        }
        // 10 pulses: at 2; without enable it stays there
        counter.apply(Map.of("C", 1, "E", 0, "R", 0));
        final var held = counter.apply(Map.of("C", 0, "E", 0, "R", 0));
        assertEquals(2, held.get("Q0") | held.get("Q1") << 1 | held.get("Q2") << 2);
    }

    @Test
    void theRegisterTakesOverItsInputsOnTheRisingEdge() throws CompileException {
        final var register = new Tester("register-5");
        register.apply(Map.of("C", 0, "R", 1, "D0", 0, "D1", 0, "D2", 0, "D3", 0, "D4", 0));
        final var before = register.apply(Map.of("C", 0, "R", 0, "D0", 1, "D1", 0, "D2", 1, "D3", 1, "D4", 0));
        assertEquals(List.of(0, 0, 0, 0, 0), List.of(before.get("Q0"), before.get("Q1"), before.get("Q2"),
                before.get("Q3"), before.get("Q4")));
        final var after = register.apply(Map.of("C", 1, "R", 0, "D0", 1, "D1", 0, "D2", 1, "D3", 1, "D4", 0));
        assertEquals(List.of(1, 0, 1, 1, 0), List.of(after.get("Q0"), after.get("Q1"), after.get("Q2"),
                after.get("Q3"), after.get("Q4")));
    }

    @Test
    void theTrafficLightDecoderFollowsThePlan() throws CompileException {
        // state: cars red, yellow, green; pedestrians red, green; state 0; state 3
        final var expected = List.of("0011010", "0101000", "1001000", "1000101", "1000100", "1001000",
                "1101000", "0011000");
        final var decoder = new Tester("traffic-light-decoder");
        for (var state = 0; state < 8; state++) {
            final var outputs = decoder.apply(Map.of("Q0", state & 1, "Q1", state >> 1 & 1, "Q2", state >> 2));
            final var lights = new StringBuilder();
            for (final var output : List.of("R1", "Y1", "G1", "R2", "G2", "Z", "T")) {
                lights.append(outputs.get(output));
            }
            assertEquals(expected.get(state), lights.toString(), "state " + state);
        }
    }

    @Test
    void theDecoderShowsDigitsAndBlanksEverythingElse() throws CompileException {
        // segments a to g of the digits 0 to 9
        final var digits = List.of("1111110", "0110000", "1101101", "1111001", "0110011", "1011011", "1011111",
                "1110000", "1111111", "1111011");
        final var tester = new Tester("bcd-to-7seg");
        for (var n = 0; n < 16; n++) {
            final var outputs = tester.apply(Map.of("A", n & 1, "B", n >> 1 & 1, "C", n >> 2 & 1, "D", n >> 3));
            final var segments = new StringBuilder();
            for (final var segment : List.of("a", "b", "c", "d", "e", "f", "g")) {
                segments.append(outputs.get(segment));
            }
            assertEquals(n < 10 ? digits.get(n) : "0000000", segments.toString(), "digit " + n);
        }
    }

    private static int count(final Map<String, Integer> outputs) {
        return outputs.get("Q0") | outputs.get("Q1") << 1 | outputs.get("Q2") << 2 | outputs.get("Q3") << 3;
    }

    private static Map<String, Integer> run(final String id, final Map<String, Integer> inputs)
            throws CompileException {
        return new Tester(id).apply(inputs);
    }

    /// Puts a library circuit on a board with a switch on every input and reads its outputs.
    private static final class Tester {

        private final Simulation simulation;
        private final Map<String, String> outputs = new HashMap<>();

        Tester(final String id) throws CompileException {
            final var circuit = LIBRARY.find(id).orElseThrow();
            final var components = new ArrayList<Component>();
            final var wires = new ArrayList<Wire>();
            components.add(Component.of("x", circuit.id(), 10, 0));
            for (final var component : circuit.components()) {
                final var name = component.properties().get("name");
                if (component.type().equals("input-pin")) {
                    components.add(Component.of("sw" + name, "switch", 0, 2 * components.size()));
                    wires.add(Wire.of("sw" + name + ".Y", "x." + name));
                } else if (component.type().equals("output-pin")) {
                    this.outputs.put(name, "x." + name);
                }
            }
            final var main = new Circuit("main", "Main", components, List.of(), wires);
            final var compilation = new Compiler(LIBRARY).compile(new Project("main", List.of(main)));
            assertTrue(compilation.openInputs().isEmpty(), id + ": " + compilation.openInputs());
            this.simulation = new Simulation(compilation.netlist(), 1);
            this.outputs.replaceAll((_, pin) -> compilation.net(pin).orElseThrow().name());
            this.simulation.runUntilSettled();
        }

        Map<String, Integer> apply(final Map<String, Integer> inputs) {
            inputs.forEach((name, value) -> this.simulation.set("sw" + name, value == 1 ? Logic.ONE : Logic.ZERO));
            this.simulation.runUntil(this.simulation.time() + 1);
            this.simulation.runUntilSettled();
            final var values = new HashMap<String, Integer>();
            this.outputs.forEach((name, net) -> {
                final var value = this.simulation.value(net);
                assertTrue(value != Logic.UNKNOWN, name + " is unknown");
                values.put(name, value == Logic.ONE ? 1 : 0);
            });
            return values;
        }
    }

    private record Box(String id, int x, int y, int right, int bottom) {
    }

    private static List<Box> boxes(final Circuit circuit) {
        return circuit.components().stream().map(component -> {
            final var footprint = footprint(component);
            return new Box(component.id(), component.x(), component.y(), component.x() + footprint.width(),
                    component.y() + footprint.height());
        }).toList();
    }

    private static Footprint footprint(final Component component) {
        final Optional<Circuit> definition = component.type().startsWith(Component.LIBRARY_PREFIX)
                ? LIBRARY.find(component.type().substring(Component.LIBRARY_PREFIX.length()))
                : Optional.empty();
        return Footprint.of(component, definition);
    }

    private static List<Point> points(final Circuit circuit, final Wire wire) {
        final var points = new ArrayList<Point>();
        points.add(position(circuit, wire.from()));
        points.addAll(wire.points());
        points.add(position(circuit, wire.to()));
        return points;
    }

    private static Point position(final Circuit circuit, final Endpoint end) {
        return switch (end) {
            case Endpoint.PinEnd(final var componentId, final var pin) -> {
                final var component = circuit.components().stream().filter(c -> c.id().equals(componentId))
                        .findFirst().orElseThrow();
                final var pad = footprint(component).pad(pin).orElseThrow();
                yield new Point(component.x() + pad.x(), component.y() + pad.y());
            }
            case Endpoint.JunctionEnd(final var id) -> circuit.junctions().stream()
                    .filter(j -> j.id().equals(id)).map(j -> new Point(j.x(), j.y())).findFirst().orElseThrow();
        };
    }

    /// Returns every grid point from `a` to `b` on a straight segment.
    private static List<Point> cells(final Point a, final Point b) {
        final var cells = new ArrayList<Point>();
        final var steps = Math.max(Math.abs(b.x() - a.x()), Math.abs(b.y() - a.y()));
        for (var i = 0; i <= steps; i++) {
            cells.add(new Point(a.x() + Integer.signum(b.x() - a.x()) * i, a.y() + Integer.signum(b.y() - a.y()) * i));
        }
        return cells;
    }

    private static List<Point> edge(final Point a, final Point b) {
        return a.x() < b.x() || a.x() == b.x() && a.y() < b.y() ? List.of(a, b) : List.of(b, a);
    }

    /// Numbers the nets: wires that share an end belong to the same net.
    private static Map<String, Integer> nets(final Circuit circuit) {
        final var nets = new HashMap<String, Integer>();
        var next = 0;
        var changed = true;
        for (final var wire : circuit.wires()) {
            nets.putIfAbsent(wire.from().text(), next++);
            nets.putIfAbsent(wire.to().text(), next++);
        }
        while (changed) {
            changed = false;
            for (final var wire : circuit.wires()) {
                final var low = Math.min(nets.get(wire.from().text()), nets.get(wire.to().text()));
                changed |= nets.put(wire.from().text(), low) != low | nets.put(wire.to().text(), low) != low;
            }
        }
        return nets;
    }

    private static String text(final Wire wire) {
        return wire.from().text() + "–" + wire.to().text();
    }
}
