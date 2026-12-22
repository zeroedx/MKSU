#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")/../../../.."
root=$(mktemp -d)
trap 'rm -rf "$root"' EXIT
check() {
    ASH_STANDALONE=1 userspace/ksud/bin/x86_64/busybox sh -c \
        "$(cat manager/app/src/main/assets/reboot-check.sh)" check "$root" "$@"
}
live=$root/modules/test
stage=$root/modules_update/test
mkdir -p "$live" "$stage/webroot"
touch "$live/module.prop" "$stage/module.prop"
[[ -z $(check) ]]
touch "$live/update"
echo 'echo ok' > "$stage/service.sh"
[[ $(check) == 'test soft' ]]
echo 'insmod example.ko' > "$stage/service.sh"
[[ $(check) == *'test kernel'* ]]
rm "$stage/service.sh"
odd_name=$'driver name\nsecond line.ko'
touch "$stage/$odd_name"
[[ $(check) == *'test kernel'* ]]
rm "$stage/$odd_name"
touch "$stage/driver.ko"
[[ $(check) == *'test kernel'* ]]
touch "$live/driver.ko" "$stage/webroot/page.html"
[[ $(check) == 'test soft' ]]
mkdir "$live/initrc"
touch "$live/initrc/module.rc"
[[ $(check) == *'test early'* ]]
mkdir "$stage/initrc"
touch "$stage/initrc/module.rc"
[[ $(check) == 'test soft' ]]
touch "$live/sepolicy.rule"
[[ $(check) == *'test policy'* ]]
rm "$live/update"
[[ -z $(check) ]]
[[ $(check test) == *'test early'* ]]
touch "$live/remove"
[[ $(check) == *'test early'* ]]
rm "$live/remove"
[[ -z $(check) ]]
mkdir -p "$stage/preinit" "$root/modules/missing"
touch "$stage/preinit/preinit.conf" "$live/update" "$root/modules/missing/update"
result=$(check)
[[ $result == *'test early'* && $result == *'missing unknown'* ]]
echo 'mksuReboot=full' > "$stage/module.prop"
[[ $(check) == *'test declared'* ]]
touch "$stage/boot.img"
[[ $(check) == *'test image'* ]]
echo 'Smart reboot checks passed'
