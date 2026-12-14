# Forensic Audit Report: Fuzzy Logic, Network Modeling, and Offloading Policy Integration

**Document Version:** 1.0  
**Audit Date:** October 14, 2026  
**Audited Repositories:**  
- Primary Simulation Framework: `/home/aishwarya/EdgeCloudSim`  
- Reference Custom Prototype: `/home/aishwarya/sdp_pro` (Preserved completely untouched)  
**Project Title:** Task Offloading in an Edge-Cloud Computing Continuum Using Fuzzy Logic and Deep Learning  

---

## 1. Executive Summary

This forensic read-only audit traces the exact execution and method call paths across `/home/aishwarya/EdgeCloudSim` and `/home/aishwarya/sdp_pro` to establish the concrete state of task generation, network modeling, fuzzy logic, and offloading orchestration.

### Key Audit Conclusions:
1. **Active Simulation Engine:** The active simulation engine is the official CloudSim-backed EdgeCloudSim framework (`ContinuumMainApp`). The legacy discrete-time simulator in `sdp_pro` (`EdgeFogSimulation.java`) is completely decoupled and serves purely as a design reference.
2. **Current Active Policy:** Only the **`OBJECTIVE_ORACLE`** policy is active in the running EdgeCloudSim continuum implementation. It calculates an instantaneous multi-objective cost trade-off (latency vs. energy) across candidates and logs decision-time state into `data/generated/task_offloading_dataset.csv` (18,187 valid samples).
3. **Fuzzy Logic Status in EdgeCloudSim:** **Fuzzy logic is NOT currently connected to the Continuum simulation pipeline.** While a standalone `FuzzyLogicController.java` exists in `sdp_pro` and a library-backed `FuzzyEdgeOrchestrator.java` exists in official `sample_app4`, neither is imported, instantiated, or invoked anywhere in `ContinuumEdgeOrchestrator.java`.
4. **Fuzzy Logic Output Limitation:** Neither the original `sdp_pro` controller nor the official `sample_app4` controller supports a 3-tier continuum with `LOCAL_DEVICE`:
   - `sdp_pro` outputs: `LOCAL_EDGE`, `OTHER_EDGE`, `CLOUD` (never selects `LOCAL_DEVICE`).
   - `sample_app4` outputs: `EDGE` vs `CLOUD` (`core_for_mobile_vm=0`).
   Consequently, an adapted 3-tier Fuzzy Logic Controller must be integrated into `ContinuumEdgeOrchestrator` before conducting comparative benchmarks.
5. **MLP Status:** **No MLP model is currently integrated or running.** The 18,187-sample dataset is ready for offline training, provided the 12 raw decision-time state features are strictly whitelisted and oracle-calculated costs are excluded to prevent feature leakage.

---

## 2. Files Inspected

The following source files, configuration files, and scripts were forensically inspected:

| Repository | File Path | Role in System |
|---|---|---|
| **sdp_pro** | `src/fuzzy_logic/FuzzyLogicController.java` | Legacy standalone fuzzy controller (5 inputs, 6 rules) |
| **sdp_pro** | `src/models/NetworkModel.java` | Legacy formulaic network transfer time and energy model |
| **sdp_pro** | `src/models/EdgeController.java` | Legacy continuum coordinator and task dispatcher |
| **sdp_pro** | `src/simulation/EdgeFogSimulation.java` | Legacy discrete-time simulation driver |
| **sdp_pro** | `src/models/Task.java`, `IoTDevice.java`, `EdgeNode.java` | Legacy data and device structures |
| **EdgeCloudSim** | `src/.../continuum/ContinuumMainApp.java` | Active continuum simulation runner |
| **EdgeCloudSim** | `src/.../continuum/ContinuumScenarioFactory.java` | Active component factory |
| **EdgeCloudSim** | `src/.../continuum/ContinuumEdgeOrchestrator.java` | Active 3-tier offloading oracle |
| **EdgeCloudSim** | `src/.../continuum/ContinuumMobileDeviceManager.java` | Active task submission and lifecycle manager |
| **EdgeCloudSim** | `src/.../continuum/ContinuumNetworkModel.java` | Active empirical network delay model |
| **EdgeCloudSim** | `src/.../continuum/ContinuumDatasetLogger.java` | Active CSV training dataset collector |
| **EdgeCloudSim** | `src/.../sample_app4/FuzzyEdgeOrchestrator.java` | Official EdgeCloudSim fuzzy orchestrator (jFuzzyLogic) |
| **EdgeCloudSim** | `src/.../sample_app4/FCL_definition.java` | Official 81-rule FCL script |
| **EdgeCloudSim** | `scripts/continuum/config/continuum_*.properties` | Workload configurations (LOW, MEDIUM, HIGH, CONGESTED) |
| **EdgeCloudSim** | `scripts/continuum/config/applications.xml` | Application task profile descriptors |
| **EdgeCloudSim** | `data/generated/task_offloading_dataset.csv` | 18,187-row simulation training dataset |

