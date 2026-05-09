#!/bin/bash
# Run this on your Oracle VPS
# Requirements: Java 11+, Maven, internet access
# Usage: ./run.sh [output-directory]

set -e

OUT=${1:-.}
JAR="target/osrs-exporter-1.0-shaded.jar"

echo "=== Building osrs-exporter ==="
mvn -q package -DskipTests

echo "=== Running exporter ==="
java -Xmx512m -jar "$JAR" "$OUT"

echo "=== Done. player.gltf is in: $OUT ==="
echo ""
echo "Now serve it alongside osrs_3d.html and add this to the Three.js script:"
echo ""
echo "  import { GLTFLoader } from 'three/examples/jsm/loaders/GLTFLoader.js';"
echo "  new GLTFLoader().load('player.gltf', g => {"
echo "    g.scene.scale.setScalar(1);"
echo "    char = g.scene;"
echo "    scene.add(char);"
echo "  });"
