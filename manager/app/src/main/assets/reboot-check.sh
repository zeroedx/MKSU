# shellcheck shell=busybox
# Read-only. Arguments: adb directory, then module IDs toggled by the manager.
base=$1
shift
cd "$base" || exit 1
[ -r modules ] && [ -x modules ] || exit 1

report() { printf '%s %s\n' "$id" "$1"; }

# Visit both sides so removal of an early hook is detected too.
inspect() {
    dir=$1
    peer=$2
    [ -d "$dir" ] || return 0
    if [ -L "$dir" ] || [ ! -r "$dir" ]; then report unknown; return; fi
    # The bundled BusyBox ash supports NUL-delimited read, unlike dash.
    # shellcheck disable=SC3045
    (
        cd "$dir" || { report unknown; exit; }
        find . -path ./webroot -prune -o ! -type d -print0 || printf './!error\0'
    ) | while IFS= read -r -d '' path; do
        file=$dir/$path
        case "$path" in
            ./!error) report unknown; continue ;;
            ./module.prop|./update|./disable|./remove) continue ;;
        esac
        if [ -L "$file" ] || [ ! -f "$file" ]; then report unknown; continue; fi
        if [ -n "$peer" ] && [ -f "$peer/$path" ]; then
            cmp -s "$file" "$peer/$path" && continue
            [ "$?" = 1 ] || report unknown
        fi
        case "$path" in
            ./preinit/*|./initrc/*.rc) report early ;;
            */boot.img|*/init_boot.img|*/vendor_boot.img|*/dtbo.img) report image ;;
            *.rc) report unknown ;;
            *.ko|*.ko.*) report kernel ;;
            ./sepolicy.rule) [ "$dir" = "$live" ] && report policy ;;
            *.sh)
                # Look for boot or kernel dependencies without executing module code.
                grep -Eq '(/by-name/(boot|init_boot|vendor_boot|dtbo)|/proc/cmdline|(^|[^[:alnum:]_])(insmod|rmmod|modprobe|flash_image|magiskboot)([^[:alnum:]_]|$))' "$file"
                case $? in
                    0) report kernel ;;
                    1) grep -Eq '(^|[[:space:]])(eval|exec|source|sh|\.)[[:space:]]' "$file" && report unknown ;;
                    *) report unknown ;;
                esac ;;
            ./system.prop|./system/*|./vendor/*|./product/*|./system_ext/*|./README*|./LICENSE*|./skip_mount) ;;
            *) report unknown ;;
        esac
    done
}

for live in modules/*; do
    [ -d "$live" ] || continue
    id=${live##*/}
    staged=modules_update/$id
    mode=
    for changed in "$@"; do
        if [ "$changed" = "$id" ]; then mode=toggle; break; fi
    done
    if [ -e "$live/remove" ]; then
        mode=remove
    elif [ -e "$live/update" ]; then
        mode=${mode:-update}
    fi
    [ -n "$mode" ] || continue
    case "$id" in *[!a-zA-Z0-9._-]*) printf '? unknown\n'; continue ;; esac
    report soft
    if [ -L "$live" ] || [ -L "$staged" ]; then report unknown; continue; fi
    props=$live/module.prop
    if [ "$mode" != remove ] && [ -e "$live/update" ]; then
        if [ ! -d "$staged" ]; then report unknown; continue; fi
        props=$staged/module.prop
        if [ "$mode" = update ]; then
            inspect "$live" "$staged"
            inspect "$staged" "$live"
        else
            inspect "$live" ""
            inspect "$staged" ""
        fi
    else
        inspect "$live" ""
    fi
    if [ ! -f "$props" ] || [ ! -r "$props" ]; then
        report unknown
    elif grep -Eq '^mksuReboot=full[[:space:]]*$' "$props"; then
        report declared
    elif grep -Eq '^metamodule=1[[:space:]]*$' "$props"; then
        report unknown
    fi
done
exit 0
