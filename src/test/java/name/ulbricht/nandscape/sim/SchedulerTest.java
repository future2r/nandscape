package name.ulbricht.nandscape.sim;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SchedulerTest {

    private static Simulation clocked() {
        return new Simulation(Netlist.builder()
                .clock("clock", "clk", 10)
                .gate("g", GateType.NOT, 1, "y", "clk")
                .build(), 1);
    }

    @Test
    void aStepGoesOnAfterAHalt() {
        final var simulation = new Simulation(Netlist.builder()
                .clock("clock", "clk", 10)
                .gate("n1", GateType.NOT, 1, "a", "b")
                .gate("n2", GateType.NOT, 1, "b", "c")
                .gate("n3", GateType.NOT, 1, "c", "a")
                .build(), 1);
        simulation.runUntil(1_000_000);
        assertTrue(simulation.isHalted());
        final var halted = simulation.time();

        new Scheduler(simulation).step(0);
        assertTrue(simulation.time() > halted);
    }

    @Test
    void simulationTimeFollowsWallClockTime() {
        final var simulation = clocked();
        final var scheduler = new Scheduler(simulation);

        scheduler.start(1_000);
        scheduler.frame(1_000 + 16_000_000);
        assertEquals(16_000_000, simulation.time());

        scheduler.frame(1_000 + Simulation.TICKS_PER_SECOND);
        assertEquals(Simulation.TICKS_PER_SECOND, simulation.time());
    }

    @Test
    void pauseStopsTheTime() {
        final var simulation = clocked();
        final var scheduler = new Scheduler(simulation);
        scheduler.start(0);
        scheduler.frame(1_000);

        scheduler.pause();
        scheduler.frame(5_000_000);
        assertEquals(1_000, simulation.time());
        assertFalse(scheduler.isRunning());

        // after a pause, time goes on where it stopped
        scheduler.start(9_000_000);
        scheduler.frame(9_000_500);
        assertEquals(1_500, simulation.time());
    }

    @Test
    void inSlowMotionSignalsTravelSlowlyButIdleTimePassesInRealTime() {
        final var simulation = clocked();
        simulation.runUntilSettled();
        final var scheduler = new Scheduler(simulation);
        scheduler.setTicksPerSecond(1);
        final var before = simulation.value("y");

        // nothing happens until the clock edge at 50 ms: real time
        scheduler.start(0);
        scheduler.frame(49_000_000);
        assertEquals(49_000_000, simulation.time());

        // the edge arrives; the inverter needs a tick, which takes a second now
        scheduler.frame(60_000_000);
        assertEquals(50_000_000, simulation.time());
        assertFalse(simulation.isSettled());
        assertEquals(before, simulation.value("y"));
        scheduler.frame(60_000_000 + 990_000_000);
        assertEquals(50_000_001, simulation.time());
        assertTrue(simulation.isSettled());
        assertNotEquals(before, simulation.value("y"));

        // back to real time
        scheduler.setTicksPerSecond(Simulation.TICKS_PER_SECOND);
        scheduler.frame(1_060_000_000);
        assertEquals(60_000_001, simulation.time());
    }

    @Test
    void theSpeedMustBeBetweenOneTickPerSecondAndRealTime() {
        final var scheduler = new Scheduler(clocked());
        assertThrows(IllegalArgumentException.class, () -> scheduler.setTicksPerSecond(0));
        assertThrows(IllegalArgumentException.class,
                () -> scheduler.setTicksPerSecond(Simulation.TICKS_PER_SECOND + 1));
        scheduler.setTicksPerSecond(10);
        assertEquals(10, scheduler.ticksPerSecond());
    }

    @Test
    void stepWorksWhilePaused() {
        final var simulation = clocked();
        final var scheduler = new Scheduler(simulation);

        assertTrue(scheduler.step(0));

        assertEquals(50_000_001, simulation.time());
        assertFalse(scheduler.isRunning());
    }

    @Test
    void oscillationPausesTheScheduler() {
        final var simulation = new Simulation(Netlist.builder()
                .gate("n1", GateType.NOT, 1, "a", "c")
                .gate("n2", GateType.NOT, 1, "b", "a")
                .gate("n3", GateType.NOT, 1, "c", "b")
                .build(), 1);
        final var scheduler = new Scheduler(simulation);
        scheduler.start(0);

        scheduler.frame(1_000_000);

        assertTrue(simulation.isHalted());
        assertFalse(scheduler.isRunning());
    }
}
