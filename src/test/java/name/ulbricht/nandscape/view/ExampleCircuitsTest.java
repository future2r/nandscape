package name.ulbricht.nandscape.view;

import java.util.HashSet;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import name.ulbricht.nandscape.edit.Footprint;
import name.ulbricht.nandscape.model.Component;
import name.ulbricht.nandscape.model.Endpoint;
import name.ulbricht.nandscape.model.PrimitiveType;
import name.ulbricht.nandscape.sim.Logic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/// Tests the function of the examples that are operated with switches and buttons and of the running light.
@ExtendWith(EnglishLocale.class)
class ExampleCircuitsTest {

    /// The segments a to g of the digits 0 to F.
    private static final List<String> DIGITS = List.of("1111110", "0110000", "1101101", "1111001", "0110011",
            "1011011", "1011111", "1110000", "1111111", "1111011", "1110111", "0011111", "1001110", "0111101",
            "1001111", "1000111");

    private final AtomicLong clock = new AtomicLong(1_000_000_000L);
    private final MainViewModel viewModel = new MainViewModel(this.clock::get);
    private final BoardViewModel board = this.viewModel.board();

    @ParameterizedTest
    @ValueSource(strings = {"hex-display", "hex-display-rom"})
    void theDisplayShowsTheNumberOfTheSwitches(final String example) {
        run(example);
        for (var number = 0; number < DIGITS.size(); number++) {
            set(1, 4, number);
            advance();
            assertEquals(DIGITS.get(number), segments(), "number " + number);
        }
    }

    @Test
    void theHexDisplayUsesOnlyNotAndGatesWithTwoInputs() {
        this.viewModel.openExample("hex-display");
        final var circuit = this.board.project().mainCircuit().orElseThrow();
        for (final var component : circuit.components()) {
            final var type = component.primitive().orElseThrow();
            if (type.isGate()) {
                assertTrue(List.of(PrimitiveType.NOT, PrimitiveType.AND, PrimitiveType.OR).contains(type),
                        component.id());
                assertEquals(type == PrimitiveType.NOT ? 1 : 2, Footprint.gateInputs(component), component.id());
            }
        }
    }

    @Test
    void fourNandGatesActLikeAnXor() {
        run("xor-from-nand");
        for (var inputs = 0; inputs < 4; inputs++) {
            set(1, 2, inputs);
            advance();
            final var expected = inputs == 1 || inputs == 2 ? "1" : "0";
            assertEquals(expected + expected, values("d1.A", "d2.A"), "inputs " + inputs);
        }
    }

    @Test
    void theAdderSubtractsWhenSwitched() {
        run("adder-subtractor");
        for (var subtract = 0; subtract < 2; subtract++) {
            set(9, 1, subtract);
            for (var a = 0; a < 16; a++) {
                set(1, 4, a);
                for (var b = 0; b < 16; b++) {
                    set(5, 4, b);
                    advance();
                    // Co is the carry of the sum, and 1 for a difference without borrow
                    final var expected = subtract == 1 ? a - b + 16 : a + b;
                    assertEquals(expected, Integer.parseInt(values("d5.A", "d4.A", "d3.A", "d2.A", "d1.A"), 2),
                            a + (subtract == 1 ? " - " : " + ") + b);
                }
            }
        }
    }

    @Test
    void oneLightRunsThroughTheShiftRegister() {
        this.viewModel.openExample("shift-register");
        final var lights = List.of("10000", "01000", "00100", "00010", "00001");
        var steps = 0;
        while (!lights.getFirst().equals(lights())) {
            this.board.step();
            steps++;
            assertTrue(steps < 10, "the light never starts");
        }
        for (var count = 0; count < 12; count++) {
            assertEquals(lights.get(count % 5), lights(), "count " + count);
            this.board.step();
            this.board.step();
        }
    }

    @Test
    void theDiceRollWhileTheButtonIsPressedAndThenShowANumber() {
        run("dice");
        // the lights in columns: left, center, right
        final var faces = List.of("0001000", "1000001", "1001001", "1010101", "1011101", "1110111");
        advance();
        assertEquals(faces.get(1), face());
        final var rolled = new HashSet<String>();
        for (var roll = 0; roll < 30; roll++) {
            press("bt1");
            advance(13 + roll);
            release("bt1");
            advance();
            final var face = face();
            assertTrue(faces.contains(face), face);
            advance(50);
            assertEquals(face, face());
            rolled.add(face);
        }
        assertEquals(faces.size(), rolled.size());
        assertRunning();
    }

    /// The button may change at any tick around an edge of the clock, which comes every 5 ms.
    @ParameterizedTest
    @ValueSource(longs = {5_000_000, 10_000_000})
    void theDiceEndureThatTheButtonChangesAtAClockEdge(final long edge) {
        final var faces = List.of("0001000", "1000001", "1001001", "1010101", "1011101", "1110111");
        for (var offset = -20; offset <= 20; offset++) {
            for (final var pressing : List.of(true, false)) {
                run("dice");
                if (!pressing) {
                    press("bt1");
                }
                // the simulation has already run for 10,000 ticks to settle
                advanceTicks(edge - 10_000 + offset);
                if (pressing) {
                    press("bt1");
                } else {
                    release("bt1");
                }
                advance(1);
                release("bt1");
                advance(20);
                assertRunning();
                assertTrue(faces.contains(face()), face() + " at " + offset);
            }
        }
    }

