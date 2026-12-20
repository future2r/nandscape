package name.ulbricht.nandscape.view;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import name.ulbricht.nandscape.compile.CircuitLibrary;
import name.ulbricht.nandscape.compile.CompileException;
import name.ulbricht.nandscape.compile.Compiler;
import name.ulbricht.nandscape.model.Circuit;
import name.ulbricht.nandscape.model.Component;
import name.ulbricht.nandscape.model.Project;
import name.ulbricht.nandscape.model.Wire;
import name.ulbricht.nandscape.sim.Logic;
import name.ulbricht.nandscape.sim.Simulation;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AfterglowTest {

    private static final long MILLISECOND = 1_000_000;

    private final Simulation simulation;
    private final Afterglow afterglow;

    /// A 5×7 matrix whose row 0 and column 0 come from switches; every other input is tied to 0.
    AfterglowTest() throws CompileException {
        final var components = new ArrayList<>(List.of(Component.of("row", "switch", 0, 0),
                Component.of("column", "switch", 0, 2), Component.of("zero", "constant", 0, 4),
                Component.of("ds1", "dot-matrix", 10, 0)));
        final var wires = new ArrayList<>(List.of(Wire.of("row.Y", "ds1.R0"),
                Wire.of("column.Y", "ds1.C0")));
        for (var row = 1; row < 7; row++) {
            wires.add(Wire.of("zero.Y", "ds1.R" + row));
        }
        for (var column = 1; column < 5; column++) {
            wires.add(Wire.of("zero.Y", "ds1.C" + column));
        }
        final var compilation = new Compiler(CircuitLibrary.EMPTY).compile(new Project("main",
                List.of(new Circuit("main", "Main", components, List.of(), wires))));
        this.simulation = new Simulation(compilation.netlist(), 1);
        this.simulation.set("column", Logic.ONE);
        this.simulation.runUntilSettled();
        this.afterglow = new Afterglow(compilation, this.simulation);
    }

    private void light(final long ticks) {
        this.simulation.set("row", Logic.ONE);
        this.simulation.runUntil(this.simulation.time() + ticks);
        this.simulation.set("row", Logic.ZERO);
        this.simulation.runUntil(this.simulation.time() + 1);
    }

    @Test
    void aDotLightsWhileItsRowAndColumnAreOne() {
        assertFalse(this.afterglow.glows("ds1", 0, 0, 0));
        this.simulation.set("row", Logic.ONE);
        this.simulation.runUntil(this.simulation.time() + 1);
        assertTrue(this.afterglow.glows("ds1", 0, 0, 0));
        assertFalse(this.afterglow.glows("ds1", 0, 1, 0));
        assertFalse(this.afterglow.glows("ds1", 1, 0, 0));
        assertFalse(this.afterglow.glows("other", 0, 0, 0));
    }

    @Test
    void aDotLitDuringAFrameGlowsTwentyMillisecondsOfWallClockTime() {
        light(Afterglow.MIN_LIT_TICKS);
        assertFalse(this.afterglow.glows("ds1", 0, 0, 0));
        this.afterglow.frame(100 * MILLISECOND);
        assertTrue(this.afterglow.glows("ds1", 0, 0, 100 * MILLISECOND));
        assertTrue(this.afterglow.glows("ds1", 0, 0, 119 * MILLISECOND));
        assertTrue(this.afterglow.isFading(119 * MILLISECOND));
        assertFalse(this.afterglow.glows("ds1", 0, 0, 120 * MILLISECOND));
        assertFalse(this.afterglow.isFading(120 * MILLISECOND));
        // a frame in which the dot stayed dark does not light it again
        this.afterglow.frame(130 * MILLISECOND);
        assertFalse(this.afterglow.glows("ds1", 0, 0, 130 * MILLISECOND));
    }

    @Test
    void aGlitchOfAFewTicksDoesNotGlow() {
        light(Afterglow.MIN_LIT_TICKS - 1);
        this.afterglow.frame(100 * MILLISECOND);
        assertFalse(this.afterglow.glows("ds1", 0, 0, 100 * MILLISECOND));
        // but a dot that is lit at the end of a frame glows, however short, as in slow motion
        this.simulation.set("row", Logic.ONE);
        this.simulation.runUntil(this.simulation.time() + 1);
        this.afterglow.frame(110 * MILLISECOND);
        this.simulation.set("row", Logic.ZERO);
        this.simulation.runUntil(this.simulation.time() + 1);
        assertTrue(this.afterglow.glows("ds1", 0, 0, 125 * MILLISECOND));
        this.afterglow.detach();
    }
}
