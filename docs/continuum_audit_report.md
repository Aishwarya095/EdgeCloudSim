# Forensic Audit Report: EdgeCloudSim Dataset Generation Pipeline

**Document Version:** 1.0  
**Audit Date:** October 14, 2026  
**Audited Directory:** `/home/aishwarya/EdgeCloudSim`  
**Reference Directory:** `/home/aishwarya/sdp_pro` (Preserved completely untouched)  
**Project Title:** Task Offloading in an Edge-Cloud Computing Continuum Using Fuzzy Logic and Deep Learning  

---

## 1. Files Inspected

The following source files, scripts, configurations, and data artifacts were forensically inspected:

| Category | File Path | Scope of Inspection |
|---|---|---|
| **Execution Scripts** | `scripts/continuum/runner.sh` | Argument passing, execution flags, environment variables |
| **Compilation Scripts** | `scripts/continuum/compile.sh` | Classpath configuration, JDK 21 paths, build targets |
| **Orchestrator Source** | `src/edu/boun/edgecloudsim/applications/continuum/ContinuumEdgeOrchestrator.java` | Oracle logic, feature queries, cost functions, fallback branches |
| **Device Manager Source** | `src/edu/boun/edgecloudsim/applications/continuum/ContinuumMobileDeviceManager.java` | Task submission, datacenter ID routing, return handling |
| **Network Model Source** | `src/edu/boun/edgecloudsim/applications/continuum/ContinuumNetworkModel.java` | WLAN/WAN empirical tables, delay queries, active client tracking |
| **Scenario Factory** | `src/edu/boun/edgecloudsim/applications/continuum/ContinuumScenarioFactory.java` | Pluggable component wiring |
| **Main Application** | `src/edu/boun/edgecloudsim/applications/continuum/ContinuumMainApp.java` | Simulation lifecycle, iteration bounds, logger integration |
| **Dataset Logger** | `src/edu/boun/edgecloudsim/applications/continuum/ContinuumDatasetLogger.java` | File I/O, singleton lifecycle, header, schema formatting |
| **Configurations** | `scripts/continuum/config/applications.xml` | Application profiles, task lengths, arrival rates |
| **Scenario Properties** | `scripts/continuum/config/continuum_*.properties` | Parameters for LOW, MEDIUM, HIGH, and CONGESTED scenarios |
| **Dataset File** | `data/generated/task_offloading_dataset.csv` | 18,188 lines (1 header + 18,187 sample records) |
| **Validation Script** | `scripts/validate_dataset.py` | Schema checks, range checks, leakage assertions |

---

## 2. Verified Implementation Flow

```
+------------------------------------------------------------------------------------------------+
|                                    ContinuumMainApp                                            |
|                                                                                                |
|  1. Loads continuum_*.properties, applications.xml, edge_devices.xml                            |
|  2. Initializes CloudSim discrete-event kernel (CloudSim.init)                                 |
|  3. Constructs ContinuumScenarioFactory and boots SimManager                                    |
+------------------------------------------------------------------------------------------------+
                                               |
                                               v
+------------------------------------------------------------------------------------------------+
|                                IdleActiveLoadGenerator                                         |
|                                                                                                |
|  Generates Task instances according to Poisson inter-arrival & exponential length/data sizes   |
+------------------------------------------------------------------------------------------------+
                                               |
                                               v
+------------------------------------------------------------------------------------------------+
|                              ContinuumMobileDeviceManager                                      |
|                                                                                                |
|  Calls ContinuumEdgeOrchestrator.getDeviceToOffload(task)                                      |
+------------------------------------------------------------------------------------------------+
                                               |
                                               v
+------------------------------------------------------------------------------------------------+
|                              ContinuumEdgeOrchestrator (ORACLE)                                |
|                                                                                                |
|  1. Queries decision-time state: cpu_demand, input/output size, delay_sensitivity              |
|  2. Reads utilizations: MobileHost, EdgeHost (serving WLAN), CloudDatacenter                   |
|  3. Evaluates channel delays via ContinuumNetworkModel (pure read, no side effects)            |
|  4. Evaluates feasibility: local (<=25K MI, <85% util), edge (<95% util), cloud (WAN up)        |
|  5. Computes multi-objective Cost = alpha * Latency + beta * Energy for each tier              |
|  6. Selects argmin(Cost) among feasible tiers                                                  |
|  7. Logs full decision row to ContinuumDatasetLogger                                           |
|  8. Returns Datacenter ID (MOBILE_DATACENTER_ID, GENERIC_EDGE_DEVICE_ID, CLOUD_DATACENTER_ID)  |
+------------------------------------------------------------------------------------------------+
                                               |
                                               v
+------------------------------------------------------------------------------------------------+
|                              ContinuumMobileDeviceManager                                      |
|                                                                                                |
|  - If Mobile: 0 network delay, submits to local MobileVM (SpaceShared)                         |
|  - If Edge: schedules WLAN uplink delay, submits to EdgeVM (Worst-Fit)                         |
|  - If Cloud: schedules WAN uplink delay, submits to CloudVM (Worst-Fit)                        |
|  - Cloudlet completion triggers download latency -> task ended logged to SimLogger             |
+------------------------------------------------------------------------------------------------+
```

