package name.ulbricht.nandscape.view;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import name.ulbricht.nandscape.sim.Logic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/// Tests the logic analyzer with the example "Counter with display", whose probes show the clock and the four
/// outputs of the counter, the outputs also as the group `count`.
class AnalyzerViewModelTest {

    private static final double WIDTH = 1000;
    private static Locale defaultLocale;

    private final AtomicLong clock = new AtomicLong(1_000_000_000L);
    private final MainViewModel viewModel = new MainViewModel(this.clock::get);
    private final AnalyzerViewModel analyzer = this.viewModel.board().analyzer();

    @BeforeAll
    static void useEnglish() {
        defaultLocale = Locale.getDefault();
        Locale.setDefault(Locale.US);
    }

    @AfterAll
    static void restoreLocale() {
        Locale.setDefault(defaultLocale);
    }

    AnalyzerViewModelTest() {
        this.viewModel.openExample("counter-with-display");
    }

    private AnalyzerViewModel.Row row(final String label) {
        return this.analyzer.rows().stream().filter(r -> r.label().equals(label)).findFirst().orElseThrow();
    }

    private long now() {
        return this.analyzer.end(WIDTH);
    }

    @Test
    void everyProbeHasARowAndTheGroupFollowsItsLastProbe() {
        assertEquals(List.of("C", "Q0", "Q1", "Q2", "Q3", "count"),
                this.analyzer.rows().stream().map(AnalyzerViewModel.Row::label).toList());
        assertTrue(row("count").group());
        assertEquals(List.of("C", "Q0", "Q1", "Q2", "Q3"), this.analyzer.triggerChoices());
        assertEquals("C", this.analyzer.triggerProbeProperty().get());
    }

    @Test
    void theCountingSequenceIsRecordedWithItsIntermediateStates() {
        // two steps per clock period; the counter starts with a random number
        for (var step = 0; step < 24; step++) {
            this.viewModel.board().step();
        }
        final var texts = this.analyzer.stretches(row("count"), 0, now(), 1).stream()
                .map(AnalyzerViewModel.Stretch::text).toList();
        // the ripple counter passes through wrong numbers between two counts, for example 1, 0, 2; after 9 it
        // shows 10 until the reset takes effect
        final var counts = new ArrayList<String>();
        for (final var text : texts) {
            if (!text.equals("X") && (counts.isEmpty() || Integer.parseInt(text) == (Integer.parseInt(
                    counts.getLast()) + 1) % 10)) {
                counts.add(text);
            }
        }
        assertTrue(counts.size() >= 10 && counts.containsAll(List.of("0", "1", "2", "3", "4", "5", "6", "7", "8", "9")),
                () -> "counts: " + texts);
        assertTrue(texts.size() > counts.size() + 1, "intermediate states: " + texts);
        assertTrue(texts.contains("10"), () -> "reset after 9: " + texts);
        assertEquals(counts.getLast(), this.analyzer.valueText(row("count"), now()));
    }

    @Test
    void zoomedOutTheRipplesOfTheCounterAreMergedIntoBusyStretches() {
        for (var step = 0; step < 24; step++) {
            this.viewModel.board().step();
        }
        // a millisecond per pixel: the intermediate states last only nanoseconds
        final var stretches = this.analyzer.stretches(row("count"), 0, now(), 1_000_000);
        assertTrue(stretches.stream().anyMatch(AnalyzerViewModel.Stretch::busy));
        assertFalse(stretches.stream().anyMatch(s -> s.text().equals("10")), () -> "merged: " + stretches);
        for (var index = 1; index < stretches.size(); index++) {
            assertTrue(stretches.get(index).tick() - stretches.get(index - 1).tick() >= 1_000_000
                    || stretches.get(index - 1).busy(), () -> "too close: " + stretches);
        }
    }

    @Test
    void theTriggerMarksTheChangeAndKeepsItInTheMiddle() {
        this.analyzer.triggerProbeProperty().set("Q2");
        this.analyzer.triggerValueProperty().set(Logic.ONE);
        this.analyzer.arm();
        assertTrue(this.analyzer.armedProperty().get());
        for (var step = 0; step < 24 && this.analyzer.armedProperty().get(); step++) {
            this.viewModel.board().step();
        }
        assertFalse(this.analyzer.armedProperty().get());
        final var trigger = this.analyzer.triggerTime().orElseThrow();
        assertEquals("1", this.analyzer.valueText(row("Q2"), trigger));
        assertEquals("0", this.analyzer.valueText(row("Q2"), trigger - 1));
        assertEquals(trigger, this.analyzer.end(WIDTH) - Math.round(WIDTH / 2 * this.analyzer.ticksPerPixel()));

        this.analyzer.triggerValueProperty().set(Logic.ZERO);
        assertTrue(this.analyzer.triggerTime().isEmpty());
    }

    @Test
    void zoomScrollAndCursorChangeTheSpanShown() {
        for (var step = 0; step < 4; step++) {
            this.viewModel.board().step();
        }
        final var perPixel = this.analyzer.ticksPerPixel();
        this.analyzer.zoomIn(WIDTH, WIDTH);
        assertEquals(perPixel / 2, this.analyzer.ticksPerPixel());
        assertTrue(this.analyzer.followingProperty().get());

        final var end = now();
        this.analyzer.scroll(WIDTH, -100);
        assertFalse(this.analyzer.followingProperty().get());
        assertEquals(end - Math.round(100 * this.analyzer.ticksPerPixel()), now());
        // zooming keeps the time under the pointer
        final var middle = now() - Math.round(WIDTH / 2 * this.analyzer.ticksPerPixel());
        this.analyzer.zoomOut(WIDTH, WIDTH / 2);
        assertEquals(middle, now() - Math.round(WIDTH / 2 * this.analyzer.ticksPerPixel()), 1);

        this.analyzer.setCursor(WIDTH, WIDTH / 2);
        assertEquals(middle, this.analyzer.cursor().orElseThrow(), 1);
        this.analyzer.clearCursor();
        assertTrue(this.analyzer.cursor().isEmpty());

        this.analyzer.follow();
        assertTrue(this.analyzer.followingProperty().get());
        for (var zoom = 0; zoom < 100; zoom++) {
            this.analyzer.zoomIn(WIDTH, 0);
        }
        assertEquals(AnalyzerViewModel.MIN_TICKS_PER_PIXEL, this.analyzer.ticksPerPixel());
    }

    @Test
    void aSmallerMemoryRestartsRecording() {
        this.viewModel.board().step();
        this.analyzer.capacityProperty().set(1_000);
        final var start = now();
        assertEquals("X", this.analyzer.valueText(row("C"), start - 1));
        assertEquals("0", this.analyzer.valueText(row("Q1"), start));
    }

    @Test
    void timesAreShownWithAFittingUnit() {
        assertEquals("250 ns", AnalyzerViewModel.formatTime(250));
        assertEquals("1.5 µs", AnalyzerViewModel.formatTime(1_500));
        assertEquals("20 ms", AnalyzerViewModel.formatTime(20_000_000));
        assertEquals("2 s", AnalyzerViewModel.formatTime(2_000_000_000L));
        assertEquals(1, AnalyzerView.gridStep(0.01));
        assertEquals(500, AnalyzerView.gridStep(5));
        assertEquals(200_000_000, AnalyzerView.gridStep(2e6));
    }
}
