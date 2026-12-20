package name.ulbricht.nandscape.view;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import name.ulbricht.nandscape.edit.Editor;
import name.ulbricht.nandscape.model.Endpoint;
import name.ulbricht.nandscape.settings.Appearance;
import name.ulbricht.nandscape.settings.Settings;
import name.ulbricht.nandscape.settings.WindowState;
import name.ulbricht.nandscape.sim.Logic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/// Tests the view model without JavaFX running, with dialogs that answer in code.
class MainViewModelTest {

    private static Locale defaultLocale;

    @TempDir
    private Path folder;

    private final FakeDialogs dialogs = new FakeDialogs();
    private final AtomicLong clock = new AtomicLong(1_000_000_000L);
    private final MainViewModel viewModel = new MainViewModel(this.clock::get);

    @BeforeAll
    static void useEnglish() {
        defaultLocale = Locale.getDefault();
        Locale.setDefault(Locale.US);
    }

    @AfterAll
    static void restoreLocale() {
        Locale.setDefault(defaultLocale);
    }

    MainViewModelTest() {
        this.viewModel.setDialogs(this.dialogs);
        this.viewModel.setClipboard(TextClipboard.inMemory());
    }

    @Test
    void startsEmpty() {
        assertEquals("Untitled – nandscape", this.viewModel.titleProperty().get());
        assertEquals("Ready", this.viewModel.statusProperty().get());
        assertEquals(Appearance.SYSTEM, this.viewModel.appearanceProperty().get());
        assertFalse(this.viewModel.dirtyProperty().get());
    }

    @Test
    void takesOverAndReturnsTheSettings() {
        final var window = new WindowState(10, 20, 800, 600, false);
        final var recent = List.of(Path.of("x.nandscape"));

        this.viewModel.applySettings(new Settings(Optional.empty(), Appearance.DARK, recent));

        assertEquals(Appearance.DARK, this.viewModel.appearanceProperty().get());
        assertEquals(recent, this.viewModel.getRecentFiles());
        assertEquals(new Settings(Optional.of(window), Appearance.DARK, recent), this.viewModel.getSettings(window));
    }

    /// The milestone: a counter is built, saved, opened again and edited with undo.
    @Test
    void counterCanBeBuiltSavedReopenedAndEditedWithUndo() throws Exception {
        final var board = this.viewModel.board();
        new CounterDrawing(board, this.clock).draw(2);
        assertTrue(this.viewModel.dirtyProperty().get());
        assertEquals("Untitled* – nandscape", this.viewModel.titleProperty().get());

        // it counts
        board.toggleRunning();
        final var counter = new CounterDrawing(board, this.clock);
        final var start = counter.count();
        for (var pulse = 1; pulse <= 3; pulse++) {
            counter.pulse();
            assertEquals((start + pulse) % 4, counter.count());
        }
        board.toggleRunning();

        // saved under a name without extension: it gets one
        final var file = this.folder.resolve("counter.nandscape");
        this.dialogs.files.add(this.folder.resolve("counter"));
        assertTrue(this.viewModel.save());
        assertTrue(Files.exists(file));
        assertFalse(this.viewModel.dirtyProperty().get());
        assertEquals("counter – nandscape", this.viewModel.titleProperty().get());
        final var saved = board.project();

        this.viewModel.newProject();
        assertTrue(board.editor().circuit().components().isEmpty());

        this.dialogs.files.add(file);
        this.viewModel.open();
        assertEquals(saved, board.project());
        assertEquals(Optional.of(file), this.viewModel.file());
        assertEquals(List.of(file), this.viewModel.getRecentFiles());

        // edit, undo, redo
        board.selectAll();
        board.deleteSelection();
        assertTrue(board.editor().circuit().components().isEmpty());
        assertTrue(this.viewModel.dirtyProperty().get());
        board.undo();
        assertEquals(saved, board.project());
        assertFalse(this.viewModel.dirtyProperty().get());
        board.redo();
        assertTrue(board.editor().circuit().components().isEmpty());
        board.undo();

        // the reopened counter still counts
        board.toggleRunning();
        final var again = counter.count();
        counter.pulse();
        assertEquals((again + 1) % 4, counter.count());
    }

    @Test
    void unsavedChangesAreSavedDiscardedOrKept() {
        final var board = this.viewModel.board();
        board.place("nand", 0, 0);

        this.dialogs.answers.add(Dialogs.Answer.CANCEL);
        this.viewModel.newProject();
        assertEquals(1, board.editor().circuit().components().size());

        this.dialogs.answers.add(Dialogs.Answer.SAVE);
        this.dialogs.files.add(this.folder.resolve("gate.nandscape"));
        this.viewModel.newProject();
        assertTrue(Files.exists(this.folder.resolve("gate.nandscape")));
        assertTrue(board.editor().circuit().components().isEmpty());

        board.place("nor", 0, 0);
        this.dialogs.answers.add(Dialogs.Answer.DISCARD);
        assertTrue(this.viewModel.confirmClose());
        assertEquals(List.of("Untitled", "Untitled", "Untitled"), this.dialogs.asked);
    }

    @Test
    void damagedFilesAreReported() throws Exception {
        final var file = this.folder.resolve("broken.nandscape");
        Files.writeString(file, "<nandscape version=\"9\" main=\"m\"/>");
        this.dialogs.files.add(file);
        this.viewModel.open();
        assertEquals(List.of("broken.nandscape cannot be opened, line 1: The file has format version 9, which "
                + "needs a newer version of nandscape."), this.dialogs.errors);

        this.viewModel.getRecentFiles().add(this.folder.resolve("gone.nandscape"));
        this.viewModel.openRecent(this.folder.resolve("gone.nandscape"));
        assertEquals(2, this.dialogs.errors.size());
        assertTrue(this.viewModel.getRecentFiles().isEmpty());
    }

