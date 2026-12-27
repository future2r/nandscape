package name.ulbricht.nandscape.view;

import java.util.Random;

import javafx.scene.image.Image;
import javafx.scene.image.WritableImage;
import javafx.scene.paint.ImagePattern;
import javafx.scene.paint.Paint;

/// The textures of the board and the workbench, repeated from tiles.
final class BoardTextures {

    /// The glass weave that shows through the solder mask.
    static final Paint SOLDER_MASK = pattern(solderMask());
    /// The ESD mat of the workbench.
    static final Paint MAT = pattern(mat());

    /// The size of a tile, in pixels.
    private static final int SIZE = 160;
    /// How wide a thread of the glass weave is, in pixels.
    private static final int THREAD_WIDTH = 4;

    private BoardTextures() {
    }

    private static Paint pattern(final Image tile) {
        return new ImagePattern(tile, 0, 0, SIZE, SIZE, false);
    }

    /// Draws faint diagonal threads and a fine grain.
    private static Image solderMask() {
        final var random = new Random(1);
        final var image = new WritableImage(SIZE, SIZE);
        final var writer = image.getPixelWriter();
        for (var x = 0; x < SIZE; x++) {
            for (var y = 0; y < SIZE; y++) {
                // the threads cross at right angles, at 45° to the edges; the offset keeps the operands positive
                final var warp = (x + y) / THREAD_WIDTH % 2 == 0;
                final var weft = (x - y + SIZE) / THREAD_WIDTH % 2 == 0;
                final var grain = random.nextDouble();
                writer.setColor(x, y, warp == weft ? BoardColor.white(0.018 + grain * 0.02)
                        : BoardColor.black(0.03 + grain * 0.03));
            }
        }
        return image;
    }

    /// Draws a fine, even grain.
    private static Image mat() {
        final var random = new Random(2);
        final var image = new WritableImage(SIZE, SIZE);
        final var writer = image.getPixelWriter();
        for (var x = 0; x < SIZE; x++) {
            for (var y = 0; y < SIZE; y++) {
                final var grain = random.nextDouble();
                writer.setColor(x, y, grain < 0.5 ? BoardColor.white(grain * 0.06)
                        : BoardColor.black((grain - 0.5) * 0.1));
            }
        }
        return image;
    }
}
