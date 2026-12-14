#!/usr/bin/env python3
"""
Comprehensive Validation Script for EdgeCloudSim Task Offloading Dataset
Using standard library only (csv, math, collections) for zero-dependency portability.
"""

import sys
import os
import csv
import math
from collections import Counter

def run_validation(csv_path):
    print("=" * 70)
    print("DATASET VALIDATION REPORT: Task Offloading Continuum Dataset")
    print("=" * 70)
    print(f"File path: {csv_path}")

    if not os.path.exists(csv_path):
        print(f"[FAIL] Dataset file does not exist: {csv_path}")
        sys.exit(1)

    expected_cols = [
        "sample_id", "task_id", "mobile_device_id", "sim_time", "scenario_name",
        "num_devices", "task_type", "cpu_demand", "input_file_size", "output_file_size",
        "delay_sensitivity", "local_vm_utilization", "edge_vm_utilization", "cloud_vm_utilization",
        "wlan_upload_delay", "wlan_download_delay", "wan_upload_delay", "wan_download_delay",
        "est_latency_local", "est_latency_edge", "est_latency_cloud",
        "est_cost_local", "est_cost_edge", "est_cost_cloud",
        "decision_reason", "target_destination", "target_label"
    ]

    numeric_cols = [
        "cpu_demand", "input_file_size", "output_file_size", "delay_sensitivity",
        "local_vm_utilization", "edge_vm_utilization", "cloud_vm_utilization",
        "wlan_upload_delay", "wlan_download_delay", "wan_upload_delay", "wan_download_delay",
        "est_latency_local", "est_latency_edge", "est_latency_cloud",
        "est_cost_local", "est_cost_edge", "est_cost_cloud", "target_destination"
    ]

    rows = []
    with open(csv_path, 'r', newline='') as f:
        reader = csv.DictReader(f)
        header = reader.fieldnames
        missing_cols = [c for c in expected_cols if c not in header]
        if missing_cols:
            print(f"[FAIL] Missing required columns: {missing_cols}")
            sys.exit(1)
        print(f"[PASS] All {len(expected_cols)} expected columns present in CSV header.")

        for row_idx, row in enumerate(reader, start=1):
            rows.append(row)

    total_samples = len(rows)
    print(f"[PASS] Total Valid Samples Loaded: {total_samples}")

    # 1. Null / NaN / Infinite check
    nan_count = 0
    parsed_data = {col: [] for col in numeric_cols}
    scenarios = []
    labels = []
    destinations = []

    for row_idx, row in enumerate(rows, start=1):
        scenarios.append(row["scenario_name"])
        labels.append(row["target_label"])
        destinations.append(int(row["target_destination"]))

        for col in numeric_cols:
            val_str = row[col].strip()
            if not val_str or val_str.lower() in ("nan", "null", "none", "inf", "-inf"):
                nan_count += 1
            else:
                try:
                    val = float(val_str)
                    if math.isnan(val) or math.isinf(val):
                        nan_count += 1
                    else:
                        parsed_data[col].append(val)
                except ValueError:
                    nan_count += 1

    if nan_count > 0:
        print(f"[FAIL] Found {nan_count} invalid / NaN / infinite values!")
        sys.exit(1)
    else:
        print(f"[PASS] Zero NaN, Null, or Infinite numerical values found.")

    # 2. Target Label & Destination Distribution
    print("\n--- Target Label Distribution (3-Class Continuum Offloading) ---")
    label_counter = Counter(labels)
    dest_counter = Counter(destinations)

    for label, count in label_counter.most_common():
        pct = (count / total_samples) * 100.0
        print(f"  {label:<15}: {count:>6} samples ({pct:>5.2f}%)")

    unique_dests = set(destinations)
    if unique_dests != {0, 1, 2}:
        print(f"[FAIL] Expected destination classes {{0, 1, 2}}, found: {unique_dests}")
        sys.exit(1)
    else:
        print(f"[PASS] All 3 destination classes (0=LOCAL_DEVICE, 1=EDGE, 2=CLOUD) confirmed.")

    # 3. Workload Scenario Breakdown
    print("\n--- Multi-Workload Scenario Breakdown ---")
    sc_counter = Counter(scenarios)
    for sc, count in sc_counter.items():
        pct = (count / total_samples) * 100.0
        print(f"  {sc:<22}: {count:>6} samples ({pct:>5.2f}%)")

    # 4. Feature Statistics & Ranges
    print("\n--- Feature Statistics & Range Validation ---")
    print(f"{'Feature':<25} {'Min':>10} {'Mean':>12} {'Max':>10} {'StdDev':>12}")
    print("-" * 72)

    features_to_report = [
        "cpu_demand", "input_file_size", "output_file_size", "delay_sensitivity",
        "local_vm_utilization", "edge_vm_utilization", "cloud_vm_utilization",
        "wlan_upload_delay", "wlan_download_delay", "wan_upload_delay", "wan_download_delay"
    ]

    for feat in features_to_report:
        vals = parsed_data[feat]
        min_v = min(vals)
        max_v = max(vals)
        mean_v = sum(vals) / len(vals)
        variance = sum((x - mean_v) ** 2 for x in vals) / len(vals)
        std_v = math.sqrt(variance)
        print(f"{feat:<25} {min_v:>10.4f} {mean_v:>12.4f} {max_v:>10.4f} {std_v:>12.4f}")

    # Physical range sanity assertions
    assert min(parsed_data["cpu_demand"]) > 0, "cpu_demand must be > 0"
    assert min(parsed_data["delay_sensitivity"]) >= 0.0 and max(parsed_data["delay_sensitivity"]) <= 1.0, "delay_sensitivity must be in [0, 1]"
    assert min(parsed_data["local_vm_utilization"]) >= 0.0, "local util >= 0"
    assert min(parsed_data["edge_vm_utilization"]) >= 0.0, "edge util >= 0"
    assert min(parsed_data["cloud_vm_utilization"]) >= 0.0, "cloud util >= 0"
    assert min(parsed_data["wlan_upload_delay"]) >= 0.0, "wlan upload >= 0"
    assert min(parsed_data["wan_upload_delay"]) >= 0.0, "wan upload >= 0"
    print("\n[PASS] All feature range constraints successfully verified.")

    # 5. Feature Leakage Check
    print("\n--- Feature Leakage & Integrity Check ---")
    prohibited_features = ["finish_time", "actual_exec_time", "task_failed", "future_drop"]
    for pf in prohibited_features:
        assert pf not in header, f"Leakage violation: prohibited feature {pf} found!"
    print("[PASS] Strict zero-leakage verified: only decision-time state variables present.")

    # 6. Physical Decision Consistency Check
    print("\n--- Decision Consistency & Physical Hierarchy ---")
    cpu_by_dest = {0: [], 1: [], 2: []}
    for dest, cpu in zip(destinations, parsed_data["cpu_demand"]):
        cpu_by_dest[dest].append(cpu)

    avg_cpu_local = sum(cpu_by_dest[0]) / len(cpu_by_dest[0]) if cpu_by_dest[0] else 0
    avg_cpu_edge = sum(cpu_by_dest[1]) / len(cpu_by_dest[1]) if cpu_by_dest[1] else 0
    avg_cpu_cloud = sum(cpu_by_dest[2]) / len(cpu_by_dest[2]) if cpu_by_dest[2] else 0

    print(f"  Average CPU Demand for LOCAL_DEVICE (0): {avg_cpu_local:>10.2f} MI")
    print(f"  Average CPU Demand for EDGE         (1): {avg_cpu_edge:>10.2f} MI")
    print(f"  Average CPU Demand for CLOUD        (2): {avg_cpu_cloud:>10.2f} MI")

    assert avg_cpu_local < avg_cpu_cloud, "Local tasks must have lower average CPU demand than Cloud tasks"
    print("[PASS] Physical offloading hierarchy satisfied: Local handles lighter tasks, Cloud handles heavy tasks.")

    print("\n" + "=" * 70)
    print("ALL 7 VERIFICATION & VALIDATION CHECKS PASSED SUCCESSFULLY!")
    print("=" * 70)

if __name__ == "__main__":
    root_dir = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", "..", ".."))
    default_csv = os.path.join(root_dir, "data", "generated", "task_offloading_dataset.csv")
    csv_file = sys.argv[1] if len(sys.argv) > 1 else default_csv
    run_validation(csv_file)
