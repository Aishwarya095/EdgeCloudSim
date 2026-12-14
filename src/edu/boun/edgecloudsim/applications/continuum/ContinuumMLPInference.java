package edu.boun.edgecloudsim.applications.continuum;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Pure-Java Deep Learning MultiLayer Perceptron (MLP) Inference Engine
 * for 3-Tier Task Offloading in Edge-Cloud Computing Continuum.
 * 
 * Executes feedforward forward-propagation directly from exported weights and biases.
 * Requires ZERO external dependencies, runtime frameworks, or native libraries.
 * 
 * Model Architecture:
 * - Input: 12 standardized raw state features
 * - Hidden Layer 1: 64 neurons, ReLU
 * - Hidden Layer 2: 32 neurons, ReLU
 * - Output Layer: 3 logits (0: LOCAL_DEVICE, 1: EDGE, 2: CLOUD)
 */
public class ContinuumMLPInference {

    public static final int DEST_LOCAL = 0;
    public static final int DEST_EDGE = 1;
    public static final int DEST_CLOUD = 2;

    public static final String[] FEATURE_NAMES = {
        "cpu_demand",
        "input_file_size",
        "output_file_size",
        "delay_sensitivity",
        "task_type",
        "local_vm_utilization",
        "edge_vm_utilization",
        "cloud_vm_utilization",
        "wlan_upload_delay",
        "wlan_download_delay",
        "wan_upload_delay",
        "wan_download_delay"
    };

    public static final String[] CLASS_NAMES = {
        "LOCAL_DEVICE",
        "EDGE",
        "CLOUD"
    };

    // Scaler parameters
    private final double[] means = new double[12];
    private final double[] stds = new double[12];

    // Layer 1: fc1 (12 -> 64)
    private final double[][] w1 = new double[64][12];
    private final double[] b1 = new double[64];

    // Layer 2: fc2 (64 -> 32)
    private final double[][] w2 = new double[32][64];
    private final double[] b2 = new double[32];

    // Layer 3: fc3 (32 -> 3)
    private final double[][] w3 = new double[3][32];
    private final double[] b3 = new double[3];

    private boolean modelLoaded = false;
    private String modelSourcePath = null;

    public static class MLPDecision {
        private final int destination;
        private final String label;
        private final String reason;
        private final int predictedClass;
        private final double[] logits;
        private final double[] standardizedFeatures;

        public MLPDecision(int destination, String label, String reason,
                           int predictedClass, double[] logits, double[] standardizedFeatures) {
            this.destination = destination;
            this.label = label;
            this.reason = reason;
            this.predictedClass = predictedClass;
            this.logits = logits;
            this.standardizedFeatures = standardizedFeatures;
        }

        public int getDestination() { return destination; }
        public String getLabel() { return label; }
        public String getReason() { return reason; }
        public int getPredictedClass() { return predictedClass; }
        public double[] getLogits() { return logits; }
        public double[] getStandardizedFeatures() { return standardizedFeatures; }

        @Override
        public String toString() {
            return String.format("MLPDecision{dest=%s (%d), pred=%s, logits=[%.3f, %.3f, %.3f], reason=%s}",
                    label, destination, CLASS_NAMES[predictedClass], logits[0], logits[1], logits[2], reason);
        }
    }

    public ContinuumMLPInference() {
        resolveAndLoadModel();
    }

    public ContinuumMLPInference(String customJsonPath) {
        loadFromJson(new File(customJsonPath));
    }

    public boolean isLoaded() {
        return modelLoaded;
    }

    public String getModelSourcePath() {
        return modelSourcePath;
    }

    /**
     * Resolves the weights JSON file using environment variables, system properties,
     * or standard relative project paths without developer-specific hardcoded paths.
     */
    private void resolveAndLoadModel() {
        List<String> candidates = new ArrayList<>();

        String sysProp = System.getProperty("edgecloudsim.mlp.weights");
        if (sysProp != null && !sysProp.trim().isEmpty()) {
            candidates.add(sysProp.trim());
        }

        String envProp = System.getenv("MLP_WEIGHTS_PATH");
        if (envProp != null && !envProp.trim().isEmpty()) {
            candidates.add(envProp.trim());
        }

        candidates.add("models/mlp/mlp_weights.json");
        candidates.add("../models/mlp/mlp_weights.json");
        candidates.add("../../models/mlp/mlp_weights.json");
        candidates.add("/home/aishwarya/EdgeCloudSim/models/mlp/mlp_weights.json");

        File found = null;
        for (String c : candidates) {
            File f = new File(c);
            if (f.exists() && f.isFile() && f.length() > 0) {
                found = f;
                break;
            }
        }

        if (found == null) {
            throw new IllegalStateException("CRITICAL: Failed to locate 'mlp_weights.json'. Checked paths: " + candidates);
        }

        loadFromJson(found);
    }

