# nandscape

A graphical editor and simulator for digital logic circuits, with Java 27 and JavaFX 27. It is made for teaching: every
building block that is not a primitive can be opened as a glass box to show what it is made of – from a 7-segment
decoder down to single NAND gates. The canvas looks like a circuit board, the components like chips on it.

![nandscape: the main window](docs/screenshot.png)

The application is at an early stage. Circuits of gates, switches, buttons, clocks, LEDs and 7-segment displays can
be drawn and simulated: drag components from the palette onto the board, drag from pin to pin to draw a wire, and
start the simulation with F5 to operate switches and buttons with the mouse. Projects are saved as
`.nandscape` files; undo, copy and paste and a properties panel help with editing. A selection can become a
sub-circuit; a double-click opens its chip as a glass box that shows its inside while the simulation runs, and
Ctrl+double-click opens it in a tab of its own. A built-in library adds adders, a multiplexer, a decoder, latches,
flip-flops, counters and a 7-segment decoder; its circuits can be opened but not changed until they are copied into
the project. The File menu opens examples such as a counter with a 7-segment display. In slow motion signals travel
at as little as one tick per second, and the seed of the random power-up values can be set in the Simulation menu.

## Requirements

- JDK 27, with `JAVA_HOME` pointing to it: Maven runs on it.
- An entry for this JDK in `~/.m2/toolchains.xml`: compiling, testing, running and packaging use it.

  ```xml
  <toolchains>
      <toolchain>
          <type>jdk</type>
          <provides>
              <version>27</version>
          </provides>
          <configuration>
              <jdkHome>/path/to/jdk-27</jdkHome>
          </configuration>
      </toolchain>
  </toolchains>
  ```

Maven itself is provided by the Maven Wrapper.

## Build and run

| Command | Result |
|---|---|
| `./mvnw verify` | Compiles (warnings are errors), checks the code style with Checkstyle, runs the tests, checks the Javadoc for completeness |
| `./mvnw compile exec:exec` | Starts the application |
| `./mvnw -Ppackage package` | Runtime image (`target/image`), application folder (`target/dist/nandscape`) and its ZIP |

On Windows use `mvnw.cmd` instead of `./mvnw`.

## Releases

A release is a commit whose POM carries the version without `-SNAPSHOT`, with a tag `vX.Y.Z` on it. The example
releases `1.0.0` from an up-to-date `main` without local changes; `app.version` in `pom.xml` must already be `1.0.0`.
The quotes are needed in PowerShell.

```
./mvnw versions:set "-DnewVersion=1.0.0" "-DgenerateBackupPoms=false"
./mvnw verify
git commit -am "Release 1.0.0"
git tag v1.0.0
./mvnw versions:set "-DnewVersion=1.0.1-SNAPSHOT" "-DgenerateBackupPoms=false"
./mvnw versions:set-property "-Dproperty=app.version" "-DnewVersion=1.0.1" "-DgenerateBackupPoms=false"
./mvnw verify
git commit -am "Start development of 1.0.1"
git push origin main v1.0.0
```

The tag starts the workflow `release.yml`. It builds and tests the application and publishes a GitHub release with a ZIP
each for Windows and Linux (x64). The ZIPs contain their own Java runtime and are not signed. If the workflow fails
because of the code, fix it and release the next version instead of moving the tag.

## License

[MIT License](LICENSE)