    /// In slow motion a click lasts only a few ticks.
    @Test
    void theLockTakesShortPresses() {
        for (var ticks = 0; ticks <= 80; ticks++) {
            run("combination-lock");
            for (final var button : List.of("bt2", "bt4", "bt1")) {
                press(button);
                advanceTicks(ticks);
                release(button);
                advance();
            }
            assertRunning();
            assertEquals("10", values("d3.A", "d4.A"), ticks + " ticks");
        }
    }

    @ParameterizedTest
    @CsvSource({"traffic-light, x1.Q", "staircase-light, x1.Q", "combination-lock, x4.S"})
    void aLatchEnduresTheShortestPresses(final String example, final String pin) {
        for (var ticks = 0; ticks <= 10; ticks++) {
            run(example);
            advance();
            press("bt1");
            advanceTicks(ticks);
            release("bt1");
            advanceTicks(3);
            // pressed again before the release has taken effect: the button ends up pressed
            press("bt1");
            advanceTicks(100);
            assertEquals("11", values("bt1.Y", pin), ticks + " ticks");
            release("bt1");
            advance();
            assertEquals("0", values("bt1.Y"), ticks + " ticks");
            assertRunning();
        }
    }

    @Test
    void theStaircaseLightGoesOutByItselfAndAPressExtendsIt() {
        run("staircase-light");
        advance(500);
        assertEquals("00", values("d1.A", "d2.A"));
        pressAndRelease("bt1");
        assertEquals("11", values("d1.A", "d2.A"));
        advance(6_000);
        assertEquals("11", values("d1.A", "d2.A"));
        pressAndRelease("bt2");
        advance(6_000);
        assertEquals("11", values("d1.A", "d2.A"));
        advance(3_000);
        assertEquals("00", values("d1.A", "d2.A"));
        advance(10_000);
        assertEquals("00", values("d1.A", "d2.A"));
        pressAndRelease("bt2");
        assertEquals("11", values("d1.A", "d2.A"));
        assertRunning();
    }

    @ParameterizedTest
    @CsvSource({"241, true", "3241, true", "2241, true", "24241, true", "2413, false", "2341, false", "421, false",
        "124, false", "2431, false", "24, false"})
    void theLockOpensOnlyWithTheRightSequence(final String buttons, final boolean open) {
        run("combination-lock");
        advance();
        assertEquals("01", values("d3.A", "d4.A"));
        for (final var button : buttons.split("")) {
            pressAndRelease("bt" + button);
        }
        assertEquals(open ? "10" : "01", values("d3.A", "d4.A"));
        assertRunning();
    }

    /// The simulation stops when a circuit oscillates.
    private void assertRunning() {
        assertTrue(this.board.runningProperty().get(), "the simulation has stopped");
    }

    private String face() {
        return values("d1.A", "d2.A", "d3.A", "d4.A", "d5.A", "d6.A", "d7.A");
    }

    private void pressAndRelease(final String id) {
        press(id);
        advance();
        release(id);
        advance();
    }

    private void press(final String id) {
        final var component = component(id);
        this.board.pressed(component.x() + 1.5, component.y() + 1, false);
    }

    private void release(final String id) {
        final var component = component(id);
        this.board.released(component.x() + 1.5, component.y() + 1);
    }

    private Component component(final String id) {
        return this.board.project().mainCircuit().orElseThrow().component(id).orElseThrow();
    }

    private String lights() {
        return values("d1.A", "d2.A", "d3.A", "d4.A", "d5.A");
    }

    private void run(final String example) {
        this.viewModel.openExample(example);
        if (!this.board.runningProperty().get()) {
            this.board.toggleRunning();
        }
    }

    private void advance() {
        advance(1);
    }

    private void advanceTicks(final long ticks) {
        this.clock.addAndGet(ticks);
        this.board.frame();
    }

    /// Lets time pass in frames of a millisecond.
    private void advance(final int milliseconds) {
        for (var i = 0; i < milliseconds; i++) {
            this.clock.addAndGet(1_000_000L);
            this.board.frame();
        }
    }

    /// Sets consecutive switches to a number, the lowest bit first.
    private void set(final int first, final int count, final int number) {
        for (var bit = 0; bit < count; bit++) {
            set("sw" + (first + bit), (number >> bit & 1) == 1 ? Logic.ONE : Logic.ZERO);
        }
    }

    private void set(final String id, final Logic value) {
        if (this.board.value(Endpoint.parse(id + ".Y")) != value) {
            press(id);
            release(id);
        }
    }

    private String segments() {
        return values("ds1.a", "ds1.b", "ds1.c", "ds1.d", "ds1.e", "ds1.f", "ds1.g");
    }

    private String values(final String... pins) {
        final var text = new StringBuilder();
        for (final var pin : pins) {
            text.append(this.board.value(Endpoint.parse(pin)) == Logic.ONE ? '1' : '0');
        }
        return text.toString();
    }
}
