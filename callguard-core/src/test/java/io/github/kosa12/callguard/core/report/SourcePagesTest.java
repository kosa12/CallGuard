package io.github.kosa12.callguard.core.report;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.kosa12.callguard.core.model.FlowSnapshot;
import io.github.kosa12.callguard.core.model.Frame;
import io.github.kosa12.callguard.core.model.Invocation;
import io.github.kosa12.callguard.core.model.Violation;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SourcePagesTest {

    @TempDir
    Path dir;

    private static List<Violation> findings(Frame... frames) {
        Invocation call = new Invocation("i", "f", "GET", "http", "svc", 80, "/a", "", "fp", 200, 1, Instant.EPOCH,
                List.of(frames), null);
        return List.of(new Violation("HTTP001", "t", new FlowSnapshot("f", "GET /x", null, List.of(call), 0), "r",
                List.of(call, call), 1, 1, Violation.Confidence.HIGH, "r"));
    }

    private Path write(String file, String content) throws IOException {
        Path path = dir.resolve(file);
        Files.createDirectories(path.getParent());
        return Files.writeString(path, content);
    }

    @Test
    void rendersTheFileWithTheCallingLinesHighlighted() throws IOException {
        write("src/com/example/Shop.java", "class Shop {\n  List<String> a; // one & two\n  buy();\n}\n");
        Frame frame = new Frame("com.example.Shop$Inner", "buy", "Shop.java", 3);

        var link = SourcePages.write(dir.resolve("out"), List.of(dir.resolve("src")), findings(frame));

        assertThat(link.apply(frame)).isEqualTo("sources/com/example/Shop.java.html#L3");
        assertThat(Files.readString(dir.resolve("out/sources/com/example/Shop.java.html")))
                .contains("<tr id=\"L3\" class=\"hit\"><td>3</td><td>  buy();</td></tr>",
                        "<tr id=\"L2\"><td>2</td><td>  List&lt;String&gt; a; // one &amp; two</td></tr>",
                        "href=\"../../../report.html\"");
    }

    @Test
    void framesWithoutAReachableFileGetNoLink() throws IOException {
        write("secret.txt", "password");
        write("src/Present.java", "x");
        Frame missing = new Frame("com.example.Missing", "a", "Missing.java", 1);
        Frame escaping = new Frame("Evil", "a", "../secret.txt", 1);
        Frame topLevel = new Frame("Present", "a", "Present.java", 1);

        var link = SourcePages.write(dir.resolve("out"), List.of(dir.resolve("src")), findings(missing, escaping, topLevel));

        assertThat(link.apply(missing)).isNull();
        assertThat(link.apply(escaping)).isNull();
        assertThat(link.apply(topLevel)).isEqualTo("sources/Present.java.html#L1");
        assertThat(dir.resolve("out/secret.txt.html")).doesNotExist();
    }

    @Test
    void aFileThatIsNotUtf8IsStillShown() throws IOException {
        Path file = write("src/Latin.java", "");
        Files.write(file, "// caf\u00e9".getBytes(StandardCharsets.ISO_8859_1));
        Frame frame = new Frame("Latin", "a", "Latin.java", 1);

        var link = SourcePages.write(dir.resolve("out"), List.of(dir.resolve("src")), findings(frame));

        assertThat(link.apply(frame)).isNotNull();
    }

    @Test
    void aParentThatCannotBeListedStillLeavesThisModulesSources() throws IOException {
        write("app/src/main/java/A.java", "");
        write("pom.xml", "<project/>");
        var original = Files.getPosixFilePermissions(dir);
        Files.setPosixFilePermissions(dir, java.nio.file.attribute.PosixFilePermissions.fromString("-wx------"));
        try {
            assertThat(SourcePages.conventionalDirectories(dir.resolve("app")))
                    .containsExactly(dir.resolve("app/src/main/java"));
        } finally {
            Files.setPosixFilePermissions(dir, original);
        }
    }

    @Test
    void looksInThisModuleAndTheOnesBesideItInABuild() throws IOException {
        write("app/src/main/java/A.java", "");
        write("lib/src/main/kotlin/B.kt", "");
        write("app/README", "");

        // the parent is not a build: whatever lies beside the project is none of CallGuard's business
        assertThat(SourcePages.conventionalDirectories(dir.resolve("app"))).containsExactly(dir.resolve("app/src/main/java"));

        write("pom.xml", "<project/>");
        assertThat(SourcePages.conventionalDirectories(dir.resolve("app")))
                .containsExactly(dir.resolve("app/src/main/java"), dir.resolve("lib/src/main/kotlin"));
        assertThat(SourcePages.conventionalDirectories(dir.getRoot())).isEmpty(); // nothing above the file system root
    }
}
