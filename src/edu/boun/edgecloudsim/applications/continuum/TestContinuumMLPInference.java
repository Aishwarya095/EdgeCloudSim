package edu.boun.edgecloudsim.applications.continuum;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.util.ArrayList;
import java.util.List;

import edu.boun.edgecloudsim.applications.continuum.ContinuumMLPInference.MLPDecision;

/**
 * Dedicated Parity and Robustness Test Suite for ContinuumMLPInference.
 * Validates feature ordering, model loading, numerical parity against PyTorch,
 * feasibility fallbacks, and boundary error handling.
 */
public class TestContinuumMLPInference {

    private static int testsPassed = 0;
    private static int testsTotal = 0;

    private static void assertTrue(String testName, boolean condition, String details) {
        testsTotal++;
        if (condition) {
            testsPassed++;
            System.out.println("  [PASS] " + testName);
        } else {
            System.err.println("  [FAIL] " + testName + " - " + details);
        }
    }

    public static void main(String[] args) {
        System.out.println("======================================================================");
        System.out.println("TEST SUITE: Pure-Java ContinuumMLPInference Validation & Parity");
        System.out.println("======================================================================");

        // ---------------------------------------------------------------------
        // Test Group 1: Model Loading & Initialization
        // ---------------------------------------------------------------------
        System.out.println("\n--- Test Group 1: Model Loading & Initialization ---");
        ContinuumMLPInference engine = new ContinuumMLPInference();
        assertTrue("Model loaded successfully", engine.isLoaded(), "Model failed to load");
        System.out.println("  Model path resolved: " + engine.getModelSourcePath());
        assertTrue("Model source path is valid",
                engine.getModelSourcePath() != null && new File(engine.getModelSourcePath()).exists(),
                "Path does not exist: " + engine.getModelSourcePath());

        // ---------------------------------------------------------------------
        // Test Group 2: Feature Ordering & Mapping
        // ---------------------------------------------------------------------
        System.out.println("\n--- Test Group 2: Feature Ordering Check ---");
        String[] expectedOrder = {
            "cpu_demand", "input_file_size", "output_file_size", "delay_sensitivity",
            "task_type", "local_vm_utilization", "edge_vm_utilization", "cloud_vm_utilization",
            "wlan_upload_delay", "wlan_download_delay", "wan_upload_delay", "wan_download_delay"
        };
        boolean orderMatch = true;
        for (int i = 0; i < 12; i++) {
            if (!ContinuumMLPInference.FEATURE_NAMES[i].equals(expectedOrder[i])) {
                orderMatch = false;
                break;
            }
        }
        assertTrue("Feature names and ordering strictly match Phase 4A training order",
                orderMatch, "Mismatch in feature ordering");

        // ---------------------------------------------------------------------
        // Test Group 3: Numerical Parity Against PyTorch Reference Samples
        // ---------------------------------------------------------------------
        System.out.println("\n--- Test Group 3: Numerical Parity Against PyTorch (206 Test Samples) ---");
        File refFile = resolveReferenceFile();
        assertTrue("Reference test file exists", refFile.exists(), "Missing " + refFile.getAbsolutePath());

        List<RefSample> refSamples = loadReferenceSamples(refFile);
        System.out.println("  Loaded " + refSamples.size() + " reference samples.");

        double maxLogitDiff = 0.0;
        int predictionMatches = 0;
        int totalEvaluated = refSamples.size();

        for (RefSample sample : refSamples) {
            double[] javaLogits = engine.forward(sample.rawFeatures);
            int javaPred = 0;
            double maxL = javaLogits[0];
            for (int c = 1; c < 3; c++) {
                if (javaLogits[c] > maxL) {
                    maxL = javaLogits[c];
                    javaPred = c;
                }
            }

            // Compare logits
            for (int c = 0; c < 3; c++) {
                double diff = Math.abs(javaLogits[c] - sample.pytorchLogits[c]);
                if (diff > maxLogitDiff) {
                    maxLogitDiff = diff;
                }
            }

            if (javaPred == sample.pytorchPred) {
                predictionMatches++;
            }
        }

        double concordance = (double) predictionMatches / totalEvaluated * 100.0;
        System.out.printf("  Total Reference Samples Evaluated: %d\n", totalEvaluated);
        System.out.printf("  Prediction Concordance:            %.4f%% (%d / %d)\n", concordance, predictionMatches, totalEvaluated);
        System.out.printf("  Maximum Absolute Logit Difference: %.8e\n", maxLogitDiff);

        double tolerance = 1e-4;
        assertTrue("Max logit difference is within numerical tolerance (< 1e-4)",
                maxLogitDiff < tolerance, "Max diff: " + maxLogitDiff);
        assertTrue("Prediction concordance is 100.0%",
                predictionMatches == totalEvaluated, "Mismatches: " + (totalEvaluated - predictionMatches));

        // ---------------------------------------------------------------------
        // Test Group 4: Feasibility Checking & Deterministic Fallback Logic
        // ---------------------------------------------------------------------
        System.out.println("\n--- Test Group 4: Feasibility & Deterministic Fallback ---");
        // Sample known to predict LOCAL_DEVICE:
        // Find first sample where pytorchPred == 0
        RefSample localSample = null;
        for (RefSample s : refSamples) {
            if (s.pytorchPred == 0) {
                localSample = s;
                break;
            }
        }
        if (localSample != null) {
            // Case 4A: Normal unconstrained Local execution
            MLPDecision d1 = engine.predict(localSample.rawFeatures, true, true, true);
            assertTrue("Predicts LOCAL_DEVICE when feasible",
                    d1.getDestination() == ContinuumMLPInference.DEST_LOCAL,
                    "Expected DEST_LOCAL, got: " + d1.getDestination());

            // Case 4B: Local is infeasible -> fallback to Edge
            MLPDecision d2 = engine.predict(localSample.rawFeatures, false, true, true);
            assertTrue("Falls back to EDGE when LOCAL_DEVICE is infeasible",
                    d2.getDestination() == ContinuumMLPInference.DEST_EDGE,
                    "Expected DEST_EDGE, got: " + d2.getDestination() + " (reason: " + d2.getReason() + ")");

            // Case 4C: Local and Edge infeasible -> fallback to Cloud
            MLPDecision d3 = engine.predict(localSample.rawFeatures, false, false, true);
            assertTrue("Falls back to CLOUD when LOCAL and EDGE are infeasible",
                    d3.getDestination() == ContinuumMLPInference.DEST_CLOUD,
                    "Expected DEST_CLOUD, got: " + d3.getDestination() + " (reason: " + d3.getReason() + ")");
        } else {
            System.err.println("  [WARN] No localSample found in reference set!");
        }

        // ---------------------------------------------------------------------
        // Test Group 5: Input Validation & Boundary Error Handling
        // ---------------------------------------------------------------------
        System.out.println("\n--- Test Group 5: Input Validation & Error Handling ---");
        // Test NaN handling
        boolean threwNaN = false;
        try {
            double[] badFeat = new double[12];
            badFeat[0] = Double.NaN;
            engine.predict(badFeat, true, true, true);
        } catch (IllegalArgumentException e) {
            threwNaN = true;
        }
        assertTrue("Rejects NaN inputs with IllegalArgumentException", threwNaN, "Did not throw on NaN input");

        // Test Infinite handling
        boolean threwInf = false;
        try {
            double[] badFeat = new double[12];
            badFeat[5] = Double.POSITIVE_INFINITY;
            engine.predict(badFeat, true, true, true);
        } catch (IllegalArgumentException e) {
            threwInf = true;
        }
        assertTrue("Rejects Infinite inputs with IllegalArgumentException", threwInf, "Did not throw on Inf input");

        // Test wrong array length
        boolean threwLen = false;
        try {
            double[] badFeat = new double[10];
            engine.predict(badFeat, true, true, true);
        } catch (IllegalArgumentException e) {
            threwLen = true;
        }
        assertTrue("Rejects invalid feature array length", threwLen, "Did not throw on length mismatch");

        // ---------------------------------------------------------------------
        // Summary
        // ---------------------------------------------------------------------
        System.out.println("\n======================================================================");
        System.out.println("TEST RESULTS: " + testsPassed + " / " + testsTotal + " passed.");
        if (testsPassed == testsTotal) {
            System.out.println("ALL PURE-JAVA MLP INFERENCE TESTS PASSED WITH 100% PARITY!");
        } else {
            System.err.println("SOME TESTS FAILED!");
            System.exit(1);
        }
        System.out.println("======================================================================");
    }

