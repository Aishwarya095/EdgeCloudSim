package edu.boun.edgecloudsim.applications.continuum;

import edu.boun.edgecloudsim.applications.continuum.ContinuumFuzzyController.FuzzyDecision;

/**
 * Dedicated test suite for ContinuumFuzzyController.
 * Validates membership functions, 3-tier destination selection,
 * boundary conditions, and safe fallback handling.
 */
public class TestContinuumFuzzyController {

    private static int testsPassed = 0;
    private static int testsTotal = 0;

    private static void assertTrue(String testName, boolean condition, String details) {
        testsTotal++;
        if (condition) {
            testsPassed++;
            System.out.println("  [PASS] " + testName);
        } else {
            System.err.println("  [FAIL] " + testName + " - " + details);
        }
    }

    public static void main(String[] args) {
        System.out.println("======================================================================");
        System.out.println("TEST SUITE: Continuum 3-Tier Fuzzy Logic Controller");
        System.out.println("======================================================================");

        ContinuumFuzzyController controller = new ContinuumFuzzyController();

        // ---------------------------------------------------------------------
        // Test 1: LOCAL_DEVICE Decision (Lightweight, urgent task, idle device)
        // ---------------------------------------------------------------------
        System.out.println("\n--- Test Group 1: LOCAL_DEVICE Outcome ---");
        // cpuDemand=250 MI, delaySensitivity=0.9, localUtil=5%, edgeUtil=50%, wanDelay=0.8s
        FuzzyDecision dLocal = controller.evaluate(250.0, 0.9, 5.0, 50.0, 0.8, true, true, true);
        System.out.println("  Result: " + dLocal);
        assertTrue("Selects LOCAL_DEVICE for low CPU & high delay sensitivity",
                dLocal.getDestination() == ContinuumFuzzyController.DEST_LOCAL,
                "Expected DEST_LOCAL (0), got " + dLocal.getDestination());
        assertTrue("LOCAL_DEVICE weight is dominant",
                dLocal.getWeightLocal() > dLocal.getWeightEdge() && dLocal.getWeightLocal() > dLocal.getWeightCloud(),
                "Weights: L=" + dLocal.getWeightLocal() + ", E=" + dLocal.getWeightEdge() + ", C=" + dLocal.getWeightCloud());
        assertTrue("Crisp score in local range",
                dLocal.getCrispScore() <= 32.0,
                "Score: " + dLocal.getCrispScore());

        // ---------------------------------------------------------------------
        // Test 2: EDGE Decision (Medium workload, moderate delay, available edge)
        // ---------------------------------------------------------------------
        System.out.println("\n--- Test Group 2: EDGE Outcome ---");
        // cpuDemand=6000 MI, delaySensitivity=0.7, localUtil=20%, edgeUtil=25%, wanDelay=0.5s
        FuzzyDecision dEdge = controller.evaluate(6000.0, 0.7, 20.0, 25.0, 0.5, true, true, true);
        System.out.println("  Result: " + dEdge);
        assertTrue("Selects EDGE for medium task and low edge load",
                dEdge.getDestination() == ContinuumFuzzyController.DEST_EDGE,
                "Expected DEST_EDGE (1), got " + dEdge.getDestination());
        assertTrue("EDGE weight is dominant",
                dEdge.getWeightEdge() > dEdge.getWeightLocal() && dEdge.getWeightEdge() > dEdge.getWeightCloud(),
                "Weights: L=" + dEdge.getWeightLocal() + ", E=" + dEdge.getWeightEdge() + ", C=" + dEdge.getWeightCloud());

        // ---------------------------------------------------------------------
        // Test 3: CLOUD Decision (Heavy compute task, clean WAN link)
        // ---------------------------------------------------------------------
        System.out.println("\n--- Test Group 3: CLOUD Outcome ---");
        // cpuDemand=25000 MI, delaySensitivity=0.2, localUtil=10%, edgeUtil=30%, wanDelay=0.2s
        FuzzyDecision dCloud = controller.evaluate(25000.0, 0.2, 10.0, 30.0, 0.2, true, true, true);
        System.out.println("  Result: " + dCloud);
        assertTrue("Selects CLOUD for heavy compute task with low WAN delay",
                dCloud.getDestination() == ContinuumFuzzyController.DEST_CLOUD,
                "Expected DEST_CLOUD (2), got " + dCloud.getDestination());
        assertTrue("CLOUD weight is dominant",
                dCloud.getWeightCloud() > dCloud.getWeightLocal() && dCloud.getWeightCloud() > dCloud.getWeightEdge(),
                "Weights: L=" + dCloud.getWeightLocal() + ", E=" + dCloud.getWeightEdge() + ", C=" + dCloud.getWeightCloud());

        // ---------------------------------------------------------------------
        // Test 4: Heavy Task with Overloaded Edge -> CLOUD
        // ---------------------------------------------------------------------
        System.out.println("\n--- Test Group 4: Congested Edge Overload Routing ---");
        // cpuDemand=12000 MI, delaySensitivity=0.5, localUtil=10%, edgeUtil=95%, wanDelay=0.4s
        FuzzyDecision dOverload = controller.evaluate(12000.0, 0.5, 10.0, 95.0, 0.4, true, true, true);
        System.out.println("  Result: " + dOverload);
        assertTrue("Offloads to CLOUD when edge is overloaded",
                dOverload.getDestination() == ContinuumFuzzyController.DEST_CLOUD,
                "Expected DEST_CLOUD (2), got " + dOverload.getDestination());

        // ---------------------------------------------------------------------
        // Test 5: Infeasible Destination Fallback Handling
        // ---------------------------------------------------------------------
        System.out.println("\n--- Test Group 5: Infeasible Destination Fallback ---");
        // Local choice wanted, but local is infeasible (feasibleLocal = false)
        FuzzyDecision dFallLocal = controller.evaluate(250.0, 0.9, 5.0, 50.0, 0.8, false, true, true);
        System.out.println("  Fallback from Local: " + dFallLocal);
        assertTrue("Falls back to EDGE when LOCAL is infeasible",
                dFallLocal.getDestination() == ContinuumFuzzyController.DEST_EDGE,
                "Expected DEST_EDGE (1), got " + dFallLocal.getDestination());

        // Cloud choice wanted, but cloud/WAN is down (feasibleCloud = false)
        FuzzyDecision dFallCloud = controller.evaluate(25000.0, 0.2, 10.0, 30.0, 0.2, true, true, false);
        System.out.println("  Fallback from Cloud: " + dFallCloud);
        assertTrue("Falls back to EDGE when CLOUD is infeasible",
                dFallCloud.getDestination() == ContinuumFuzzyController.DEST_EDGE,
                "Expected DEST_EDGE (1), got " + dFallCloud.getDestination());

        // Edge choice wanted, but edge is infeasible (feasibleEdge = false)
        FuzzyDecision dFallEdge = controller.evaluate(6000.0, 0.7, 20.0, 25.0, 0.5, true, false, true);
        System.out.println("  Fallback from Edge: " + dFallEdge);
        assertTrue("Falls back to CLOUD when EDGE is infeasible",
                dFallEdge.getDestination() == ContinuumFuzzyController.DEST_CLOUD,
                "Expected DEST_CLOUD (2), got " + dFallEdge.getDestination());

        // ---------------------------------------------------------------------
        // Test 6: Extreme & Boundary Values
        // ---------------------------------------------------------------------
        System.out.println("\n--- Test Group 6: Extreme and Boundary Sanitization ---");
        // Negative inputs
        FuzzyDecision dNeg = controller.evaluate(-500.0, -1.0, -20.0, -10.0, -1.0, true, true, true);
        assertTrue("Handles negative inputs safely",
                dNeg.getDestination() >= 0 && dNeg.getDestination() <= 2,
                "Destination out of bounds: " + dNeg.getDestination());

        // Super large inputs
        FuzzyDecision dHuge = controller.evaluate(1000000.0, 2.0, 150.0, 200.0, 100.0, true, true, true);
        assertTrue("Handles extreme inputs safely",
                dHuge.getDestination() >= 0 && dHuge.getDestination() <= 2,
                "Destination out of bounds: " + dHuge.getDestination());

        // Check all memberships are bounded in [0.0, 1.0]
        boolean allBounded = true;
        for (double val : dHuge.getMemberships().values()) {
            if (val < 0.0 || val > 1.0) allBounded = false;
        }
        assertTrue("All fuzzy membership values are bounded in [0.0, 1.0]",
                allBounded, "Found membership outside [0, 1]");

        // ---------------------------------------------------------------------
        // Summary
        // ---------------------------------------------------------------------
        System.out.println("\n======================================================================");
        System.out.println("TEST RESULTS: " + testsPassed + " / " + testsTotal + " passed.");
        if (testsPassed == testsTotal) {
            System.out.println("ALL FUZZY CONTROLLER TESTS PASSED SUCCESSFULLY!");
        } else {
            System.err.println("SOME TESTS FAILED!");
            System.exit(1);
        }
        System.out.println("======================================================================");
    }
}
