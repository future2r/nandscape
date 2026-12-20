package name.ulbricht.nandscape.sim;

import java.util.List;
import java.util.OptionalLong;

import org.junit.jupiter.api.Test;

import static name.ulbricht.nandscape.sim.Logic.ONE;
import static name.ulbricht.nandscape.sim.Logic.UNKNOWN;
import static name.ulbricht.nandscape.sim.Logic.ZERO;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RecorderTest {

    /// An inverter with a delay of 5 ticks, settled at tick 10.
    private static Simulation inverter() {
        final var simulation = new Simulation(Netlist.builder()
                .source("in", "in", ZERO)
                .gate("g", GateType.NOT, 5, "y", "in")
                .build(), 1);
        simulation.runUntil(10);
        return simulation;
    }

    private static void toggle(final Simulation simulation, final Logic value, final long until) {
        simulation.set("in", value);
        simulation.runUntil(until);
    }

    @Test
    void tracksFollowTheChangesOfTheirNets() {
        final var simulation = inverter();
        final var recorder = new Recorder(simulation, List.of(simulation.netlist().net("in"),
                simulation.netlist().net("y")), Recorder.DEFAULT_CAPACITY);
        toggle(simulation, ONE, 100);
        toggle(simulation, ZERO, 200);

        assertEquals(2, recorder.size());
        assertEquals(UNKNOWN, recorder.value(1, 9));
        assertEquals(ONE, recorder.value(1, 14));
        assertEquals(ZERO, recorder.value(1, 15));
        assertEquals(ONE, recorder.value(1, 105));
        assertEquals(List.of(new Recorder.Change(10, ONE), new Recorder.Change(15, ZERO),
                new Recorder.Change(105, ONE)), recorder.changes(1, 10, 200));
        assertEquals(List.of(new Recorder.Change(20, ZERO)), recorder.changes(1, 20, 104));
    }

    @Test
    void changesCloserThanTheResolutionAreMergedIntoABusyOne() {
        final var simulation = inverter();
        final var recorder = new Recorder(simulation, List.of(simulation.netlist().net("in")), 100);
        simulation.runUntil(100);
        toggle(simulation, ONE, 102);
        toggle(simulation, ZERO, 104);
        toggle(simulation, ONE, 300);
        toggle(simulation, ZERO, 400);

        // changes at 100, 102 and 104 lie within 10 ticks: one busy change ending at 1
        assertEquals(List.of(new Recorder.Change(10, ZERO), new Recorder.Change(100, ONE, true),
                new Recorder.Change(300, ZERO)), recorder.changes(0, 10, 400, 10));
        assertEquals(5, recorder.changes(0, 10, 400, 1).size());
    }

    @Test
    void aFullTrackForgetsItsOldestChanges() {
        final var simulation = inverter();
        final var recorder = new Recorder(simulation, List.of(simulation.netlist().net("in")), 3);
        for (var step = 1; step <= 5; step++) {
            toggle(simulation, step % 2 == 1 ? ONE : ZERO, step * 100L);
        }
        // changes at 10, 100, 200, 300 and 400: the last three are kept
        assertEquals(200, recorder.start(0));
        assertEquals(UNKNOWN, recorder.value(0, 199));
        assertEquals(ONE, recorder.value(0, 500));
        assertThrows(IllegalArgumentException.class, () -> new Recorder(simulation, List.of(), 0));
    }

    @Test
    void theTriggerMarksTheFirstMatchingChangeAfterItWasArmed() {
        final var simulation = inverter();
        final var recorder = new Recorder(simulation, List.of(simulation.netlist().net("y")), 100);
        recorder.arm(0, ZERO);
        assertTrue(recorder.isArmed());
        toggle(simulation, ONE, 100);
        toggle(simulation, ZERO, 200);
        toggle(simulation, ONE, 300);

        assertEquals(OptionalLong.of(15), recorder.triggerTime());
        assertFalse(recorder.isArmed());
        recorder.disarm();
        assertEquals(OptionalLong.empty(), recorder.triggerTime());
    }
}
