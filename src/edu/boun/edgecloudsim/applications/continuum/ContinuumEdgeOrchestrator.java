package edu.boun.edgecloudsim.applications.continuum;

import java.util.List;

import org.cloudbus.cloudsim.Host;
import org.cloudbus.cloudsim.Vm;
import org.cloudbus.cloudsim.core.CloudSim;
import org.cloudbus.cloudsim.core.SimEvent;

import edu.boun.edgecloudsim.applications.tutorial2.SampleEdgeServerManager;
import edu.boun.edgecloudsim.applications.tutorial2.SampleMobileServerManager;
import edu.boun.edgecloudsim.cloud_server.CloudVM;
import edu.boun.edgecloudsim.core.SimManager;
import edu.boun.edgecloudsim.core.SimSettings;
import edu.boun.edgecloudsim.edge_client.CpuUtilizationModel_Custom;
import edu.boun.edgecloudsim.edge_client.Task;
import edu.boun.edgecloudsim.edge_client.mobile_processing_unit.MobileVM;
import edu.boun.edgecloudsim.edge_orchestrator.EdgeOrchestrator;
import edu.boun.edgecloudsim.edge_server.EdgeVM;
import edu.boun.edgecloudsim.utils.Location;

public class ContinuumEdgeOrchestrator extends EdgeOrchestrator {
    public static final int DEST_LOCAL = 0;
    public static final int DEST_EDGE = 1;
    public static final int DEST_CLOUD = 2;

    private final ContinuumFuzzyController fuzzyController = new ContinuumFuzzyController();
    private ContinuumMLPInference mlpInference = null;

    public ContinuumEdgeOrchestrator(String _policy, String _simScenario) {
        super(_policy, _simScenario);
    }

    @Override
    public void initialize() {
        if (policy.equals("OBJECTIVE_ORACLE") && ContinuumDatasetLogger.isLoggingEnabled()) {
            ContinuumDatasetLogger.getInstance().initialize();
        } else if (policy.equals("MLP")) {
            mlpInference = new ContinuumMLPInference();
        }
    }

