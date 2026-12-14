package edu.boun.edgecloudsim.applications.continuum;

import java.util.HashMap;
import java.util.Map;

/**
 * Three-Tier Fuzzy Logic Controller for Edge-Cloud Continuum Task Offloading.
 * 
 * Evaluates observable decision-time continuum metrics:
 * 1. cpuDemand (MI) - Task computational workload [~50 - 100,000 MI]
 * 2. delaySensitivity - Task urgency [0.0 - 1.0]
 * 3. localVmUtil - Local mobile device CPU utilization [0% - 100%]
 * 4. edgeVmUtil - Serving edge server CPU utilization [0% - 100%]
 * 5. wanDelay - WAN round-trip / upload transfer delay [0.0 - 10.0+ s]
 * 
 * Uses Mamdani Min-Max fuzzy inference across all three tiers:
 * - LOCAL_DEVICE (Destination 0)
 * - EDGE (Destination 1)
 * - CLOUD (Destination 2)
 */
public class ContinuumFuzzyController {

    public static final int DEST_LOCAL = 0;
    public static final int DEST_EDGE = 1;
    public static final int DEST_CLOUD = 2;

    public static class FuzzyDecision {
        private final int destination;
        private final String label;
        private final String reason;
        private final double crispScore;
        private final double weightLocal;
        private final double weightEdge;
        private final double weightCloud;
        private final Map<String, Double> memberships;

        public FuzzyDecision(int destination, String label, String reason, double crispScore,
                             double weightLocal, double weightEdge, double weightCloud,
                             Map<String, Double> memberships) {
            this.destination = destination;
            this.label = label;
            this.reason = reason;
            this.crispScore = crispScore;
            this.weightLocal = weightLocal;
            this.weightEdge = weightEdge;
            this.weightCloud = weightCloud;
            this.memberships = memberships;
        }

        public int getDestination() { return destination; }
        public String getLabel() { return label; }
        public String getReason() { return reason; }
        public double getCrispScore() { return crispScore; }
        public double getWeightLocal() { return weightLocal; }
        public double getWeightEdge() { return weightEdge; }
        public double getWeightCloud() { return weightCloud; }
        public Map<String, Double> getMemberships() { return memberships; }

        @Override
        public String toString() {
            return String.format("FuzzyDecision{dest=%s (%d), score=%.2f, weights=[L:%.2f, E:%.2f, C:%.2f], reason=%s}",
                    label, destination, crispScore, weightLocal, weightEdge, weightCloud, reason);
        }
    }

    public ContinuumFuzzyController() {
    }

