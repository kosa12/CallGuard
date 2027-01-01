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
import java.util.function.Function;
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

    private Function<Frame, String> write(List<Violation> findings) throws IOException {
        var link = SourcePages.write(dir.resolve("out"), List.of(dir.resolve("src")), findings, v -> false);
        return frame -> link.apply(findings.getFirst(), frame);
    }

    @Test
    void rendersTheFileWithTheCallingLinesHighlighted() throws IOException {
        write("src/com/example/Shop.java", "class Shop {\n  List<String> a; // one & two\n  buy();\n}\n");
        Frame frame = new Frame("com.example.Shop$Inner", "buy", "Shop.java", 3);

        var link = write(findings(frame));

        assertThat(link.apply(frame)).isEqualTo("sources/f1/com/example/Shop.java.html#L3");
        assertThat(Files.readString(dir.resolve("out/sources/f1/com/example/Shop.java.html")))
                .contains("<tr id=\"L3\" class=\"hit\"><td>3</td><td>  buy();</td></tr>",
                        "<tr id=\"L2\"><td>2</td><td>  List&lt;String&gt; a; // one &amp; two</td></tr>",
                        "href=\"../../../../report.html\"");
    }

    private static Violation finding(List<List<Frame>> paths) {
        List<Invocation> calls = paths.stream().map(p -> new Invocation("i", "f", "GET", "http", "svc", 80, "/a", "",
                "fp", 200, 1, Instant.EPOCH, p, null)).toList();
        return new Violation("HTTP001", "t", new FlowSnapshot("f", "GET /x", null, calls, 0), "GET http://svc/a", calls,
                calls.size() - 1, 1, Violation.Confidence.HIGH, "r");
    }

    @Test
    void saysUnderEachLineWhereTheCallGoesWhereThePathsDivergeAndWhatIsRepeated() throws IOException {
        write("src/Shop.java", "a\nb\nc\nd\n");
        Frame first = new Frame("Shop", "buy", "Shop.java", 1);
        Frame second = new Frame("Shop", "buy", "Shop.java", 2);
        Frame price = new Frame("Shop", "price", "Shop.java", 3);
        Frame client = new Frame("Shop", "get", "Shop.java", 4);

        SourcePages.write(dir.resolve("out"), List.of(dir.resolve("src")),
                List.of(finding(List.of(List.of(first, client), List.of(second, price, client)))), v -> false);

        String toSecond = "<a href=\"../../sources/f1/Shop.java.html#L2\">Shop.buy(Shop.java:2)</a>";
        assertThat(Files.readString(dir.resolve("out/sources/f1/Shop.java.html"))).contains(
                "<a href=\"../../report.html#f1\">Finding 1</a>", "<b>Call 1</b>, step 1 of 2: next is ",
                "Paths diverge here:</span> call 2 via " + toSecond,
                "<b>Call 1</b>, step 2 of 2: request sent here: <code>GET http://svc/a</code></td>",
                "<b>Call 2</b>, step 3 of 3: request sent here: <code>GET http://svc/a</code> <b>again</b></td>",
                "2 calls, 1 potentially redundant");
    }

    @Test
    void everyVariantOfAFindingHasPagesOfItsOwn() throws IOException {
        write("src/Shop.java", "a\nb\n");
        Frame a = new Frame("Shop", "a", "Shop.java", 1);
        Frame b = new Frame("Shop", "b", "Shop.java", 2);
        Violation viaA = finding(List.of(List.of(a), List.of(a)));
        Violation viaAThreeTimes = finding(List.of(List.of(a), List.of(a), List.of(a)));
        Violation viaB = finding(List.of(List.of(b), List.of(b)));
        List<Violation> findings = List.of(viaA, viaAThreeTimes, viaB);

        var link = SourcePages.write(dir.resolve("out"), List.of(dir.resolve("src")), findings, v -> false);

        assertThat(HtmlReport.render(3, 7, findings, v -> false, link)).containsOnlyOnce("<h3 ")
                .contains("<h4 id=\"f1-1\">Call paths, variant 1 of 2</h4>", "sources/f1-1/Shop.java.html#L1",
                        "<h4 id=\"f1-2\">Call paths, variant 2 of 2</h4>", "sources/f1-2/Shop.java.html#L2")
                .doesNotContain("variant 3");
        assertThat(Files.readString(dir.resolve("out/sources/f1-1/Shop.java.html")))
                .contains("<tr id=\"L1\" class=\"hit\">", "<tr id=\"L2\"><td>", "report.html#f1-1\">Finding 1, variant 1</a>");
        assertThat(Files.readString(dir.resolve("out/sources/f1-2/Shop.java.html")))
                .contains("<tr id=\"L1\"><td>", "<tr id=\"L2\" class=\"hit\">");
    }

    @Test
    void findsWherePathsDiverge() {
        Frame entry = new Frame("A", "a", "A.java", 1);
        Frame otherLine = new Frame("A", "a", "A.java", 2);
        Frame b = new Frame("B", "b", "B.java", 1);
        Frame c = new Frame("C", "c", "C.java", 1);

        assertThat(CallPaths.of(finding(List.of(List.of(entry, b), List.of(entry, b)))).split()).isEqualTo(-1);
        assertThat(CallPaths.of(finding(List.of(List.of(entry, b), List.of(otherLine, b)))).split()).isZero();
        assertThat(CallPaths.of(finding(List.of(List.of(entry, b, b), List.of(entry, b, c)))).split()).isEqualTo(1);
        // the third call is the one that differs, one path is the start of another, and nothing is shared
        assertThat(CallPaths.of(finding(List.of(List.of(entry, b), List.of(entry, b), List.of(entry, c)))).split()).isZero();
        assertThat(CallPaths.of(finding(List.of(List.of(entry, b), List.of(entry, b, c)))).split()).isEqualTo(1);
        assertThat(CallPaths.of(finding(List.of(List.of(b), List.of(c), List.of()))).split()).isZero();
    }

    @Test
    void framesWithoutAReachableFileGetNoLink() throws IOException {
        write("secret.txt", "password");
        write("src/Present.java", "x");
        Frame missing = new Frame("com.example.Missing", "a", "Missing.java", 1);
        Frame escaping = new Frame("Evil", "a", "../secret.txt", 1);
        Frame topLevel = new Frame("Present", "a", "Present.java", 1);

        var link = write(findings(missing, escaping, topLevel));

        assertThat(link.apply(missing)).isNull();
        assertThat(link.apply(escaping)).isNull();
        assertThat(link.apply(topLevel)).isEqualTo("sources/f1/Present.java.html#L1");
        assertThat(dir.resolve("out/secret.txt.html")).doesNotExist();
    }

    @Test
    void aFileThatIsNotUtf8IsStillShown() throws IOException {
        Path file = write("src/Latin.java", "");
        Files.write(file, "// caf\u00e9".getBytes(StandardCharsets.ISO_8859_1));
        Frame frame = new Frame("Latin", "a", "Latin.java", 1);

        var link = write(findings(frame));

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
