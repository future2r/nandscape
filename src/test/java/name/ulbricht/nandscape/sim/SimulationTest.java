package name.ulbricht.nandscape.sim;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

import static name.ulbricht.nandscape.sim.Logic.ONE;
import static name.ulbricht.nandscape.sim.Logic.UNKNOWN;
import static name.ulbricht.nandscape.sim.Logic.ZERO;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SimulationTest {

    private record Change(String net, long tick, Logic value) {
    }

    @Test
    void aPowerOnResetIsOneForItsDurationThenZero() {
        final var simulation = new Simulation(Netlist.builder()
                .pulse("por", "reset", 100)
                .gate("g", GateType.NOT, 1, "y", "reset")
                .build(), 1);
        assertEquals(ONE, simulation.value("reset"));
        simulation.runUntil(99);
        assertEquals(ONE, simulation.value("reset"));
        assertEquals(ZERO, simulation.value("y"));
        simulation.runUntil(101);
        assertEquals(ZERO, simulation.value("reset"));
        assertEquals(ONE, simulation.value("y"));
        assertTrue(simulation.isSettled());
    }

    @Test
    void outputChangesAfterTheDelay() {
        final var simulation = new Simulation(Netlist.builder()
                .source("a", "a", ZERO)
                .gate("g", GateType.NOT, 5, "y", "a")
                .build(), 1);
        simulation.runUntilSettled();
        assertEquals(ONE, simulation.value("y"));
        final var changes = record(simulation);

        simulation.runUntil(100);
        simulation.set("a", ONE);
        simulation.runUntilSettled();

        assertEquals(List.of(new Change("a", 100, ONE), new Change("y", 105, ZERO)), changes);
    }

    @Test
    void aSourceCanChangeLaterButNotInThePast() {
        final var simulation = new Simulation(Netlist.builder().source("a", "a", ZERO).build(), 1);
        final var changes = record(simulation);
        simulation.runUntil(10);
        simulation.set("a", ONE, 15);
        assertFalse(simulation.isSettled());
        simulation.runUntil(20);
        assertEquals(List.of(new Change("a", 15, ONE)), changes);
        assertThrows(IllegalArgumentException.class, () -> simulation.set("a", ZERO, 19));
    }

    @Test
    void pulsesShorterThanTheDelayPropagate() {
        final var simulation = new Simulation(Netlist.builder()
                .source("a", "a", ZERO)
                .gate("g", GateType.NOT, 10, "y", "a")
                .build(), 1);
        simulation.runUntilSettled();
        final var changes = record(simulation);

        simulation.set("a", ONE);
        simulation.runUntil(3);
        simulation.set("a", ZERO);
        simulation.runUntilSettled();

        assertEquals(List.of(new Change("a", 0, ONE), new Change("a", 3, ZERO), new Change("y", 10, ZERO),
                new Change("y", 13, ONE)), changes);
    }

    @Test
    void anOpenInputReadsUnknown() {
        final var simulation = new Simulation(Netlist.builder()
                .source("a", "a", ONE)
                .gate("and", GateType.AND, 1, "y", "a", "open")
                .gate("or", GateType.OR, 1, "z", "a", "open")
                .build(), 1);
        simulation.runUntilSettled();

        assertEquals(UNKNOWN, simulation.value("open"));
        assertEquals(UNKNOWN, simulation.value("y"));
        assertEquals(ONE, simulation.value("z"));
    }

    @Test
    void norLatchHolds() {
        for (var seed = 0; seed < 20; seed++) {
            final var simulation = new Simulation(Netlist.builder()
                    .source("s", "s", ZERO)
                    .source("r", "r", ZERO)
                    .gate("nor1", GateType.NOR, 1, "q", "r", "nq")
                    .gate("nor2", GateType.NOR, 1, "nq", "s", "q")
                    .build(), seed);
            simulation.runUntilSettled();
            // after power-up the latch holds a defined, consistent value
            assertNotEquals(UNKNOWN, simulation.value("q"), "seed " + seed);
            assertEquals(simulation.value("q").not(), simulation.value("nq"), "seed " + seed);

            pulse(simulation, "s");
            assertEquals(ONE, simulation.value("q"));
            assertEquals(ZERO, simulation.value("nq"));
            simulation.runUntil(simulation.time() + 1000);
            assertEquals(ONE, simulation.value("q"));

            pulse(simulation, "r");
            assertEquals(ZERO, simulation.value("q"));
            assertEquals(ONE, simulation.value("nq"));
            simulation.runUntil(simulation.time() + 1000);
            assertEquals(ZERO, simulation.value("q"));
            assertFalse(simulation.isHalted());
        }
    }

    @Test
    void rippleCounterPassesThroughTwoAndZeroOnItsWayFromThreeToFour() {
        final var simulation = new Simulation(Circuits.rippleCounter(4), 42);
        simulation.runUntilSettled();
        for (var edge = 0; edge < 16 && Circuits.count(simulation, 4) != 3; edge++) {
            clockPulse(simulation);
        }
        assertEquals(3, Circuits.count(simulation, 4));

        simulation.set("clk", ONE);
        simulation.runUntilSettled();
        assertEquals(3, Circuits.count(simulation, 4));
        final var states = new ArrayList<List<Long>>();
        simulation.addListener((net, tick, value) -> {
            if (net.name().matches("q\\d")) {
                states.add(List.of(tick, (long) Circuits.count(simulation, 4)));
            }
        });
        final var edge = simulation.time() + 50;
        simulation.runUntil(edge);
        simulation.set("clk", ZERO);
        simulation.runUntilSettled();

        // A falling Q takes four gate delays after the falling clock (inverter, NAND, NAND, NAND),
        // a rising Q three. Q0 falls, then Q1 falls, then Q2 rises.
        assertEquals(List.of(List.of(edge + 4, 2L), List.of(edge + 8, 0L), List.of(edge + 11, 4L)), states);
    }

    @Test
    void rippleCounterCountsAllStates() {
        final var simulation = new Simulation(Circuits.rippleCounter(4), 7);
        simulation.runUntilSettled();
        final var start = Circuits.count(simulation, 4);
        for (var step = 1; step <= 20; step++) {
            clockPulse(simulation);
            assertEquals((start + step) % 16, Circuits.count(simulation, 4));
        }
    }

    @Test
    void ringOscillatorIsDetected() {
        final var simulation = new Simulation(Netlist.builder()
                .gate("n1", GateType.NOT, 1, "a", "c")
                .gate("n2", GateType.NOT, 1, "b", "a")
                .gate("n3", GateType.NOT, 1, "c", "b")
                .source("in", "in", ZERO)
                .gate("quiet", GateType.NOT, 1, "q", "in")
                .build(), 3);

        simulation.runUntil(1_000_000);

        assertTrue(simulation.isHalted());
        assertTrue(simulation.time() > Simulation.SETTLE_LIMIT);
        assertTrue(simulation.time() <= Simulation.SETTLE_LIMIT + 2);
        assertEquals(Set.of("a", "b", "c"),
                simulation.oscillatingNets().stream().map(Net::name).collect(Collectors.toSet()));

        simulation.resume();
        assertFalse(simulation.isHalted());
        assertTrue(simulation.oscillatingNets().isEmpty());
        // the gates reacted to the last change before the halt: the oscillation goes on
        assertNotEquals(Long.MAX_VALUE, simulation.nextEventTime());
    }

    @Test
    void anInputChangeRestartsTheGuard() {
        final var simulation = new Simulation(Netlist.builder()
                .source("in", "in", ZERO)
                .gate("g", GateType.NOT, 1000, "y", "in")
                .build(), 1);
        for (var step = 0; step < 30; step++) {
            simulation.set("in", step % 2 == 0 ? ONE : ZERO);
            simulation.runUntil(simulation.time() + 2000);
        }
        assertFalse(simulation.isHalted());
    }

    @Test
    void sameSeedGivesTheSameRun() {
        final var netlist = Circuits.clockedCounter(4, 1000);
        final var first = trace(netlist, 4711);
        assertTrue(first.size() > 100, "the counter counts");
        assertEquals(first, trace(netlist, 4711));
        final var traces = new HashSet<List<Change>>();
        for (var seed = 0; seed < 10; seed++) {
            traces.add(trace(netlist, seed));
        }
        assertTrue(traces.size() > 1, "power-up depends on the seed");
    }

    @Test
    void powerUpAgainStartsOver() {
        final var simulation = new Simulation(Circuits.rippleCounter(4), 5);
        simulation.runUntilSettled();
        final var first = Circuits.count(simulation, 4);
        clockPulse(simulation);

        simulation.powerUp(5);
        simulation.runUntilSettled();

        assertEquals(0, simulation.time());
        assertEquals(first, Circuits.count(simulation, 4));
        assertEquals(5, simulation.seed());
    }

    @Test
    void clockTogglesEveryHalfPeriod() {
        final var simulation = new Simulation(Netlist.builder()
                .clock("clock", "clk", 1000)
                .gate("g", GateType.NOT, 1, "y", "clk")
                .build(), 1);
        final var changes = record(simulation);

        simulation.runUntil(1_600_000);

        assertEquals(List.of(500_000L, 500_001L, 1_000_000L, 1_000_001L, 1_500_000L, 1_500_001L),
                changes.stream().map(Change::tick).toList());
        assertEquals(1_600_000, simulation.time());
    }

    @Test
    void stepGoesToTheNextClockEdgeAndSettles() {
        final var simulation = new Simulation(Netlist.builder()
                .clock("clock", "clk", 1)
                .gate("g", GateType.NOT, 7, "y", "clk")
                .build(), 1);
        simulation.runUntilSettled();
        final var clock = simulation.value("clk");

        assertTrue(simulation.stepToNextClockEdge());

        assertEquals(500_000_007L, simulation.time());
        assertEquals(clock.not(), simulation.value("clk"));
        assertEquals(clock, simulation.value("y"));
    }

    @Test
    void stepWithoutClockDoesNothing() {
        final var simulation = new Simulation(Netlist.builder().source("a", "a", ONE).build(), 1);
        assertFalse(simulation.stepToNextClockEdge());
        assertEquals(0, simulation.time());
    }

    private static List<Change> record(final Simulation simulation) {
        final var changes = new ArrayList<Change>();
        simulation.addListener((net, tick, value) -> changes.add(new Change(net.name(), tick, value)));
        return changes;
    }

    private static List<Change> trace(final Netlist netlist, final long seed) {
        final var simulation = new Simulation(netlist, seed);
        final var changes = record(simulation);
        final var initial = new ArrayList<Change>();
        for (final var net : netlist.nets()) {
            initial.add(new Change(net.name(), -1, simulation.value(net)));
        }
        simulation.runUntil(5_000_000);
        initial.addAll(changes);
        return initial;
    }

    private static void pulse(final Simulation simulation, final String source) {
        simulation.set(source, ONE);
        simulation.runUntil(simulation.time() + 10);
        simulation.set(source, ZERO);
        simulation.runUntilSettled();
    }

    private static void clockPulse(final Simulation simulation) {
        simulation.set("clk", ONE);
        simulation.runUntilSettled();
        simulation.runUntil(simulation.time() + 20);
        simulation.set("clk", ZERO);
        simulation.runUntilSettled();
        simulation.runUntil(simulation.time() + 20);
    }
}
