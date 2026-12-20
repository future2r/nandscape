package name.ulbricht.nandscape.view;

import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.stream.IntStream;

import javafx.beans.property.BooleanProperty;
import javafx.beans.property.IntegerProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.ReadOnlyIntegerProperty;
import javafx.beans.property.ReadOnlyIntegerWrapper;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleIntegerProperty;
import javafx.beans.property.SimpleObjectProperty;

import name.ulbricht.nandscape.model.RomContent;

/// The content editor of a ROM in the properties panel: a grid of dots for a block of words, one row per word and
/// one column per data bit with the highest bit on the left, and beside it the words with their addresses in hex or
/// binary, which can also be typed. The view "one word per row" shows the list of all words alone.
public final class RomEditorViewModel {

    /// What the editor shows.
    public enum View {

        /// A grid of 7 rows, for characters of 5×7 dots.
        GRID_7,

        /// A grid of 8 rows.
        GRID_8,

        /// The list of all words without a grid.
        LIST
    }

    /// The words of a block in the grid views; a block starts at a multiple of this.
    public static final int BLOCK = 8;

    private static final int GRID_7_ROWS = 7;

    private final ReadOnlyObjectWrapper<RomContent> content = new ReadOnlyObjectWrapper<>(this, "content",
            RomContent.EMPTY);
    private final ReadOnlyIntegerWrapper addressBits = new ReadOnlyIntegerWrapper(this, "addressBits", 4);
    private final ReadOnlyIntegerWrapper dataBits = new ReadOnlyIntegerWrapper(this, "dataBits", 4);
    private final ObjectProperty<View> view = new SimpleObjectProperty<>(this, "view", View.GRID_7);
    private final IntegerProperty base = new SimpleIntegerProperty(this, "base");
    private final BooleanProperty hex = new SimpleBooleanProperty(this, "hex", true);
    private final ReadOnlyIntegerWrapper currentAddress = new ReadOnlyIntegerWrapper(this, "currentAddress", -1);
    private final Consumer<String> committer;

    /// Creates the editor.
    ///
    /// @param committer receives the new value of the property `content`
    RomEditorViewModel(final Consumer<String> committer) {
        this.committer = committer;
    }

    /// The words of the ROM.
    ///
    /// @return the observable content
    public ReadOnlyObjectProperty<RomContent> contentProperty() {
        return this.content.getReadOnlyProperty();
    }

    /// The number of address bits.
    ///
    /// @return the observable number, 1 to 8
    public ReadOnlyIntegerProperty addressBitsProperty() {
        return this.addressBits.getReadOnlyProperty();
    }

    /// The number of data bits, which is the number of columns of the grid.
    ///
    /// @return the observable number, 1 to 8
    public ReadOnlyIntegerProperty dataBitsProperty() {
        return this.dataBits.getReadOnlyProperty();
    }

    /// What the editor shows.
    ///
    /// @return the property
    public ObjectProperty<View> viewProperty() {
        return this.view;
    }

    /// The first address of the block shown in a grid view ("from address"): a multiple of [#BLOCK].
    ///
    /// @return the property
    public IntegerProperty baseProperty() {
        return this.base;
    }

    /// Whether words are shown in hex rather than in binary.
    ///
    /// @return the property
    public BooleanProperty hexProperty() {
        return this.hex;
    }

    /// The address at the inputs of the ROM while the simulation runs, marked in the list.
    ///
    /// @return the observable address; -1 if it is unknown or there is no simulation
    public ReadOnlyIntegerProperty currentAddressProperty() {
        return this.currentAddress.getReadOnlyProperty();
    }

    /// Returns the number of words of the ROM.
    ///
    /// @return 2 to the power of the address bits
    public int words() {
        return 1 << this.addressBits.get();
    }

    /// Returns the start addresses of the blocks the grid can show.
    ///
    /// @return the multiples of [#BLOCK] below the number of words
    public List<Integer> bases() {
        return IntStream.iterate(0, address -> address < words(), address -> address + BLOCK).boxed().toList();
    }

    /// Returns the number of rows of the grid.
    ///
    /// @return 7 or 8, fewer if the ROM has fewer words; 0 in the view "one word per row"
    public int rows() {
        return switch (this.view.get()) {
            case GRID_7 -> Math.min(GRID_7_ROWS, words());
            case GRID_8 -> Math.min(BLOCK, words());
            case LIST -> 0;
        };
    }

