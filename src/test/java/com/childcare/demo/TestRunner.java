package com.childcare.demo;

import org.junit.platform.engine.TestExecutionResult;
import org.junit.platform.engine.discovery.DiscoverySelectors;
import org.junit.platform.launcher.Launcher;
import org.junit.platform.launcher.LauncherDiscoveryRequest;
import org.junit.platform.launcher.TestExecutionListener;
import org.junit.platform.launcher.TestIdentifier;
import org.junit.platform.launcher.core.LauncherDiscoveryRequestBuilder;
import org.junit.platform.launcher.core.LauncherFactory;
import org.junit.platform.launcher.listeners.SummaryGeneratingListener;
import org.junit.platform.launcher.listeners.TestExecutionSummary;

import java.io.FileWriter;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.List;

public class TestRunner {
    public static void main(String[] args) throws Exception {
        LauncherDiscoveryRequest request = LauncherDiscoveryRequestBuilder.request()
                .selectors(DiscoverySelectors.selectPackage("com.childcare.demo"))
                .build();
        Launcher launcher = LauncherFactory.create();
        SummaryGeneratingListener summaryListener = new SummaryGeneratingListener();
        RecordingListener recordingListener = new RecordingListener();
        launcher.execute(request, summaryListener, recordingListener);
        TestExecutionSummary summary = summaryListener.getSummary();
        List<TestRecord> records = recordingListener.records;
        System.out.println("===== TEST RUN =====");
        for (TestRecord r : records) {
            System.out.println(r.status + " | " + r.name);
            if (r.error != null) {
                System.out.println("    " + r.error);
            }
        }
        System.out.println("testsFound=" + summary.getTestsFoundCount()
                + " succeeded=" + summary.getTestsSucceededCount()
                + " failed=" + summary.getTestsFailedCount()
                + " aborted=" + summary.getTestsAbortedCount()
                + " skipped=" + summary.getTestsSkippedCount()
                + " containersFailed=" + summary.getContainersFailedCount());
        String json = toJson(records, summary);
        try (FileWriter fw = new FileWriter("target/test-results.json")) {
            fw.write(json);
        }
        try (PrintWriter out = new PrintWriter("target/test-results.txt")) {
            out.println("testsFound=" + summary.getTestsFoundCount());
            out.println("succeeded=" + summary.getTestsSucceededCount());
            out.println("failed=" + summary.getTestsFailedCount());
            out.println("aborted=" + summary.getTestsAbortedCount());
            out.println("skipped=" + summary.getTestsSkippedCount());
            for (TestRecord r : records) {
                out.println(r.status + " | " + r.name + (r.error == null ? "" : " | " + r.error));
            }
        }
        if (summary.getTotalFailureCount() > 0) {
            summary.printFailuresTo(new PrintWriter(System.out), 20);
            System.exit(1);
        }
    }

    static class TestRecord {
        String name;
        String status;
        String error;
    }

    static class RecordingListener implements TestExecutionListener {
        final List<TestRecord> records = new ArrayList<>();

        @Override
        public void executionFinished(TestIdentifier testIdentifier, TestExecutionResult result) {
            if (!testIdentifier.isTest()) {
                return;
            }
            TestRecord r = new TestRecord();
            r.name = testIdentifier.getDisplayName();
            r.status = result.getStatus().name();
            r.error = result.getThrowable().map(t -> t.getClass().getSimpleName() + ": " + t.getMessage()).orElse(null);
            records.add(r);
        }
    }

    private static String json(String s) {
        if (s == null) {
            return "null";
        }
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"")
                .replace("\n", "\\n").replace("\r", "\\r").replace("\t", "\\t") + "\"";
    }

    private static String toJson(List<TestRecord> records, TestExecutionSummary summary) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\n");
        sb.append("  \"testsFound\": ").append(summary.getTestsFoundCount()).append(",\n");
        sb.append("  \"testsSucceeded\": ").append(summary.getTestsSucceededCount()).append(",\n");
        sb.append("  \"testsFailed\": ").append(summary.getTestsFailedCount()).append(",\n");
        sb.append("  \"testsAborted\": ").append(summary.getTestsAbortedCount()).append(",\n");
        sb.append("  \"testsSkipped\": ").append(summary.getTestsSkippedCount()).append(",\n");
        sb.append("  \"containersFailed\": ").append(summary.getContainersFailedCount()).append(",\n");
        sb.append("  \"results\": [\n");
        for (int i = 0; i < records.size(); i++) {
            TestRecord r = records.get(i);
            sb.append("    {\"name\": ").append(json(r.name))
                    .append(", \"status\": ").append(json(r.status))
                    .append(", \"error\": ").append(json(r.error)).append("}");
            if (i < records.size() - 1) {
                sb.append(",");
            }
            sb.append("\n");
        }
        sb.append("  ]\n");
        sb.append("}\n");
        return sb.toString();
    }
}