---

## 3. Current Execution Flow & Trace

Tracing the runtime execution path during Continuum simulation runs:

```
[scripts/continuum/runner.sh]
        |
        v
[ContinuumMainApp.main(args)]
        |
        |---> SimSettings.getInstance().initialize(config, edgeDevices, apps)
        |---> ContinuumDatasetLogger.getInstance().initialize()
        |---> CloudSim.init(...)
        |---> Constructs ContinuumScenarioFactory(j, simTime, "OBJECTIVE_ORACLE", simScenario)
        |---> Constructs SimManager(factory, ...)
        |---> simManager.startSimulation()
        |
[IdleActiveLoadGenerator (CloudSim SimEntity)]
        |
        |---> Generates stochastic Poisson task arrivals per mobile device
        |---> Calls ContinuumMobileDeviceManager.submitTask(TaskProperty)
        |
[ContinuumMobileDeviceManager.submitTask(TaskProperty)]
        |
        |---> Creates Task (Cloudlet), records submitted location
        |---> Calls ContinuumEdgeOrchestrator.getDeviceToOffload(task)
        |
[ContinuumEdgeOrchestrator.getDeviceToOffload(task)]
        |
        |---> Queries task demands (cpu_demand, input_size, output_size, delay_sensitivity)
        |---> Queries utilizations (local MobileHost, serving EdgeHost, Cloud Datacenter)
        |---> Queries ContinuumNetworkModel delay estimates (side-effect free reads)
        |---> Evaluates candidate latencies & energy costs for Local (0), Edge (1), Cloud (2)
        |---> Checks tier feasibility constraints
        |---> Selects argmin(Cost) among feasible tiers
        |---> Logs sample to ContinuumDatasetLogger
        |---> Returns Datacenter ID:
        |        - 0 -> SimSettings.MOBILE_DATACENTER_ID (1001)
        |        - 1 -> SimSettings.GENERIC_EDGE_DEVICE_ID (1003)
        |        - 2 -> SimSettings.CLOUD_DATACENTER_ID (1000)
        |
[ContinuumMobileDeviceManager]
        |
        |---> Calls orchestrator.getVmToOffload(task, nextHopId)
        |---> Binds Cloudlet to selected VM (MobileVM, EdgeVM, or CloudVM)
        |---> Schedules network uplink delay via CloudSim event queue (0 delay for Local)
        |---> CloudSim executes task on VM scheduler
        |---> processCloudletReturn schedules downlink delay -> logs task completion to SimLogger
```

