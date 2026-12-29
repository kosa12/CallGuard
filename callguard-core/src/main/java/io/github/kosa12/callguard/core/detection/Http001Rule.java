package io.github.kosa12.callguard.core.detection;

import io.github.kosa12.callguard.core.model.FlowSnapshot;
import io.github.kosa12.callguard.core.model.Invocation;
import io.github.kosa12.callguard.core.model.Violation;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * HTTP001: equivalent safe requests repeated inside one flow.
 * <ul>
 *   <li>A state-changing request between two reads starts a new group (the re-read is legitimate). How far a write
 *       reaches is set by {@link WriteScope}; paths that are declared read-only never count as writes.</li>
 *   <li>Failed requests never count when {@code ignoreFailed} (retry after failure).</li>
 *   <li>Overlapping calls get MEDIUM confidence; the same call site 3+ times (polling/loop) gets LOW; the rest HIGH.</li>
 * </ul>
 */
public final class Http001Rule implements DetectionRule {

    public static final String ID = "HTTP001";

    /** Which reads a write makes legitimate to repeat. */
    public enum WriteScope {
        /** Every read of the same host and port. */
        HOST,
        /** Reads of the written path, of anything under it, and of anything above it, on the same host and port. */
        RESOURCE,
        /** None. */
        NONE
    }

    /** Everything else counts as a write, so repeating it is never reported. */
    private static final Set<String> READS = Set.of("GET", "HEAD", "OPTIONS");

    private final WriteScope writeScope;
    private final List<Pattern> readOnly;
    private final Set<String> methods;
    private final int maxOccurrences;
    private final boolean ignoreFailed;
    private final List<Pattern> excludes;

    public Http001Rule(Set<String> methods, int maxOccurrences, boolean ignoreFailed, List<String> excludePaths) {
        this(methods, maxOccurrences, ignoreFailed, excludePaths, WriteScope.HOST, List.of());
    }

    public Http001Rule(Set<String> methods, int maxOccurrences, boolean ignoreFailed, List<String> excludePaths,
                       WriteScope writeScope, List<String> readOnlyPaths) {
        this.writeScope = writeScope;
        this.readOnly = readOnlyPaths.stream().map(Http001Rule::glob).toList();
        this.methods = methods.stream().map(m -> m.toUpperCase(Locale.ROOT)).collect(java.util.stream.Collectors.toUnmodifiableSet());
        if (!READS.containsAll(this.methods)) {
            throw new IllegalArgumentException("CallGuard can only check GET, HEAD and OPTIONS for repetition, but "
                    + "callguard.http.methods is " + methods);
        }
        this.maxOccurrences = maxOccurrences;
        this.ignoreFailed = ignoreFailed;
        this.excludes = excludePaths.stream().map(Http001Rule::glob).toList();
    }

    @Override
    public List<Violation> evaluate(FlowSnapshot flow) {
        List<Violation> out = new ArrayList<>();
        Map<String, List<Invocation>> groups = new LinkedHashMap<>();
        List<Invocation> ordered = flow.invocations().stream().sorted(Comparator.comparing(Invocation::start)).toList();
        for (Invocation inv : ordered) {
            String method = inv.method().toUpperCase(Locale.ROOT);
            if (!READS.contains(method)) {
                // a write may change what the next read returns: close the open groups it reaches
                if (matches(readOnly, inv.path())) {
                    continue;
                }
                groups.values().removeIf(group -> {
                    boolean reached = reaches(inv, group.getFirst());
                    if (reached) {
                        flush(flow, group, out);
                    }
                    return reached;
                });
            } else if (methods.contains(method) && !matches(excludes, inv.path())
                    && !(ignoreFailed && inv.failed())) {
                groups.computeIfAbsent(inv.fingerprint(), _ -> new ArrayList<>()).add(inv);
            }
        }
        groups.values().forEach(g -> flush(flow, g, out));
        return out;
    }

    private static boolean matches(List<Pattern> patterns, String path) {
        return patterns.stream().anyMatch(p -> p.matcher(path).matches());
    }

    private boolean reaches(Invocation write, Invocation read) {
        if (writeScope == WriteScope.NONE || !write.authority().equals(read.authority())) {
            return false;
        }
        String written = directory(write.path());
        String fetched = directory(read.path());
        return writeScope == WriteScope.HOST || written.startsWith(fetched) || fetched.startsWith(written);
    }

    /** With a trailing slash, so that a prefix only matches whole segments: /customers/4 is not above /customers/42. */
    private static String directory(String path) {
        return path.endsWith("/") ? path : path + "/";
    }

    private void flush(FlowSnapshot flow, List<Invocation> group, List<Violation> out) {
        if (group.size() <= maxOccurrences) {
            return;
        }
        List<Invocation> redundant = group.subList(maxOccurrences, group.size());
        Invocation first = group.getFirst();
        out.add(new Violation(ID, "Potentially redundant downstream HTTP request", flow,
                first.method() + " " + first.url(), List.copyOf(group), redundant.size(),
                redundant.stream().mapToLong(Invocation::durationMs).sum(), confidence(group),
                "Investigate whether the previously retrieved response can be reused within this flow."));
    }

    private static Violation.Confidence confidence(List<Invocation> g) {
        for (int i = 1; i < g.size(); i++) {
            if (g.get(i).start().isBefore(g.get(i - 1).start().plusMillis(g.get(i - 1).durationMs()))) {
                return Violation.Confidence.MEDIUM; // concurrent equivalent requests
            }
        }
        boolean sameSite = g.stream().map(Invocation::stack).distinct().count() == 1;
        return sameSite && g.size() >= 3 ? Violation.Confidence.LOW : Violation.Confidence.HIGH;
    }

    /** Ant-style: {@code **} crosses '/', {@code *} does not. */
    static Pattern glob(String g) {
        StringBuilder re = new StringBuilder();
        for (int i = 0; i < g.length(); i++) {
            char c = g.charAt(i);
            if (c == '*' && i + 1 < g.length() && g.charAt(i + 1) == '*') {
                re.append(".*");
                i++;
            } else if (c == '*') {
                re.append("[^/]*");
            } else if (c == '?') {
                re.append("[^/]");
            } else {
                re.append(Pattern.quote(String.valueOf(c)));
            }
        }
        return Pattern.compile(re.toString());
    }
}
