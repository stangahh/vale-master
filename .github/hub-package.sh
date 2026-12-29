#!/usr/bin/env bash
# Builds a pushed commit with the Plugin Hub's own packager, which checks what our Gradle build doesn't
# (banned APIs, LICENSE, icon, properties). Run it in an empty folder. Needs Java 11, git and zstd.
#   hub-package.sh <https clone url> <commit>
set -euo pipefail
url=https://github.com/runelite/plugin-hub-tooling/releases/download/v8/bundle.tar.zst
# as printed by runelite/plugin-hub's own build
sum=cb470802f0377bfcc4cb7d44fd5cc96569a8680eaa2f3b5d2a45ea15c903ec11

curl -sSLf --retry 4 -o bundle.tar.zst "$url"
echo "$sum  bundle.tar.zst" | sha256sum -c -
tar xf bundle.tar.zst
git clone -q --depth 1 https://github.com/runelite/plugin-hub.git plugin-hub
grep -q "$url" plugin-hub/.github/workflows/build.yml ||
    echo "::warning::The Plugin Hub uses a newer packager: update url and sum in .github/hub-package.sh"
printf 'repository=%s\ncommit=%s\n' "$1" "$2" > plugin-hub/plugins/vale-master
# the packager reads the entry's git history
git -C plugin-hub add plugins/vale-master
git -C plugin-hub -c user.name=ci -c user.email=ci@invalid commit -qm ci --allow-empty
./prepare.sh
# PACKAGE_IS_PR skips the upload setup, which needs the Hub's credentials
PACKAGE_IS_PR=true FORCE_BUILD=vale-master java -cp package.jar net.runelite.pluginhub.packager.Packager
