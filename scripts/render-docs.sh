#!/usr/bin/env bash
# Renders every PlantUML diagram in docs/c4 and docs/uml to docs/images/<diagram-name>.png
# using the plantuml/plantuml Docker image (no local Java/Graphviz needed).
set -euo pipefail
cd "$(dirname "$0")/../docs"
mkdir -p images
docker run --rm -v "$PWD:/data" plantuml/plantuml -tpng -failfast2 -o /data/images "/data/c4/*.puml" "/data/uml/*.puml"
ls images
