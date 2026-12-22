#!/bin/sh
# Layout report of the widget, from the Dev build on the connected phone (see DevReport.kt).
# Arguments are passed as extras, for example:
#   tools/layout-report.sh                                   every combination, only problems
#   tools/layout-report.sh layout=disc,cover size=L all=true
#   tools/layout-report.sh detail=big_play/poster/L/long_title
#   tools/layout-report.sh small=true w=401 h=90
#   tools/layout-report.sh png=true state=resume   also pulls the images into ./report-png/
set -e
PKG=io.github.francescoborri.giradischi.dev
extras=""
for a in "$@"; do extras="$extras --es ${a%%=*} ${a#*=}"; done
adb logcat -c
adb shell am broadcast --include-stopped-packages \
    -n "$PKG/io.github.francescoborri.giradischi.DevReport" $extras >/dev/null
# Wait for the end of the report (at most about a minute), then print it.
i=0
while [ $i -lt 60 ]; do
    if adb logcat -d -s GiradischiReport:I | grep -q "REPORT done\|REPORT FAILED"; then break; fi
    sleep 1; i=$((i + 1))
done
adb logcat -d -s GiradischiReport:I -v raw | grep -v "^--------- beginning"
# Images, when asked for: pulled from the app's cache into ./report-png/.
case " $* " in *" png=true "*)
    rm -rf report-png && mkdir report-png
    for f in $(adb shell run-as $PKG ls cache/report); do
        adb exec-out run-as $PKG cat "cache/report/$f" > "report-png/$f"
    done
    echo "Images in report-png/" ;;
esac
