package name.ulbricht.nandscape.view;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;

import name.ulbricht.nandscape.edit.Property;
import name.ulbricht.nandscape.model.Circuit;
import name.ulbricht.nandscape.model.Component;
import name.ulbricht.nandscape.model.Project;
import name.ulbricht.nandscape.model.Wire;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/// Edits the content of a ROM in the properties panel, as the grid and the word list pass it on.
class RomEditorViewModelTest {

    private final AtomicLong clock = new AtomicLong(1_000_000_000L);
    private final BoardViewModel board = new BoardViewModel(this.clock::get);
    private final PropertiesViewModel properties = this.board.properties();
    private final RomEditorViewModel rom = this.properties.rom();

    private Optional<String> content() {
        return this.board.editor().circuit().component("rom1").orElseThrow().property("content");
    }

    @Test
    void aClickOnADotSwitchesItsBitAndCanBeUndone() {
        assertTrue(this.board.drop("rom", 10, 10));
        assertTrue(this.properties.availableProperty(Property.CONTENT).get());
        assertTrue(this.properties.availableProperty(Property.ADDRESS_BITS).get());
        assertFalse(this.properties.availableProperty(Property.SIZE).get());
        assertEquals(7, this.rom.rows());
        assertEquals(4, this.rom.dataBitsProperty().get());
        assertEquals(List.of(0, 1, 2, 3, 4, 5, 6), this.rom.listed());

        // the left column is the highest bit
        this.rom.toggle(0, 0);
        assertEquals(Optional.of("08"), content());
        assertTrue(this.rom.dot(0, 0));
        assertFalse(this.rom.dot(0, 3));
        this.rom.toggle(2, 3);
        assertEquals(Optional.of("08 00 01"), content());
        this.rom.toggle(0, 0);
        this.rom.toggle(2, 3);
        assertEquals(Optional.empty(), content());
        // outside the grid nothing happens
        this.rom.toggle(7, 0);
        this.rom.toggle(0, 4);
        assertEquals(Optional.empty(), content());

        // undo takes back the last click
        this.board.undo();
        assertEquals(Optional.of("00 00 01"), content());
    }

    @Test
    void theGridShowsOneBlockOfWordsAndTheListAllWords() {
        this.board.drop("rom", 10, 10);
        this.rom.baseProperty().set(8);
        assertEquals(List.of(0, 8), this.rom.bases());
        assertEquals(List.of(8, 9, 10, 11, 12, 13, 14), this.rom.listed());
        this.rom.toggle(1, 3);
        assertEquals(Optional.of("00 00 00 00 00 00 00 00 00 01"), content());
        assertEquals("09", this.rom.addressText(9));

        this.rom.viewProperty().set(RomEditorViewModel.View.GRID_8);
        assertEquals(8, this.rom.rows());
        assertEquals(15, this.rom.listed().getLast());
        this.rom.viewProperty().set(RomEditorViewModel.View.LIST);
        assertEquals(0, this.rom.rows());
        assertEquals(16, this.rom.listed().size());

        // fewer address bits: the block moves back into the ROM
        this.properties.commit(Property.ADDRESS_BITS, "2");
        assertEquals(0, this.rom.baseProperty().get());
        assertEquals(List.of(0), this.rom.bases());
        assertEquals(4, this.rom.listed().size());
        this.rom.viewProperty().set(RomEditorViewModel.View.GRID_7);
        assertEquals(4, this.rom.rows());
        assertEquals(Optional.empty(), content());
    }

    @Test
    void wordsAreShownAndTypedInHexOrBinary() {
        this.board.drop("rom", 10, 10);
        assertTrue(this.rom.enter(2, "a"));
        assertEquals(Optional.of("00 00 0A"), content());
        assertEquals("0A", this.rom.wordText(2));
        // more than four data bits do not fit
        assertFalse(this.rom.enter(2, "1F"));
        assertFalse(this.rom.accepts("1G"));
        assertFalse(this.rom.accepts("123"));

        this.rom.hexProperty().set(false);
        assertEquals("1010", this.rom.wordText(2));
        assertEquals("0000", this.rom.wordText(3));
        assertTrue(this.rom.accepts("0110"));
        assertFalse(this.rom.accepts("01102"));
        assertFalse(this.rom.accepts("10000"));
        assertTrue(this.rom.enter(3, "11"));
        assertEquals(Optional.of("00 00 0A 03"), content());
        assertFalse(this.rom.enter(3, ""));
        assertFalse(this.rom.enter(16, "1"));
    }

    @Test
    void theListMarksTheAddressAtTheInputsOfTheSelectedRom() {
        final var main = new Circuit("main", "Main", List.of(
                Component.of("k1", "constant", 0, 0).with("value", "1"), Component.of("k2", "constant", 0, 4),
                Component.of("rom1", "rom", 10, 0)), List.of(),
                List.of(Wire.of("k1.Y", "rom1.A0"), Wire.of("k2.Y", "rom1.A1"), Wire.of("k2.Y", "rom1.A2")));
        this.board.setProject(new Project("main", List.of(main)));
        this.board.pressed(14, 4, false);
        this.board.released(14, 4);
        // A3 is open and reads unknown
        assertEquals(-1, this.rom.currentAddressProperty().get());

        final var connected = new Circuit("main", "Main", main.components(), List.of(),
                List.of(Wire.of("k1.Y", "rom1.A0"), Wire.of("k2.Y", "rom1.A1"), Wire.of("k2.Y", "rom1.A2"),
                        Wire.of("k1.Y", "rom1.A3")));
        this.board.setProject(new Project("main", List.of(connected)));
        this.board.pressed(14, 4, false);
        this.board.released(14, 4);
        assertEquals(9, this.rom.currentAddressProperty().get());

        this.board.pressed(40, 40, false);
        this.board.released(40, 40);
        assertEquals(-1, this.rom.currentAddressProperty().get());
    }
}