    @Override
    public int getDeviceToOffload(Task task) {
        double cpuDemand = task.getCloudletLength();
        double inputSize = task.getCloudletFileSize();
        double outputSize = task.getCloudletOutputSize();
        int taskType = task.getTaskType();
        double delaySensitivity = SimSettings.getInstance().getTaskLookUpTable()[taskType][12];

        // 1. Query Local Mobile Device State
        SampleMobileServerManager smsm = (SampleMobileServerManager) SimManager.getInstance().getMobileServerManager();
        double localVmUtil = smsm.getAvgHostUtilization(task.getMobileDeviceId());
        double localMips = SimSettings.getInstance().getMipsForMobileVM();
        if (localMips <= 0) localMips = 3500.0;

        // 2. Query Serving Edge Host State
        Location loc = task.getSubmittedLocation();
        int servingHostId = loc.getServingWlanId();
        SampleEdgeServerManager sesm = (SampleEdgeServerManager) SimManager.getInstance().getEdgeServerManager();
        double edgeVmUtil = sesm.getAvgHostUtilization(servingHostId);
        double edgeMips = 10000.0; // Standard edge core MIPS

        // 3. Query Cloud Datacenter State
        double cloudVmUtil = SimManager.getInstance().getCloudServerManager().getAvgUtilization();
        double cloudMips = SimSettings.getInstance().getMipsForCloudVM();
        if (cloudMips <= 0) cloudMips = 100000.0;

        // 4. Query Network Delay Estimates (pure read, no side effects)
        ContinuumNetworkModel netModel = (ContinuumNetworkModel) SimManager.getInstance().getNetworkModel();
        double wlanUp = netModel.getWlanUploadDelay(loc, inputSize);
        double wlanDown = netModel.getWlanDownloadDelay(loc, outputSize);
        double wanUp = netModel.getWanUploadDelay(loc, inputSize);
        double wanDown = netModel.getWanDownloadDelay(loc, outputSize);

        // 5. Candidate Latency & Energy Computations
        // Candidate 0: LOCAL_DEVICE
        double procLocal = cpuDemand / (localMips * Math.max(0.1, 1.0 - (localVmUtil / 100.0)));
        double latencyLocal = procLocal;
        double energyLocal = 1.2 * procLocal; // Joules (mobile device active processing power)
        boolean feasibleLocal = (localVmUtil < 85.0) && (cpuDemand <= 25000.0);

        // Candidate 1: EDGE
        double procEdge = cpuDemand / (edgeMips * Math.max(0.1, 1.0 - (edgeVmUtil / 100.0)));
        double latencyEdge = wlanUp + procEdge + wlanDown;
        double energyEdge = (0.8 * wlanUp) + (0.4 * wlanDown); // Transmission & reception energy on device
        boolean feasibleEdge = (edgeVmUtil < 95.0) && (wlanUp > 0);

        // Candidate 2: CLOUD
        double procCloud = cpuDemand / (cloudMips * Math.max(0.1, 1.0 - (cloudVmUtil / 100.0)));
        double latencyCloud = wanUp + procCloud + wanDown;
        double energyCloud = (1.5 * wanUp) + (0.7 * wanDown); // Cellular/WAN interface energy
        boolean feasibleCloud = (wanUp > 0);

        // Objective Cost Function: Trade-off between Latency and Energy based on Delay Sensitivity
        double alpha = delaySensitivity;
        double beta = (1.0 - alpha) * 0.25;

        double costLocal = alpha * latencyLocal + beta * energyLocal;
        double costEdge = alpha * latencyEdge + beta * energyEdge;
        double costCloud = alpha * latencyCloud + beta * energyCloud;

        // Oracle Decision Strategy: Minimum cost among feasible tiers
        int targetDestination = DEST_EDGE;
        String decisionReason = "DEFAULT_EDGE";
        String targetLabel = "EDGE";

        if (policy.equals("OBJECTIVE_ORACLE")) {
            if (feasibleLocal && (!feasibleEdge || costLocal <= costEdge) && (!feasibleCloud || costLocal <= costCloud)) {
                targetDestination = DEST_LOCAL;
                targetLabel = "LOCAL_DEVICE";
                decisionReason = "MIN_COST_LOCAL";
            } else if (feasibleEdge && (!feasibleCloud || costEdge <= costCloud)) {
                targetDestination = DEST_EDGE;
                targetLabel = "EDGE";
                decisionReason = "MIN_COST_EDGE";
            } else if (feasibleCloud) {
                targetDestination = DEST_CLOUD;
                targetLabel = "CLOUD";
                decisionReason = "MIN_COST_CLOUD";
            } else if (feasibleEdge) {
                targetDestination = DEST_EDGE;
                targetLabel = "EDGE";
                decisionReason = "FALLBACK_EDGE";
            } else {
                targetDestination = DEST_LOCAL;
                targetLabel = "LOCAL_DEVICE";
                decisionReason = "FALLBACK_LOCAL";
            }
        } else if (policy.equals("FUZZY_LOGIC")) {
            ContinuumFuzzyController.FuzzyDecision decision = fuzzyController.evaluate(
                    cpuDemand,
                    delaySensitivity,
                    localVmUtil,
                    edgeVmUtil,
                    wanUp,
                    feasibleLocal,
                    feasibleEdge,
                    feasibleCloud
            );
            targetDestination = decision.getDestination();
            targetLabel = decision.getLabel();
            decisionReason = decision.getReason();
        } else if (policy.equals("MLP")) {
            if (mlpInference == null) {
                mlpInference = new ContinuumMLPInference();
            }
            // 12 features in exact training order:
            // 0: cpu_demand, 1: input_file_size, 2: output_file_size, 3: delay_sensitivity, 4: task_type,
            // 5: local_vm_utilization, 6: edge_vm_utilization, 7: cloud_vm_utilization,
            // 8: wlan_upload_delay, 9: wlan_download_delay, 10: wan_upload_delay, 11: wan_download_delay
            double[] rawFeatures = new double[12];
            rawFeatures[0] = cpuDemand;
            rawFeatures[1] = inputSize;
            rawFeatures[2] = outputSize;
            rawFeatures[3] = delaySensitivity;
            rawFeatures[4] = taskType;
            rawFeatures[5] = localVmUtil;
            rawFeatures[6] = edgeVmUtil;
            rawFeatures[7] = cloudVmUtil;
            rawFeatures[8] = wlanUp;
            rawFeatures[9] = wlanDown;
            rawFeatures[10] = wanUp;
            rawFeatures[11] = wanDown;

            ContinuumMLPInference.MLPDecision decision = mlpInference.predict(
                    rawFeatures,
                    feasibleLocal,
                    feasibleEdge,
                    feasibleCloud
            );
            targetDestination = decision.getDestination();
            targetLabel = decision.getLabel();
            decisionReason = decision.getReason();
        } else if (policy.equals("RANDOM")) {
            double r = Math.random();
            if (r < 0.33) {
                targetDestination = DEST_LOCAL;
                targetLabel = "LOCAL_DEVICE";
                decisionReason = "POLICY_RANDOM_LOCAL";
            } else if (r < 0.66) {
                targetDestination = DEST_EDGE;
                targetLabel = "EDGE";
                decisionReason = "POLICY_RANDOM_EDGE";
            } else {
                targetDestination = DEST_CLOUD;
                targetLabel = "CLOUD";
                decisionReason = "POLICY_RANDOM_CLOUD";
            }
        }

        // Record dataset sample strictly for OBJECTIVE_ORACLE when logging is explicitly enabled
        if (policy.equals("OBJECTIVE_ORACLE") && ContinuumDatasetLogger.isLoggingEnabled()) {
            ContinuumDatasetLogger.getInstance().logSample(
                    task.getCloudletId(),
                    task.getMobileDeviceId(),
                    CloudSim.clock(),
                    simScenario,
                    SimManager.getInstance().getNumOfMobileDevice(),
                    taskType,
                    cpuDemand,
                    inputSize,
                    outputSize,
                    delaySensitivity,
                    localVmUtil,
                    edgeVmUtil,
                    cloudVmUtil,
                    wlanUp,
                    wlanDown,
                    wanUp,
                    wanDown,
                    latencyLocal,
                    latencyEdge,
                    latencyCloud,
                    costLocal,
                    costEdge,
                    costCloud,
                    decisionReason,
                    targetDestination,
                    targetLabel
            );
        }

        // Map target tier to EdgeCloudSim Datacenter ID
        if (targetDestination == DEST_LOCAL) {
            return SimSettings.MOBILE_DATACENTER_ID;
        } else if (targetDestination == DEST_CLOUD) {
            return SimSettings.CLOUD_DATACENTER_ID;
        } else {
            return SimSettings.GENERIC_EDGE_DEVICE_ID;
        }
    }