    @Test
    void copiedPartsArePastedWithNewIdsAndTheirWires() {
        final var board = this.viewModel.board();
        board.place("switch", 0, 0);
        board.place("led", 8, 0);
        board.connect(Endpoint.parse("sw1.Y"), Endpoint.parse("d1.A"));
        board.selectAll();

        this.viewModel.copy();
        this.viewModel.paste();
        final var circuit = board.editor().circuit();
        assertEquals(4, circuit.components().size());
        assertEquals(2, circuit.wires().size());
        final var pasted = circuit.component("sw2").orElseThrow();
        assertEquals(4, pasted.x());
        assertTrue(board.isSelected("sw2"));
        assertTrue(board.isSelected("d2"));
        assertFalse(board.isSelected("sw1"));

        this.viewModel.cut();
        assertEquals(2, board.editor().circuit().components().size());
        this.viewModel.paste();
        assertEquals(4, board.editor().circuit().components().size());
        board.undo();
        board.undo();
        assertEquals(4, board.editor().circuit().components().size());
    }

    @Test
    void foreignTextIsNotPasted() {
        final var clipboard = TextClipboard.inMemory();
        clipboard.setText("hello");
        this.viewModel.setClipboard(clipboard);
        this.viewModel.paste();
        assertTrue(this.viewModel.board().editor().circuit().components().isEmpty());
        assertNotEquals(Optional.empty(), clipboard.getText());
    }

    /// Draws a ripple counter from NAND gates with commands of the board, as the user would with the mouse: per
    /// bit a master-slave T flip-flop of eleven gates. A button is the clock, an LED shows each bit.
    private static final class CounterDrawing {

        private static final long MILLISECOND = 1_000_000L;

        private final BoardViewModel board;
        private final AtomicLong clock;

        CounterDrawing(final BoardViewModel board, final AtomicLong clock) {
            this.board = board;
            this.clock = clock;
        }

        void draw(final int bits) {
            final var button = place("button", 0, 22);
            var clock = button + ".Y";
            for (var bit = 0; bit < bits; bit++) {
                final var x = 8 + 44 * bit;
                final var gates = new ArrayList<String>();
                for (var index = 0; index < 11; index++) {
                    gates.add(place(index < 2 || index == 6 ? "not" : "nand", x + 10 * (index % 4),
                            6 * (index / 4)));
                }
                final var inv = gates.get(0);
                final var mNot = gates.get(1);
                final var m1 = gates.get(2);
                final var m2 = gates.get(3);
                final var m3 = gates.get(4);
                final var m4 = gates.get(5);
                final var sNot = gates.get(6);
                final var s1 = gates.get(7);
                final var s2 = gates.get(8);
                final var s3 = gates.get(9);
                final var s4 = gates.get(10);
                wire(clock, inv + ".A");
                wire(clock, m1 + ".B");
                wire(clock, m2 + ".B");
                wire(s4 + ".Y", mNot + ".A");
                wire(s4 + ".Y", m1 + ".A");
                wire(mNot + ".Y", m2 + ".A");
                wire(m1 + ".Y", m3 + ".A");
                wire(m4 + ".Y", m3 + ".B");
                wire(m2 + ".Y", m4 + ".A");
                wire(m3 + ".Y", m4 + ".B");
                wire(m3 + ".Y", sNot + ".A");
                wire(m3 + ".Y", s1 + ".A");
                wire(sNot + ".Y", s2 + ".A");
                wire(inv + ".Y", s1 + ".B");
                wire(inv + ".Y", s2 + ".B");
                wire(s1 + ".Y", s3 + ".A");
                wire(s4 + ".Y", s3 + ".B");
                wire(s2 + ".Y", s4 + ".A");
                wire(s3 + ".Y", s4 + ".B");
                final var led = place("led", x, 22);
                wire(s3 + ".Y", led + ".A");
                clock = s3 + ".Y";
            }
        }

        int count() {
            return (this.board.value(Endpoint.parse("d2.A")) == Logic.ONE ? 2 : 0)
                    + (this.board.value(Endpoint.parse("d1.A")) == Logic.ONE ? 1 : 0);
        }

        void pulse() {
            this.board.pressed(1.5, 23, false);
            advance();
            this.board.released(1.5, 23);
            advance();
        }

        private void advance() {
            this.clock.addAndGet(MILLISECOND);
            this.board.frame();
        }

        private String place(final String type, final int x, final int y) {
            return this.board.place(type, x, y).orElseThrow(() -> new AssertionError(type + " at " + x + "," + y));
        }

        private void wire(final String from, final String to) {
            assertEquals(Editor.Outcome.DONE,
                    this.board.connect(Endpoint.parse(from), Endpoint.parse(to)), from + " → " + to);
        }
    }

    /// Dialogs that answer from queues and record what they were asked.
    private static final class FakeDialogs implements Dialogs {

        private final Deque<Path> files = new ArrayDeque<>();
        private final Deque<Answer> answers = new ArrayDeque<>();
        private final List<String> asked = new ArrayList<>();
        private final List<String> errors = new ArrayList<>();

        @Override
        public Optional<Path> chooseFileToOpen() {
            return Optional.ofNullable(this.files.poll());
        }

        @Override
        public Optional<Path> chooseFileToSave(final String suggestedName) {
            return Optional.ofNullable(this.files.poll());
        }

        @Override
        public Answer askToSave(final String name) {
            this.asked.add(name);
            return this.answers.remove();
        }

        @Override
        public void showError(final String message) {
            this.errors.add(message);
        }
    }
}
