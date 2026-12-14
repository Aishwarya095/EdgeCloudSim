package edu.boun.edgecloudsim.applications.continuum;

import org.cloudbus.cloudsim.UtilizationModel;
import org.cloudbus.cloudsim.UtilizationModelFull;
import org.cloudbus.cloudsim.Vm;
import org.cloudbus.cloudsim.core.CloudSim;
import org.cloudbus.cloudsim.core.CloudSimTags;
import org.cloudbus.cloudsim.core.SimEvent;

import edu.boun.edgecloudsim.core.SimManager;
import edu.boun.edgecloudsim.core.SimSettings;
import edu.boun.edgecloudsim.core.SimSettings.NETWORK_DELAY_TYPES;
import edu.boun.edgecloudsim.core.SimSettings.VM_TYPES;
import edu.boun.edgecloudsim.edge_client.CpuUtilizationModel_Custom;
import edu.boun.edgecloudsim.edge_client.MobileDeviceManager;
import edu.boun.edgecloudsim.edge_client.Task;
import edu.boun.edgecloudsim.network.NetworkModel;
import edu.boun.edgecloudsim.utils.Location;
import edu.boun.edgecloudsim.utils.SimLogger;
import edu.boun.edgecloudsim.utils.TaskProperty;

public class ContinuumMobileDeviceManager extends MobileDeviceManager {
    private static final int BASE = 200000;
    private static final int REQUEST_RECEIVED_BY_MOBILE_DEVICE = BASE + 1;
    private static final int REQUEST_RECEIVED_BY_EDGE_DEVICE = BASE + 2;
    private static final int REQUEST_RECEIVED_BY_CLOUD = BASE + 3;
    private static final int RESPONSE_RECEIVED_BY_MOBILE_DEVICE = BASE + 4;

    private int taskIdCounter = 0;

    public ContinuumMobileDeviceManager() throws Exception {
        super();
    }

    @Override
    public void initialize() {
    }

    @Override
    public UtilizationModel getCpuUtilizationModel() {
        return new CpuUtilizationModel_Custom();
    }

    @Override
    protected void submitCloudlets() {
        // Managed dynamically via submitTask
    }

    @Override
    protected void processCloudletReturn(SimEvent ev) {
        NetworkModel networkModel = SimManager.getInstance().getNetworkModel();
        Task task = (Task) ev.getData();

        SimLogger.getInstance().taskExecuted(task.getCloudletId());

        int associatedDcId = task.getAssociatedDatacenterId();

        if (associatedDcId == SimSettings.MOBILE_DATACENTER_ID) {
            // Finished local execution on device (no downlink transmission needed)
            SimLogger.getInstance().taskEnded(task.getCloudletId(), CloudSim.clock());
        } else if (associatedDcId == SimSettings.CLOUD_DATACENTER_ID) {
            double wanDelay = networkModel.getDownloadDelay(SimSettings.CLOUD_DATACENTER_ID, task.getMobileDeviceId(), task);
            if (wanDelay > 0) {
                Location currentLocation = SimManager.getInstance().getMobilityModel().getLocation(task.getMobileDeviceId(), CloudSim.clock() + wanDelay);
                networkModel.downloadStarted(currentLocation, SimSettings.CLOUD_DATACENTER_ID);
                SimLogger.getInstance().setDownloadDelay(task.getCloudletId(), wanDelay, NETWORK_DELAY_TYPES.WAN_DELAY);
                schedule(getId(), wanDelay, RESPONSE_RECEIVED_BY_MOBILE_DEVICE, task);
            } else {
                SimLogger.getInstance().failedDueToBandwidth(task.getCloudletId(), CloudSim.clock(), NETWORK_DELAY_TYPES.WAN_DELAY);
            }
        } else {
            // Edge execution return
            double wlanDelay = networkModel.getDownloadDelay(task.getAssociatedHostId(), task.getMobileDeviceId(), task);
            if (wlanDelay > 0) {
                Location currentLocation = SimManager.getInstance().getMobilityModel().getLocation(task.getMobileDeviceId(), CloudSim.clock() + wlanDelay);
                if (task.getSubmittedLocation().getServingWlanId() == currentLocation.getServingWlanId()) {
                    networkModel.downloadStarted(currentLocation, SimSettings.GENERIC_EDGE_DEVICE_ID);
                    SimLogger.getInstance().setDownloadDelay(task.getCloudletId(), wlanDelay, NETWORK_DELAY_TYPES.WLAN_DELAY);
                    schedule(getId(), wlanDelay, RESPONSE_RECEIVED_BY_MOBILE_DEVICE, task);
                } else {
                    SimLogger.getInstance().failedDueToMobility(task.getCloudletId(), CloudSim.clock());
                }
            } else {
                SimLogger.getInstance().failedDueToBandwidth(task.getCloudletId(), CloudSim.clock(), NETWORK_DELAY_TYPES.WLAN_DELAY);
            }
        }
    }

