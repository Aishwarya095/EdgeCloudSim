package edu.boun.edgecloudsim.applications.continuum;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.util.Locale;

public class ContinuumDatasetLogger {
    private static ContinuumDatasetLogger instance = null;
    private static boolean loggingEnabled = Boolean.parseBoolean(System.getProperty("edgecloudsim.dataset.logging", "false"));
    private BufferedWriter writer = null;
    private int sampleCounter = 0;
    private final String outputFilePath;
    private boolean initialized = false;

    public static final String DELIMITER = ",";

    public static void setLoggingEnabled(boolean enabled) {
        loggingEnabled = enabled;
    }

    public static boolean isLoggingEnabled() {
        return loggingEnabled;
    }

    public static synchronized ContinuumDatasetLogger getInstance() {
        if (instance == null) {
            instance = new ContinuumDatasetLogger("data/generated/task_offloading_dataset.csv");
        }
        return instance;
    }

    public static synchronized ContinuumDatasetLogger getInstance(String filePath) {
        if (instance == null) {
            instance = new ContinuumDatasetLogger(filePath);
        }
        return instance;
    }

    private ContinuumDatasetLogger(String filePath) {
        this.outputFilePath = filePath;
    }

    public synchronized void initialize() {
        if (!loggingEnabled || initialized) {
            return;
        }
        try {
            File file = new File(outputFilePath);
            File parentDir = file.getParentFile();
            if (parentDir != null && !parentDir.exists()) {
                parentDir.mkdirs();
            }

            boolean isNewFile = !file.exists() || file.length() == 0;
            writer = new BufferedWriter(new FileWriter(file, true));

            if (isNewFile) {
                // CSV Header: Features, Target, Audit Metadata
                String header = "sample_id"
                        + DELIMITER + "task_id"
                        + DELIMITER + "mobile_device_id"
                        + DELIMITER + "sim_time"
                        + DELIMITER + "scenario_name"
                        + DELIMITER + "num_devices"
                        + DELIMITER + "task_type"
                        + DELIMITER + "cpu_demand"
                        + DELIMITER + "input_file_size"
                        + DELIMITER + "output_file_size"
                        + DELIMITER + "delay_sensitivity"
                        + DELIMITER + "local_vm_utilization"
                        + DELIMITER + "edge_vm_utilization"
                        + DELIMITER + "cloud_vm_utilization"
                        + DELIMITER + "wlan_upload_delay"
                        + DELIMITER + "wlan_download_delay"
                        + DELIMITER + "wan_upload_delay"
                        + DELIMITER + "wan_download_delay"
                        + DELIMITER + "est_latency_local"
                        + DELIMITER + "est_latency_edge"
                        + DELIMITER + "est_latency_cloud"
                        + DELIMITER + "est_cost_local"
                        + DELIMITER + "est_cost_edge"
                        + DELIMITER + "est_cost_cloud"
                        + DELIMITER + "decision_reason"
                        + DELIMITER + "target_destination"
                        + DELIMITER + "target_label";
                writer.write(header);
                writer.newLine();
                writer.flush();
            }
            initialized = true;
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    public synchronized void logSample(
            int taskId,
            int mobileDeviceId,
            double simTime,
            String scenarioName,
            int numDevices,
            int taskType,
            double cpuDemand,
            double inputFileSize,
            double outputFileSize,
            double delaySensitivity,
            double localVmUtil,
            double edgeVmUtil,
            double cloudVmUtil,
            double wlanUploadDelay,
            double wlanDownloadDelay,
            double wanUploadDelay,
            double wanDownloadDelay,
            double estLatencyLocal,
            double estLatencyEdge,
            double estLatencyCloud,
            double estCostLocal,
            double estCostEdge,
            double estCostCloud,
            String decisionReason,
            int targetDestination,
            String targetLabel) {

        if (!loggingEnabled) {
            return;
        }

        if (!initialized) {
            initialize();
        }

        if (!initialized || writer == null) {
            return;
        }

        sampleCounter++;
        StringBuilder sb = new StringBuilder();
        sb.append(sampleCounter).append(DELIMITER)
          .append(taskId).append(DELIMITER)
          .append(mobileDeviceId).append(DELIMITER)
          .append(String.format(Locale.US, "%.4f", simTime)).append(DELIMITER)
          .append(scenarioName).append(DELIMITER)
          .append(numDevices).append(DELIMITER)
          .append(taskType).append(DELIMITER)
          .append(String.format(Locale.US, "%.2f", cpuDemand)).append(DELIMITER)
          .append(String.format(Locale.US, "%.2f", inputFileSize)).append(DELIMITER)
          .append(String.format(Locale.US, "%.2f", outputFileSize)).append(DELIMITER)
          .append(String.format(Locale.US, "%.4f", delaySensitivity)).append(DELIMITER)
          .append(String.format(Locale.US, "%.4f", localVmUtil)).append(DELIMITER)
          .append(String.format(Locale.US, "%.4f", edgeVmUtil)).append(DELIMITER)
          .append(String.format(Locale.US, "%.4f", cloudVmUtil)).append(DELIMITER)
          .append(String.format(Locale.US, "%.6f", wlanUploadDelay)).append(DELIMITER)
          .append(String.format(Locale.US, "%.6f", wlanDownloadDelay)).append(DELIMITER)
          .append(String.format(Locale.US, "%.6f", wanUploadDelay)).append(DELIMITER)
          .append(String.format(Locale.US, "%.6f", wanDownloadDelay)).append(DELIMITER)
          .append(String.format(Locale.US, "%.6f", estLatencyLocal)).append(DELIMITER)
          .append(String.format(Locale.US, "%.6f", estLatencyEdge)).append(DELIMITER)
          .append(String.format(Locale.US, "%.6f", estLatencyCloud)).append(DELIMITER)
          .append(String.format(Locale.US, "%.6f", estCostLocal)).append(DELIMITER)
          .append(String.format(Locale.US, "%.6f", estCostEdge)).append(DELIMITER)
          .append(String.format(Locale.US, "%.6f", estCostCloud)).append(DELIMITER)
          .append(decisionReason).append(DELIMITER)
          .append(targetDestination).append(DELIMITER)
          .append(targetLabel);

        try {
            writer.write(sb.toString());
            writer.newLine();
            if (sampleCounter % 50 == 0) {
                writer.flush();
            }
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    public synchronized void close() {
        if (writer != null) {
            try {
                writer.flush();
                writer.close();
            } catch (IOException e) {
                e.printStackTrace();
            } finally {
                writer = null;
                initialized = false;
            }
        }
    }

    public int getSampleCount() {
        return sampleCounter;
    }
}
