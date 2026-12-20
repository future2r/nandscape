package name.ulbricht.nandscape.model;

import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;

/// The words of a ROM, as stored in its property `content`: two hex digits per word from address 0, separated by
/// spaces, for example `0E 11 13`. Trailing zero words are left out, so an empty ROM has an empty text.
///
/// @param words the words from address 0, each from 0 to 255, without trailing zero words
public record RomContent(List<Integer> words) {

    /// The name of the property in files.
    public static final String PROPERTY = "content";

    /// A ROM whose words are all 0.
    public static final RomContent EMPTY = new RomContent(List.of());

    private static final int MAX_WORD = 0xFF;
    private static final int MAX_WORDS = 256;

    /// Checks the words and drops trailing zero words.
    ///
    /// @throws IllegalArgumentException if a word is out of range or there are more than 256 words
    public RomContent {
        final var copy = new ArrayList<>(words);
        while (!copy.isEmpty() && copy.getLast() == 0) {
            copy.removeLast();
        }
        if (copy.size() > MAX_WORDS) {
            throw new IllegalArgumentException(copy.size() + " words");
        }
        for (final int word : copy) {
            if (word < 0 || word > MAX_WORD) {
                throw new IllegalArgumentException("Word " + word + " out of range");
            }
        }
        words = List.copyOf(copy);
    }

    /// Reads the content of a ROM.
    ///
    /// @param text the property value
    /// @return the content
    /// @throws IllegalArgumentException if the text is not made of hex words from `00` to `FF`
    public static RomContent parse(final String text) {
        final var stripped = text.strip();
        if (stripped.isEmpty()) {
            return EMPTY;
        }
        final var words = new ArrayList<Integer>();
        for (final var word : stripped.split("\\s+")) {
            if (word.length() > 2 || !word.chars().allMatch(HexFormat::isHexDigit)) {
                throw new IllegalArgumentException("Invalid word " + word);
            }
            words.add(HexFormat.fromHexDigits(word));
        }
        return new RomContent(words);
    }

    /// Returns the content of a ROM component.
    ///
    /// @param component the ROM
    /// @return its content; empty if the property is missing or invalid
    public static RomContent of(final Component component) {
        try {
            return parse(component.property(PROPERTY).orElse(""));
        } catch (IllegalArgumentException _) {
            return EMPTY;
        }
    }

    /// Returns a word.
    ///
    /// @param address the address, from 0
    /// @return the word; 0 beyond the stored words
    public int word(final int address) {
        return address >= 0 && address < this.words.size() ? this.words.get(address) : 0;
    }

    /// Returns a copy with one word changed.
    ///
    /// @param address the address, from 0 to 255
    /// @param value   the new word, from 0 to 255
    /// @return the copy
    public RomContent with(final int address, final int value) {
        final var copy = new ArrayList<>(this.words);
        while (copy.size() <= address) {
            copy.add(0);
        }
        copy.set(address, value);
        return new RomContent(copy);
    }

    /// Cuts the content to the size of a ROM: words beyond the address range are dropped, bits beyond the data bits
    /// are cleared.
    ///
    /// @param addressBits the number of address bits, from 1 to 8
    /// @param dataBits    the number of data bits, from 1 to 8
    /// @return the cut content
    public RomContent fit(final int addressBits, final int dataBits) {
        final var mask = (1 << dataBits) - 1;
        return new RomContent(this.words.stream().limit(1L << addressBits).map(word -> word & mask).toList());
    }

    /// Returns the text stored in files.
    ///
    /// @return two upper-case hex digits per word, separated by spaces; empty if all words are 0
    public String format() {
        final var text = new StringBuilder();
        for (final int word : this.words) {
            if (!text.isEmpty()) {
                text.append(' ');
            }
            text.append(HexFormat.of().toHexDigits((byte) word).toUpperCase(Locale.ROOT));
        }
        return text.toString();
    }
}
