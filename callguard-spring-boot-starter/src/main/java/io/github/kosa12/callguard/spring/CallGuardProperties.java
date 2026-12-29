package io.github.kosa12.callguard.spring;

import io.github.kosa12.callguard.core.detection.Http001Rule;
import io.github.kosa12.callguard.core.model.Violation;
import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("callguard")
public class CallGuardProperties {

    public enum Mode { OFF, WARN, FAIL }

    /** Set to false to switch CallGuard off completely. */
    private boolean enabled = true;
    /** OFF disables instrumentation, WARN reports findings, FAIL also fails the test that caused them. */
    private Mode mode = Mode.WARN;
    /** In FAIL mode, the lowest confidence that fails a test. LOW fails on everything reported. */
    private Violation.Confidence failOnConfidence = Violation.Confidence.LOW;
    /** Application packages shown in call paths. Defaults to the @SpringBootApplication package. */
    private List<String> basePackages = new ArrayList<>();
    private final Http http = new Http();
    private final Exclude exclude = new Exclude();
    private final Reporting reporting = new Reporting();
    private final BaselineFile baseline = new BaselineFile();

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public Mode getMode() { return mode; }
    public void setMode(Mode mode) { this.mode = mode; }
    public Violation.Confidence getFailOnConfidence() { return failOnConfidence; }
    public void setFailOnConfidence(Violation.Confidence v) { this.failOnConfidence = v; }
    public List<String> getBasePackages() { return basePackages; }
    public void setBasePackages(List<String> basePackages) { this.basePackages = basePackages; }
    public Http getHttp() { return http; }
    public Exclude getExclude() { return exclude; }
    public Reporting getReporting() { return reporting; }
    public BaselineFile getBaseline() { return baseline; }

    public static class BaselineFile {
        /** File listing accepted findings, which are reported but do not fail tests. No baseline unless set. */
        private String file;
        /** Add this run's findings to the file and fail nothing. */
        private boolean update;

        public String getFile() { return file; }
        public void setFile(String file) { this.file = file; }
        public boolean isUpdate() { return update; }
        public void setUpdate(boolean update) { this.update = update; }
    }

    public static class Http {
        /** Whether outgoing HTTP calls are checked. */
        private boolean enabled = true;
        /** Also watch hand-made, Apache and JDK HTTP clients, using a Java agent attached when the tests start. */
        private boolean instrumentClients = true;
        /** HTTP methods checked for repeated equivalent requests: any of GET, HEAD and OPTIONS. */
        private List<String> methods = new ArrayList<>(List.of("GET", "HEAD"));
        /** How many equivalent requests one business flow may make before it is reported. */
        private int maxOccurrences = 1;
        /** Whether failed requests are left out of the count, so that retries are not reported. */
        private boolean ignoreFailedRequests = true;
        /** Extra headers that make two requests different, on top of auth, tenant and Accept headers. */
        private List<String> fingerprintHeaders = new ArrayList<>();
        /** Query parameters that do not make two requests different, such as cache busters. */
        private List<String> ignoredQueryParams = new ArrayList<>();
        /** Most calls recorded per business flow; bounds memory. */
        private int maxInvocationsPerFlow = 1000;
        /** Which reads a write (POST, PUT, ...) makes legitimate to repeat. */
        private Http001Rule.WriteScope writeInvalidates = Http001Rule.WriteScope.HOST;
        /** Ant-style downstream paths that change nothing although they are not called with GET, such as searches. */
        private List<String> readOnlyPaths = new ArrayList<>();

        public Http001Rule.WriteScope getWriteInvalidates() { return writeInvalidates; }
        public void setWriteInvalidates(Http001Rule.WriteScope v) { this.writeInvalidates = v; }
        public List<String> getReadOnlyPaths() { return readOnlyPaths; }
        public void setReadOnlyPaths(List<String> v) { this.readOnlyPaths = v; }
        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
        public boolean isInstrumentClients() { return instrumentClients; }
        public void setInstrumentClients(boolean v) { this.instrumentClients = v; }
        public List<String> getMethods() { return methods; }
        public void setMethods(List<String> methods) { this.methods = methods; }
        public int getMaxOccurrences() { return maxOccurrences; }
        public void setMaxOccurrences(int maxOccurrences) { this.maxOccurrences = maxOccurrences; }
        public boolean isIgnoreFailedRequests() { return ignoreFailedRequests; }
        public void setIgnoreFailedRequests(boolean v) { this.ignoreFailedRequests = v; }
        public List<String> getFingerprintHeaders() { return fingerprintHeaders; }
        public void setFingerprintHeaders(List<String> v) { this.fingerprintHeaders = v; }
        public List<String> getIgnoredQueryParams() { return ignoredQueryParams; }
        public void setIgnoredQueryParams(List<String> v) { this.ignoredQueryParams = v; }
        public int getMaxInvocationsPerFlow() { return maxInvocationsPerFlow; }
        public void setMaxInvocationsPerFlow(int v) { this.maxInvocationsPerFlow = v; }
    }

    public static class Exclude {
        /** Ant-style downstream paths that are never reported. Setting this replaces the defaults. */
        private List<String> paths = new ArrayList<>(List.of("/actuator/**", "/oauth/token", "/health"));

        public List<String> getPaths() { return paths; }
        public void setPaths(List<String> paths) { this.paths = paths; }
    }

    public static class Reporting {
        /** Whether findings and the end-of-run summary are printed. */
        private boolean console = true;
        /** Whether report.json is written when the test JVM exits. */
        private boolean json = true;
        /** Whether report.html is written when the test JVM exits. */
        private boolean html = true;
        /** Whether the HTML report links to copies of the source files named in findings. */
        private boolean sources = true;
        /** Source directories besides src/main/java and src/main/kotlin of this module and the modules beside it. */
        private List<String> sourceDirectories = new ArrayList<>();

        public boolean isSources() { return sources; }
        public void setSources(boolean sources) { this.sources = sources; }
        public List<String> getSourceDirectories() { return sourceDirectories; }
        public void setSourceDirectories(List<String> v) { this.sourceDirectories = v; }

        /** Directory for the reports, relative to the working directory of the tests. */
        private String outputDirectory = "target/callguard";

        public boolean isConsole() { return console; }
        public void setConsole(boolean console) { this.console = console; }
        public boolean isJson() { return json; }
        public void setJson(boolean json) { this.json = json; }
        public boolean isHtml() { return html; }
        public void setHtml(boolean html) { this.html = html; }
        public String getOutputDirectory() { return outputDirectory; }
        public void setOutputDirectory(String outputDirectory) { this.outputDirectory = outputDirectory; }
    }
}
