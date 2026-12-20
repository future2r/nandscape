package name.ulbricht.nandscape.io;

/// The names of the XML format.
final class ProjectFormat {

    /// The format version this application writes; it reads every version up to this one.
    static final int VERSION = 1;

    static final String ROOT = "nandscape";
    static final String CIRCUIT = "circuit";
    static final String COMPONENT = "component";
    static final String PROPERTY = "property";
    static final String JUNCTION = "junction";
    static final String WIRE = "wire";
    static final String POINT = "point";

    static final String VERSION_ATTRIBUTE = "version";
    static final String MAIN = "main";
    static final String ID = "id";
    static final String NAME = "name";
    static final String TYPE = "type";
    static final String X = "x";
    static final String Y = "y";
    static final String VALUE = "value";
    static final String FROM = "from";
    static final String TO = "to";

    private ProjectFormat() {
    }
}