    @Override
    public Vm getVmToOffload(Task task, int deviceId) {
        Vm selectedVM = null;

        if (deviceId == SimSettings.MOBILE_DATACENTER_ID) {
            List<MobileVM> vmArray = SimManager.getInstance().getMobileServerManager().getVmList(task.getMobileDeviceId());
            if (vmArray != null && !vmArray.isEmpty()) {
                double requiredCapacity = ((CpuUtilizationModel_Custom) task.getUtilizationModelCpu()).predictUtilization(vmArray.get(0).getVmType());
                double targetVmCapacity = 100.0 - vmArray.get(0).getCloudletScheduler().getTotalUtilizationOfCpu(CloudSim.clock());
                if (requiredCapacity <= targetVmCapacity) {
                    selectedVM = vmArray.get(0);
                }
            }
        } else if (deviceId == SimSettings.GENERIC_EDGE_DEVICE_ID) {
            Location deviceLocation = task.getSubmittedLocation();
            int hostId = deviceLocation.getServingWlanId();
            List<EdgeVM> vmArray = SimManager.getInstance().getEdgeServerManager().getVmList(hostId);
            if (vmArray != null) {
                double selectedVmCapacity = 0;
                for (int vmIndex = 0; vmIndex < vmArray.size(); vmIndex++) {
                    EdgeVM vm = vmArray.get(vmIndex);
                    double requiredCapacity = ((CpuUtilizationModel_Custom) task.getUtilizationModelCpu()).predictUtilization(vm.getVmType());
                    double targetVmCapacity = 100.0 - vm.getCloudletScheduler().getTotalUtilizationOfCpu(CloudSim.clock());
                    if (requiredCapacity <= targetVmCapacity && targetVmCapacity > selectedVmCapacity) {
                        selectedVM = vm;
                        selectedVmCapacity = targetVmCapacity;
                    }
                }
            }
        } else if (deviceId == SimSettings.CLOUD_DATACENTER_ID) {
            List<Host> hostList = SimManager.getInstance().getCloudServerManager().getDatacenter().getHostList();
            double selectedVmCapacity = 0;
            for (int h = 0; h < hostList.size(); h++) {
                List<CloudVM> vmArray = SimManager.getInstance().getCloudServerManager().getVmList(h);
                if (vmArray != null) {
                    for (int vmIndex = 0; vmIndex < vmArray.size(); vmIndex++) {
                        CloudVM vm = vmArray.get(vmIndex);
                        double requiredCapacity = ((CpuUtilizationModel_Custom) task.getUtilizationModelCpu()).predictUtilization(vm.getVmType());
                        double targetVmCapacity = 100.0 - vm.getCloudletScheduler().getTotalUtilizationOfCpu(CloudSim.clock());
                        if (requiredCapacity <= targetVmCapacity && targetVmCapacity > selectedVmCapacity) {
                            selectedVM = vm;
                            selectedVmCapacity = targetVmCapacity;
                        }
                    }
                }
            }
        }

        return selectedVM;
    }

    @Override
    public void processEvent(SimEvent arg0) {
    }

    @Override
    public void shutdownEntity() {
    }

    @Override
    public void startEntity() {
    }
}