    /**
     * Evaluate fuzzy offloading policy with safe feasibility constraints.
     */
    public FuzzyDecision evaluate(double cpuDemand, double delaySensitivity,
                                  double localVmUtil, double edgeVmUtil, double wanDelay,
                                  boolean feasibleLocal, boolean feasibleEdge, boolean feasibleCloud) {
        
        // Sanitize inputs
        cpuDemand = Math.max(0.0, cpuDemand);
        delaySensitivity = Math.max(0.0, Math.min(1.0, delaySensitivity));
        localVmUtil = Math.max(0.0, Math.min(100.0, localVmUtil));
        edgeVmUtil = Math.max(0.0, Math.min(100.0, edgeVmUtil));
        wanDelay = Math.max(0.0, wanDelay);

        Map<String, Double> mu = new HashMap<>();

        // 1. Fuzzify cpuDemand (MI)
        // LOW: <= 1500 full, drops to 0 at 4000
        mu.put("cpu_Low", trapezoidLeft(cpuDemand, 1500.0, 4000.0));
        // MEDIUM: triangle 2000 -> 7500 -> 16000
        mu.put("cpu_Med", triangle(cpuDemand, 2000.0, 7500.0, 16000.0));
        // HIGH: rises 10000 -> 20000, >= 20000 full
        mu.put("cpu_High", trapezoidRight(cpuDemand, 10000.0, 20000.0));

        // 2. Fuzzify delaySensitivity [0.0 - 1.0]
        mu.put("delay_Low", trapezoidLeft(delaySensitivity, 0.3, 0.6));
        mu.put("delay_Med", triangle(delaySensitivity, 0.3, 0.5, 0.8));
        mu.put("delay_High", trapezoidRight(delaySensitivity, 0.6, 0.85));

        // 3. Fuzzify localVmUtil [0% - 100%]
        mu.put("localUtil_Low", trapezoidLeft(localVmUtil, 20.0, 50.0));
        mu.put("localUtil_High", trapezoidRight(localVmUtil, 40.0, 75.0));

        // 4. Fuzzify edgeVmUtil [0% - 100%]
        mu.put("edgeUtil_Low", trapezoidLeft(edgeVmUtil, 30.0, 60.0));
        mu.put("edgeUtil_Med", triangle(edgeVmUtil, 40.0, 65.0, 85.0));
        mu.put("edgeUtil_High", trapezoidRight(edgeVmUtil, 70.0, 90.0));

        // 5. Fuzzify wanDelay (seconds)
        mu.put("wan_Low", trapezoidLeft(wanDelay, 0.25, 0.8));
        mu.put("wan_High", trapezoidRight(wanDelay, 0.6, 1.6));

        // =====================================================================
        // Rule Base Evaluation (Mamdani Min-Max Inference)
        // =====================================================================
        double wLocal = 0.0;
        double wEdge = 0.0;
        double wCloud = 0.0;

        // --- LOCAL_DEVICE Rules ---
        // Rule L1: Small task on idle local device
        double rL1 = Math.min(mu.get("cpu_Low"), mu.get("localUtil_Low"));
        wLocal = Math.max(wLocal, rL1);

        // Rule L2: Small urgent task on available local device (zero network hop advantage)
        double rL2 = Math.min(Math.min(mu.get("cpu_Low"), mu.get("delay_High")), mu.get("localUtil_Low"));
        wLocal = Math.max(wLocal, rL2);

        // Rule L3: Small task when edge server is busy but local device is free
        double rL3 = Math.min(Math.min(mu.get("cpu_Low"), mu.get("edgeUtil_High")), mu.get("localUtil_Low"));
        wLocal = Math.max(wLocal, rL3);

        // --- EDGE Rules ---
        // Rule E1: Medium task and edge server has low utilization
        double rE1 = Math.min(mu.get("cpu_Med"), mu.get("edgeUtil_Low"));
        wEdge = Math.max(wEdge, rE1);

        // Rule E2: Medium task, medium edge load, but high delay sensitivity (keep near device)
        double rE2 = Math.min(Math.min(mu.get("cpu_Med"), mu.get("edgeUtil_Med")), mu.get("delay_High"));
        wEdge = Math.max(wEdge, rE2);

        // Rule E3: Heavy task, low edge load, but WAN link is severely delayed
        double rE3 = Math.min(Math.min(mu.get("cpu_High"), mu.get("edgeUtil_Low")), mu.get("wan_High"));
        wEdge = Math.max(wEdge, rE3);

        // Rule E4: Urgent task, high WAN delay, edge is not saturated
        double rE4 = Math.min(Math.min(mu.get("delay_High"), mu.get("wan_High")), 1.0 - mu.get("edgeUtil_High"));
        wEdge = Math.max(wEdge, rE4);

        // Rule E5: Small task but local device is already busy, edge is available
        double rE5 = Math.min(Math.min(mu.get("cpu_Low"), mu.get("localUtil_High")), mu.get("edgeUtil_Low"));
        wEdge = Math.max(wEdge, rE5);

        // --- CLOUD Rules ---
        // Rule C1: Heavy compute task with clean low WAN delay
        double rC1 = Math.min(mu.get("cpu_High"), mu.get("wan_Low"));
        wCloud = Math.max(wCloud, rC1);

        // Rule C2: Heavy task when edge server is overloaded
        double rC2 = Math.min(mu.get("cpu_High"), mu.get("edgeUtil_High"));
        wCloud = Math.max(wCloud, rC2);

        // Rule C3: Medium task, overloaded edge server, and low delay sensitivity
        double rC3 = Math.min(Math.min(mu.get("cpu_Med"), mu.get("edgeUtil_High")), mu.get("delay_Low"));
        wCloud = Math.max(wCloud, rC3);

        // Rule C4: Heavy task that is delay tolerant (batch analytics)
        double rC4 = Math.min(mu.get("cpu_High"), mu.get("delay_Low"));
        wCloud = Math.max(wCloud, rC4);

        // =====================================================================
        // Defuzzification: Centroid of Singletons
        // Output Universe: LOCAL=15.0, EDGE=50.0, CLOUD=85.0
        // =====================================================================
        double sumWeights = wLocal + wEdge + wCloud;
        double crispScore;
        if (sumWeights > 1e-6) {
            crispScore = (wLocal * 15.0 + wEdge * 50.0 + wCloud * 85.0) / sumWeights;
        } else {
            // Default middle score if no rules fire strongly
            crispScore = 50.0;
        }

        // Fuzzy preference candidate
        int fuzzyChoice;
        if (crispScore <= 32.0 && wLocal >= wEdge && wLocal >= wCloud) {
            fuzzyChoice = DEST_LOCAL;
        } else if (crispScore >= 68.0 && wCloud >= wEdge && wCloud >= wLocal) {
            fuzzyChoice = DEST_CLOUD;
        } else {
            // Default middle band is EDGE
            fuzzyChoice = DEST_EDGE;
        }

        // =====================================================================
        // Feasibility Constraint Enforcement & Safe Fallback
        // =====================================================================
        int finalDestination;
        String finalLabel;
        String reason;

        if (fuzzyChoice == DEST_LOCAL && feasibleLocal) {
            finalDestination = DEST_LOCAL;
            finalLabel = "LOCAL_DEVICE";
            reason = "FUZZY_DECISION_LOCAL";
        } else if (fuzzyChoice == DEST_EDGE && feasibleEdge) {
            finalDestination = DEST_EDGE;
            finalLabel = "EDGE";
            reason = "FUZZY_DECISION_EDGE";
        } else if (fuzzyChoice == DEST_CLOUD && feasibleCloud) {
            finalDestination = DEST_CLOUD;
            finalLabel = "CLOUD";
            reason = "FUZZY_DECISION_CLOUD";
        } else {
            // Fallback resolution prioritizing feasible tiers
            if (feasibleEdge) {
                finalDestination = DEST_EDGE;
                finalLabel = "EDGE";
                reason = "FUZZY_FALLBACK_EDGE";
            } else if (feasibleCloud) {
                finalDestination = DEST_CLOUD;
                finalLabel = "CLOUD";
                reason = "FUZZY_FALLBACK_CLOUD";
            } else if (feasibleLocal) {
                finalDestination = DEST_LOCAL;
                finalLabel = "LOCAL_DEVICE";
                reason = "FUZZY_FALLBACK_LOCAL";
            } else {
                // Absolute system default
                finalDestination = DEST_EDGE;
                finalLabel = "EDGE";
                reason = "FUZZY_FALLBACK_DEFAULT";
            }
        }

        return new FuzzyDecision(finalDestination, finalLabel, reason, crispScore,
                wLocal, wEdge, wCloud, mu);
    }

    // --- Membership Function Primitives ---

    private static double trapezoidLeft(double x, double a, double b) {
        if (x <= a) return 1.0;
        if (x >= b) return 0.0;
        return (b - x) / (b - a);
    }

    private static double trapezoidRight(double x, double a, double b) {
        if (x <= a) return 0.0;
        if (x >= b) return 1.0;
        return (x - a) / (b - a);
    }

    private static double triangle(double x, double a, double b, double c) {
        if (x <= a || x >= c) return 0.0;
        if (x == b) return 1.0;
        if (x < b) return (x - a) / (b - a);
        return (c - x) / (c - b);
    }
}
