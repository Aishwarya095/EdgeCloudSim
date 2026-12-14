# Simulation-Based Dataset Generation for 3-Class Task Offloading

## 1. Analysis of Existing Official `AI_TRAINER` Workflow

Before designing our dataset generator, we inspected EdgeCloudSim's official machine-learning sample (`sample_app5` and `scripts/sample_app5/ai_trainer`).

### Findings on Official `AI_TRAINER`:
1. **Scope and Topology:** `sample_app5` is designed exclusively for vehicular fog computing where vehicles lack local task execution. Its offloading choices are restricted to:
   - `EDGE_DATACENTER` (Roadside Unit Edge Server)
   - `CLOUD_DATACENTER_VIA_RSU` (Cloud via WLAN RSU)
   - `CLOUD_DATACENTER_VIA_GSM` (Cloud via cellular link)
   There is **no provision for local device processing** (`LOCAL_DEVICE`).
2. **Label Generation Mechanism:** In `VehicularEdgeOrchestrator.java` (lines 207–235), `AI_TRAINER` selects execution targets using hardcoded static probability distributions (e.g., `{0.60, 0.23, 0.17}`). It then simply logs whether that stochastic choice completed or failed.
3. **Limitation for Our Project:** The official `AI_TRAINER` does not evaluate an objective function across candidates to determine an optimal target destination. Training a 3-class classifier on purely random exploration labels would train the model to mimic arbitrary random coin flips rather than learn an intelligent offloading policy.

### Architectural Decision: Approach B (Extend Official Framework)
We extended EdgeCloudSim by introducing an objective-based oracle within `ContinuumEdgeOrchestrator`. At task arrival, the orchestrator evaluates all three continuum tiers (`LOCAL_DEVICE`, `EDGE`, `CLOUD`) using native resource and network state queries, chooses the cost-optimal feasible tier, executes the task in that tier, and logs the full decision-time state.

---

## 2. Problem Formulation: 3-Class Offloading

The task offloading policy is modeled as a 3-class classification problem:
- **Class 0 (`LOCAL_DEVICE`):** The task is executed entirely on the local mobile device VM. Network upload/download delay is 0.
- **Class 1 (`EDGE`):** The task is offloaded over WLAN to the serving Edge server host.
- **Class 2 (`CLOUD`):** The task is offloaded over WAN to the remote Cloud datacenter.

---

## 3. Decision-Time Input Features (Strictly Zero Leakage)

All features are queried strictly at the moment of task arrival before any execution begins:

| Feature Name | Type | Unit | Description | Source |
|---|---|---|---|---|
| `cpu_demand` | float | MI (Million Inst.) | Computational workload length of the task | `task.getCloudletLength()` |
| `input_file_size` | float | KB | Input payload size to upload | `task.getCloudletFileSize()` |
| `output_file_size` | float | KB | Result payload size to download | `task.getCloudletOutputSize()` |
| `delay_sensitivity` | float | $[0.0, 1.0]$ | Task latency criticality ($0$=tolerant, $1$=critical) | Task Lookup Table |
| `local_vm_utilization` | float | $\%$ | Instantaneous CPU utilization of local Mobile VM | `MobileServerManager.getAvgHostUtilization()` |
| `edge_vm_utilization` | float | $\%$ | Instantaneous CPU utilization of serving Edge host | `EdgeServerManager.getAvgHostUtilization()` |
| `cloud_vm_utilization` | float | $\%$ | Instantaneous CPU utilization of Cloud host | `CloudServerManager.getAvgUtilization()` |
| `wlan_upload_delay` | float | seconds | Estimated WLAN upload latency to serving Edge | `NetworkModel.getWlanUploadDelay()` |
| `wlan_download_delay`| float | seconds | Estimated WLAN download latency from Edge | `NetworkModel.getWlanDownloadDelay()` |
| `wan_upload_delay` | float | seconds | Estimated WAN upload latency to Cloud | `NetworkModel.getWanUploadDelay()` |
| `wan_download_delay` | float | seconds | Estimated WAN download latency from Cloud | `NetworkModel.getWanDownloadDelay()` |

