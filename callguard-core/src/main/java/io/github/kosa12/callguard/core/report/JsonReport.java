package io.github.kosa12.callguard.core.report;

import io.github.kosa12.callguard.core.model.Frame;
import io.github.kosa12.callguard.core.model.Violation;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Renders the machine-readable report. Hand-written JSON keeps core free of dependencies; output order is deterministic. */
public final class JsonReport {

    private JsonReport() {
    }

    public static String render(long flows, long calls, List<Violation> violations) {
        List<Violation> sorted = violations.stream().sorted(Comparator
                .comparing((Violation v) -> v.flow().testName() == null ? "" : v.flow().testName())
                .thenComparing(v -> v.flow().entryPoint())
                .thenComparing(Violation::request)
                .thenComparing(v -> v.invocations().isEmpty() ? Instant.EPOCH : v.invocations().getFirst().start())).toList();

        Map<String, Integer> byRule = new TreeMap<>();
        Map<String, Integer> byEntry = new TreeMap<>();
        int redundant = 0;
        long redundantMs = 0;
        List<Object> items = new ArrayList<>();
        for (Violation v : sorted) {
            byRule.merge(v.rule(), 1, Integer::sum);
            byEntry.merge(Baseline.endpoint(v.flow()), 1, Integer::sum);
            redundant += v.redundantCalls();
            redundantMs += v.redundantDurationMs();
            items.add(violation(v));
        }
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("executionFlows", flows);
        summary.put("outgoingHttpCalls", calls);
        summary.put("duplicateRequestGroups", sorted.size());
        summary.put("potentiallyRedundantInvocations", redundant);
        summary.put("cumulativeRedundantDurationMs", redundantMs);
        summary.put("durationNote", "Sum of the redundant calls' own durations; this is NOT the end-to-end latency saving.");
        summary.put("violationsByRule", byRule);
        summary.put("violationsByEntryPoint", byEntry);
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("summary", summary);
        root.put("violations", items);
        StringBuilder sb = new StringBuilder();
        write(root, sb, 0);
        return sb.append('\n').toString();
    }

    private static Map<String, Object> violation(Violation v) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("rule", v.rule());
        m.put("title", v.title());
        m.put("test", v.flow().testName());
        m.put("businessFlow", v.flow().entryPoint());
        m.put("request", v.request());
        m.put("occurrences", v.invocations().size());
        m.put("potentiallyRedundantCalls", v.redundantCalls());
        m.put("cumulativeRedundantDurationMs", v.redundantDurationMs());
        m.put("confidence", v.confidence().name());
        m.put("recommendation", v.recommendation());
        m.put("invocations", v.invocations().stream().map(i -> {
            Map<String, Object> o = new LinkedHashMap<>();
            o.put("id", i.id());
            o.put("start", i.start().toString());
            o.put("durationMs", i.durationMs());
            o.put("status", i.status());
            o.put("error", i.error());
            o.put("stack", i.stack().stream().map(Frame::toString).toList());
            return o;
        }).toList());
        return m;
    }

    private static void write(Object o, StringBuilder sb, int depth) {
        String pad = "  ".repeat(depth + 1);
        switch (o) {
            case null -> sb.append("null");
            case Map<?, ?> m -> {
                if (m.isEmpty()) {
                    sb.append("{}");
                    return;
                }
                sb.append("{\n");
                int n = 0;
                for (Map.Entry<?, ?> e : m.entrySet()) {
                    sb.append(pad);
                    string(String.valueOf(e.getKey()), sb);
                    sb.append(": ");
                    write(e.getValue(), sb, depth + 1);
                    sb.append(++n < m.size() ? ",\n" : "\n");
                }
                sb.repeat("  ", depth).append('}');
            }
            case List<?> l -> {
                if (l.isEmpty()) {
                    sb.append("[]");
                    return;
                }
                sb.append("[\n");
                for (int i = 0; i < l.size(); i++) {
                    sb.append(pad);
                    write(l.get(i), sb, depth + 1);
                    sb.append(i + 1 < l.size() ? ",\n" : "\n");
                }
                sb.repeat("  ", depth).append(']');
            }
            case Number n -> sb.append(n);
            default -> string(o.toString(), sb);
        }
    }

    private static void string(String s, StringBuilder sb) {
        sb.append('"');
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        sb.append('"');
    }
}
