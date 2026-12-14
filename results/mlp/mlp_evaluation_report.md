# Multilayer Perceptron (MLP) Evaluation Report

**Date:** 2026-10-14 19:37:58  
**Random Seed:** 42  
**Dataset:** `/home/aishwarya/EdgeCloudSim/data/generated/task_offloading_dataset.csv` (Total: 18187 samples)  
**Input Features (12):** `cpu_demand, input_file_size, output_file_size, delay_sensitivity, task_type, local_vm_utilization, edge_vm_utilization, cloud_vm_utilization, wlan_upload_delay, wlan_download_delay, wan_upload_delay, wan_download_delay`  
**Target Classes (3):** `0: LOCAL_DEVICE, 1: EDGE, 2: CLOUD`  

## 1. Split Composition

| Split | Samples | Percentage | Class 0 (Local) | Class 1 (Edge) | Class 2 (Cloud) |
|---|---|---|---|---|---|
| **Training** | 12730 | 70.0% | 402 (3.16%) | 7754 (60.91%) | 4574 (35.93%) |
| **Validation** | 2727 | 15.0% | 86 (3.15%) | 1661 (60.91%) | 980 (35.94%) |
| **Test** | 2730 | 15.0% | 86 (3.15%) | 1664 (60.95%) | 980 (35.90%) |

## 2. Overall Test Metrics

- **Overall Accuracy:** 95.53%
- **Balanced Accuracy:** 96.65%
- **Macro F1-Score:** 86.44%
- **Weighted F1-Score:** 96.04%
- **Training Duration:** 10.58 s
- **Single-Sample Inference Latency:** 0.07 µs

## 3. Per-Class Performance Breakdown

| Destination Tier | Support | Precision | Recall | F1-Score |
|---|---|---|---|---|
| **LOCAL_DEVICE** | 86 | 48.28% | 97.67% | 64.62% |
| **EDGE** | 1664 | 99.11% | 93.51% | 96.23% |
| **CLOUD** | 980 | 98.17% | 98.78% | 98.47% |

## 4. Confusion Matrix

| True Destination \ Predicted | Pred LOCAL_DEVICE | Pred EDGE | Pred CLOUD |
|---|---|---|---|
| **True LOCAL_DEVICE** | 84 | 2 | 0 |
| **True EDGE** | 90 | 1556 | 18 |
| **True CLOUD** | 0 | 12 | 968 |
