#!/usr/bin/env bash
# Small helpers for driving the frame's screens with adb, for device scripts
# and for reproducing reports by hand. Source after env.sh.
#   pf_ui_tap <text|desc|class|text-contains> <value>   taps the first match
#   pf_ui_has <text|desc|class|text-contains> <value>   true when on screen
#   pf_ui_swipe_panel                                  the left-edge swipe
#   pf_ui_scroll_panel                                 scrolls the panel to its end

pf_ui_dir="$(mktemp -d)"
pf_ui_dump() {
    "$ADB" shell uiautomator dump /sdcard/pf-ui.xml >/dev/null 2>&1 || true
    "$ADB" pull /sdcard/pf-ui.xml "$pf_ui_dir/ui.xml" >/dev/null 2>&1
}
pf_ui_tap() {
    local x y
    pf_ui_dump
    read -r x y < <(python3 "$REPO_ROOT/scripts/device/ui_find.py" "$pf_ui_dir/ui.xml" "$1" "$2") || {
        echo "      no view with $1 '$2'" >&2
        return 1
    }
    "$ADB" shell input tap "$x" "$y"
    sleep 1
}
pf_ui_has() {
    pf_ui_dump
    python3 "$REPO_ROOT/scripts/device/ui_find.py" "$pf_ui_dir/ui.xml" "$1" "$2" >/dev/null
}
pf_ui_swipe_panel() {
    local h
    h="$("$ADB" shell dumpsys window displays | grep -o 'cur=[0-9]*x[0-9]*' | head -n 1 | cut -dx -f2)"
    "$ADB" shell input swipe 3 $((h / 2)) 500 $((h / 2)) 300
    sleep 1
}
# pf_ui_scroll_panel: scrolls the settings panel to its end.
pf_ui_scroll_panel() {
    "$ADB" shell input swipe 200 700 200 100 200
    "$ADB" shell input swipe 200 700 200 100 200
    "$ADB" shell input swipe 200 700 200 100 200
    sleep 1
}
