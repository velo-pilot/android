#!/usr/bin/env bash
# Renders the operator logos that the station logos map layer draws (StationLogosLayer) into PNGs.
# PNG instead of vector drawables: the SNCF logo has gradients, and the layer needs bitmaps anyway.
# Needs rsvg-convert.
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")"
for svg in *.svg; do
	rsvg-convert -h 96 "$svg" -o "../../OsmAnd/res/drawable-nodpi/station_logo_${svg%.svg}.png"
done
