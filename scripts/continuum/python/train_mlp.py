#!/usr/bin/env python3
"""
Offline Multilayer Perceptron (MLP) Training Pipeline for Edge-Cloud Continuum Task Offloading.
Approximates the objective-based expert policy using strictly 12 raw decision-time state features.

Target classes:
  0: LOCAL_DEVICE
  1: EDGE
  2: CLOUD
"""

import os
import sys
import csv
import json
import time
import math
import random
import argparse
from collections import Counter

# Try importing torch and numpy
try:
    import torch
    import torch.nn as nn
    import torch.optim as optim
except ImportError as e:
    print(f"Error: PyTorch must be installed: {e}")
    sys.exit(1)

try:
    import numpy as np
except ImportError:
    np = None

# Whitelisted 12 Raw Decision-Time Observable Features (Zero Feature Leakage)
INPUT_FEATURES = [
    "cpu_demand",
    "input_file_size",
    "output_file_size",
    "delay_sensitivity",
    "task_type",
    "local_vm_utilization",
    "edge_vm_utilization",
    "cloud_vm_utilization",
    "wlan_upload_delay",
    "wlan_download_delay",
    "wan_upload_delay",
    "wan_download_delay",
]

TARGET_COLUMN = "target_destination"
CLASS_MAPPING = {
    0: "LOCAL_DEVICE",
    1: "EDGE",
    2: "CLOUD"
}
NUM_CLASSES = 3

PROHIBITED_LEAKAGE_COLUMNS = [
    "est_cost_local", "est_cost_edge", "est_cost_cloud",
    "est_latency_local", "est_latency_edge", "est_latency_cloud",
    "decision_reason", "target_label"
]


# ==============================================================================
# Model Definition
# ==============================================================================
class ContinuumMLP(nn.Module):
    """
    3-layer MultiLayer Perceptron for 3-tier task offloading.
    Architecture: 12 -> 64 -> 32 -> 3
    Pure feedforward architecture with ReLU activations.
    """
    def __init__(self, in_features=12, hidden1=64, hidden2=32, num_classes=3):
        super(ContinuumMLP, self).__init__()
        self.fc1 = nn.Linear(in_features, hidden1)
        self.relu1 = nn.ReLU()
        self.fc2 = nn.Linear(hidden1, hidden2)
        self.relu2 = nn.ReLU()
        self.fc3 = nn.Linear(hidden2, num_classes)

    def forward(self, x):
        h1 = self.relu1(self.fc1(x))
        h2 = self.relu2(self.fc2(h1))
        logits = self.fc3(h2)
        return logits


# ==============================================================================
# Self-contained Metrics Calculations
# ==============================================================================
def compute_confusion_matrix(y_true, y_pred, num_classes=3):
    matrix = [[0 for _ in range(num_classes)] for _ in range(num_classes)]
    for t, p in zip(y_true, y_pred):
        if 0 <= t < num_classes and 0 <= p < num_classes:
            matrix[t][p] += 1
    return matrix


def evaluate_metrics(y_true, y_pred, num_classes=3):
    """
    Computes Accuracy, Balanced Accuracy, Macro-F1, Weighted-F1,
    and per-class Precision, Recall, and F1.
    """
    total = len(y_true)
    if total == 0:
        return {}

    cm = compute_confusion_matrix(y_true, y_pred, num_classes)
    correct = sum(cm[c][c] for c in range(num_classes))
    overall_accuracy = correct / total

    class_counts = [sum(cm[c][j] for j in range(num_classes)) for c in range(num_classes)]
    pred_counts = [sum(cm[i][c] for i in range(num_classes)) for c in range(num_classes)]

    precisions = []
    recalls = []
    f1s = []

    for c in range(num_classes):
        tp = cm[c][c]
        prec = tp / pred_counts[c] if pred_counts[c] > 0 else 0.0
        rec = tp / class_counts[c] if class_counts[c] > 0 else 0.0
        f1 = (2 * prec * rec) / (prec + rec) if (prec + rec) > 0 else 0.0
        precisions.append(prec)
        recalls.append(rec)
        f1s.append(f1)

    balanced_accuracy = sum(recalls) / num_classes
    macro_f1 = sum(f1s) / num_classes
    weighted_f1 = sum(f1s[c] * class_counts[c] for c in range(num_classes)) / total

    per_class = {}
    for c in range(num_classes):
        per_class[CLASS_MAPPING[c]] = {
            "class_id": c,
            "support": class_counts[c],
            "support_pct": (class_counts[c] / total) * 100.0,
            "precision": precisions[c],
            "recall": recalls[c],
            "f1": f1s[c]
        }

    return {
        "total_samples": total,
        "overall_accuracy": overall_accuracy,
        "balanced_accuracy": balanced_accuracy,
        "macro_f1": macro_f1,
        "weighted_f1": weighted_f1,
        "confusion_matrix": cm,
        "per_class": per_class
    }


