#!/usr/bin/env bash
set -euo pipefail

app=app.echostats
activity=$app/echostats.MainActivity

usage() {
    echo 'Usage: android-performance.sh cold <output> [runs] | reset | capture <output>' >&2
    exit 2
}

case "${1:-}" in
    cold)
        [[ $# == 2 || $# == 3 ]] || usage
        runs=${3:-5}
        [[ $runs =~ ^[1-9][0-9]?$ ]] || usage
        # A new output file keeps two device or build runs from overwriting one another.
        set -o noclobber
        {
            adb shell getprop ro.product.model
            adb shell getprop ro.build.version.sdk
            for ((run = 1; run <= runs; run++)); do
                printf '\nCold launch %s\n' "$run"
                adb shell am force-stop "$app"
                adb shell am start -W -n "$activity"
                sleep 2
            done
        } > "$2"
        ;;
    reset)
        [[ $# == 1 ]] || usage
        adb shell dumpsys gfxinfo "$app" reset >/dev/null
        ;;
    capture)
        [[ $# == 2 ]] || usage
        set -o noclobber
        {
            adb shell dumpsys gfxinfo "$app" framestats
            adb shell dumpsys meminfo "$app"
        } > "$2"
        ;;
    *) usage ;;
esac