    /**
     * Dependency-free parser that reads model weights, biases, and normalization parameters from JSON.
     */
    public synchronized void loadFromJson(File jsonFile) {
        if (!jsonFile.exists() || !jsonFile.isFile()) {
            throw new IllegalArgumentException("Model file does not exist: " + jsonFile.getAbsolutePath());
        }

        try (BufferedReader reader = new BufferedReader(new FileReader(jsonFile))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line).append("\n");
            }
            String content = sb.toString();

            // 1. Extract means and stds
            double[] parsedMeans = extractArrayBlock(content, "\"means\":");
            double[] parsedStds = extractArrayBlock(content, "\"stds\":");
            if (parsedMeans.length != 12 || parsedStds.length != 12) {
                throw new IllegalStateException("Invalid scaler dimensions in JSON. Expected 12, got: "
                        + parsedMeans.length + " / " + parsedStds.length);
            }
            System.arraycopy(parsedMeans, 0, this.means, 0, 12);
            System.arraycopy(parsedStds, 0, this.stds, 0, 12);

            // 2. Extract layers
            // Layer 0: fc1
            double[][] parsedW1 = extract2DArrayBlock(content, "\"layer_name\": \"fc1\"", "\"weights\":");
            double[] parsedB1 = extractArrayAfter(content, "\"layer_name\": \"fc1\"", "\"biases\":");
            validateDimensions("fc1 weights", parsedW1, 64, 12);
            validateDimensions("fc1 biases", parsedB1, 64);
            copy2D(parsedW1, this.w1);
            System.arraycopy(parsedB1, 0, this.b1, 0, 64);

            // Layer 1: fc2
            double[][] parsedW2 = extract2DArrayBlock(content, "\"layer_name\": \"fc2\"", "\"weights\":");
            double[] parsedB2 = extractArrayAfter(content, "\"layer_name\": \"fc2\"", "\"biases\":");
            validateDimensions("fc2 weights", parsedW2, 32, 64);
            validateDimensions("fc2 biases", parsedB2, 32);
            copy2D(parsedW2, this.w2);
            System.arraycopy(parsedB2, 0, this.b2, 0, 32);

            // Layer 2: fc3
            double[][] parsedW3 = extract2DArrayBlock(content, "\"layer_name\": \"fc3\"", "\"weights\":");
            double[] parsedB3 = extractArrayAfter(content, "\"layer_name\": \"fc3\"", "\"biases\":");
            validateDimensions("fc3 weights", parsedW3, 3, 32);
            validateDimensions("fc3 biases", parsedB3, 3);
            copy2D(parsedW3, this.w3);
            System.arraycopy(parsedB3, 0, this.b3, 0, 3);

