package edu.boun.edgecloudsim.applications.continuum;

import org.cloudbus.cloudsim.core.CloudSim;
import edu.boun.edgecloudsim.core.SimManager;
import edu.boun.edgecloudsim.core.SimSettings;
import edu.boun.edgecloudsim.edge_client.Task;
import edu.boun.edgecloudsim.network.NetworkModel;
import edu.boun.edgecloudsim.utils.Location;
import edu.boun.edgecloudsim.utils.SimLogger;

public class ContinuumNetworkModel extends NetworkModel {
    private int manClients;
    private int[] wanClients;
    private int[] wlanClients;

    // Empirical WLAN throughput in Kbps (802.11n baseline, scaled x3 for 802.11ac)
    public static final double[] experimentalWlanDelay = {
        88040.279, 45150.982, 30303.641, 27617.211, 24868.616, 22242.296,
        20524.064, 18744.889, 17058.827, 15690.455, 14127.744, 13522.408,
        13177.631, 12811.330, 12584.387, 12135.161, 11705.638, 11276.116,
        10846.594, 10417.071, 9987.549,  9367.587,  8747.625,  8127.663,
        7907.701,  7887.739,  7690.831,  7393.922,  7297.014,  7100.106,
        6903.197,  6701.986,  6500.776,  6399.565,  6098.354,  5897.143,
        5552.127,  5207.111,  4862.096,  4517.080,  4172.064,  4092.922,
        4013.781,  3934.639,  3855.498,  3776.356,  3697.215,  3618.073,
        3538.932,  3459.790,  3380.649,  3274.611,  3168.573
    };

    // Empirical WAN throughput in Kbps
    public static final double[] experimentalWanDelay = {
        20703.973, 12023.957, 9887.785, 8915.775, 8259.277, 7560.574,
        7262.140,  7155.361,  7041.153, 6994.595, 6653.232, 6111.868,
        5570.505,  5029.142,  4487.779, 3899.729, 3311.680, 2723.631,
        2135.582,  1547.533,  1500.252, 1452.972, 1405.692, 1358.411,
        1311.131
    };

    public ContinuumNetworkModel(int _numberOfMobileDevices, String _simScenario) {
        super(_numberOfMobileDevices, _simScenario);
    }

    @Override
    public void initialize() {
        int edgeDcCount = SimSettings.getInstance().getNumOfEdgeDatacenters();
        wanClients = new int[edgeDcCount];
        wlanClients = new int[edgeDcCount];
        manClients = 0;
    }

    @Override
    public double getUploadDelay(int sourceDeviceId, int destDeviceId, Task task) {
        double delay = 0;
        if (destDeviceId == SimSettings.MOBILE_DATACENTER_ID) {
            return 0.0; // Local execution incurs 0 network transfer
        }
        Location apLocation = SimManager.getInstance().getMobilityModel().getLocation(sourceDeviceId, CloudSim.clock());
        if (destDeviceId == SimSettings.CLOUD_DATACENTER_ID) {
            delay = getWanUploadDelay(apLocation, task.getCloudletFileSize());
        } else if (destDeviceId == SimSettings.GENERIC_EDGE_DEVICE_ID) {
            delay = getWlanUploadDelay(apLocation, task.getCloudletFileSize());
        }
        return delay;
    }

    @Override
    public double getDownloadDelay(int sourceDeviceId, int destDeviceId, Task task) {
        double delay = 0;
        if (sourceDeviceId == SimSettings.MOBILE_DATACENTER_ID) {
            return 0.0; // Local execution incurs 0 network transfer
        }
        Location apLocation = SimManager.getInstance().getMobilityModel().getLocation(destDeviceId, CloudSim.clock());
        if (sourceDeviceId == SimSettings.CLOUD_DATACENTER_ID) {
            delay = getWanDownloadDelay(apLocation, task.getCloudletOutputSize());
        } else {
            delay = getWlanDownloadDelay(apLocation, task.getCloudletOutputSize());
        }
        return delay;
    }

    @Override
    public void uploadStarted(Location accessPointLocation, int destDeviceId) {
        if (destDeviceId == SimSettings.MOBILE_DATACENTER_ID) {
            return;
        }
        int wlanId = accessPointLocation.getServingWlanId();
        if (destDeviceId == SimSettings.CLOUD_DATACENTER_ID) {
            if (wlanId >= 0 && wlanId < wanClients.length) wanClients[wlanId]++;
        } else if (destDeviceId == SimSettings.GENERIC_EDGE_DEVICE_ID) {
            if (wlanId >= 0 && wlanId < wlanClients.length) wlanClients[wlanId]++;
        }
    }

