# EdgeCloudSim Framework Setup and Baseline Verification

## 1. Official Repository & Environment Specifications

- **Official Repository:** [https://github.com/CagataySonmez/EdgeCloudSim](https://github.com/CagataySonmez/EdgeCloudSim)
- **Git Commit / Revision:** `0c82e35` (HEAD -> master, origin/master, tag: v5.0)
- **Local Working Copy:** `/home/aishwarya/EdgeCloudSim`
- **Legacy Custom Simulator (Preserved as Reference):** `/home/aishwarya/sdp_pro` (completely untouched)
- **Java Runtime & Compiler:** Eclipse Temurin OpenJDK 21.0.4 LTS (`/home/aishwarya/jdk-21`)

### Java Version Compatibility Rationale
Official EdgeCloudSim master branch depends on `cloudsim-7.0.0-alpha.jar`. The compiled bytecode of this library corresponds to class file version `65.0` (Java 21). When compiled against system Java 17 (class file version `61.0`), compilation aborted with `class file has wrong version 65.0, should be 61.0`. 
To resolve this without altering global root system packages or requiring sudo privileges, a standalone portable OpenJDK 21 distribution was deployed into `/home/aishwarya/jdk-21`, and environment scripts were configured with `JAVA_HOME=/home/aishwarya/jdk-21` and `PATH=/home/aishwarya/jdk-21/bin:$PATH`.

---

## 2. Disk Space Preservation Strategy

As per explicit operational guidelines to safeguard virtual machine disk space:
- Disk capacity was monitored before and during setup (`23 GB available`).
- Only the single target EdgeCloudSim repository was cloned (total footprint: ~33 MB).
- Unused compilation artifacts are cleaned automatically.
- No secondary repositories or unnecessary external tools were installed.

---

## 3. Directory Layout

```
EdgeCloudSim/
├── bin/                             # Compiled Java class files
├── data/
│   └── generated/
│       └── task_offloading_dataset.csv # Generated 18,187-sample simulation dataset
├── doc/
│   ├── continuum/                   # Continuum setup, mapping, and audit docs
│   └── images/                      # Upstream diagrams & screenshots
├── lib/                             # Official bundled dependencies
│   ├── cloudsim-7.0.0-alpha.jar
│   ├── commons-math3-3.6.1.jar
│   ├── colt.jar
│   ├── jFuzzyLogic_v3.0.jar
│   └── weka.jar
├── models/mlp/                      # Trained MLP checkpoint, exported JSON weights & scaler
├── results/                         # Benchmark and MLP evaluation reports
├── scripts/
│   ├── continuum/                   # Continuum runner, benchmark, configs, and Python tools
│   │   ├── config/                  # properties and XML descriptors
│   │   ├── python/                  # Dataset validation, MLP training & export verification
│   │   ├── compile.sh
│   │   ├── runner.sh
│   │   └── run_benchmark.py
│   └── tutorial2/                   # Baseline mobile processing verification
└── src/
    └── edu/boun/edgecloudsim/
        ├── applications/
        │   └── continuum/           # Primary 3-tier continuum application & tests
        │       ├── ContinuumMainApp.java
        │       ├── ContinuumScenarioFactory.java
        │       ├── ContinuumEdgeOrchestrator.java
        │       ├── ContinuumFuzzyController.java
        │       ├── ContinuumMLPInference.java
        │       ├── ContinuumMobileDeviceManager.java
        │       ├── ContinuumNetworkModel.java
        │       └── ContinuumDatasetLogger.java
        ├── core/                    # Official EdgeCloudSim core engine
        └── edge_client/             # Official CloudSim task and device models
```

---

## 4. Compilation & Baseline Verification

### Step 1: Compiling Official Tutorial 2 (Baseline Verification)
```bash
export PATH="/home/aishwarya/jdk-21/bin:$PATH"
cd /home/aishwarya/EdgeCloudSim/scripts/tutorial2
./compile.sh
```
**Result:** Successfully built into `../../bin` with exit code 0.

### Step 2: Running Baseline Simulation
```bash
./runner.sh output test_config edge_devices.xml applications.xml 1
```
**Output Log Evidence (`scripts/tutorial2/output/test_config/progress.log`):**
```
2026-10-13 23:19:50 - ite1 OK
# of tasks (Edge/Cloud/Mobile): 1028(548/0/480)
# of completed tasks: 983(544/0/439)
percentage of failed tasks: 4.377%
average service time: 4.152276 seconds
It took 435 Milli Seconds
```

### Step 3: Compiling Continuum Package
```bash
cd /home/aishwarya/EdgeCloudSim
./scripts/continuum/compile.sh
```
**Result:** Compilation successful with exit code 0.
