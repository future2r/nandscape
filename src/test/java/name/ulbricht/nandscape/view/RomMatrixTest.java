package name.ulbricht.nandscape.view;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import name.ulbricht.nandscape.model.Endpoint;
import name.ulbricht.nandscape.sim.Logic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/// Tests the example "Digit on a dot matrix": in real time the afterglow shows the digit of the decade counter as a
/// steady picture, while a paused simulation shows only the row that is switched on.
class RomMatrixTest {

    private static final long MILLISECOND = 1_000_000L;
    private static final long FRAME = 4 * MILLISECOND;
    private static final int ROWS = 7;
    private static final int COLUMNS = 5;
    /// The digits in 5×7 dots, one row per number from the top, the left dot in bit 4, as a reader expects them.
    private static final List<List<String>> DIGITS = List.of(
            List.of(".###.", "#...#", "#..##", "#.#.#", "##..#", "#...#", ".###."),
            List.of("..#..", ".##..", "..#..", "..#..", "..#..", "..#..", ".###."),
            List.of(".###.", "#...#", "....#", "...#.", "..#..", ".#...", "#####"),
            List.of("#####", "...#.", "..#..", "...#.", "....#", "#...#", ".###."),
            List.of("...#.", "..##.", ".#.#.", "#..#.", "#####", "...#.", "...#."),
            List.of("#####", "#....", "####.", "....#", "....#", "#...#", ".###."),
            List.of("..##.", ".#...", "#....", "####.", "#...#", "#...#", ".###."),
            List.of("#####", "....#", "...#.", "..#..", ".#...", ".#...", ".#..."),
            List.of(".###.", "#...#", "#...#", ".###.", "#...#", "#...#", ".###."),
            List.of(".###.", "#...#", "#...#", ".####", "....#", "...#.", ".##.."));
    private static Locale defaultLocale;

    private final AtomicLong clock = new AtomicLong(1_000 * MILLISECOND);
    private final MainViewModel viewModel = new MainViewModel(this.clock::get);
    private final BoardViewModel board = this.viewModel.board();

    @BeforeAll
    static void useEnglish() {
        defaultLocale = Locale.getDefault();
        Locale.setDefault(Locale.US);
    }

    @AfterAll
    static void restoreLocale() {
        Locale.setDefault(defaultLocale);
    }

    /// Lets wall-clock time pass while the simulation runs in real time.
    private void run(final long nanos) {
        for (var passed = 0L; passed < nanos; passed += FRAME) {
            this.clock.addAndGet(FRAME);
            this.board.frame();
        }
    }

    /// Returns the digit of the decade counter.
    private int digit() {
        var digit = 0;
        for (var bit = 0; bit < 4; bit++) {
            if (this.board.value(Endpoint.parse("x1.Q" + bit)) == Logic.ONE) {
                digit |= 1 << bit;
            }
        }
        return digit;
    }

    /// Returns the picture on the matrix, the left column first.
    private List<String> picture() {
        final var rows = new ArrayList<String>();
        for (var row = 0; row < ROWS; row++) {
            final var text = new StringBuilder();
            for (var column = COLUMNS - 1; column >= 0; column--) {
                text.append(this.board.glows("", "ds1", row, column) ? '#' : '.');
            }
            rows.add(text.toString());
        }
        return rows;
    }

    @Test
    void theMatrixShowsTheDigitOfTheCounter() {
        this.viewModel.openExample("rom-matrix");
        assertTrue(this.board.editor().circuit().component("rom1").isPresent());
        this.board.toggleRunning();
        final Set<Integer> seen = new HashSet<>();
        run(500 * MILLISECOND);
        // the digit changes once a second; look in the middle of a second, after more than one row scan
        for (var second = 0; second < 3; second++) {
            run(1_000 * MILLISECOND);
            final var digit = digit();
            assertTrue(digit < DIGITS.size(), () -> "digit " + digit);
            assertEquals(DIGITS.get(digit), picture(), () -> "digit " + digit);
            seen.add(digit);
        }
        assertEquals(3, seen.size());
    }

    @Test
    void aPausedMatrixShowsOnlyTheRowThatIsOn() {
        this.viewModel.openExample("rom-matrix");
        this.board.toggleRunning();
        run(500 * MILLISECOND);
        this.board.toggleRunning();
        run(30 * MILLISECOND);
        final var picture = picture();
        final var lit = picture.stream().filter(row -> row.contains("#")).count();
        assertTrue(lit <= 1, () -> String.join("\n", picture));
        for (var row = 0; row < ROWS; row++) {
            if (this.board.value(Endpoint.parse("ds1.R" + row)) == Logic.ONE) {
                assertEquals(DIGITS.get(digit()).get(row), picture.get(row));
            }
        }
    }
}
