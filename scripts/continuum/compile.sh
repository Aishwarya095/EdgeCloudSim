#!/bin/sh
SCRIPT_DIR="$(dirname "$(readlink -f "$0")")"
ROOT_DIR="$(readlink -f "$SCRIPT_DIR/../..")"

export PATH="/home/aishwarya/jdk-21/bin:$PATH"
mkdir -p "${ROOT_DIR}/bin"

javac -classpath "${ROOT_DIR}/lib/cloudsim-7.0.0-alpha.jar:${ROOT_DIR}/lib/commons-math3-3.6.1.jar:${ROOT_DIR}/lib/colt.jar" \
      -sourcepath "${ROOT_DIR}/src" \
      "${ROOT_DIR}/src/edu/boun/edgecloudsim/applications/continuum/ContinuumMainApp.java" \
      -d "${ROOT_DIR}/bin"