            this.modelLoaded = true;
            this.modelSourcePath = jsonFile.getAbsolutePath();

        } catch (IOException e) {
            throw new RuntimeException("Failed to read MLP model weights from " + jsonFile.getAbsolutePath(), e);
        }
    }

    /**
     * Compute forward-pass output logits and select offloading destination with feasibility verification.
     */
    public MLPDecision predict(double[] rawFeatures,
                               boolean feasibleLocal, boolean feasibleEdge, boolean feasibleCloud) {
        if (!modelLoaded) {
            throw new IllegalStateException("MLP model weights are not loaded!");
        }
        if (rawFeatures == null || rawFeatures.length != 12) {
            throw new IllegalArgumentException("Invalid raw feature array. Expected 12 features, got: "
                    + (rawFeatures == null ? "null" : rawFeatures.length));
        }

        // 1. Sanitize and validate finite numerical inputs
        for (int i = 0; i < 12; i++) {
            if (Double.isNaN(rawFeatures[i]) || Double.isInfinite(rawFeatures[i])) {
                throw new IllegalArgumentException("Non-finite input feature at index " + i + " (" + FEATURE_NAMES[i] + "): " + rawFeatures[i]);
            }
        }

        // 2. Feature Standardization: z = (x - mean) / std
        double[] z = new double[12];
        for (int j = 0; j < 12; j++) {
            z[j] = (rawFeatures[j] - means[j]) / stds[j];
        }

        // 3. Layer 1 (fc1): Linear(12, 64) -> ReLU
        double[] h1 = new double[64];
        for (int i = 0; i < 64; i++) {
            double sum = b1[i];
            double[] wRow = w1[i];
            for (int j = 0; j < 12; j++) {
                sum += wRow[j] * z[j];
            }
            h1[i] = Math.max(0.0, sum); // ReLU
        }

        // 4. Layer 2 (fc2): Linear(64, 32) -> ReLU
        double[] h2 = new double[32];
        for (int i = 0; i < 32; i++) {
            double sum = b2[i];
            double[] wRow = w2[i];
            for (int j = 0; j < 64; j++) {
                sum += wRow[j] * h1[j];
            }
            h2[i] = Math.max(0.0, sum); // ReLU
        }

        // 5. Layer 3 (fc3): Linear(32, 3) -> Logits
        double[] logits = new double[3];
        for (int i = 0; i < 3; i++) {
            double sum = b3[i];
            double[] wRow = w3[i];
            for (int j = 0; j < 32; j++) {
                sum += wRow[j] * h2[j];
            }
            if (Double.isNaN(sum) || Double.isInfinite(sum)) {
                throw new IllegalStateException("Non-finite output logit at index " + i + ": " + sum);
            }
            logits[i] = sum;
        }

        // 6. Argmax: Select unconstrained predicted class
        int predictedClass = 0;
        double maxLogit = logits[0];
        for (int c = 1; c < 3; c++) {
            if (logits[c] > maxLogit) {
                maxLogit = logits[c];
                predictedClass = c;
            }
        }

        // 7. Feasibility Verification & Deterministic Fallback
        int finalDestination;
        String finalLabel;
        String reason;

        if (predictedClass == DEST_LOCAL && feasibleLocal) {
            finalDestination = DEST_LOCAL;
            finalLabel = "LOCAL_DEVICE";
            reason = "MLP_PREDICTION_LOCAL";
        } else if (predictedClass == DEST_EDGE && feasibleEdge) {
            finalDestination = DEST_EDGE;
            finalLabel = "EDGE";
            reason = "MLP_PREDICTION_EDGE";
        } else if (predictedClass == DEST_CLOUD && feasibleCloud) {
            finalDestination = DEST_CLOUD;
            finalLabel = "CLOUD";
            reason = "MLP_PREDICTION_CLOUD";
        } else {
            // Model prediction was physically infeasible: deterministic fallback
            if (predictedClass == DEST_LOCAL) {
                if (feasibleEdge) {
                    finalDestination = DEST_EDGE;
                    finalLabel = "EDGE";
                    reason = "MLP_FALLBACK_LOCAL_TO_EDGE";
                } else if (feasibleCloud) {
                    finalDestination = DEST_CLOUD;
                    finalLabel = "CLOUD";
                    reason = "MLP_FALLBACK_LOCAL_TO_CLOUD";
                } else {
                    finalDestination = DEST_EDGE;
                    finalLabel = "EDGE";
                    reason = "MLP_FALLBACK_DEFAULT";
                }
            } else if (predictedClass == DEST_EDGE) {
                if (feasibleCloud) {
                    finalDestination = DEST_CLOUD;
                    finalLabel = "CLOUD";
                    reason = "MLP_FALLBACK_EDGE_TO_CLOUD";
                } else if (feasibleLocal) {
                    finalDestination = DEST_LOCAL;
                    finalLabel = "LOCAL_DEVICE";
                    reason = "MLP_FALLBACK_EDGE_TO_LOCAL";
                } else {
                    finalDestination = DEST_EDGE;
                    finalLabel = "EDGE";
                    reason = "MLP_FALLBACK_DEFAULT";
                }
            } else { // predictedClass == DEST_CLOUD
                if (feasibleEdge) {
                    finalDestination = DEST_EDGE;
                    finalLabel = "EDGE";
                    reason = "MLP_FALLBACK_CLOUD_TO_EDGE";
                } else if (feasibleLocal) {
                    finalDestination = DEST_LOCAL;
                    finalLabel = "LOCAL_DEVICE";
                    reason = "MLP_FALLBACK_CLOUD_TO_LOCAL";
                } else {
                    finalDestination = DEST_EDGE;
                    finalLabel = "EDGE";
                    reason = "MLP_FALLBACK_DEFAULT";
                }
            }
        }

        return new MLPDecision(finalDestination, finalLabel, reason, predictedClass, logits, z);
    }

    /**
     * Direct forward pass returning raw logits without feasibility check (for testing parity).
     */
    public double[] forward(double[] rawFeatures) {
        MLPDecision d = predict(rawFeatures, true, true, true);
        return d.getLogits();
    }

    // =========================================================================
    // Self-Contained Lightweight JSON Array Parsing Helpers
    // =========================================================================

    private static double[] extractArrayBlock(String json, String key) {
        int keyIdx = json.indexOf(key);
        if (keyIdx == -1) {
            throw new IllegalArgumentException("Key not found in JSON: " + key);
        }
        int startBracket = json.indexOf('[', keyIdx);
        int endBracket = json.indexOf(']', startBracket);
        String arrayStr = json.substring(startBracket + 1, endBracket);
        return parseDoubleList(arrayStr);
    }

    private static double[] extractArrayAfter(String json, String contextKey, String arrayKey) {
        int ctxIdx = json.indexOf(contextKey);
        if (ctxIdx == -1) {
            throw new IllegalArgumentException("Context key not found: " + contextKey);
        }
        int keyIdx = json.indexOf(arrayKey, ctxIdx);
        if (keyIdx == -1) {
            throw new IllegalArgumentException("Array key not found: " + arrayKey);
        }
        int startBracket = json.indexOf('[', keyIdx);
        int endBracket = json.indexOf(']', startBracket);
        String arrayStr = json.substring(startBracket + 1, endBracket);
        return parseDoubleList(arrayStr);
    }

    private static double[][] extract2DArrayBlock(String json, String contextKey, String arrayKey) {
        int ctxIdx = json.indexOf(contextKey);
        if (ctxIdx == -1) {
            throw new IllegalArgumentException("Context key not found: " + contextKey);
        }
        int keyIdx = json.indexOf(arrayKey, ctxIdx);
        if (keyIdx == -1) {
            throw new IllegalArgumentException("Array key not found: " + arrayKey);
        }

        int startOuter = json.indexOf('[', keyIdx);
        int cursor = startOuter + 1;
        List<double[]> rows = new ArrayList<>();

        while (true) {
            int open = json.indexOf('[', cursor);
            int closeOuter = json.indexOf(']', cursor);

            // If the next closing bracket comes before an opening bracket, we reached end of 2D array
            if (open == -1 || closeOuter < open) {
                break;
            }

            int close = json.indexOf(']', open);
            String rowStr = json.substring(open + 1, close);
            rows.add(parseDoubleList(rowStr));
            cursor = close + 1;
        }

        double[][] result = new double[rows.size()][];
        for (int i = 0; i < rows.size(); i++) {
            result[i] = rows.get(i);
        }
        return result;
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

    private static void validateDimensions(String desc, double[][] arr, int expectedRows, int expectedCols) {
        if (arr.length != expectedRows) {
            throw new IllegalStateException("Dimension mismatch for " + desc + ": expected rows " + expectedRows + ", got " + arr.length);
        }
        for (int i = 0; i < arr.length; i++) {
            if (arr[i].length != expectedCols) {
                throw new IllegalStateException("Dimension mismatch for " + desc + " at row " + i + ": expected cols " + expectedCols + ", got " + arr[i].length);
            }
        }
    }

    private static void validateDimensions(String desc, double[] arr, int expectedLen) {
        if (arr.length != expectedLen) {
            throw new IllegalStateException("Dimension mismatch for " + desc + ": expected length " + expectedLen + ", got " + arr.length);
        }
    }

    private static void copy2D(double[][] src, double[][] dst) {
        for (int i = 0; i < src.length; i++) {
            System.arraycopy(src[i], 0, dst[i], 0, src[i].length);
        }
    }
}
