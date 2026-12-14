# Architectural Mapping: Custom Simulator (`sdp_pro`) to Official EdgeCloudSim

## 1. Project Evolution Context

During earlier phases (Parts 1–3), a custom discrete-time Java simulator was developed in `/home/aishwarya/sdp_pro` to model IoT devices, network latency, edge/cloud continuum routing, and a baseline fuzzy logic offloading controller.

To ensure academic rigor, reproducibility, and alignment with peer-reviewed literature, the primary simulation engine has been migrated to the **official EdgeCloudSim framework** (Sonmez et al.) backed by the **CloudSim discrete-event engine** (Calheiros et al.).

The legacy project at `/home/aishwarya/sdp_pro` is preserved intact and untouched as an engineering reference.

---

## 2. Component Mapping Table

| Functional Subsystem | Legacy Custom Simulator (`sdp_pro`) | Official EdgeCloudSim (`EdgeCloudSim`) | Migration Action |
|---|---|---|---|
| **Simulation Engine** | `simulation.EdgeFogSimulation` | `org.cloudbus.cloudsim.core.CloudSim` + `edu.boun.edgecloudsim.core.SimManager` | **Replaced** by official CloudSim discrete-event engine |
| **IoT / Mobile Devices** | `models.IoTDevice` | `MobileDeviceManager`, `MobileServerManager`, `NomadicMobility` | **Replaced** by official EdgeCloudSim mobile client entities |
| **Local Device VM** | Custom local execution in `IoTDevice` | `MobileVM` hosted on `MobileHost` in mobile datacenter | **Replaced** by official `MobileVM` mechanism |
| **Task Representation** | `models.Task` | `edu.boun.edgecloudsim.edge_client.Task` (extends CloudSim `Cloudlet`) | **Replaced** by official native Task model |
| **Workload Generation** | Custom random loop in `TaskGenerator` | `IdleActiveLoadGenerator` + `applications.xml` | **Replaced** by official Idle-Active stochastic generator |
| **Edge Computing Nodes** | `models.EdgeNode` | `SampleEdgeServerManager`, `EdgeHost`, `EdgeVM` | **Replaced** by official Edge datacenter architecture |
| **Cloud Datacenter** | `models.Cloud` | `DefaultCloudServerManager`, Cloud `Datacenter`, `CloudVM` | **Replaced** by official Cloud datacenter architecture |
| **Network Latency Model** | `models.NetworkModel` (formulaic delay) | `ContinuumNetworkModel` (empirical WLAN/WAN contention tables) | **Adapted** official empirical network model with zero-leakage read queries |
| **Mobility Modeling** | Position tracking in `IoTDevice` | `edu.boun.edgecloudsim.mobility.NomadicMobility` | **Reused** official nomadic mobility model |
| **Offloading Orchestration** | `models.EdgeController` | `ContinuumEdgeOrchestrator` (extends `EdgeOrchestrator`) | **Newly Implemented** 3-tier objective oracle |
| **Dataset Logger** | Custom file writing | `ContinuumDatasetLogger` | **Newly Implemented** structured CSV collector |
| **Fuzzy Controller** | `fuzzy_logic.FuzzyLogicController` | `sample_app4.FuzzyEdgeOrchestrator` (`jFuzzyLogic`) | **Retained as reference** for upcoming Fuzzy vs MLP benchmarking |

---

## 3. Classification of Components

### A. Reused Directly from Official EdgeCloudSim
- `org.cloudbus.cloudsim.*` core simulation libraries and event dispatcher.
- `edu.boun.edgecloudsim.core.SimManager`, `SimSettings`, `ScenarioFactory`.
- `edu.boun.edgecloudsim.task_generator.IdleActiveLoadGenerator`.
- `edu.boun.edgecloudsim.mobility.NomadicMobility`.
- `edu.boun.edgecloudsim.cloud_server.DefaultCloudServerManager`.
- `edu.boun.edgecloudsim.applications.tutorial2.SampleEdgeServerManager`.
- `edu.boun.edgecloudsim.applications.tutorial2.SampleMobileServerManager`.
- `edu.boun.edgecloudsim.edge_client.CpuUtilizationModel_Custom`.

### B. Newly Implemented / Adapted for 3-Tier Continuum Dataset Generation
- `src/edu/boun/edgecloudsim/applications/continuum/ContinuumMainApp.java`: Simulation runner across multi-scenario configurations.
- `src/edu/boun/edgecloudsim/applications/continuum/ContinuumScenarioFactory.java`: Factory wiring all 3 continuum tiers.
- `src/edu/boun/edgecloudsim/applications/continuum/ContinuumEdgeOrchestrator.java`: Objective oracle evaluating candidate costs and making offloading decisions.
- `src/edu/boun/edgecloudsim/applications/continuum/ContinuumMobileDeviceManager.java`: Handles lifecycle events for Local, Edge, and Cloud tasks.
- `src/edu/boun/edgecloudsim/applications/continuum/ContinuumNetworkModel.java`: Clean empirical WLAN and WAN model with side-effect-free delay queries.
- `src/edu/boun/edgecloudsim/applications/continuum/ContinuumDatasetLogger.java`: High-performance, thread-safe CSV logger.
- `scripts/continuum/config/applications.xml`: 4 balanced application profiles.
- `scripts/continuum/config/*.properties`: Multi-workload configurations (LOW, MEDIUM, HIGH, CONGESTED).
- `scripts/continuum/python/validate_dataset.py`: Comprehensive dataset verification and sanity check script.

### C. Retained as Reference in `/home/aishwarya/sdp_pro`
- `src/models/Task.java`, `IoTDevice.java`, `EdgeNode.java`, `Cloud.java`, `NetworkModel.java`: Legacy custom simulation classes.
- `src/fuzzy_logic/FuzzyLogicController.java`: Rule base reference for the upcoming comparative benchmark.
- `src/simulation/TestPart1TaskGeneration.java`, `TestPart2ContinuumAndNetwork.java`: Standalone verification suites for the legacy prototype.

---

## 4. Academic Attribution & Literature Citations

1. **EdgeCloudSim:**
   > C. Sonmez, A. Ozgovde, and C. Ersoy, "EdgeCloudSim: An environment for performance evaluation of edge computing systems," *Transactions on Emerging Telecommunications Technologies*, vol. 29, no. 11, p. e3493, 2018.
2. **CloudSim:**
   > R. N. Calheiros, R. Ranjan, C. A. Rose, and R. Buyya, "CloudSim: a toolkit for modeling and simulation of cloud computing environments and evaluation of resource provisioning algorithms," *Software: Practice and Experience*, vol. 41, no. 1, pp. 23–50, 2011.
