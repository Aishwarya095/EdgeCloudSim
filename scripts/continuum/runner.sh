#!/bin/sh
SCRIPT_DIR="$(dirname "$(readlink -f "$0")")"
ROOT_DIR="$(readlink -f "$SCRIPT_DIR/../..")"

export PATH="/home/aishwarya/jdk-21/bin:$PATH"

SCENARIO_NAME=${1:-continuum_default}
OUTPUT_DIR="${ROOT_DIR}/scripts/continuum/output/${SCENARIO_NAME}"
mkdir -p "$OUTPUT_DIR"

CONFIG_FILE="${ROOT_DIR}/scripts/continuum/config/${SCENARIO_NAME}.properties"
EDGE_DEVICES_FILE="${ROOT_DIR}/scripts/continuum/config/edge_devices.xml"
APPLICATIONS_FILE="${ROOT_DIR}/scripts/continuum/config/applications.xml"
ITERATION=1

echo "======================================================================"
echo "RUNNING CONTINUUM SIMULATION: ${SCENARIO_NAME}"
echo "Config: ${CONFIG_FILE}"
echo "======================================================================"

java -classpath "${ROOT_DIR}/bin:${ROOT_DIR}/lib/cloudsim-7.0.0-alpha.jar:${ROOT_DIR}/lib/commons-math3-3.6.1.jar:${ROOT_DIR}/lib/colt.jar" \
     edu.boun.edgecloudsim.applications.continuum.ContinuumMainApp \
     "$CONFIG_FILE" "$EDGE_DEVICES_FILE" "$APPLICATIONS_FILE" "$OUTPUT_DIR" "$ITERATION"

EXIT_CODE=$?
echo "Continuum Simulation finished with exit code: ${EXIT_CODE}"
exit $EXIT_CODE
