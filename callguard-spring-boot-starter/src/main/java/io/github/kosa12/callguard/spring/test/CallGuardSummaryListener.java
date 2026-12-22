package io.github.kosa12.callguard.spring.test;

import io.github.kosa12.callguard.spring.report.RunReport;
import org.jspecify.annotations.NonNull;
import org.junit.platform.launcher.TestExecutionListener;
import org.junit.platform.launcher.TestPlan;

/** Prints the run summary when all tests are done. Discovered through {@code META-INF/services}. */
public final class CallGuardSummaryListener implements TestExecutionListener {

    @Override
    public void testPlanExecutionFinished(@NonNull TestPlan testPlan) {
        RunReport.printSummary();
    }
}