    /// Returns the addresses of the words in the list beside the grid.
    ///
    /// @return the addresses of the rows of the grid, or every address in the view "one word per row"
    public List<Integer> listed() {
        if (this.view.get() == View.LIST) {
            return IntStream.range(0, words()).boxed().toList();
        }
        return IntStream.range(this.base.get(), Math.min(this.base.get() + rows(), words())).boxed().toList();
    }

    /// Tells whether a dot of the grid is set.
    ///
    /// @param row    the row of the grid, 0 for the word at the base address
    /// @param column the column, 0 on the left for the highest data bit
    /// @return `true` if the bit is 1
    public boolean dot(final int row, final int column) {
        return (this.content.get().word(this.base.get() + row) >> bit(column) & 1) == 1;
    }

    /// Switches a dot of the grid.
    ///
    /// @param row    the row of the grid
    /// @param column the column, 0 on the left
    public void toggle(final int row, final int column) {
        final var address = this.base.get() + row;
        if (row < 0 || row >= rows() || column < 0 || column >= this.dataBits.get() || address >= words()) {
            return;
        }
        commit(this.content.get().with(address, this.content.get().word(address) ^ 1 << bit(column)));
    }

    /// Returns the address of a word for the list.
    ///
    /// @param address the address
    /// @return two upper-case hex digits
    public String addressText(final int address) {
        return HexFormat.of().toHexDigits((byte) address).toUpperCase(Locale.ROOT);
    }

    /// Returns a word for the list.
    ///
    /// @param address the address
    /// @return two hex digits, or as many binary digits as there are data bits
    public String wordText(final int address) {
        final var word = this.content.get().word(address);
        if (this.hex.get()) {
            return HexFormat.of().toHexDigits((byte) word).toUpperCase(Locale.ROOT);
        }
        final var binary = Integer.toBinaryString(word);
        return "0".repeat(Math.max(0, this.dataBits.get() - binary.length())) + binary;
    }

    /// Tells whether a text could be the start of a word, so that a field can refuse other keys.
    ///
    /// @param text the text of the field after a key press
    /// @return `true` for up to two hex digits, or up to as many binary digits as there are data bits
    public boolean accepts(final String text) {
        return this.hex.get() ? text.length() <= 2 && text.chars().allMatch(HexFormat::isHexDigit)
                : text.length() <= this.dataBits.get() && text.chars().allMatch(c -> c == '0' || c == '1');
    }

    /// Takes over a typed word.
    ///
    /// @param address the address
    /// @param text    the word in hex or binary, as the list shows them
    /// @return `false` if the text is no word that fits the data bits; nothing changes then
    public boolean enter(final int address, final String text) {
        final var stripped = text.strip();
        final var value = parse(stripped);
        if (address < 0 || address >= words() || value.isEmpty() || value.get() >= 1 << this.dataBits.get()) {
            return false;
        }
        if (value.get() != this.content.get().word(address)) {
            commit(this.content.get().with(address, value.get()));
        }
        return true;
    }

    /// Shows a ROM.
    ///
    /// @param newContent     its words
    /// @param newAddressBits its address bits
    /// @param newDataBits    its data bits
    void show(final RomContent newContent, final int newAddressBits, final int newDataBits) {
        this.addressBits.set(newAddressBits);
        this.dataBits.set(newDataBits);
        this.base.set(clampBase(this.base.get()));
        this.content.set(newContent);
    }

    /// Sets the address at the inputs of the ROM.
    ///
    /// @param address the address, or -1 if it is unknown
    void setCurrentAddress(final int address) {
        this.currentAddress.set(address);
    }

    private Optional<Integer> parse(final String text) {
        if (text.isEmpty() || !accepts(text)) {
            return Optional.empty();
        }
        return Optional.of(Integer.parseInt(text, this.hex.get() ? 16 : 2));
    }

    private int bit(final int column) {
        return this.dataBits.get() - 1 - column;
    }

    private int clampBase(final int value) {
        return Math.clamp(value - Math.floorMod(value, BLOCK), 0, Math.max(0, words() - BLOCK));
    }

    private void commit(final RomContent changed) {
        this.committer.accept(changed.format());
    }
}