    @Override
    protected void processOtherEvent(SimEvent ev) {
        if (ev == null) {
            return;
        }

        NetworkModel networkModel = SimManager.getInstance().getNetworkModel();
        Task task = (Task) ev.getData();

        switch (ev.getTag()) {
            case REQUEST_RECEIVED_BY_MOBILE_DEVICE:
                submitTaskToVm(task, VM_TYPES.MOBILE_VM);
                break;

            case REQUEST_RECEIVED_BY_EDGE_DEVICE:
                networkModel.uploadFinished(task.getSubmittedLocation(), SimSettings.GENERIC_EDGE_DEVICE_ID);
                submitTaskToVm(task, VM_TYPES.EDGE_VM);
                break;

            case REQUEST_RECEIVED_BY_CLOUD:
                networkModel.uploadFinished(task.getSubmittedLocation(), SimSettings.CLOUD_DATACENTER_ID);
                submitTaskToVm(task, VM_TYPES.CLOUD_VM);
                break;

            case RESPONSE_RECEIVED_BY_MOBILE_DEVICE:
                int dcId = task.getAssociatedDatacenterId();
                if (dcId == SimSettings.CLOUD_DATACENTER_ID) {
                    networkModel.downloadFinished(task.getSubmittedLocation(), SimSettings.CLOUD_DATACENTER_ID);
                } else {
                    networkModel.downloadFinished(task.getSubmittedLocation(), SimSettings.GENERIC_EDGE_DEVICE_ID);
                }
                SimLogger.getInstance().taskEnded(task.getCloudletId(), CloudSim.clock());
                break;

            default:
                break;
        }
    }