### Direct Answers to Trace Questions:
1. **Which orchestrator is instantiated?** `ContinuumEdgeOrchestrator` ([`ContinuumScenarioFactory.java:34`](file:///home/aishwarya/EdgeCloudSim/src/edu/boun/edgecloudsim/applications/continuum/ContinuumScenarioFactory.java#L34)).
2. **Which policy string is passed to it?** `"OBJECTIVE_ORACLE"` (loaded from `continuum_*.properties` line 34).
3. **Is the fuzzy controller called anywhere in this path?** **NO.** `FuzzyLogicController` is not imported, instantiated, or referenced.
4. **Is an MLP model loaded or called anywhere?** **NO.** No neural network or inference runtime is called.
5. **Which network model is actually active?** `ContinuumNetworkModel` ([`ContinuumScenarioFactory.java:44`](file:///home/aishwarya/EdgeCloudSim/src/edu/boun/edgecloudsim/applications/continuum/ContinuumScenarioFactory.java#L44)).
6. **Which classes handle task dispatch and VM selection?**
   - Task dispatch: `ContinuumMobileDeviceManager.submitTask` ([`ContinuumMobileDeviceManager.java:142-202`](file:///home/aishwarya/EdgeCloudSim/src/edu/boun/edgecloudsim/applications/continuum/ContinuumMobileDeviceManager.java#L142-L202)).
   - VM selection: `ContinuumEdgeOrchestrator.getVmToOffload` ([`ContinuumEdgeOrchestrator.java:181-229`](file:///home/aishwarya/EdgeCloudSim/src/edu/boun/edgecloudsim/applications/continuum/ContinuumEdgeOrchestrator.java#L181-L229)).
7. **Which performance metrics are currently collected, and where?**
   - Per-task decision-time state & oracle targets: `ContinuumDatasetLogger` -> `data/generated/task_offloading_dataset.csv`.
   - Macro simulation statistics (service time, drop rates, utilizations): `SimLogger` -> console and `scripts/continuum/output/*/SIMRESULT_*`.

---

## 4. Network Model Comparison: `sdp_pro` vs. `EdgeCloudSim`

| Feature / Property | `sdp_pro` (`models.NetworkModel`) | `EdgeCloudSim` (`ContinuumNetworkModel`) |
|---|---|---|
| **Class Hierarchy** | Standalone custom class | Extends `edu.boun.edgecloudsim.network.NetworkModel` |
| **Bandwidth Modeling** | Static constant (100 Mbps WLAN, 10 Mbps WAN) | Dynamic empirical throughput lookup tables |
| **Contention & Congestion** | **None** (delay is identical regardless of client count) | **Dynamic client tracking** (`wanClients[]`, `wlanClients[]`) |
| **Throughput Basis** | Pure algebraic formula: $(D / B) + 2 \cdot D_{prop}$ | Real-world empirical measurements from IEEE 802.11 & WAN |
| **Delay Estimation Queries** | Calculated on-the-fly per destination | Public estimation methods (`getWlanUploadDelay`, etc.) |
| **Side-Effect Safety** | Read-only calculation | **Read-only queries:** does not mutate active client counters |
| **Active Lifecycle Tracking** | None | Mutates state on `uploadStarted`/`uploadFinished` events |
| **Local Device Delay** | Returns `0.0` ms | Returns `0.0` s |

### Technical Verification:
In [`ContinuumNetworkModel.java`](file:///home/aishwarya/EdgeCloudSim/src/edu/boun/edgecloudsim/applications/continuum/ContinuumNetworkModel.java#L148-L166), `calculateWlanDelay` and `calculateWanDelay` index the empirical arrays using `Math.min(numOfUsers, experimentalWlanDelay.length - 1)` without calling `uploadStarted`. Thus, when `ContinuumEdgeOrchestrator` queries link delays to evaluate candidate tiers, **the simulation state is strictly unperturbed**.

---

## 5. Orchestrator & Policy-Selection Mechanics

### A. Candidate Evaluation & Objective Cost Function
In [`ContinuumEdgeOrchestrator.java:70-95`](file:///home/aishwarya/EdgeCloudSim/src/edu/boun/edgecloudsim/applications/continuum/ContinuumEdgeOrchestrator.java#L70-L95), candidate tiers are evaluated at decision time:

1. **Local Device ($d=0$):**
   - Latency: $T_0 = \frac{\text{cpu\_demand}}{\text{localMips} \cdot \max(0.1, 1 - \text{util}_{local}/100)}$
   - Energy: $E_0 = 1.2 \cdot T_0$ Joules (device processing power)
   - Feasibility: $\text{util}_{local} < 85\%$ and $\text{cpu\_demand} \le 25,000\text{ MI}$
2. **Edge Server ($d=1$):**
   - Latency: $T_1 = \text{wlanUp} + \frac{\text{cpu\_demand}}{\text{edgeMips} \cdot \max(0.1, 1 - \text{util}_{edge}/100)} + \text{wlanDown}$
   - Energy: $E_1 = (0.8 \cdot \text{wlanUp}) + (0.4 \cdot \text{wlanDown})$ Joules (WLAN Tx/Rx)
   - Feasibility: $\text{util}_{edge} < 95\%$ and $\text{wlanUp} > 0$
3. **Cloud Datacenter ($d=2$):**
   - Latency: $T_2 = \text{wanUp} + \frac{\text{cpu\_demand}}{\text{cloudMips} \cdot \max(0.1, 1 - \text{util}_{cloud}/100)} + \text{wanDown}$
   - Energy: $E_2 = (1.5 \cdot \text{wanUp}) + (0.7 \cdot \text{wanDown})$ Joules (WAN/cellular Tx/Rx)
   - Feasibility: $\text{wanUp} > 0$

**Objective Function:**
$$\text{Cost}_d = \alpha \cdot T_d + (1 - \alpha) \cdot 0.25 \cdot E_d \quad (\text{where } \alpha = \text{delay\_sensitivity})$$

### B. Destination Mapping & Execution Fidelity
The chosen target is mapped to EdgeCloudSim datacenter identifiers:
- `DEST_LOCAL` (0) $\to$ `SimSettings.MOBILE_DATACENTER_ID` (1001)
- `DEST_EDGE` (1) $\to$ `SimSettings.GENERIC_EDGE_DEVICE_ID` (1003)
- `DEST_CLOUD` (2) $\to$ `SimSettings.CLOUD_DATACENTER_ID` (1000)

**Fidelity Check:** Does the executed destination ever deviate from the intended oracle choice?
In [`ContinuumMobileDeviceManager.java:169-195`](file:///home/aishwarya/EdgeCloudSim/src/edu/boun/edgecloudsim/applications/continuum/ContinuumMobileDeviceManager.java#L169-L195), if the target VM has sufficient capacity, the task is bound to the exact datacenter returned by the orchestrator. If the VM lacks capacity, the task is dropped (`rejectedDueToVMCapacity`) rather than silently redirected to an unchosen tier. Thus, **executed destinations strictly mirror oracle decisions**.

---

## 6. Fuzzy Logic Implementation Audit

### A. Original Custom Controller (`sdp_pro` - `FuzzyLogicController.java`)
- **Fuzzification:** Implemented via custom arithmetic methods (`calculateCpuDemandLow`, etc.) modeling triangular and trapezoidal membership across 4 continuous variables:
  - `cpuDemand`: Low ($\le 6000$), Medium ($3000-10000$), High ($\ge 8000$).
  - `networkDemand`: Low ($\le 2500$), Medium ($1500-3500$), High ($\ge 3000$).
  - `delaySensitivity`: Low ($\le 0.5$), Medium ($0.1-0.9$), High ($\ge 0.7$).
  - `edgeUtilization`: Low ($\le 50$), Medium ($30-80$), High ($\ge 70$).
  - `resourceType`: Crisp categorical integer (1=low, 2=high).
- **Inference & Rules:** Implements 6 Mamdani min-max rules ([lines 107–140](file:///home/aishwarya/sdp_pro/src/fuzzy_logic/FuzzyLogicController.java#L107-L140)).
- **Defuzzification:** Winner-take-all maximum weight selection ([lines 157–163](file:///home/aishwarya/sdp_pro/src/fuzzy_logic/FuzzyLogicController.java#L157-L163)).
- **Critical Limitation:** Output strings are restricted to `"LOCAL_EDGE"`, `"OTHER_EDGE"`, and `"CLOUD"`. **It has no concept or rules for `"LOCAL_DEVICE"`.**

### B. Official EdgeCloudSim Controller (`sample_app4` - `FuzzyEdgeOrchestrator.java`)
- Uses external library `jFuzzyLogic_v3.0.jar` parsing FCL definitions from `FCL_definition.java`.
- FIS 1 contains **81 combinatorial rules** based on `wan_bw`, `task_size`, `delay_sensitivity`, and `avg_edge_util`.
- Defuzzification: Largest of Maximum (LM) on continuous universe $[0, 100]$.
- **Critical Limitation:** Designed for a 2-tier architecture (`EDGE` vs `CLOUD`). Mobile devices have `core_for_mobile_vm=0`. **It does not support local device processing.**

### C. Adaptation Strategy:
To enable a fair benchmark against the 3-class MLP (`0=LOCAL_DEVICE`, `1=EDGE`, `2=CLOUD`), we cannot directly drop in either controller without modification. An adapted 3-tier Fuzzy Inference System must be integrated into `ContinuumEdgeOrchestrator` that fuzzifies observable state and outputs weights across all three tiers.

---

## 7. Machine Learning / MLP Integration Status

- **Current Status:** **Unimplemented (0% complete in simulation code).**
- **Dataset Availability:** `data/generated/task_offloading_dataset.csv` contains 18,187 simulation samples.
- **Feature Set:** 12 raw observable input features are ready for training.
- **Class Imbalance:** `LOCAL_DEVICE` constitutes only 3.16% (574 samples), while `EDGE` constitutes 60.92% (11,079) and `CLOUD` constitutes 35.93% (6,534).
- **Training Strategy Needed:** Offline training in Python using class-weighted Cross-Entropy loss ($\approx 1/f_c$), followed by model parameter export to Java for simulation inference.

---

## 8. Performance Metrics Currently Supported

| Metric Category | Source | Metrics Collected |
|---|---|---|
| **Per-Decision Record** | `ContinuumDatasetLogger.java` | `sample_id`, `task_id`, `mobile_device_id`, `sim_time`, `scenario_name`, `num_devices`, `task_type`, `cpu_demand`, `input_file_size`, `output_file_size`, `delay_sensitivity`, `local_vm_utilization`, `edge_vm_utilization`, `cloud_vm_utilization`, `wlan_upload_delay`, `wlan_download_delay`, `wan_upload_delay`, `wan_download_delay`, `est_latency_*`, `est_cost_*`, `decision_reason`, `target_destination`, `target_label` |
| **End-to-End Simulation** | `SimLogger.java` (EdgeCloudSim native) | Total submitted tasks, completed tasks, uncompleted tasks, failed tasks (due to VM capacity, bandwidth, mobility), average service time, average processing time, average network delay (LAN, WAN), average server utilization (Edge, Cloud, Mobile), orchestrator overhead (ns) |

---

## 9. Confirmed Issues & Vulnerabilities

### Issue 1: Fuzzy Logic and MLP Completely Absent from Primary Orchestrator
- **Location:** [`ContinuumEdgeOrchestrator.java:101-138`](file:///home/aishwarya/EdgeCloudSim/src/edu/boun/edgecloudsim/applications/continuum/ContinuumEdgeOrchestrator.java#L101-L138)
- **Detail:** `ContinuumEdgeOrchestrator` only handles `OBJECTIVE_ORACLE` and `RANDOM`. If a user specifies `orchestrator_policies=FUZZY_LOGIC` or `MLP`, the orchestrator will trigger fallback branches or reject the configuration.
- **Severity:** High (Required for project completion).

### Issue 2: `LOCAL_DEVICE` Class Imbalance in Dataset (3.16%)
- **Location:** [`data/generated/task_offloading_dataset.csv`](file:///home/aishwarya/EdgeCloudSim/data/generated/task_offloading_dataset.csv)
- **Detail:** Local device CPU (3,500 MIPS) is 3x slower than Edge CPU (10,000 MIPS). Because WLAN delay is typically only 10–30 ms, the oracle only chooses `LOCAL_DEVICE` for tiny tasks (<1,500 MI).
- **Severity:** Medium (Requires class weighting in MLP loss function to prevent 0% recall on class 0).

### Issue 3: In-Memory `sampleCounter` Resets Across Scenario Runs
- **Location:** [`ContinuumDatasetLogger.java:12`](file:///home/aishwarya/EdgeCloudSim/src/edu/boun/edgecloudsim/applications/continuum/ContinuumDatasetLogger.java#L12)
- **Detail:** `sampleCounter` starts at 0 on each JVM launch, but appends to existing CSV. `sample_id` restarts from 1 in each scenario. While `(scenario_name, sample_id)` is unique, `sample_id` alone is not a global primary key.
- **Severity:** Low-to-Medium (Auditing anomaly; does not corrupt training features).

### Issue 4: Severe Feature Leakage Risk if Entire CSV is Ingested
- **Location:** [`ContinuumDatasetLogger.java:70-76`](file:///home/aishwarya/EdgeCloudSim/src/edu/boun/edgecloudsim/applications/continuum/ContinuumDatasetLogger.java#L70-L76)
- **Detail:** `est_cost_local`, `est_cost_edge`, `est_cost_cloud` directly reveal $\arg\min$. Training on these columns would cause 100% artificial accuracy without learning genuine state mappings.
- **Severity:** High (Prevented by strict input feature whitelisting).

---

## 10. Recommended Staged Architecture

To achieve a scientifically rigorous comparative study without rewriting existing framework components:

```
                                [EdgeCloudSim Simulation Core]
                                              |
                                              v
                              [ContinuumEdgeOrchestrator]
                                              |
                   +--------------------------+--------------------------+
                   |                          |                          |
                   v                          v                          v
          [OBJECTIVE_ORACLE]            [FUZZY_LOGIC]              [MLP_INFERENCE]
          (Cost Optimization)       (3-Tier FCL/Mamdani)        (Trained Neural Net)
                   |                          |                          |
         Generates Training CSV               +------------+-------------+
         (12 Raw Features Only)                            |
                   |                                       v
                   v                            Executes identical scenario
         [Offline Python MLP]                   Compare Service Time, Drops,
         - Class-Weighted Loss                  Energy, and Network Overhead
         - Export weights to Java
```

### Staged Implementation Plan:
- **Phase 4A: Offline MLP Training & Validation (Python)**
  - Load `data/generated/task_offloading_dataset.csv`.
  - Whitelist the 12 raw features; drop all cost/latency/metadata columns.
  - Apply class-weighted Cross-Entropy loss ($w_c \propto 1/N_c$).
  - Train a 3-layer MLP (`12 -> 64 -> 32 -> 3`).
  - Validate accuracy, precision, recall, and F1-score across all 3 classes.
  - Export model weights into a portable format (JSON / Java array).
- **Phase 4B: 3-Tier Fuzzy Logic Controller Adaptation (Java)**
  - Adapt the Mamdani rule base to output activations for `LOCAL_DEVICE`, `EDGE`, and `CLOUD`.
  - Wire `policy.equals("FUZZY_LOGIC")` inside `ContinuumEdgeOrchestrator`.
- **Phase 4C: MLP Java Inference Integration**
  - Implement a zero-dependency feedforward inference method inside `ContinuumEdgeOrchestrator` under `policy.equals("MLP")`.
- **Phase 4D: Multi-Policy Comparative Benchmarking**
  - Execute identical scenarios (`CONTINUUM_LOW`, `CONTINUUM_MEDIUM`, `CONTINUUM_HIGH`, `CONTINUUM_CONGESTED`) across `OBJECTIVE_ORACLE`, `FUZZY_LOGIC`, `MLP`, and `RANDOM`.
  - Collate comparative metrics into an academic evaluation report.

---

## 11. Verification Plan for Future Changes

When authorized to proceed, the following verification checks will be executed:

1. **Feature Leakage Check:**
   Verify that the Python training script imports strictly the 12 whitelisted features and rejects all `est_*` columns.
2. **Class Recall Check:**
   Verify that the trained MLP achieves $>80\%$ recall on the minority `LOCAL_DEVICE` class.
3. **Fuzzy Policy Execution Check:**
   Run `./scripts/continuum/runner.sh` with `orchestrator_policies=FUZZY_LOGIC` and confirm that all three continuum tiers are actively selected in simulation logs.
4. **MLP Policy Execution Check:**
   Run `./scripts/continuum/runner.sh` with `orchestrator_policies=MLP` and confirm that live simulation tasks are dispatched according to neural network predictions.
5. **Comparative Equivalence Check:**
   Verify that all four policies run against identical random seeds and workload configurations.
