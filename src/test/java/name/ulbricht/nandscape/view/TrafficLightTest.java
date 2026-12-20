package name.ulbricht.nandscape.view;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import name.ulbricht.nandscape.model.Endpoint;
import name.ulbricht.nandscape.sim.Logic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/// Tests the examples of the traffic light: the pedestrian light runs its sequence on request, and the analyzer
/// shows the glitch at the transition from state 3 to 4 in the first two glitch examples, while the output register
/// of the third keeps it from the lights.
class TrafficLightTest {

    /// The longest pulse that counts as a glitch: far shorter than a clock period.
    private static final long GLITCH = 1_000;
    private static Locale defaultLocale;

    private final AtomicLong clock = new AtomicLong(1_000_000_000L);
    private final MainViewModel viewModel = new MainViewModel(this.clock::get);
    private final BoardViewModel board = this.viewModel.board();
    private final AnalyzerViewModel analyzer = this.board.analyzer();

    @BeforeAll
    static void useEnglish() {
        defaultLocale = Locale.getDefault();
        Locale.setDefault(Locale.US);
    }

    @AfterAll
    static void restoreLocale() {
        Locale.setDefault(defaultLocale);
    }

    /// Returns the lamps that are lit: cars R, Y, G, then pedestrians R, G.
    private String lights() {
        final var lit = new StringBuilder();
        for (final var lamp : List.of("tl1.R", "tl1.Y", "tl1.G", "tl2.R", "tl2.G")) {
            lit.append(this.board.value(Endpoint.parse(lamp)) == Logic.ONE ? '1' : '0');
        }
        return lit.toString();
    }

    @Test
    void thePedestrianLightRunsItsSequenceOnRequestAndThenWaits() {
        this.viewModel.openExample("traffic-light");
        final var waiting = "00110";
        // the register shows the lights from its first clock edge on
        for (var step = 0; step < 4 && !lights().equals(waiting); step++) {
            this.board.step();
        }
        for (var step = 0; step < 6; step++) {
            this.board.step();
            assertEquals(waiting, lights(), "without request, step " + step);
        }
        // the button at the top left, which works while the simulation runs
        this.board.toggleRunning();
        this.board.pressed(1.5, 1, false);
        this.board.toggleRunning();
        this.board.step();
        this.board.released(1.5, 1);
        final var seen = new ArrayList<String>();
        for (var step = 0; step < 40; step++) {
            this.board.step();
            if (seen.isEmpty() || !seen.getLast().equals(lights())) {
                seen.add(lights());
            }
        }
        // cars yellow, red, pedestrians green, red, cars red and yellow, green, and it waits again
        assertEquals(List.of("01010", "10010", "10001", "10010", "11010", waiting), seen);
    }

    @Test
    void theRippleCounterLetsTheCarsGreenFlash() {
        this.viewModel.openExample("glitch-ripple");
        run();
        assertTrue(shortestHigh("G1") < GLITCH, () -> "no glitch: " + shortestHigh("G1"));
        // the counter passes 2 and 0 between 3 and 4
        assertTrue(stateTexts().containsAll(List.of("3", "2", "0", "4")));
    }

    @Test
    void theSynchronousCounterStillGlitchesInTheDecoder() {
        this.viewModel.openExample("glitch-synchronous");
        run();
        assertTrue(shortestHigh("G1") < GLITCH, () -> "no glitch: " + shortestHigh("G1"));
        assertTrue(shortestHigh("G1") < shortestHighOf("glitch-ripple"));
    }

    @Test
    void theOutputRegisterKeepsTheGlitchFromTheLights() {
        this.viewModel.openExample("glitch-register");
        run();
        assertTrue(shortestHigh("G1") < GLITCH, "the decoder still glitches");
        assertFalse(shortestHigh("lampG1") < GLITCH, () -> "glitch at the lamp: " + shortestHigh("lampG1"));
    }

    private long shortestHighOf(final String example) {
        this.viewModel.openExample(example);
        run();
        return shortestHigh("G1");
    }

    /// Runs the controller through two full sequences.
    private void run() {
        for (var step = 0; step < 36; step++) {
            this.board.step();
        }
    }

    private AnalyzerViewModel.Row row(final String label) {
        return this.analyzer.rows().stream().filter(r -> r.label().equals(label)).findFirst().orElseThrow();
    }

    /// Returns the shortest time a probe was 1, or `Long.MAX_VALUE` if it never went back to 0.
    private long shortestHigh(final String label) {
        final var changes = this.analyzer.changes(row(label), this.analyzer.recordingStart(),
                this.analyzer.end(1), 1);
        var shortest = Long.MAX_VALUE;
        for (var index = 1; index + 1 < changes.size(); index++) {
            if (changes.get(index).value() == Logic.ONE) {
                shortest = Math.min(shortest, changes.get(index + 1).tick() - changes.get(index).tick());
            }
        }
        return shortest;
    }

    private List<String> stateTexts() {
        return this.analyzer.stretches(row("state"), this.analyzer.recordingStart(), this.analyzer.end(1), 1)
                .stream().map(AnalyzerViewModel.Stretch::text).toList();
    }
}