# ==============================================================================
# Data Loading and Splitting
# ==============================================================================
def load_and_verify_dataset(csv_path):
    print("=" * 70)
    print("STEP 1: DATASET VERIFICATION & FEATURE LEAKAGE AUDIT")
    print("=" * 70)
    print(f"Loading dataset from: {csv_path}")

    if not os.path.exists(csv_path):
        raise FileNotFoundError(f"Dataset file not found: {csv_path}")

    rows = []
    with open(csv_path, "r", newline="") as f:
        reader = csv.DictReader(f)
        header = reader.fieldnames
        for row in reader:
            rows.append(row)

    print(f"Loaded {len(rows)} raw samples from CSV.")

    # Strict check: all 12 input features must be present
    for feat in INPUT_FEATURES:
        if feat not in header:
            raise ValueError(f"Required input feature '{feat}' is missing from CSV header!")

    if TARGET_COLUMN not in header:
        raise ValueError(f"Target column '{TARGET_COLUMN}' is missing from CSV header!")

    # Verify no prohibited leakage features are in INPUT_FEATURES
    for pf in PROHIBITED_LEAKAGE_COLUMNS:
        if pf in INPUT_FEATURES:
            raise ValueError(f"CRITICAL LEAKAGE: Prohibited column '{pf}' found in model input features!")

    print(f"[PASS] Zero feature leakage verified. Strictly {len(INPUT_FEATURES)} raw state features whitelisted.")

    # Parse and validate samples
    parsed_samples = []
    for idx, r in enumerate(rows):
        feat_vector = []
        for feat in INPUT_FEATURES:
            val = float(r[feat])
            feat_vector.append(val)
        target = int(r[TARGET_COLUMN])
        if target not in (0, 1, 2):
            raise ValueError(f"Invalid target '{target}' at row {idx}")

        scenario = r.get("scenario_name", "UNKNOWN")
        parsed_samples.append({
            "features": feat_vector,
            "target": target,
            "scenario": scenario
        })

    print(f"[PASS] Successfully parsed {len(parsed_samples)} valid numerical records.")
    return parsed_samples


def stratified_split(samples, train_ratio=0.70, val_ratio=0.15, test_ratio=0.15, seed=42):
    """
    Splits samples reproducibly into Train, Validation, and Test sets.
    Stratification is performed on composite key: (scenario_name, target_destination)
    to ensure that every workload scenario and every offloading class (especially
    the rare LOCAL_DEVICE class) is represented in identical proportions across splits.
    """
    random.seed(seed)

    # Group by composite stratum
    strata = {}
    for item in samples:
        key = f"{item['scenario']}_{item['target']}"
        if key not in strata:
            strata[key] = []
        strata[key].append(item)

    train_set = []
    val_set = []
    test_set = []

    for key, items in strata.items():
        shuffled = list(items)
        random.shuffle(shuffled)
        n = len(shuffled)
        n_train = int(round(n * train_ratio))
        n_val = int(round(n * val_ratio))

        # Adjust for edge cases where rounding exceeds length
        if n_train + n_val > n:
            n_train = max(1, n - 2)
            n_val = 1

        train_chunk = shuffled[:n_train]
        val_chunk = shuffled[n_train:n_train + n_val]
        test_chunk = shuffled[n_train + n_val:]

        train_set.extend(train_chunk)
        val_set.extend(val_chunk)
        test_set.extend(test_chunk)

    # Shuffle the final sets
    random.shuffle(train_set)
    random.shuffle(val_set)
    random.shuffle(test_set)

    return train_set, val_set, test_set


