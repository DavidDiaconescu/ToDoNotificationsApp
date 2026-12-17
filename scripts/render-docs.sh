#!/usr/bin/env bash
# Renders every PlantUML diagram in docs/c4 and docs/uml to docs/images/<diagram-name>.png and .svg
# using the plantuml/plantuml Docker image (no local Java/Graphviz needed).
set -euo pipefail
cd "$(dirname "$0")/../docs"
mkdir -p images
for format in png svg; do
  docker run --rm -v "$PWD:/data" plantuml/plantuml -t"$format" -failfast2 -o /data/images "/data/c4/*.puml" "/data/uml/*.puml"
done
ls images
