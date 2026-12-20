# nandscape

Editor and simulator for digital logic circuits, made for teaching, with Java 27 and JavaFX 27. The specification is
`docs/plan.md` together with the mockups in `docs/design/`; implement one milestone per session and, when a question
comes up that the plan does not answer, ask instead of guessing, then add the answer to the plan.

## Build

- Maven Wrapper (Maven 3.10.3) on JDK 27 (`JAVA_HOME`); compiling, tests, `exec:exec`, jlink and jpackage use the
  JDK 27 toolchain from `~/.m2/toolchains.xml`.
- `mvnw verify`: compiles with `-Xlint:all -Werror`, runs Checkstyle (also on test code), all tests, and javadoc with
  doclint on the main code (every public and protected element needs a complete doc comment).
- `mvnw compile exec:exec`: starts the application.
- `mvnw -Ppackage package`: runtime image `target/image`, application folder `target/dist` and a ZIP of it.
- Project-specific values go into the POM's "Project" properties. All plugin and library versions are pinned as
  properties; check for updates with `mvnw versions:display-plugin-updates versions:display-property-updates`.

## Rules

- Never start the application without asking first: it opens a window on the user's PC.
- Run `mvnw verify` before every commit and commit only if it passes. Then review the diff for leftovers (debug
  output, commented-out code, missing tests).
- Code, identifiers, Javadoc and all documentation are in English.
- Doc comments are Markdown only (`///`, JEP 467); never write `/** */`.
- Local variables use `var` wherever the type stays exactly the same (not with `null`, lambdas, array initializers,
  numeric widening or boxing).
- `final` wherever possible: local variables, parameters and catch parameters that are not reassigned. Every instance
  field is accessed with `this.` (Checkstyle enforces both).
- `Main` in the root package only launches the application; the JavaFX application class is `NandscapeApp`.
- Settings are stored with `java.util.prefs` under the node `name/ulbricht/nandscape`; tests use the in-memory
  preferences factory.
- Text files follow `.editorconfig`.

## Project specifics

- Every package except `view` (and the root package) is independent of JavaFX; keep it that way. The package layout
  is in `docs/plan.md` under "Architecture".
- MVVM: `MainViewModel` holds all state and commands and needs no running JavaFX. `MainViewController` only binds and
  forwards.
- Build the UI in FXML where possible; only what is drawn or computed is built in Java.
- Colors are defined only in `MainView.css`, for light and, in the media query, for dark. The circuit board keeps its
  colors in both schemes.
- Every text exists in English (`messages.properties`) and German (`messages_de.properties`); `MessagesTest` checks
  that both define the same keys.
- Tests need no display: JavaFX runs on its headless platform (`test.jvm.options`); keep it that way.
- Look at the UI without opening a window: `mvnw test -Dtest=MainViewTest` with `-Dscreenshot=target/screenshot.png`
  (light, English) or `-Dscreenshot.dark=target/screenshot-dark.png` (dark, German). After a visible change, render
  `docs/screenshot.png` again.
- Never edit the PNG/ICO/ICNS icons by hand: change `tools/IconGenerator.java`, run `java tools/IconGenerator.java`
  and commit its output.
- Never edit the library circuits and examples (`library/`, `examples/` in the resources) by hand: change
  `tools/LibraryGenerator.java`, run it after `mvnw compile` with `java -cp target/classes tools/LibraryGenerator.java`
  and commit its output. `-Dscreenshot.library=target/library` with `MainViewTest` renders every library circuit.
