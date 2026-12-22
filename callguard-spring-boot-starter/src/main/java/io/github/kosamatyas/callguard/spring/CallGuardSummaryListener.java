package io.github.kosamatyas.callguard.spring;

import org.junit.platform.launcher.TestExecutionListener;
import org.junit.platform.launcher.TestPlan;

/** Prints the run summary when all tests are done. Discovered through {@code META-INF/services}. */
public final class CallGuardSummaryListener implements TestExecutionListener {

    @Override
    public void testPlanExecutionFinished(TestPlan testPlan) {
        RunReport.printSummary();
    }
}