def compute_standardizer(train_samples):
    """
    Computes mean and std strictly on training set.
    """
    num_feats = len(INPUT_FEATURES)
    means = [0.0] * num_feats
    stds = [0.0] * num_feats
    n = len(train_samples)

    for item in train_samples:
        for j in range(num_feats):
            means[j] += item["features"][j]

    for j in range(num_feats):
        means[j] /= n

    for item in train_samples:
        for j in range(num_feats):
            diff = item["features"][j] - means[j]
            stds[j] += diff * diff

    for j in range(num_feats):
        variance = stds[j] / n
        std = math.sqrt(variance)
        # Protect against zero variance
        stds[j] = std if std > 1e-6 else 1.0

    return means, stds


def apply_standardizer(samples, means, stds):
    X = []
    y = []
    for item in samples:
        norm_feat = []
        for j, val in enumerate(item["features"]):
            norm_feat.append((val - means[j]) / stds[j])
        X.append(norm_feat)
        y.append(item["target"])
    return torch.tensor(X, dtype=torch.float32), torch.tensor(y, dtype=torch.long)


# ==============================================================================
# Training Routine
# ==============================================================================
def train_pipeline(args):
    # Set seeds for reproducibility
    random.seed(args.seed)
    torch.manual_seed(args.seed)

    # 1. Load and verify
    samples = load_and_verify_dataset(args.dataset)

    # 2. Stratified split
    train_data, val_data, test_data = stratified_split(
        samples, train_ratio=0.70, val_ratio=0.15, test_ratio=0.15, seed=args.seed
    )

    print("\n" + "=" * 70)
    print("STEP 2: SPLIT COMPOSITION & CLASS DISTRIBUTION")
    print("=" * 70)

    def print_split_stats(name, data_split):
        counter = Counter(x["target"] for x in data_split)
        total = len(data_split)
        print(f"--- {name} Set: {total} samples ({total/len(samples)*100:.1f}%) ---")
        for c in range(NUM_CLASSES):
            cnt = counter[c]
            pct = (cnt / total) * 100.0 if total > 0 else 0.0
            print(f"  Class {c} ({CLASS_MAPPING[c]:<12}): {cnt:>5} samples ({pct:>5.2f}%)")

    print_split_stats("Training", train_data)
    print_split_stats("Validation", val_data)
    print_split_stats("Test", test_data)

    # 3. Fit standardizer strictly on Train data
    means, stds = compute_standardizer(train_data)
    print("\n" + "=" * 70)
    print("STEP 3: FEATURE PREPROCESSING (FITTED ON TRAIN SPLIT ONLY)")
    print("=" * 70)
    print(f"{'Feature':<25} {'Mean':>12} {'StdDev':>12}")
    print("-" * 52)
    for j, feat in enumerate(INPUT_FEATURES):
        print(f"{feat:<25} {means[j]:>12.4f} {stds[j]:>12.4f}")

    X_train, y_train = apply_standardizer(train_data, means, stds)
    X_val, y_val = apply_standardizer(val_data, means, stds)
    X_test, y_test = apply_standardizer(test_data, means, stds)

    # 4. Compute balanced class weights for training loss
    train_class_counts = Counter(y_train.tolist())
    n_train = len(y_train)
    class_weights = []
    print("\n" + "=" * 70)
    print("STEP 4: CLASS-WEIGHTED LOSS CONFIGURATION")
    print("=" * 70)
    for c in range(NUM_CLASSES):
        count = train_class_counts[c]
        # Inverse frequency: w_c = N_total / (C * N_c)
        w = n_train / (NUM_CLASSES * count)
        class_weights.append(w)
        print(f"  Class {c} ({CLASS_MAPPING[c]:<12}): count={count:>5}, weight={w:>7.4f}")

    weights_tensor = torch.tensor(class_weights, dtype=torch.float32)
    criterion = nn.CrossEntropyLoss(weight=weights_tensor)

    # 5. Initialize model, optimizer, scheduler
    model = ContinuumMLP(
        in_features=len(INPUT_FEATURES),
        hidden1=args.hidden1,
        hidden2=args.hidden2,
        num_classes=NUM_CLASSES
    )
    optimizer = optim.Adam(model.parameters(), lr=args.lr, weight_decay=args.weight_decay)

    print("\n" + "=" * 70)
    print("STEP 5: MODEL ARCHITECTURE & TRAINING")
    print("=" * 70)
    print(model)
    total_params = sum(p.numel() for p in model.parameters())
    print(f"Total Trainable Parameters: {total_params}")

    dataset_train = torch.utils.data.TensorDataset(X_train, y_train)
    train_loader = torch.utils.data.DataLoader(dataset_train, batch_size=args.batch_size, shuffle=True)

    best_val_balanced_acc = -1.0
    best_val_macro_f1 = -1.0
    best_epoch = -1
    best_state_dict = None

    start_train_time = time.time()

    print("\nStarting training loop (Optimizing for Validation Balanced Accuracy & Recall)...")
    for epoch in range(1, args.epochs + 1):
        model.train()
        total_loss = 0.0

        for batch_X, batch_y in train_loader:
            optimizer.zero_grad()
            logits = model(batch_X)
            loss = criterion(logits, batch_y)
            loss.backward()
            optimizer.step()
            total_loss += loss.item() * len(batch_y)

        train_loss = total_loss / n_train

        # Validation evaluation
        model.eval()
        with torch.no_grad():
            val_logits = model(X_val)
            val_preds = torch.argmax(val_logits, dim=1).tolist()
            val_loss = criterion(val_logits, y_val).item()

        val_metrics = evaluate_metrics(y_val.tolist(), val_preds, NUM_CLASSES)
        val_acc = val_metrics["overall_accuracy"]
        val_bal_acc = val_metrics["balanced_accuracy"]
        val_macro_f1 = val_metrics["macro_f1"]
        local_recall = val_metrics["per_class"]["LOCAL_DEVICE"]["recall"]

        # Selection criterion: Highest Balanced Accuracy with priority to LOCAL_DEVICE recall
        if (val_bal_acc > best_val_balanced_acc) or (abs(val_bal_acc - best_val_balanced_acc) < 0.005 and val_macro_f1 > best_val_macro_f1):
            best_val_balanced_acc = val_bal_acc
            best_val_macro_f1 = val_macro_f1
            best_epoch = epoch
            best_state_dict = {k: v.clone() for k, v in model.state_dict().items()}
            marker = " *** BEST MODEL CHECKPOINT ***"
        else:
            marker = ""

        if epoch % 5 == 0 or epoch == 1 or marker != "":
            print(f"Epoch {epoch:>3}/{args.epochs}: TrainLoss={train_loss:.4f}, ValLoss={val_loss:.4f}, "
                  f"ValAcc={val_acc*100:.2f}%, BalAcc={val_bal_acc*100:.2f}%, "
                  f"MacroF1={val_macro_f1*100:.2f}%, LocalRecall={local_recall*100:.2f}%{marker}")

    training_duration = time.time() - start_train_time
    print(f"\nTraining completed in {training_duration:.2f} seconds.")
    print(f"Best model selected at Epoch {best_epoch} with Validation Balanced Accuracy: {best_val_balanced_acc*100:.2f}%")

    # Load best checkpoint
    model.load_state_dict(best_state_dict)

    # 6. Comprehensive Test Set Evaluation
    print("\n" + "=" * 70)
    print("STEP 6: FINAL EVALUATION ON UNSEEN TEST SET")
    print("=" * 70)

    model.eval()
    with torch.no_grad():
        start_inf_time = time.time()
        test_logits = model(X_test)
        inference_duration = time.time() - start_inf_time
        test_preds = torch.argmax(test_logits, dim=1).tolist()

    latency_per_sample_us = (inference_duration / len(X_test)) * 1e6

    test_metrics = evaluate_metrics(y_test.tolist(), test_preds, NUM_CLASSES)

    print(f"Overall Accuracy:       {test_metrics['overall_accuracy']*100:.2f}%")
    print(f"Balanced Accuracy:      {test_metrics['balanced_accuracy']*100:.2f}%")
    print(f"Macro F1-Score:         {test_metrics['macro_f1']*100:.2f}%")
    print(f"Weighted F1-Score:      {test_metrics['weighted_f1']*100:.2f}%")
    print(f"Inference Latency:      {latency_per_sample_us:.2f} µs/sample")

    print("\n--- Per-Class Performance Breakdown ---")
    print(f"{'Class':<15} {'Support':>8} {'Precision':>12} {'Recall':>12} {'F1-Score':>12}")
    print("-" * 65)
    for c_name, stats in test_metrics["per_class"].items():
        print(f"{c_name:<15} {stats['support']:>8} {stats['precision']*100:>11.2f}% "
              f"{stats['recall']*100:>11.2f}% {stats['f1']*100:>11.2f}%")

    print("\n--- Confusion Matrix (Rows: True, Columns: Predicted) ---")
    print(f"{'':>15} {'Pred LOCAL':>12} {'Pred EDGE':>12} {'Pred CLOUD':>12}")
    cm = test_metrics["confusion_matrix"]
    for r in range(NUM_CLASSES):
        print(f"True {CLASS_MAPPING[r]:<10}: {cm[r][0]:>12} {cm[r][1]:>12} {cm[r][2]:>12}")

    # 7. Save Model & Scaler Artifacts
    os.makedirs(args.model_dir, exist_ok=True)
    os.makedirs(args.results_dir, exist_ok=True)

    pt_model_path = os.path.join(args.model_dir, "mlp_model.pt")
    torch.save(best_state_dict, pt_model_path)
    print(f"\n[SAVED] PyTorch model state saved to: {pt_model_path}")

    # Scaler JSON
    scaler_dict = {
        "feature_names": INPUT_FEATURES,
        "means": means,
        "stds": stds
    }
    scaler_path = os.path.join(args.model_dir, "scaler_params.json")
    with open(scaler_path, "w") as f:
        json.dump(scaler_dict, f, indent=2)
    print(f"[SAVED] Scaler parameters saved to: {scaler_path}")

    # Java-Compatible Weight Export JSON
    # Structure layer weights: weights[out_idx][in_idx]
    w1 = model.fc1.weight.detach().cpu().numpy().tolist() if np else model.fc1.weight.detach().tolist()
    b1 = model.fc1.bias.detach().cpu().numpy().tolist() if np else model.fc1.bias.detach().tolist()
    w2 = model.fc2.weight.detach().cpu().numpy().tolist() if np else model.fc2.weight.detach().tolist()
    b2 = model.fc2.bias.detach().cpu().numpy().tolist() if np else model.fc2.bias.detach().tolist()
    w3 = model.fc3.weight.detach().cpu().numpy().tolist() if np else model.fc3.weight.detach().tolist()
    b3 = model.fc3.bias.detach().cpu().numpy().tolist() if np else model.fc3.bias.detach().tolist()

    java_export = {
        "model_type": "MultiLayerPerceptron",
        "version": "1.0",
        "creation_timestamp": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()),
        "random_seed": args.seed,
        "input_features": INPUT_FEATURES,
        "target_classes": [CLASS_MAPPING[c] for c in range(NUM_CLASSES)],
        "architecture": {
            "in_features": len(INPUT_FEATURES),
            "hidden_layer_1": args.hidden1,
            "hidden_layer_2": args.hidden2,
            "out_features": NUM_CLASSES,
            "hidden_activation": "ReLU",
            "output_activation": "LinearLogitsWithArgmax"
        },
        "preprocessing": {
            "method": "StandardScaler",
            "means": means,
            "stds": stds
        },
        "layers": [
            {
                "layer_index": 0,
                "layer_name": "fc1",
                "in_features": len(INPUT_FEATURES),
                "out_features": args.hidden1,
                "weights": w1,
                "biases": b1
            },
            {
                "layer_index": 1,
                "layer_name": "fc2",
                "in_features": args.hidden1,
                "out_features": args.hidden2,
                "weights": w2,
                "biases": b2
            },
            {
                "layer_index": 2,
                "layer_name": "fc3",
                "in_features": args.hidden2,
                "out_features": NUM_CLASSES,
                "weights": w3,
                "biases": b3
            }
        ]
    }

    java_export_path = os.path.join(args.model_dir, "mlp_weights.json")
    with open(java_export_path, "w") as f:
        json.dump(java_export, f, indent=2)
    print(f"[SAVED] Java-compatible weights and biases saved to: {java_export_path}")

    # 8. Save Comprehensive Evaluation Report
    results_report = {
        "metadata": {
            "date": time.strftime("%Y-%m-%d %H:%M:%S"),
            "random_seed": args.seed,
            "dataset": args.dataset,
            "total_dataset_samples": len(samples),
            "split_ratios": {"train": 0.70, "val": 0.15, "test": 0.15},
            "train_samples": len(train_data),
            "val_samples": len(val_data),
            "test_samples": len(test_data),
            "class_weights": class_weights,
            "hyperparameters": {
                "epochs": args.epochs,
                "best_epoch": best_epoch,
                "batch_size": args.batch_size,
                "learning_rate": args.lr,
                "weight_decay": args.weight_decay,
                "hidden1": args.hidden1,
                "hidden2": args.hidden2
            },
            "training_duration_seconds": round(training_duration, 2),
            "inference_latency_microseconds": round(latency_per_sample_us, 2)
        },
        "test_metrics": test_metrics
    }

    results_json_path = os.path.join(args.results_dir, "evaluation_report.json")
    with open(results_json_path, "w") as f:
        json.dump(results_report, f, indent=2)
    print(f"[SAVED] Evaluation report JSON saved to: {results_json_path}")

    # Formatted Markdown Report
    results_md_path = os.path.join(args.results_dir, "mlp_evaluation_report.md")
    with open(results_md_path, "w") as f:
        f.write("# Multilayer Perceptron (MLP) Evaluation Report\n\n")
        f.write(f"**Date:** {time.strftime('%Y-%m-%d %H:%M:%S')}  \n")
        f.write(f"**Random Seed:** {args.seed}  \n")
        f.write(f"**Dataset:** `{args.dataset}` (Total: {len(samples)} samples)  \n")
        f.write(f"**Input Features (12):** `{', '.join(INPUT_FEATURES)}`  \n")
        f.write(f"**Target Classes (3):** `0: LOCAL_DEVICE, 1: EDGE, 2: CLOUD`  \n\n")

        f.write("## 1. Split Composition\n\n")
        f.write("| Split | Samples | Percentage | Class 0 (Local) | Class 1 (Edge) | Class 2 (Cloud) |\n")
        f.write("|---|---|---|---|---|---|\n")
        train_c = Counter(x["target"] for x in train_data)
        val_c = Counter(x["target"] for x in val_data)
        test_c = Counter(x["target"] for x in test_data)
        f.write(f"| **Training** | {len(train_data)} | {len(train_data)/len(samples)*100:.1f}% | "
                f"{train_c[0]} ({train_c[0]/len(train_data)*100:.2f}%) | "
                f"{train_c[1]} ({train_c[1]/len(train_data)*100:.2f}%) | "
                f"{train_c[2]} ({train_c[2]/len(train_data)*100:.2f}%) |\n")
        f.write(f"| **Validation** | {len(val_data)} | {len(val_data)/len(samples)*100:.1f}% | "
                f"{val_c[0]} ({val_c[0]/len(val_data)*100:.2f}%) | "
                f"{val_c[1]} ({val_c[1]/len(val_data)*100:.2f}%) | "
                f"{val_c[2]} ({val_c[2]/len(val_data)*100:.2f}%) |\n")
        f.write(f"| **Test** | {len(test_data)} | {len(test_data)/len(samples)*100:.1f}% | "
                f"{test_c[0]} ({test_c[0]/len(test_data)*100:.2f}%) | "
                f"{test_c[1]} ({test_c[1]/len(test_data)*100:.2f}%) | "
                f"{test_c[2]} ({test_c[2]/len(test_data)*100:.2f}%) |\n\n")

        f.write("## 2. Overall Test Metrics\n\n")
        f.write(f"- **Overall Accuracy:** {test_metrics['overall_accuracy']*100:.2f}%\n")
        f.write(f"- **Balanced Accuracy:** {test_metrics['balanced_accuracy']*100:.2f}%\n")
        f.write(f"- **Macro F1-Score:** {test_metrics['macro_f1']*100:.2f}%\n")
        f.write(f"- **Weighted F1-Score:** {test_metrics['weighted_f1']*100:.2f}%\n")
        f.write(f"- **Training Duration:** {training_duration:.2f} s\n")
        f.write(f"- **Single-Sample Inference Latency:** {latency_per_sample_us:.2f} µs\n\n")

        f.write("## 3. Per-Class Performance Breakdown\n\n")
        f.write("| Destination Tier | Support | Precision | Recall | F1-Score |\n")
        f.write("|---|---|---|---|---|\n")
        for c_name, stats in test_metrics["per_class"].items():
            f.write(f"| **{c_name}** | {stats['support']} | {stats['precision']*100:.2f}% | "
                    f"{stats['recall']*100:.2f}% | {stats['f1']*100:.2f}% |\n")

        f.write("\n## 4. Confusion Matrix\n\n")
        f.write("| True Destination \\ Predicted | Pred LOCAL_DEVICE | Pred EDGE | Pred CLOUD |\n")
        f.write("|---|---|---|---|\n")
        for r in range(NUM_CLASSES):
            f.write(f"| **True {CLASS_MAPPING[r]}** | {cm[r][0]} | {cm[r][1]} | {cm[r][2]} |\n")

    print(f"[SAVED] Evaluation markdown report saved to: {results_md_path}")
    print("=" * 70)
    print("PHASE 4A TRAINING AND EVALUATION PIPELINE COMPLETED SUCCESSFULLY!")
    print("=" * 70)

    return test_metrics


if __name__ == "__main__":
    root_dir = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", "..", ".."))
    parser = argparse.ArgumentParser(description="Train offline MLP for continuum task offloading.")
    parser.add_argument("--dataset", type=str, default=os.path.join(root_dir, "data", "generated", "task_offloading_dataset.csv"))
    parser.add_argument("--model-dir", type=str, default=os.path.join(root_dir, "models", "mlp"))
    parser.add_argument("--results-dir", type=str, default=os.path.join(root_dir, "results", "mlp"))
    parser.add_argument("--epochs", type=int, default=50)
    parser.add_argument("--batch-size", type=int, default=64)
    parser.add_argument("--lr", type=float, default=0.001)
    parser.add_argument("--weight-decay", type=float, default=1e-4)
    parser.add_argument("--hidden1", type=int, default=64)
    parser.add_argument("--hidden2", type=int, default=32)
    parser.add_argument("--seed", type=int, default=42)

    args = parser.parse_args()
    train_pipeline(args)
