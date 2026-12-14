package edu.boun.edgecloudsim.applications.continuum;

import java.io.File;
import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;

import org.cloudbus.cloudsim.Log;
import org.cloudbus.cloudsim.core.CloudSim;

import edu.boun.edgecloudsim.core.ScenarioFactory;
import edu.boun.edgecloudsim.core.SimManager;
import edu.boun.edgecloudsim.core.SimSettings;
import edu.boun.edgecloudsim.utils.SimLogger;

public class ContinuumMainApp {
    public static final int EXPECTED_NUM_OF_ARGS = 5;

    public static void main(String[] args) {
        Log.disable();
        SimLogger.enablePrintLog();

        int iterationStart;
        int iterationEnd;
        String configFile = null;
        String outputFolder = null;
        String edgeDevicesFile = null;
        String applicationsFile = null;

        if (args.length == EXPECTED_NUM_OF_ARGS) {
            configFile = args[0];
            edgeDevicesFile = args[1];
            applicationsFile = args[2];
            outputFolder = args[3];
            iterationStart = Integer.parseInt(args[4]);
            iterationEnd = iterationStart;
        } else {
            configFile = "scripts/continuum/config/continuum_default.properties";
            applicationsFile = "scripts/continuum/config/applications.xml";
            edgeDevicesFile = "scripts/continuum/config/edge_devices.xml";
            outputFolder = "scripts/continuum/output/default";
            iterationStart = 1;
            iterationEnd = 1;
        }

        SimSettings SS = SimSettings.getInstance();
        if (!SS.initialize(configFile, edgeDevicesFile, applicationsFile)) {
            SimLogger.printLine("Failed to initialize simulation settings from: " + configFile);
            System.exit(1);
        }

        DateFormat df = new SimpleDateFormat("dd/MM/yyyy HH:mm:ss");
        Date simulationStartDate = Calendar.getInstance().getTime();
        SimLogger.printLine("======================================================================");
        SimLogger.printLine("EDGECLOUDSIM CONTINUUM DATASET GENERATION STARTED at " + df.format(simulationStartDate));
        SimLogger.printLine("======================================================================");

        ContinuumDatasetLogger.getInstance().initialize();

        for (int iterationNumber = iterationStart; iterationNumber <= iterationEnd; iterationNumber++) {
            if (SS.getFileLoggingEnabled()) {
                SimLogger.enableFileLog();
                File dir = new File(outputFolder);
                if (dir.exists() && dir.isDirectory()) {
                    File[] files = dir.listFiles();
                    if (files != null) {
                        for (File f : files) {
                            if (f.isFile()) {
                                f.delete();
                            }
                        }
                    }
                } else {
                    dir.mkdirs();
                }
            }

            for (int j = SS.getMinNumOfMobileDev(); j <= SS.getMaxNumOfMobileDev(); j += SS.getMobileDevCounterSize()) {
                for (int k = 0; k < SS.getSimulationScenarios().length; k++) {
                    for (int i = 0; i < SS.getOrchestratorPolicies().length; i++) {
                        String simScenario = SS.getSimulationScenarios()[k];
                        String orchestratorPolicy = SS.getOrchestratorPolicies()[i];

                        SimLogger.printLine("Starting Scenario: " + simScenario + " | Policy: " + orchestratorPolicy + " | Devices: " + j + " | Iteration: " + iterationNumber);
                        SimLogger.getInstance().simStarted(outputFolder, "SIMRESULT_" + simScenario + "_" + orchestratorPolicy + "_" + j + "DEVICES");

                        try {
                            int num_user = 2;
                            Calendar calendar = Calendar.getInstance();
                            boolean trace_flag = false;
                            CloudSim.init(num_user, calendar, trace_flag, 0.01);

                            ScenarioFactory factory = new ContinuumScenarioFactory(j, SS.getSimulationTime(), orchestratorPolicy, simScenario);
                            SimManager simManager = new SimManager(factory, j, simScenario, orchestratorPolicy);
                            simManager.startSimulation();
                        } catch (Exception e) {
                            SimLogger.printLine("Error during simulation execution!");
                            e.printStackTrace();
                            System.exit(1);
                        }

                        SimLogger.printLine("Scenario " + simScenario + " finished successfully.");
                    }
                }
            }
        }

        ContinuumDatasetLogger.getInstance().close();
        SimLogger.printLine("======================================================================");
        SimLogger.printLine("CONTINUUM SIMULATION COMPLETED! Generated samples: " + ContinuumDatasetLogger.getInstance().getSampleCount());
        SimLogger.printLine("Dataset file: data/generated/task_offloading_dataset.csv");
        SimLogger.printLine("======================================================================");
    }
}
