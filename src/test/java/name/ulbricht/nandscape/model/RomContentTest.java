package name.ulbricht.nandscape.model;

import java.util.List;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RomContentTest {

    @Test
    void theContentIsReadAndWrittenAsHexWords() {
        final var content = RomContent.parse(" 0e 11  13 00 ");
        assertEquals(List.of(0x0E, 0x11, 0x13), content.words());
        assertEquals("0E 11 13", content.format());
        assertEquals(0x11, content.word(1));
        assertEquals(0, content.word(200));
        assertEquals(RomContent.EMPTY, RomContent.parse(""));
        assertEquals("", RomContent.EMPTY.format());
    }

    @Test
    void invalidWordsAreRefused() {
        assertThrows(IllegalArgumentException.class, () -> RomContent.parse("100"));
        assertThrows(IllegalArgumentException.class, () -> RomContent.parse("0G"));
        assertThrows(IllegalArgumentException.class, () -> RomContent.parse("1,2"));
        assertThrows(IllegalArgumentException.class, () -> new RomContent(List.of(256)));
        assertEquals(RomContent.EMPTY, RomContent.of(Component.of("rom1", "rom", 0, 0).with("content", "xyz")));
    }

    @Test
    void wordsAreChangedAndCutToTheSizeOfTheRom() {
        final var content = RomContent.EMPTY.with(3, 0xFF);
        assertEquals("00 00 00 FF", content.format());
        assertEquals("", content.with(3, 0).format());
        // two address bits keep four words, three data bits keep the lowest three bits
        assertEquals("00 00 00 07", content.fit(2, 3).format());
        assertEquals("", content.fit(1, 8).format());
    }
}
