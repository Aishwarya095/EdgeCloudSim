#!/bin/sh
set -e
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

mkdir -p "${ROOT_DIR}/bin"

CLASSPATH="${ROOT_DIR}/lib/cloudsim-7.0.0-alpha.jar${CP_SEP}${ROOT_DIR}/lib/commons-math3-3.6.1.jar${CP_SEP}${ROOT_DIR}/lib/colt.jar"

javac -classpath "${CLASSPATH}" \
      -sourcepath "${ROOT_DIR}/src" \
      "${ROOT_DIR}/src/edu/boun/edgecloudsim/applications/continuum/ContinuumMainApp.java" \
      "${ROOT_DIR}/src/edu/boun/edgecloudsim/applications/continuum/TestContinuumFuzzyController.java" \
      "${ROOT_DIR}/src/edu/boun/edgecloudsim/applications/continuum/TestContinuumMLPInference.java" \
      -d "${ROOT_DIR}/bin"
