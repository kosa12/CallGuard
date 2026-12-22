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
 *   <li>A state-changing request to the same host:port between two reads starts a new group (the re-read is legitimate).</li>
 *   <li>Failed requests never count when {@code ignoreFailed} (retry after failure).</li>
 *   <li>Overlapping calls get MEDIUM confidence; the same call site 3+ times (polling/loop) gets LOW; the rest HIGH.</li>
 * </ul>
 */
public final class Http001Rule implements DetectionRule {

    public static final String ID = "HTTP001";

    private final Set<String> methods;
    private final int maxOccurrences;
    private final boolean ignoreFailed;
    private final List<Pattern> excludes;

    public Http001Rule(Set<String> methods, int maxOccurrences, boolean ignoreFailed, List<String> excludePaths) {
        this.methods = methods.stream().map(m -> m.toUpperCase(Locale.ROOT)).collect(java.util.stream.Collectors.toUnmodifiableSet());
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
            if (!method.equals("GET") && !method.equals("HEAD") && !method.equals("OPTIONS")) {
                // a write may change what the next read returns: close this host's open groups
                groups.entrySet().removeIf(e -> {
                    boolean same = e.getValue().getFirst().authority().equals(inv.authority());
                    if (same) {
                        flush(flow, e.getValue(), out);
                    }
                    return same;
                });
            } else if (methods.contains(method) && excludes.stream().noneMatch(p -> p.matcher(inv.path()).matches())
                    && !(ignoreFailed && inv.failed())) {
                groups.computeIfAbsent(inv.fingerprint(), k -> new ArrayList<>()).add(inv);
            }
        }
        groups.values().forEach(g -> flush(flow, g, out));
        return out;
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