    @Override
    public void submitTask(TaskProperty edgeTask) {
        NetworkModel networkModel = SimManager.getInstance().getNetworkModel();
        Task task = createTask(edgeTask);

        Location currentLocation = SimManager.getInstance().getMobilityModel().getLocation(task.getMobileDeviceId(), CloudSim.clock());
        task.setSubmittedLocation(currentLocation);

        SimLogger.getInstance().addLog(
                task.getMobileDeviceId(),
                task.getCloudletId(),
                task.getTaskType(),
                (int) task.getCloudletLength(),
                (int) task.getCloudletFileSize(),
                (int) task.getCloudletOutputSize()
        );

        long startTime = System.nanoTime();
        int nextHopId = SimManager.getInstance().getEdgeOrchestrator().getDeviceToOffload(task);
        long overhead = System.nanoTime() - startTime;
        SimLogger.getInstance().setOrchestratorOverhead(task.getCloudletId(), overhead);

        double delay = 0;
        int nextEvent = 0;
        int nextDevice = 0;
        VM_TYPES vmType = null;
        NETWORK_DELAY_TYPES delayType = null;

        if (nextHopId == SimSettings.MOBILE_DATACENTER_ID) {
            delay = 0;
            nextEvent = REQUEST_RECEIVED_BY_MOBILE_DEVICE;
            vmType = VM_TYPES.MOBILE_VM;
            nextDevice = SimSettings.MOBILE_DATACENTER_ID;
        } else if (nextHopId == SimSettings.GENERIC_EDGE_DEVICE_ID) {
            delay = networkModel.getUploadDelay(task.getMobileDeviceId(), SimSettings.GENERIC_EDGE_DEVICE_ID, task);
            nextEvent = REQUEST_RECEIVED_BY_EDGE_DEVICE;
            vmType = VM_TYPES.EDGE_VM;
            delayType = NETWORK_DELAY_TYPES.WLAN_DELAY;
            nextDevice = SimSettings.GENERIC_EDGE_DEVICE_ID;
        } else if (nextHopId == SimSettings.CLOUD_DATACENTER_ID) {
            delay = networkModel.getUploadDelay(task.getMobileDeviceId(), SimSettings.CLOUD_DATACENTER_ID, task);
            nextEvent = REQUEST_RECEIVED_BY_CLOUD;
            vmType = VM_TYPES.CLOUD_VM;
            delayType = NETWORK_DELAY_TYPES.WAN_DELAY;
            nextDevice = SimSettings.CLOUD_DATACENTER_ID;
        } else {
            SimLogger.printLine("Unknown nextHopId: " + nextHopId);
            return;
        }

        if (delay > 0 || nextHopId == SimSettings.MOBILE_DATACENTER_ID) {
            Vm selectedVM = SimManager.getInstance().getEdgeOrchestrator().getVmToOffload(task, nextHopId);

            if (selectedVM != null) {
                task.setAssociatedDatacenterId(nextHopId);
                task.setAssociatedHostId(selectedVM.getHost().getId());
                task.setAssociatedVmId(selectedVM.getId());

                getCloudletList().add(task);
                bindCloudletToVm(task.getCloudletId(), selectedVM.getId());

                SimLogger.getInstance().taskStarted(task.getCloudletId(), CloudSim.clock());

                if (nextHopId != SimSettings.MOBILE_DATACENTER_ID) {
                    networkModel.uploadStarted(task.getSubmittedLocation(), nextDevice);
                    SimLogger.getInstance().setUploadDelay(task.getCloudletId(), delay, delayType);
                }

                schedule(getId(), delay, nextEvent, task);
            } else {
                SimLogger.getInstance().rejectedDueToVMCapacity(task.getCloudletId(), CloudSim.clock(), vmType.ordinal());
            }
        } else {
            SimLogger.getInstance().rejectedDueToBandwidth(task.getCloudletId(), CloudSim.clock(), vmType.ordinal(), delayType);
        }
    }

    private void submitTaskToVm(Task task, VM_TYPES vmType) {
        schedule(getVmsToDatacentersMap().get(task.getVmId()), 0, CloudSimTags.CLOUDLET_SUBMIT, task);
        SimLogger.getInstance().taskAssigned(
                task.getCloudletId(),
                task.getAssociatedDatacenterId(),
                task.getAssociatedHostId(),
                task.getAssociatedVmId(),
                vmType.ordinal()
        );
    }

    private Task createTask(TaskProperty edgeTask) {
        UtilizationModel utilizationModel = new UtilizationModelFull();
        UtilizationModel utilizationModelCPU = getCpuUtilizationModel();

        Task task = new Task(
                edgeTask.getMobileDeviceId(),
                ++taskIdCounter,
                edgeTask.getLength(),
                edgeTask.getPesNumber(),
                edgeTask.getInputFileSize(),
                edgeTask.getOutputFileSize(),
                utilizationModelCPU,
                utilizationModel,
                utilizationModel
        );

        task.setUserId(this.getId());
        task.setTaskType(edgeTask.getTaskType());

        if (utilizationModelCPU instanceof CpuUtilizationModel_Custom) {
            ((CpuUtilizationModel_Custom) utilizationModelCPU).setTask(task);
        }

        return task;
    }
}
