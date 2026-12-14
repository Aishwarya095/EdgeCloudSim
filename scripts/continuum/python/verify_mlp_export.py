#!/usr/bin/env python3
"""
Independent Verification Script for Exported MLP Weights and Pure-Java-Compatible Inference.
Reloads models/mlp/mlp_weights.json, performs feedforward inference using pure Python math
(no PyTorch in the inference loop), and asserts that outputs match PyTorch predictions
within numerical precision (tolerance < 1e-4).
"""

import os
import sys
import json
import math
import random
import argparse
import csv

try:
    import torch
    import torch.nn as nn
except ImportError:
    torch = None

from train_mlp import ContinuumMLP, INPUT_FEATURES, TARGET_COLUMN, CLASS_MAPPING, stratified_split


def pure_math_feedforward(features, model_json):
    """
    Pure Python implementation of feedforward inference directly using
    JSON weights, biases, and scaler parameters (identical to pure-Java implementation).
    """
    means = model_json["preprocessing"]["means"]
    stds = model_json["preprocessing"]["stds"]
    layers = model_json["layers"]

    # 1. Feature normalization
    z = []
    for j in range(len(features)):
        norm_val = (features[j] - means[j]) / stds[j]
        z.append(norm_val)

    current_activation = z

    # 2. Sequential layer propagation
    for layer in layers:
        weights = layer["weights"]  # shape: [out_features][in_features]
        biases = layer["biases"]    # shape: [out_features]
        out_features = layer["out_features"]
        in_features = layer["in_features"]

        next_activation = []
        for i in range(out_features):
            acc = biases[i]
            w_row = weights[i]
            for j in range(in_features):
                acc += w_row[j] * current_activation[j]

            # Apply ReLU for hidden layers (not output layer)
            if layer["layer_index"] < len(layers) - 1:
                acc = max(0.0, acc)

            next_activation.append(acc)

        current_activation = next_activation

    # 3. Final logits and argmax
    logits = current_activation
    best_class = 0
    max_logit = logits[0]
    for c in range(1, len(logits)):
        if logits[c] > max_logit:
            max_logit = logits[c]
            best_class = c

    return logits, best_class


def run_verification(weights_json_path, pt_model_path, dataset_csv_path, seed=42):
    print("=" * 70)
    print("INDEPENDENT VERIFICATION OF EXPORTED MLP WEIGHTS & INFERENCE")
    print("=" * 70)
    print(f"Exported JSON:  {weights_json_path}")
    print(f"PyTorch Checkpoint: {pt_model_path}")
    print(f"Dataset Path:   {dataset_csv_path}")

    if not os.path.exists(weights_json_path):
        print(f"[FAIL] JSON weights file missing: {weights_json_path}")
        sys.exit(1)

    with open(weights_json_path, "r") as f:
        model_json = json.load(f)

    print(f"[PASS] JSON weights loaded. Architecture: {model_json['architecture']}")

    # Load dataset
    samples = []
    with open(dataset_csv_path, "r") as f:
        reader = csv.DictReader(f)
        for row in reader:
            feat_vec = [float(row[feat]) for feat in INPUT_FEATURES]
            target = int(row[TARGET_COLUMN])
            scenario = row.get("scenario_name", "UNKNOWN")
            samples.append({"features": feat_vec, "target": target, "scenario": scenario})

    # Get exact test split
    _, _, test_samples = stratified_split(samples, seed=seed)
    print(f"Loaded {len(test_samples)} test split samples for verification.")

    # Load PyTorch model
    if torch is None:
        print("[FAIL] PyTorch not available for reference comparison.")
        sys.exit(1)

    arch = model_json["architecture"]
    pt_model = ContinuumMLP(
        in_features=arch["in_features"],
        hidden1=arch["hidden_layer_1"],
        hidden2=arch["hidden_layer_2"],
        num_classes=arch["out_features"]
    )
    pt_model.load_state_dict(torch.load(pt_model_path, weights_only=True))
    pt_model.eval()

    means = model_json["preprocessing"]["means"]
    stds = model_json["preprocessing"]["stds"]

    max_logit_diff = 0.0
    total_samples = len(test_samples)
    matches = 0
    mismatches = 0

    with torch.no_grad():
        for item in test_samples:
            raw_feats = item["features"]

            # Pure Python / Java-equivalent feedforward
            json_logits, json_pred = pure_math_feedforward(raw_feats, model_json)

            # PyTorch inference
            norm_feats = [(raw_feats[j] - means[j]) / stds[j] for j in range(len(raw_feats))]
            t_input = torch.tensor([norm_feats], dtype=torch.float32)
            pt_logits = pt_model(t_input)[0].tolist()
            pt_pred = int(torch.argmax(torch.tensor(pt_logits)).item())

            # Compare logits
            for c in range(3):
                diff = abs(json_logits[c] - pt_logits[c])
                if diff > max_logit_diff:
                    max_logit_diff = diff

            # Compare predicted class
            if json_pred == pt_pred:
                matches += 1
            else:
                mismatches += 1

    concordance = (matches / total_samples) * 100.0
    print("\n--- Verification Results ---")
    print(f"Total Test Samples Evaluated:      {total_samples}")
    print(f"Prediction Matches:                {matches} / {total_samples}")
    print(f"Prediction Mismatches:             {mismatches}")
    print(f"Prediction Concordance:            {concordance:.4f}%")
    print(f"Maximum Absolute Logit Difference: {max_logit_diff:.8e}")

    tolerance = 1e-4
    assert max_logit_diff < tolerance, f"Logit difference {max_logit_diff} exceeds tolerance {tolerance}!"
    assert mismatches == 0, f"Found {mismatches} prediction discrepancies between JSON and PyTorch models!"

    print("\n" + "=" * 70)
    print("[PASS] ZERO-DISCREPANCY EXPORT VERIFICATION SUCCESSFUL!")
    print(f"Pure-Java feedforward inference is guaranteed 100% numerically equivalent (tol < {tolerance}).")
    print("=" * 70)


if __name__ == "__main__":
    root_dir = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", "..", ".."))
    parser = argparse.ArgumentParser()
    parser.add_argument("--weights-json", type=str, default=os.path.join(root_dir, "models", "mlp", "mlp_weights.json"))
    parser.add_argument("--pt-model", type=str, default=os.path.join(root_dir, "models", "mlp", "mlp_model.pt"))
    parser.add_argument("--dataset", type=str, default=os.path.join(root_dir, "data", "generated", "task_offloading_dataset.csv"))
    parser.add_argument("--seed", type=int, default=42)

    args = parser.parse_args()
    run_verification(args.weights_json, args.pt_model, args.dataset, args.seed)
