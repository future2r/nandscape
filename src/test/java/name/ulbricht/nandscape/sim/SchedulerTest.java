package name.ulbricht.nandscape.sim;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SchedulerTest {

    private static Simulation clocked() {
        return new Simulation(Netlist.builder()
                .clock("clock", "clk", 10)
                .gate("g", GateType.NOT, 1, "y", "clk")
                .build(), 1);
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
