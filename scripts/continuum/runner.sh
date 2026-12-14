#!/bin/sh
SCRIPT_DIR="$(dirname "$(readlink -f "$0")")"
ROOT_DIR="$(readlink -f "$SCRIPT_DIR/../..")"

if [ -d "/home/aishwarya/jdk-21/bin" ]; then
  export PATH="/home/aishwarya/jdk-21/bin:$PATH"
elif [ -n "${JAVA_HOME:-}" ] && [ -d "${JAVA_HOME}/bin" ]; then
  export PATH="${JAVA_HOME}/bin:$PATH"
fi

case "$(uname -s)" in
  MINGW*|MSYS*|CYGWIN*) CP_SEP=";" ;;
  *) CP_SEP=":" ;;
esac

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

CLASSPATH="${ROOT_DIR}/bin${CP_SEP}${ROOT_DIR}/lib/cloudsim-7.0.0-alpha.jar${CP_SEP}${ROOT_DIR}/lib/commons-math3-3.6.1.jar${CP_SEP}${ROOT_DIR}/lib/colt.jar"

java -classpath "${CLASSPATH}" \
     edu.boun.edgecloudsim.applications.continuum.ContinuumMainApp \
     "$CONFIG_FILE" "$EDGE_DEVICES_FILE" "$APPLICATIONS_FILE" "$OUTPUT_DIR" "$ITERATION"

EXIT_CODE=$?
echo "Continuum Simulation finished with exit code: ${EXIT_CODE}"
exit $EXIT_CODE
