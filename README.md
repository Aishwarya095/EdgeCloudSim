# EdgeCloudSim — 3-Tier Edge-Cloud Continuum Extension

[![License](https://img.shields.io/github/license/CagataySonmez/EdgeCloudSim?style=for-the-badge)](LICENSE)
[![Java](https://img.shields.io/badge/Java-21+-orange?style=for-the-badge&logo=java)](https://openjdk.org/)
[![CloudSim](https://img.shields.io/badge/CloudSim-7.0.0--alpha-blue?style=for-the-badge)](https://cloudsim.org/)

An extension of **EdgeCloudSim** (built on **CloudSim 7.0.0-alpha**) implementing **3-tier Edge-Cloud Continuum task offloading** (`LOCAL_DEVICE`, `EDGE`, `CLOUD`) and comparing four orchestration policies: **`OBJECTIVE_ORACLE`**, **`FUZZY_LOGIC`**, pure-Java **`MLP`**, and **`RANDOM`**.

---

## Repository Structure

```text
EdgeCloudSim/
├── src/edu/boun/edgecloudsim/
│   ├── applications/continuum/      # Continuum orchestrator, Fuzzy FIS, pure-Java MLP & tests
│   └── ...                          # Core EdgeCloudSim modules, tutorials & sample_app1-5
├── scripts/continuum/
│   ├── compile.sh                   # Compiles Continuum app & Java unit tests
│   ├── runner.sh                    # Runs a single Continuum scenario
│   ├── run_benchmark.py             # Controlled 4-scenario × 4-policy × 3-iteration benchmark
│   ├── config/                      # Scenario .properties and XML topology configs
│   └── python/                      # Dataset validation, MLP training & Java parity verification
├── data/generated/                  # task_offloading_dataset.csv (18,187 samples, 12 features)
├── models/mlp/                      # Exported MLP weights, scaler params & reference samples
├── results/
│   ├── benchmark/                   # Controlled benchmark CSV, JSON & Markdown report
│   └── mlp/                         # MLP evaluation metrics & confusion matrix
└── doc/
    ├── continuum/                   # Setup, architecture mapping & forensic audit docs
    └── EdgeCloudSim_ModellingGuide.pdf
```

---

## Offloading Policies

| Policy | Description |
| :--- | :--- |
| **`OBJECTIVE_ORACLE`** | Cost-minimizing expert baseline ($\alpha \cdot \text{Latency} + (1-\alpha)\cdot 0.25 \cdot \text{Energy}$). |
| **`FUZZY_LOGIC`** | 3-tier Mamdani Fuzzy Inference System using `cpuDemand`, `delaySensitivity`, `localVmUtil`, `edgeVmUtil`, and `wanDelay`. |
| **`MLP`** | Pure-Java 3-layer feedforward neural network trained on 12 decision-time state features (`0` external runtime dependencies). |
| **`RANDOM`** | Uniform random dispatch across feasible tiers (baseline). |

---

## Quick Start

**Prerequisites:** Java 21+, Python 3 (with PyTorch/NumPy if retraining the MLP).

### 1. Compile & Run Unit / Parity Tests
```bash
./scripts/continuum/compile.sh

java -cp "bin:lib/cloudsim-7.0.0-alpha.jar:lib/commons-math3-3.6.1.jar:lib/colt.jar" \
  edu.boun.edgecloudsim.applications.continuum.TestContinuumFuzzyController

java -cp "bin:lib/cloudsim-7.0.0-alpha.jar:lib/commons-math3-3.6.1.jar:lib/colt.jar" \
  edu.boun.edgecloudsim.applications.continuum.TestContinuumMLPInference
```
*(On Windows Git Bash / PowerShell, replace `:` with `;` in `-cp`.)*

### 2. Run Simulation & Benchmark
```bash
# Single scenario (defaults to continuum_default)
./scripts/continuum/runner.sh continuum_default

# Full controlled benchmark (4 scenarios × 4 policies × 3 iterations = 48 runs)
python scripts/continuum/run_benchmark.py
```

### 3. Dataset & MLP Pipeline
```bash
python scripts/continuum/python/validate_dataset.py
python scripts/continuum/python/train_mlp.py
python scripts/continuum/python/verify_mlp_export.py
```

---

## Key Results Summary

### Controlled Simulation Benchmark (Mean Service Time across 4 Scenarios)
Full details in [results/benchmark/benchmark_report.md](results/benchmark/benchmark_report.md).

| Policy | `LOW` (40 dev) | `MEDIUM` (100 dev) | `HIGH` (180 dev) | `CONGESTED` (120 dev) | Overall Mean | Mean Overhead |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: |
| **`MLP`** | 0.764 s | 0.811 s | 0.866 s | 0.918 s | **0.840 s** | 11.4 µs |
| **`OBJECTIVE_ORACLE`** | 0.739 s | 0.829 s | 0.887 s | 1.022 s | **0.869 s** | 2.1 µs |
| **`FUZZY_LOGIC`** | 1.044 s | 1.113 s | 1.063 s | 1.143 s | **1.091 s** | 5.1 µs |
| **`RANDOM`** | 1.993 s | 2.116 s | 2.297 s | 2.297 s | **2.176 s** | 2.0 µs |

### Offline MLP Evaluation
Full details in [results/mlp/mlp_evaluation_report.md](results/mlp/mlp_evaluation_report.md): **95.53% test accuracy**, **96.65% balanced accuracy**, **96.04% weighted F1**, **0.07 µs** single-sample inference latency.

---

## Documentation & References

- **Continuum Docs:** [doc/continuum/edgecloudsim_setup.md](doc/continuum/edgecloudsim_setup.md) · [doc/continuum/custom_project_mapping.md](doc/continuum/custom_project_mapping.md) · [doc/continuum/dataset_generation.md](doc/continuum/dataset_generation.md) · [doc/continuum/continuum_audit_report.md](doc/continuum/continuum_audit_report.md)
- **Upstream EdgeCloudSim Guide:** [doc/EdgeCloudSim_ModellingGuide.pdf](doc/EdgeCloudSim_ModellingGuide.pdf) · [CONTRIBUTING.md](CONTRIBUTING.md) · [LICENSE](LICENSE)
- **Citation:** C. Sonmez, A. Ozgovde, and C. Ersoy, *"EdgeCloudSim: An environment for performance evaluation of Edge Computing systems,"* *Trans. Emerging Tel. Tech.*, 2018 ([Paper](https://onlinelibrary.wiley.com/doi/abs/10.1002/ett.3493)).