    private static File resolveReferenceFile() {
        String[] candidates = {
            System.getProperty("edgecloudsim.mlp.test_samples", ""),
            "models/mlp/test_reference_samples.json",
            "../models/mlp/test_reference_samples.json",
            "../../models/mlp/test_reference_samples.json",
            "../../../models/mlp/test_reference_samples.json"
        };
        for (String c : candidates) {
            if (c != null && !c.trim().isEmpty()) {
                File f = new File(c.trim());
                if (f.exists() && f.isFile()) {
                    return f;
                }
            }
        }
        return new File("models/mlp/test_reference_samples.json");
    }

    private static class RefSample {
        double[] rawFeatures;
        int target;
        double[] pytorchLogits;
        int pytorchPred;
    }

    private static List<RefSample> loadReferenceSamples(File file) {
        List<RefSample> list = new ArrayList<>();
        try (BufferedReader br = new BufferedReader(new FileReader(file))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line).append("\n");
            }
            String content = sb.toString();

            int cursor = 0;
            while (true) {
                int objStart = content.indexOf('{', cursor);
                if (objStart == -1) break;
                // Avoid outer object if entire file starts with '['
                if (objStart == 0 && content.trim().startsWith("[")) {
                    cursor = 1;
                    continue;
                }

                int rawIdx = content.indexOf("\"raw_features\":", objStart);
                if (rawIdx == -1) break;
                int startRawArr = content.indexOf('[', rawIdx);
                int endRawArr = content.indexOf(']', startRawArr);
                double[] rawFeat = parseDoubleList(content.substring(startRawArr + 1, endRawArr));

                int targetIdx = content.indexOf("\"target\":", endRawArr);
                int targetComma = content.indexOf(',', targetIdx);
                int target = Integer.parseInt(content.substring(targetIdx + 9, targetComma).trim());

                int logitIdx = content.indexOf("\"pytorch_logits\":", targetComma);
                int startLogitArr = content.indexOf('[', logitIdx);
                int endLogitArr = content.indexOf(']', startLogitArr);
                double[] logits = parseDoubleList(content.substring(startLogitArr + 1, endLogitArr));

                int predIdx = content.indexOf("\"pytorch_pred\":", endLogitArr);
                int endObj = content.indexOf('}', predIdx);
                int pred = Integer.parseInt(content.substring(predIdx + 15, endObj).trim());

                RefSample s = new RefSample();
                s.rawFeatures = rawFeat;
                s.target = target;
                s.pytorchLogits = logits;
                s.pytorchPred = pred;
                list.add(s);

                cursor = endObj + 1;
            }
        } catch (Exception e) {
            throw new RuntimeException("Failed to parse reference test samples", e);
        }
        return list;
    }

    private static double[] parseDoubleList(String commaSeparated) {
        String[] tokens = commaSeparated.split(",");
        List<Double> list = new ArrayList<>();
        for (String t : tokens) {
            String trimmed = t.trim();
            if (!trimmed.isEmpty()) {
                list.add(Double.parseDouble(trimmed));
            }
        }
        double[] arr = new double[list.size()];
        for (int i = 0; i < list.size(); i++) {
            arr[i] = list.get(i);
        }
        return arr;
    }
}
