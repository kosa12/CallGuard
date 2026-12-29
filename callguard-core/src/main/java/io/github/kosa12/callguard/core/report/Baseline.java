package io.github.kosa12.callguard.core.report;

import io.github.kosa12.callguard.core.model.FlowSnapshot;
import io.github.kosa12.callguard.core.model.Invocation;
import io.github.kosa12.callguard.core.model.Violation;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.TreeSet;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Findings a team has accepted for now, one per line: {@code RULE | business flow | request}. Lines starting with
 * {@code #} are comments, and {@code *} stands for any one path segment (or a host).
 *
 * <p>A finding is identified by what stays the same from run to run: no line numbers, test names or counts; path
 * segments that look like IDs become {@code {id}}; query values are dropped; and a local address loses its port.
 */
public final class Baseline {

    private static final String HEADER = """
            # CallGuard baseline: findings accepted for now. They are reported but do not fail tests.
            # Remove a line once the call is fixed. Use * for a path segment that differs between runs, such as a name.
            """;
    private static final Pattern VERSION = Pattern.compile("v\\d+");
    private static final Pattern DIGIT = Pattern.compile("\\d");
    private static final Pattern LOOPBACK = Pattern.compile("localhost|127(\\.\\d+){3}|\\[::1]|\\[0:0:0:0:0:0:0:1]");

    private final List<Pattern> accepted;

    private Baseline(List<String> lines) {
        this.accepted = lines.stream().map(String::strip).filter(l -> !l.isEmpty() && !l.startsWith("#"))
                .map(Baseline::compile).toList();
    }

    public static Baseline of(List<String> lines) {
        return new Baseline(lines);
    }

    public boolean covers(Violation violation) {
        String entry = entry(violation);
        return accepted.stream().anyMatch(p -> p.matcher(entry).matches());
    }

    /** The line that identifies this finding. */
    public static String entry(Violation violation) {
        return violation.rule() + " | " + normalized(violation.flow().entryPoint()) + " | " + request(violation);
    }

    /** The endpoint to group a flow under in reports: the matched route, or else the path with IDs replaced. */
    static String endpoint(FlowSnapshot flow) {
        return flow.route() != null ? flow.route() : normalized(flow.entryPoint());
    }

    private static String normalized(String entryPoint) {
        int space = entryPoint.indexOf(' ');
        return entryPoint.substring(0, space + 1) + path(entryPoint.substring(space + 1));
    }

    /** A custom rule may report a finding that is not about particular calls; its own description then identifies it. */
    static String request(Violation violation) {
        if (violation.invocations().isEmpty()) {
            return violation.request();
        }
        Invocation call = violation.invocations().getFirst();
        return call.method() + " " + call.scheme() + "://" + authority(call) + path(call.path()) + query(call.query());
    }

    /** Adds the findings that are not covered yet. Existing lines, including comments, are kept. */
    public static void add(Path file, Collection<Violation> found) throws IOException {
        List<String> lines = Files.exists(file) ? new ArrayList<>(Files.readAllLines(file)) : new ArrayList<>(HEADER.lines().toList());
        Baseline existing = of(lines);
        lines.addAll(found.stream().filter(v -> !existing.covers(v)).map(Baseline::entry)
                .collect(Collectors.toCollection(TreeSet::new)));
        Path directory = file.toAbsolutePath().getParent();
        Files.createDirectories(directory);
        // not createTempFile: it makes files only their owner can read, and the baseline would stay that way
        Path temporary = directory.resolve("baseline" + UUID.randomUUID() + ".tmp");
        Files.write(temporary, lines, StandardCharsets.UTF_8);
        Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
    }

    private static Pattern compile(String line) {
        return Pattern.compile(Arrays.stream(line.split("\\*", -1)).map(Pattern::quote)
                .collect(Collectors.joining("[^/?| ]*")));
    }

    /** Tests reach stubs on a random local port, so the port says nothing about which service it is. */
    private static String authority(Invocation call) {
        if (LOOPBACK.matcher(call.host()).matches()) {
            return "localhost";
        }
        boolean standard = call.port() == ("https".equalsIgnoreCase(call.scheme()) ? 443 : 80);
        return standard ? call.host() : call.host() + ":" + call.port();
    }

    private static String path(String path) {
        return Arrays.stream(path.split("/", -1))
                .map(s -> DIGIT.matcher(s).find() && !VERSION.matcher(s).matches() ? "{id}" : s)
                .collect(Collectors.joining("/"));
    }

    private static String query(String query) {
        if (query == null || query.isEmpty()) {
            return "";
        }
        return "?" + Arrays.stream(query.split("&")).map(p -> p.split("=", 2)[0]).sorted().distinct()
                .collect(Collectors.joining("&"));
    }
}
