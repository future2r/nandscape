/// nandscape: an editor and simulator for digital logic circuits that shows how complex building blocks are made of
/// simple ones, down to single NAND gates.
///
/// The only runtime dependency besides the JDK is JavaFX.
module name.ulbricht.nandscape {
    requires java.prefs;
    requires java.xml;

    requires javafx.controls;
    requires javafx.fxml;

    // Only the JavaFX launcher needs access, to create the application class
    exports name.ulbricht.nandscape to javafx.graphics;

    opens name.ulbricht.nandscape.view to javafx.fxml;
}
