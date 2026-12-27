package name.ulbricht.nandscape.edit;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.Test;

import name.ulbricht.nandscape.compile.CircuitLibrary;
import name.ulbricht.nandscape.compile.Compiler;
import name.ulbricht.nandscape.edit.Editor.Outcome;
import name.ulbricht.nandscape.model.Circuit;
import name.ulbricht.nandscape.model.Component;
import name.ulbricht.nandscape.model.Endpoint;
import name.ulbricht.nandscape.model.Point;
import name.ulbricht.nandscape.model.Project;
import name.ulbricht.nandscape.model.Projects;
import name.ulbricht.nandscape.model.Wire;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EditorTest {

    @Test
    void gatesHaveTheirPadsOnTheGrid() {
        final var nand = Footprint.of(Component.of("u1", "nand", 0, 0), Optional.empty());
        assertEquals(6, nand.width());
        assertEquals(4, nand.height());
        assertEquals(List.of(new Footprint.Pad("A", 0, 1, false), new Footprint.Pad("B", 0, 3, false),
                new Footprint.Pad("Y", 6, 2, true)), nand.pads());

        final var wide = Footprint.of(Component.of("u2", "or", 0, 0).with("inputs", "3"), Optional.empty());
        assertEquals(6, wide.height());
        assertEquals(new Footprint.Pad("Y", 6, 3, true), wide.pad("Y").orElseThrow());

        final var chip = Footprint.of(Component.of("x1", "t-ff", 0, 0), Optional.of(Projects.toggleFlipFlop()));
        assertEquals(8, chip.width());
        assertEquals(List.of(new Footprint.Pad("C", 0, 1, false), new Footprint.Pad("Q", 8, 1, true)),
                chip.pads());
    }

    @Test
    void newComponentsGetDesignatorsAndRefuseOccupiedPlaces() {
        final var editor = empty();
        assertEquals(Optional.of("u1"), editor.place("nand", 10, 10));
        assertEquals(Optional.of("u2"), editor.place("nor", 20, 10));
        assertEquals(Optional.of("sw1"), editor.place("switch", 0, 0));
        assertEquals(Optional.empty(), editor.place("led", 12, 12));
        assertEquals(3, editor.circuit().components().size());
        assertEquals("u1", editor.componentAt(13.5, 11.2).orElseThrow().id());
        assertEquals(new Endpoint.PinEnd("u1", "Y"), editor.endpointAt(16.2, 11.9).orElseThrow());
        assertTrue(editor.endpointAt(14, 12).isEmpty());
    }

    @Test
    void wiresBetweenPadsRunAsZ() {
        final var editor = empty();
        editor.place("switch", 0, 0);
        editor.place("not", 10, 3);
        assertEquals(Outcome.DONE, editor.connect(pin("sw1.Y"), List.of(), pin("u1.A")));
        final var wire = editor.circuit().wires().getFirst();
        assertEquals(List.of(new Point(4, 1), new Point(7, 1), new Point(7, 5), new Point(10, 5)),
                editor.route(wire));
        assertEquals(Optional.of(wire), editor.wireAt(7.2, 3));
        assertEquals(Optional.of(wire), editor.wireAt(5, 1.1));
        assertTrue(editor.wireAt(5, 3).isEmpty());
    }

    @Test
    void fixedCornersAreKept() {
        final var route = WireRoute.between(new Point(0, 0), WireRoute.End.PAD,
                List.of(new Point(5, 8), new Point(9, 8)), new Point(12, 3), WireRoute.End.PAD);
        assertEquals(List.of(new Point(0, 0), new Point(5, 0), new Point(5, 8), new Point(9, 8), new Point(9, 3),
                new Point(12, 3)), route);
    }

    @Test
    void twoDriversAreRefused() {
        final var editor = empty();
        editor.place("switch", 0, 0);
        editor.place("switch", 0, 4);
        editor.place("led", 10, 2);
        assertEquals(Outcome.DONE, editor.connect(pin("sw1.Y"), List.of(), pin("d1.A")));
        assertEquals(Outcome.TWO_DRIVERS, editor.connect(pin("sw2.Y"), List.of(), pin("d1.A")));
        assertEquals(Outcome.TWO_DRIVERS, editor.connect(pin("sw2.Y"), List.of(), pin("sw1.Y")));
        assertEquals(Outcome.SAME_END, editor.connect(pin("d1.A"), List.of(), pin("d1.A")));
        assertEquals(1, editor.circuit().wires().size());
    }

    @Test
    void connectingToAWireSplitsItWithAJunction() {
        final var editor = empty();
        editor.place("switch", 0, 0);
        editor.place("led", 20, 0);
        editor.place("led", 20, 6);
        editor.connect(pin("sw1.Y"), List.of(), pin("d1.A"));

        assertEquals(Outcome.DONE, editor.connectToWire(pin("d2.A"), List.of(new Point(10, 7)),
                editor.circuit().wires().getFirst(), 9.8, 1.2));

        final var circuit = editor.circuit();
        assertEquals(1, circuit.junctions().size());
        final var junction = circuit.junctions().getFirst();
        assertEquals(new Point(10, 1), new Point(junction.x(), junction.y()));
        assertEquals(3, circuit.wires().size());
        final var end = new Endpoint.JunctionEnd(junction.id());
        assertEquals(new Wire(pin("sw1.Y"), end, List.of()), circuit.wires().get(0));
        assertEquals(new Wire(end, pin("d1.A"), List.of()), circuit.wires().get(1));
        assertEquals(List.of(new Point(20, 7), new Point(10, 7), new Point(10, 1)),
                editor.route(circuit.wires().get(2)));
    }

    @Test
    void movingKeepsWiresConnectedAndRefusesOverlaps() {
        final var editor = empty();
        editor.place("switch", 0, 0);
        editor.place("not", 10, 0);
        editor.place("not", 10, 10);
        editor.connect(pin("sw1.Y"), List.of(), pin("u1.A"));

        assertEquals(Outcome.OCCUPIED, editor.move(Set.of("u1"), 0, 8));
        assertEquals(Outcome.DONE, editor.move(Set.of("u1"), 2, 3));
        final var route = editor.route(editor.circuit().wires().getFirst());
        assertEquals(new Point(4, 1), route.getFirst());
        assertEquals(new Point(12, 5), route.getLast());
    }

    @Test
    void deletingAComponentRemovesItsWiresAndLonelyJunctions() {
        final var editor = switchWithTwoLeds();

        editor.delete(Set.of("sw1"), Set.of());
        assertEquals(2, editor.circuit().wires().size());
        assertEquals(1, editor.circuit().junctions().size());

        editor.delete(Set.of(), Set.copyOf(editor.circuit().wires()));
        assertTrue(editor.circuit().wires().isEmpty());
        assertTrue(editor.circuit().junctions().isEmpty());
        assertEquals(2, editor.circuit().components().size());
    }

    @Test
    void rubberBandFindsWhatLiesInside() {
        final var editor = empty();
        editor.place("switch", 0, 0);
        editor.place("not", 10, 0);
        assertEquals(Set.of("sw1"), editor.idsInside(-1, -1, 5, 3));
        assertEquals(Set.of("sw1", "u1"), editor.idsInside(17, 5, -1, -1));
        assertFalse(editor.idsInside(1, 1, 3, 3).contains("sw1"));
    }

    @Test
    void probeNamesAreUniqueAmongProbesButMayRepeatAPinName() {
        final var editor = empty();
        final var pin = editor.place("output-pin", 0, 0).orElseThrow();
        final var first = editor.place("probe", 0, 6).orElseThrow();
        final var second = editor.place("probe", 0, 12).orElseThrow();
        assertEquals(Outcome.DONE, editor.setProperty(pin, "name", "Q"));

        assertEquals(Outcome.DONE, editor.setProperty(first, "name", "Q"));
        assertEquals(Outcome.INVALID, editor.setProperty(second, "name", "Q"));
        // the id is the name of a probe without one
        assertEquals(Outcome.INVALID, editor.setProperty(first, "name", second));
        assertEquals(Outcome.DONE, editor.setProperty(second, "name", "Q1"));
    }

    @Test
    void romsAndMatricesGetPinsFromTheirProperties() {
        final var editor = empty();
        assertEquals(Optional.of("rom1"), editor.place("rom", 0, 0));
        assertEquals(Optional.of("ds1"), editor.place("dot-matrix", 20, 0));
        final var rom = editor.footprint(component(editor, "rom1"));
        assertEquals(List.of("A0", "A1", "A2", "A3", "D0", "D1", "D2", "D3"),
                rom.pads().stream().map(Footprint.Pad::pin).toList());
        final var matrix = editor.footprint(component(editor, "ds1"));
        assertEquals(12, matrix.pads().size());
        assertEquals(new Footprint.Pad("C0", 0, 8, false), matrix.pad("C0").orElseThrow());

        assertEquals(Outcome.DONE, editor.setProperty("ds1", "size", "8x8"));
        assertEquals(16, editor.footprint(component(editor, "ds1")).pads().size());
        assertEquals(Outcome.INVALID, editor.setProperty("ds1", "size", "6x6"));
    }

    @Test
    void romContentIsNormalizedAndCutWhenTheRomShrinks() {
        final var editor = empty();
        editor.place("rom", 0, 0);
        assertEquals(Outcome.DONE, editor.setProperty("rom1", "data-bits", "8"));
        assertEquals(Outcome.DONE, editor.setProperty("rom1", "content", "0f 1 0 E0"));
        assertEquals("0F 01 00 E0", content(editor));
        assertEquals(Outcome.INVALID, editor.setProperty("rom1", "content", "0f 1x"));
        assertEquals(Outcome.DONE, editor.setProperty("rom1", "data-bits", "2"));
        assertEquals("03 01", content(editor));
        assertEquals(Outcome.DONE, editor.setProperty("rom1", "address-bits", "1"));
        assertEquals(Outcome.DONE, editor.setProperty("rom1", "content", "00"));
        assertTrue(component(editor, "rom1").property("content").isEmpty());
    }

    @Test
    void invalidRomContentSurvivesOtherChanges() {
        final var rom = new Component("rom1", "rom", 0, 0, Map.of("content", "0E 1G"));
        final var editor = editorOf(rom);
        assertEquals(Outcome.DONE, editor.setProperty("rom1", "delay", "5"));
        assertEquals("0E 1G", content(editor));
    }

    @Test
    void romContentIsNotCutByInvalidBits() {
        final var words = "01 02 03 04 05 06 07 08 09 0A 0B 0C 0D 0E 0F 10 11 FF";
        final var rom = new Component("rom1", "rom", 0, 0, Map.of("address-bits", "seven", "content", words));
        final var editor = editorOf(rom);
        assertEquals(Outcome.DONE, editor.setProperty("rom1", "delay", "5"));
        assertEquals(words, content(editor));
    }

    private static Component component(final Editor editor, final String id) {
        return editor.circuit().component(id).orElseThrow();
    }

    private static String content(final Editor editor) {
        return component(editor, "rom1").property("content").orElse("");
    }

    @Test
    void propertiesAreCheckedAndDefaultsAreNotStored() {
        final var editor = empty();
        editor.place("nand", 0, 0);
        editor.place("switch", 0, 8);
        editor.place("led", 20, 4);
        editor.connect(pin("u1.Y"), List.of(), pin("d1.A"));

        assertEquals(Outcome.DONE, editor.setProperty("u1", "delay", " 12 "));
        assertEquals(Optional.of("12"), component(editor, "u1").property("delay"));
        assertEquals(Outcome.DONE, editor.setProperty("u1", "delay", "1"));
        assertTrue(component(editor, "u1").properties().isEmpty());
        assertEquals(Outcome.INVALID, editor.setProperty("u1", "delay", "0"));
        assertEquals(Outcome.INVALID, editor.setProperty("u1", "initial", "1"));
        assertEquals(Outcome.INVALID, editor.setProperty("nothing", "delay", "3"));
    }

    @Test
    void anInputThatDisappearsTakesItsWireWithIt() {
        final var editor = empty();
        editor.place("nand", 0, 0);
        editor.place("switch", 0, 8);
        editor.place("led", 20, 4);
        editor.connect(pin("u1.Y"), List.of(), pin("d1.A"));

        // three inputs make the gate 6 rows high, which still leaves room above the switch
        assertEquals(Outcome.DONE, editor.setProperty("u1", "inputs", "3"));
        assertEquals(8, component(editor, "sw1").y());
        editor.connect(pin("sw1.Y"), List.of(), pin("u1.C"));
        assertEquals(2, editor.circuit().wires().size());
        // back to two inputs: the wire to C goes
        assertEquals(Outcome.DONE, editor.setProperty("u1", "inputs", "2"));
        assertEquals(1, editor.circuit().wires().size());
    }

    @Test
    void aGrowingGateMovesEverythingBelowItDown() {
        final var editor = empty();
        editor.place("and", 0, 0);
        editor.place("switch", 0, 6);
        editor.place("led", 20, 1);
        editor.place("led", 20, 10);
        editor.connect(pin("u1.Y"), List.of(new Point(14, 2), new Point(14, 11)), pin("d2.A"));
        editor.connect(pin("u1.Y"), List.of(), pin("d1.A"));

        // four inputs make the gate 8 rows high: everything below row 4 moves down by 4 rows
        assertEquals(Outcome.DONE, editor.setProperty("u1", "inputs", "4"));
        final var circuit = editor.circuit();
        assertEquals(10, circuit.component("sw1").orElseThrow().y());
        assertEquals(14, circuit.component("d2").orElseThrow().y());
        assertEquals(1, circuit.component("d1").orElseThrow().y());
        final var corners = circuit.wires().stream().filter(w -> w.to().text().equals("d2.A")).findFirst()
                .orElseThrow().points();
        assertEquals(List.of(new Point(14, 2), new Point(14, 15)), corners);

        // shrinking moves nothing back
        assertEquals(Outcome.DONE, editor.setProperty("u1", "inputs", "2"));
        assertEquals(10, component(editor, "sw1").y());
    }

    @Test
    void copiesArePastedWithNewIds() {
        final var editor = switchWithTwoLeds();

        final var fragment = editor.copy(Set.of("sw1", "d1", "d2", "j1"), Set.of());
        assertEquals(3, fragment.components().size());
        assertEquals(3, fragment.wires().size());
        assertEquals(fragment, Fragment.of(fragment.toCircuit()));
        assertEquals(Optional.empty(), editor.paste(fragment, 1, 1));

        final var ids = editor.paste(fragment, 0, 10).orElseThrow();
        assertEquals(Set.of("sw2", "d3", "d4", "j2"), ids);
        final var circuit = editor.circuit();
        assertEquals(6, circuit.wires().size());
        assertTrue(circuit.wires().contains(new Wire(pin("sw2.Y"), new Endpoint.JunctionEnd("j2"), List.of())));
        assertEquals(11, circuit.junction("j2").orElseThrow().y());

        // only wires with both ends copied come along
        assertTrue(editor.copy(Set.of("sw1", "d1"), Set.of()).wires().isEmpty());
    }

    @Test
    void newCircuitsGetIdsFromTheirNames() {
        final var editor = empty();
        assertEquals("half-adder", editor.addCircuit(" Half adder "));
        assertEquals("half-adder-2", editor.addCircuit("Half adder"));
        assertEquals("circuit-nand", editor.addCircuit("NAND"));
        assertEquals("circuit-4-bit", editor.addCircuit("4 bit"));
        assertEquals("circuit", editor.addCircuit("?"));
        assertEquals("Half adder", editor.project().circuit("half-adder").orElseThrow().name());
        assertEquals("main", editor.circuit().id());
    }

    @Test
    void aCircuitCannotContainItself() {
        final var project = new Project("main", List.of(
                new Circuit("main", "Main", List.of(), List.of(), List.of()),
                new Circuit("a", "A", List.of(Component.of("x1", "b", 0, 0)), List.of(), List.of()),
                new Circuit("b", "B", List.of(), List.of(), List.of())));
        final var onB = new Editor(project, "b", CircuitLibrary.EMPTY);
        assertTrue(onB.wouldContainItself("b"));
        assertTrue(onB.wouldContainItself("a"));
        assertFalse(onB.wouldContainItself("nand"));
        assertFalse(new Editor(project, "a", CircuitLibrary.EMPTY).wouldContainItself("b"));
        assertFalse(new Editor(project, "main", CircuitLibrary.EMPTY).wouldContainItself("a"));
    }

    @Test
    void aSelectionBecomesASubCircuitWithPinsWhereWiresCrossItsBorder() throws Exception {
        final var editor = empty();
        editor.place("switch", 0, 0);
        editor.place("switch", 0, 4);
        editor.place("nand", 10, 0);
        editor.place("not", 20, 0);
        editor.place("led", 30, 0);
        editor.connect(pin("sw1.Y"), List.of(), pin("u1.A"));
        editor.connect(pin("sw2.Y"), List.of(), pin("u1.B"));
        editor.connect(pin("u1.Y"), List.of(), pin("u2.A"));
        editor.connect(pin("u2.Y"), List.of(), pin("d1.A"));

        assertEquals(Optional.of("x1"), editor.extract(Set.of("u1", "u2", "sw9"), "Inverted AND"));
        final var main = editor.circuit();
        assertEquals(Set.of("sw1", "sw2", "d1", "x1"), Set.copyOf(main.components().stream().map(Component::id)
                .toList()));
        assertEquals(Component.of("x1", "inverted-and", 10, 0), main.component("x1").orElseThrow());
        assertEquals(Set.of(new Wire(pin("sw1.Y"), pin("x1.I1"), List.of()),
                new Wire(pin("sw2.Y"), pin("x1.I2"), List.of()), new Wire(pin("x1.O1"), pin("d1.A"), List.of())),
                Set.copyOf(main.wires()));

        final var inside = editor.project().circuit("inverted-and").orElseThrow();
        assertEquals("Inverted AND", inside.name());
        assertEquals(List.of("I1", "I2"), inside.inputPins().stream().map(Circuit::pinName).toList());
        assertEquals(List.of("O1"), inside.outputPins().stream().map(Circuit::pinName).toList());
        assertEquals(Component.of("u1", "nand", 10, 2), inside.component("u1").orElseThrow());
        assertEquals(4, inside.wires().size());
        assertTrue(inside.wires().contains(new Wire(pin("u1.Y"), pin("u2.A"), List.of())));

        // the flattened circuit still has both switches, the NAND and the NOT
        final var compiled = new Compiler(CircuitLibrary.EMPTY).compile(editor.project());
        assertEquals(Set.of("sw1", "sw2", "x1/u1", "x1/u2"), Set.copyOf(compiled.netlist().primitives().stream()
                .map(p -> p.path()).toList()));
        assertTrue(compiled.openInputs().isEmpty());

        // nothing to move, or no room for the instance
        assertEquals(Optional.empty(), editor.extract(Set.of("nothing"), "Empty"));
    }

    @Test
    void wiresAtAnInstanceFollowItsPinsWhenTheyAreRenamedOrDeleted() throws Exception {
        final var outer = empty();
        outer.place("switch", 0, 0);
        outer.place("switch", 0, 4);
        outer.place("nand", 10, 0);
        outer.place("led", 30, 0);
        outer.connect(pin("sw1.Y"), List.of(), pin("u1.A"));
        outer.connect(pin("sw2.Y"), List.of(), pin("u1.B"));
        outer.connect(pin("u1.Y"), List.of(), pin("d1.A"));
        outer.extract(Set.of("u1"), "Gate");

        final var inner = new Editor(outer.project(), "gate", CircuitLibrary.EMPTY);
        assertEquals(Outcome.DONE, inner.setProperty("p1", "name", "A"));
        assertTrue(inner.project().circuit("main").orElseThrow().wires()
                .contains(new Wire(pin("sw1.Y"), pin("x1.A"), List.of())));
        // two pins with the same name could not be told apart
        assertEquals(Outcome.INVALID, inner.setProperty("p2", "name", "A"));

        inner.delete(Set.of("p3"), Set.of());
        final var main = inner.project().circuit("main").orElseThrow();
        assertEquals(Set.of(new Wire(pin("sw1.Y"), pin("x1.A"), List.of()),
                new Wire(pin("sw2.Y"), pin("x1.I2"), List.of())), Set.copyOf(main.wires()));
        // the project still compiles: no wire ends at a pin that is gone
        new Compiler(CircuitLibrary.EMPTY).compile(inner.project());
    }

    @Test
    void pastedWiresAtPinsThatAnInstanceDoesNotHaveHereAreLeftOut() throws Exception {
        final var editor = empty();
        editor.place("switch", 0, 0);
        editor.place("not", 10, 0);
        editor.place("led", 30, 0);
        editor.connect(pin("sw1.Y"), List.of(), pin("u1.A"));
        editor.connect(pin("u1.Y"), List.of(), pin("d1.A"));
        editor.extract(Set.of("u1"), "Gate");
        // copied from another project, where the circuit "gate" has a pin I9
        final var fragment = new Fragment(List.of(Component.of("sw1", "switch", 0, 0),
                Component.of("x1", "gate", 10, 0), Component.of("d1", "led", 30, 0)), List.of(),
                List.of(new Wire(pin("sw1.Y"), pin("x1.I9"), List.of()),
                        new Wire(pin("x1.O1"), pin("d1.A"), List.of())));

        final var ids = editor.paste(fragment, 0, 20).orElseThrow();
        assertEquals(3, ids.size());
        final var wires = editor.circuit().wires();
        assertTrue(wires.contains(new Wire(pin("x2.O1"), pin("d2.A"), List.of())));
        assertEquals(3, wires.size());
        new Compiler(CircuitLibrary.EMPTY).compile(editor.project());
    }

    @Test
    void twoDriversAreRefusedAlsoInACircuitThatNoOtherUses() {
        final var main = empty();
        final var id = main.addCircuit("Unused");
        final var editor = new Editor(main.project(), id, CircuitLibrary.EMPTY);
        editor.place("switch", 0, 0);
        editor.place("switch", 0, 4);
        assertEquals(Outcome.TWO_DRIVERS, editor.connect(pin("sw1.Y"), List.of(), pin("sw2.Y")));
        assertTrue(editor.circuit().wires().isEmpty());
    }

    private static Editor empty() {
        return editorOf();
    }

    private static Editor editorOf(final Component... components) {
        return new Editor(new Project("main", List.of(new Circuit("main", "Main", List.of(components), List.of(),
                List.of()))), "main", CircuitLibrary.EMPTY);
    }

    /// Returns a switch that drives two LEDs, with a junction at (10, 1).
    private static Editor switchWithTwoLeds() {
        final var editor = empty();
        editor.place("switch", 0, 0);
        editor.place("led", 20, 0);
        editor.place("led", 20, 6);
        editor.connect(pin("sw1.Y"), List.of(), pin("d1.A"));
        editor.connectToWire(pin("d2.A"), List.of(), editor.circuit().wires().getFirst(), 10, 1);
        return editor;
    }

    private static Endpoint pin(final String text) {
        return Endpoint.parse(text);
    }
}