    @Override
    public void uploadFinished(Location accessPointLocation, int destDeviceId) {
        if (destDeviceId == SimSettings.MOBILE_DATACENTER_ID) {
            return;
        }
        int wlanId = accessPointLocation.getServingWlanId();
        if (destDeviceId == SimSettings.CLOUD_DATACENTER_ID) {
            if (wlanId >= 0 && wlanId < wanClients.length && wanClients[wlanId] > 0) wanClients[wlanId]--;
        } else if (destDeviceId == SimSettings.GENERIC_EDGE_DEVICE_ID) {
            if (wlanId >= 0 && wlanId < wlanClients.length && wlanClients[wlanId] > 0) wlanClients[wlanId]--;
        }
    }

    @Override
    public void downloadStarted(Location accessPointLocation, int sourceDeviceId) {
        if (sourceDeviceId == SimSettings.MOBILE_DATACENTER_ID) {
            return;
        }
        int wlanId = accessPointLocation.getServingWlanId();
        if (sourceDeviceId == SimSettings.CLOUD_DATACENTER_ID) {
            if (wlanId >= 0 && wlanId < wanClients.length) wanClients[wlanId]++;
        } else if (sourceDeviceId == SimSettings.GENERIC_EDGE_DEVICE_ID) {
            if (wlanId >= 0 && wlanId < wlanClients.length) wlanClients[wlanId]++;
        }
    }

    @Override
    public void downloadFinished(Location accessPointLocation, int sourceDeviceId) {
        if (sourceDeviceId == SimSettings.MOBILE_DATACENTER_ID) {
            return;
        }
        int wlanId = accessPointLocation.getServingWlanId();
        if (sourceDeviceId == SimSettings.CLOUD_DATACENTER_ID) {
            if (wlanId >= 0 && wlanId < wanClients.length && wanClients[wlanId] > 0) wanClients[wlanId]--;
        } else if (sourceDeviceId == SimSettings.GENERIC_EDGE_DEVICE_ID) {
            if (wlanId >= 0 && wlanId < wlanClients.length && wlanClients[wlanId] > 0) wlanClients[wlanId]--;
        }
    }

    public double getWlanUploadDelay(Location accessPointLocation, double dataSize) {
        return calculateWlanDelay(accessPointLocation, dataSize);
    }

    public double getWlanDownloadDelay(Location accessPointLocation, double dataSize) {
        return calculateWlanDelay(accessPointLocation, dataSize);
    }

    public double getWanUploadDelay(Location accessPointLocation, double dataSize) {
        return calculateWanDelay(accessPointLocation, dataSize);
    }

    public double getWanDownloadDelay(Location accessPointLocation, double dataSize) {
        return calculateWanDelay(accessPointLocation, dataSize);
    }

    private double calculateWlanDelay(Location accessPointLocation, double dataSize) {
        int wlanId = accessPointLocation.getServingWlanId();
        int numOfUsers = (wlanId >= 0 && wlanId < wlanClients.length) ? wlanClients[wlanId] : 0;
        double taskSizeInKb = dataSize * 8.0;
        int clientIndex = Math.min(numOfUsers, experimentalWlanDelay.length - 1);
        double throughputKbps = experimentalWlanDelay[clientIndex] * 3.0; // 802.11ac scaling
        double transmissionDelay = (throughputKbps > 0) ? (taskSizeInKb / throughputKbps) : 0.05;
        return transmissionDelay + SimSettings.getInstance().getInternalLanDelay();
    }

    private double calculateWanDelay(Location accessPointLocation, double dataSize) {
        int wlanId = accessPointLocation.getServingWlanId();
        int numOfUsers = (wlanId >= 0 && wlanId < wanClients.length) ? wanClients[wlanId] : 0;
        double taskSizeInKb = dataSize * 8.0;
        int clientIndex = Math.min(numOfUsers, experimentalWanDelay.length - 1);
        double throughputKbps = experimentalWanDelay[clientIndex];
        double transmissionDelay = (throughputKbps > 0) ? (taskSizeInKb / throughputKbps) : 0.2;
        return transmissionDelay + SimSettings.getInstance().getWanPropagationDelay();
    }
}