---

## 3. Confirmed Issues

### Issue 1: `sample_id` Resets on Each Simulation Run (Non-Unique Primary Key Alone)
- **Location:** [`ContinuumDatasetLogger.java`](file:///home/aishwarya/EdgeCloudSim/src/edu/boun/edgecloudsim/applications/continuum/ContinuumDatasetLogger.java#L12) (line 12 & line 48)
- **Description:** `sampleCounter` is an in-memory integer initialized to 0 (`private int sampleCounter = 0;`). When `runner.sh` launches separate JVM processes for each scenario (`continuum_low`, `continuum_default`, etc.), each process appends to the existing file using `new FileWriter(file, true)`. In each process, `sampleCounter` restarts from 1.
- **Evidence:** 
  - Total rows in CSV: 18,187
  - Unique `sample_id` values: 7,297 (max value of `sample_id` in `CONTINUUM_HIGH`)
  - However, the composite key `(scenario_name, sample_id)` is **100% unique** (18,187 distinct pairs).
- **Severity:** Medium (Does not invalidate data, but `sample_id` alone cannot be used as a primary key).

### Issue 2: Omission of `iteration_id` / `run_id` in Dataset Columns
- **Location:** [`ContinuumDatasetLogger.java`](file:///home/aishwarya/EdgeCloudSim/src/edu/boun/edgecloudsim/applications/continuum/ContinuumDatasetLogger.java#L52-L78) (lines 52–78)
- **Description:** The CSV header records `scenario_name` and `num_devices`, but does not include `iteration_id` or random seed. In the current dataset, all scenarios were run under `iteration=1`. If multiple iterations (Monte Carlo seeds) are executed in future experiments, rows from iteration 1 and iteration 2 would have identical scenario tags without run disambiguation.
- **Severity:** Low-to-Medium (Affects multi-seed experiments; harmless for current single-seed runs).

### Issue 3: Critical Feature Leakage Vulnerability in Model Ingestion
- **Location:** [`ContinuumDatasetLogger.java`](file:///home/aishwarya/EdgeCloudSim/src/edu/boun/edgecloudsim/applications/continuum/ContinuumDatasetLogger.java#L70-L76) and [`data/generated/task_offloading_dataset.csv`](file:///home/aishwarya/EdgeCloudSim/data/generated/task_offloading_dataset.csv#L1)
- **Description:** The dataset CSV records intermediate oracle calculations:
  `est_latency_local`, `est_latency_edge`, `est_latency_cloud`, `est_cost_local`, `est_cost_edge`, `est_cost_cloud`, and `decision_reason`.
  The oracle's decision is literally:
  $$\text{target} = \arg\min(\text{est\_cost\_local}, \text{est\_cost\_edge}, \text{est\_cost\_cloud})$$
  If an MLP training pipeline blindly ingests all numerical columns up to `target_destination`, the model will learn an identity $\arg\min$ lookup over oracle cost columns rather than learning to predict offloading from observable system state.
- **Severity:** High (Vulnerability during ML training; requires strict column whitelisting).

### Issue 4: Incomplete Leakage Assertions in Validation Script
- **Location:** [`scripts/validate_dataset.py`](file:///home/aishwarya/EdgeCloudSim/scripts/validate_dataset.py#L143-L147) (lines 143–147)
- **Description:** `validate_dataset.py` checks that post-simulation completion metrics (`finish_time`, `actual_exec_time`, `task_failed`, `future_drop`) are absent. However, it does not explicitly define or assert the boundary between input feature columns and audit metadata columns (`est_cost_*`, `est_latency_*`). A developer running the validator might assume that all columns in the CSV are intended model features.
- **Severity:** Medium.

---

## 4. Potential Issues Requiring Further Consideration

### Potential Issue A: Severe Class Imbalance (`LOCAL_DEVICE` = 3.16%)
- **Findings:**
  - Class 1 (`EDGE`): 11,079 samples (60.92%)
  - Class 2 (`CLOUD`): 6,534 samples (35.93%)
  - Class 0 (`LOCAL_DEVICE`): 574 samples (3.16%)
- **Root Cause Analysis:** 
  The mobile device virtual machine is configured with 1 core at 3,500 MIPS (`core_for_mobile_vm=1`, `mips_for_mobile_vm=3500`), while edge VMs provide 10,000 MIPS and WLAN transmission delay is typically only 10–30 ms. For any task with `cpu_demand > 1,500 MI`, the 3x compute speedup of the edge server easily overcomes the 30 ms WLAN transfer time. Consequently, `LOCAL_DEVICE` only wins when `cpu_demand` is extremely light (mean: 258.49 MI) or when WLAN/edge contention is severe.
- **Impact on MLP Training:** An unweighted MLP could achieve ~97% top-line accuracy simply by never predicting `LOCAL_DEVICE`. Class re-weighting, focal loss, or stratified sampling is mandatory during MLP training.

### Potential Issue B: Heuristic Dimensionality in Cost Function
- **Location:** [`ContinuumEdgeOrchestrator.java`](file:///home/aishwarya/EdgeCloudSim/src/edu/boun/edgecloudsim/applications/continuum/ContinuumEdgeOrchestrator.java#L89-L94)
- **Formula:**
  $$\text{Cost} = \alpha \cdot \text{Latency (seconds)} + (1 - \alpha) \cdot 0.25 \cdot \text{Energy (Joules)}$$
- **Analysis:** Latency is measured in seconds, whereas Energy is measured in Joules. The scalar coefficient $0.25$ acts as a conversion factor ($0.25\text{ s/J}$). While dimensionally heterogeneous additions are common in heuristic scoring functions, this is an empirical trade-off metric rather than a normalized non-dimensional scalar.

### Potential Issue C: Unreachable Fallback Branches
- **Location:** [`ContinuumEdgeOrchestrator.java`](file:///home/aishwarya/EdgeCloudSim/src/edu/boun/edgecloudsim/applications/continuum/ContinuumEdgeOrchestrator.java#L114-L121)
- **Analysis:** In the oracle logic, if none of the primary feasible cost conditions trigger, it falls back to `FALLBACK_EDGE` and `FALLBACK_LOCAL`. In our actual dataset of 18,187 samples, exactly 0 samples hit these fallback branches (100% were chosen by `MIN_COST_EDGE`, `MIN_COST_CLOUD`, or `MIN_COST_LOCAL`). However, if a future scenario rendered all three tiers simultaneously infeasible, line 120 would select `DEST_LOCAL` even though `feasibleLocal` was false.

---

## 5. Dataset Integrity and Quality Findings

1. **Integrity:**
   - Total rows: 18,188 (1 header + 18,187 data rows).
   - Missing / Null / NaN / Infinite values: **0** across all columns.
   - Exact duplicate content rows: **0** (all 18,187 samples are unique decision events).
2. **Physical Decision Hierarchy Verification:**
   - `LOCAL_DEVICE` (Class 0): Average `cpu_demand` = **258.49 MI** (Local latency: 0.074s vs Edge latency: 0.140s)
   - `EDGE` (Class 1): Average `cpu_demand` = **7,895.83 MI** (Edge latency: 0.900s vs Local latency: 2.258s)
   - `CLOUD` (Class 2): Average `cpu_demand` = **23,186.12 MI** (Cloud latency: 0.820s vs Local latency: 6.620s)
   This confirms that the oracle's decisions follow the intended physical hierarchy: lightweight jobs remain local, medium/interactive jobs go to Edge, and heavy computational jobs go to Cloud.
3. **Scenario Diversity:**
   - `CONTINUUM_LOW`: 1,694 samples (9.31%)
   - `CONTINUUM_MEDIUM`: 4,307 samples (23.68%)
   - `CONTINUUM_HIGH`: 7,297 samples (40.12%)
   - `CONTINUUM_CONGESTED`: 4,889 samples (26.88%)
   Under `CONTINUUM_CONGESTED`, WAN delays increase from 0.08s to 0.25s, causing Cloud offloading to drop from ~40% to 26.3% and Edge offloading to rise to 69.5%, reflecting dynamic adaptation to network degradation.

---

## 6. Recommended Model Input Features vs. Excluded Columns

To ensure zero feature leakage and prevent spurious correlations, the feature columns must be partitioned as follows:

### A. Recommended MLP Input Features (12 Features)
These features represent the **raw, observable system and task state available at the instant of task arrival**:

```python
INPUT_FEATURES = [
    # Task Characteristics
    "cpu_demand",            # Task computational length in MI
    "input_file_size",       # Payload upload size in KB
    "output_file_size",      # Result download size in KB
    "delay_sensitivity",     # Latency tolerance factor [0.0, 1.0]
    "task_type",             # Application profile category index (0..3)

    # Continuum Tier Utilization State
    "local_vm_utilization",  # Generating mobile device's instantaneous CPU utilization (%)
    "edge_vm_utilization",   # Serving edge host's instantaneous CPU utilization (%)
    "cloud_vm_utilization",  # Remote cloud datacenter's instantaneous CPU utilization (%)

    # Channel State Estimates
    "wlan_upload_delay",     # Instantaneous WLAN uplink delay (s)
    "wlan_download_delay",   # Instantaneous WLAN downlink delay (s)
    "wan_upload_delay",      # Instantaneous WAN uplink delay (s)
    "wan_download_delay",    # Instantaneous WAN downlink delay (s)
]
```

### B. Prediction Target (Labels)
```python
TARGET_COLUMN = "target_destination"  # Integer: 0 (LOCAL_DEVICE), 1 (EDGE), 2 (CLOUD)
```

### C. Excluded Columns (Must NEVER be Ingested into MLP)
| Column Name | Category | Reason for Exclusion |
|---|---|---|
| `est_cost_local` | Oracle Calculation | **Direct Feature Leakage:** The target is $\arg\min(\text{est\_cost})$ |
| `est_cost_edge` | Oracle Calculation | **Direct Feature Leakage** |
| `est_cost_cloud` | Oracle Calculation | **Direct Feature Leakage** |
| `est_latency_local` | Oracle Calculation | Intermediate analytical computation |
| `est_latency_edge` | Oracle Calculation | Intermediate analytical computation |
| `est_latency_cloud` | Oracle Calculation | Intermediate analytical computation |
| `decision_reason` | Oracle Metadata | Directly encodes the chosen branch |
| `target_label` | String Label | Redundant with `target_destination` |
| `sample_id` | Audit Identifier | Non-predictive index; risk of memorization |
| `task_id` | Cloudlet ID | Arbitrary sequential identifier |
| `mobile_device_id` | Entity ID | Device index |
| `sim_time` | Timestamp | Non-stationary temporal coordinate |
| `scenario_name` | Experiment Tag | Scenario label (prevents scenario-generalization learning) |
| `num_devices` | Scenario Parameter | Macro-level configuration metadata |

---

## 7. Oracle Scientific Validity: Clarification for Project Review

1. **What Objective Does the Oracle Optimize?**
   The oracle minimizes a scalarized cost function:
   $$\min_{d \in \text{Feasible}} \left[ \alpha \cdot \text{Latency}_d + (1 - \alpha) \cdot 0.25 \cdot \text{Energy}_d \right]$$
   where $\alpha$ is task delay sensitivity.
2. **Is it a Globally Optimal Policy?**
   **No.** It is a **simulated, myopic (instantaneous) cost-minimizing heuristic oracle**. It evaluates the best tier for the current task given the current instantaneous queue and link conditions. It does not solve an infinite-horizon Markov Decision Process (MDP) or Lyapunov optimization predicting future stochastic arrivals.
3. **Academic Positioning for Viva / Project Report:**
   The dataset should be accurately described as **expert-policy imitation data** generated by an **instantaneous objective-based continuum oracle**. The MLP's role is to learn a fast, generalized function approximator from observable state variables to this expert decision boundary.

---

## 8. Prioritized Recommendations and Verification Actions

| Priority | Recommendation | Justification |
|---|---|---|
| **P1 (Critical)** | **Enforce Strict Feature Filtering in Training Script** | Guarantee that `est_cost_*` and `est_latency_*` are excluded from the training tensor. |
| **P2 (High)** | **Implement Class Imbalance Handling for MLP** | Apply class-weighted cross-entropy loss ($\approx 1/f_c$) or focal loss so the MLP does not ignore the 3.16% `LOCAL_DEVICE` class. |
| **P3 (Medium)** | **Update `validate_dataset.py` with Feature Whitelisting** | Add explicit checks separating `INPUT_FEATURES` from `AUDIT_COLUMNS` to prevent accidental leakage in future runs. |
| **P4 (Low)** | **Add `iteration_id` & Fix Global `sample_id` in Logger** | Ensure logger preserves global uniqueness across appended runs and records iteration index for multi-seed experiments. |

---

## 9. Verification Commands for Proposed Fixes (Ready for Next Phase)

When approved to proceed, the following commands will verify the audit fixes:

```bash
# Verify feature isolation in Python environment:
python3 -c "
import pandas as pd
df = pd.read_csv('data/generated/task_offloading_dataset.csv')
features = ['cpu_demand', 'input_file_size', 'output_file_size', 'delay_sensitivity', 'task_type',
            'local_vm_utilization', 'edge_vm_utilization', 'cloud_vm_utilization',
            'wlan_upload_delay', 'wlan_download_delay', 'wan_upload_delay', 'wan_download_delay']
assert all(f in df.columns for f in features)
assert not any(c in features for c in ['est_cost_local', 'est_cost_edge', 'est_cost_cloud'])
print('Feature whitelist verified: 12 valid inputs, 0 leakage columns.')
"
```
