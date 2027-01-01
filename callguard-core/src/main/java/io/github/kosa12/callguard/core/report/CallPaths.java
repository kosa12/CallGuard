package io.github.kosa12.callguard.core.report;

import io.github.kosa12.callguard.core.model.Frame;
import io.github.kosa12.callguard.core.model.Violation;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The different ways a finding's calls were reached.
 *
 * @param calls  the numbers (from 1) of the calls made through each path
 * @param common how many frames all the paths start with
 * @param split  index of the frame where the paths part, or -1 if there is only one path
 */
record CallPaths(Map<List<Frame>, List<Integer>> calls, int common, int split) {

    static CallPaths of(Violation violation) {
        Map<List<Frame>, List<Integer>> calls = new LinkedHashMap<>();
        for (int i = 0; i < violation.invocations().size(); i++) {
            calls.computeIfAbsent(violation.invocations().get(i).stack(), s -> new ArrayList<>()).add(i + 1);
        }
        if (calls.size() < 2) {
            return new CallPaths(calls, calls.keySet().stream().mapToInt(List::size).sum(), -1);
        }
        int common = 0;
        while (calls.keySet().stream().map(frameAt(common)).distinct().count() == 1) {
            common++;
        }
        // different lines of one method: it parts there; different methods: the last shared frame is where it parts
        boolean sameMethod = calls.keySet().stream().map(frameAt(common))
                .map(f -> f.map(x -> x.className() + "." + x.method())).distinct().count() == 1;
        return new CallPaths(calls, common, sameMethod ? common : Math.max(0, common - 1));
    }

    private static Function<List<Frame>, Optional<Frame>> frameAt(int index) {
        return path -> index < path.size() ? Optional.of(path.get(index)) : Optional.empty();
    }

    /** Such as "call 2" or "calls 1, 2, 3 and 40 more". */
    static String name(List<Integer> calls) {
        String numbers = calls.stream().limit(3).map(String::valueOf).collect(Collectors.joining(", "));
        return (calls.size() == 1 ? "call " : "calls ") + numbers
                + (calls.size() > 3 ? " and " + (calls.size() - 3) + " more" : "");
    }
}