### Non-Feature Metadata (Audit Columns Kept Separate)
To preserve experimental reproducibility and enable verification without feature leakage, audit columns (`sample_id`, `task_id`, `mobile_device_id`, `sim_time`, `scenario_name`, `num_devices`, `est_latency_*`, `est_cost_*`, `decision_reason`) are recorded in the CSV but must be omitted from model training feature vectors.

---

## 4. Objective-Based Oracle Strategy

For each task arrival, the oracle calculates candidate latencies and energy costs across all tiers:

### Latency Modeling ($T_d$):
- **Local Device ($d=0$):**
  $$T_0 = \frac{\text{cpu\_demand}}{\text{MIPS}_{local} \times \max\left(0.1, 1 - \frac{\text{util}_{local}}{100}\right)}$$
- **Edge Server ($d=1$):**
  $$T_1 = \text{delay}_{wlan,up} + \frac{\text{cpu\_demand}}{\text{MIPS}_{edge} \times \max\left(0.1, 1 - \frac{\text{util}_{edge}}{100}\right)} + \text{delay}_{wlan,down}$$
- **Cloud Datacenter ($d=2$):**
  $$T_2 = \text{delay}_{wan,up} + \frac{\text{cpu\_demand}}{\text{MIPS}_{cloud} \times \max\left(0.1, 1 - \frac{\text{util}_{cloud}}{100}\right)} + \text{delay}_{wan,down}$$

### Multi-Objective Cost Formulation:
Given delay sensitivity $\alpha \in [0, 1]$ and energy weighting parameter $\beta = (1 - \alpha) \times 0.25$:
$$\text{Cost}(d) = \alpha \cdot T_d + \beta \cdot E_d$$
where $E_0 = 1.2 \cdot T_0$, $E_1 = 0.8 \cdot \text{delay}_{wlan,up} + 0.4 \cdot \text{delay}_{wlan,down}$, and $E_2 = 1.5 \cdot \text{delay}_{wan,up} + 0.7 \cdot \text{delay}_{wan,down}$.

### Destination Selection:
$$\text{Target} = \arg\min_{d \in \text{Feasible}} \text{Cost}(d)$$
Subject to:
- Local Feasibility: $\text{util}_{local} < 85\%$ and $\text{cpu\_demand} \le 25,000\text{ MI}$ (preventing local device CPU saturation).
- Edge Feasibility: $\text{util}_{edge} < 95\%$ and active WLAN link available.
- Cloud Feasibility: active WAN connection available.

---

## 5. Multi-Workload Simulation Scenarios

The dataset was generated by running 4 distinct EdgeCloudSim simulation runs:

1. **`CONTINUUM_LOW` (40 mobile devices):** Light workload, zero network congestion, minimal queuing.
2. **`CONTINUUM_MEDIUM` (100 mobile devices):** Baseline production load, moderate edge utilization.
3. **`CONTINUUM_HIGH` (180 mobile devices):** Intense workload, edge host contention, heavy task generation.
4. **`CONTINUUM_CONGESTED` (120 mobile devices):** High WAN propagation latency ($0.25$s), forcing tasks toward local and edge execution.

---

## 6. Dataset Summary & Empirical Verification

- **Output File:** `data/generated/task_offloading_dataset.csv`
- **Total Samples:** 18,187
- **Null / NaN / Infinite Values:** 0 (100% clean)

### Class Label Distribution:
- **`EDGE` (Class 1):** 11,079 samples (60.92%)
- **`CLOUD` (Class 2):** 6,534 samples (35.93%)
- **`LOCAL_DEVICE` (Class 0):** 574 samples (3.16%)

### Scenario Representation:
- `CONTINUUM_LOW`: 1,694 samples (9.31%)
- `CONTINUUM_MEDIUM`: 4,307 samples (23.68%)
- `CONTINUUM_HIGH`: 7,297 samples (40.12%)
- `CONTINUUM_CONGESTED`: 4,889 samples (26.88%)

### Physical Offloading Hierarchy:
- Average CPU demand for `LOCAL_DEVICE`: **258.49 MI** (lightweight sensor/monitoring jobs)
- Average CPU demand for `EDGE`: **7,895.83 MI** (interactive AR and streaming jobs)
- Average CPU demand for `CLOUD`: **23,186.12 MI** (heavy analytics jobs)
