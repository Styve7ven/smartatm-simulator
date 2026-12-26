#!/usr/bin/env bash
# Package the already validated Linux app image. No Maven rebuild or installation.
set -euo pipefail

if [[ "$(uname -s)" != "Linux" || "$(uname -m)" != "x86_64" ]]; then
    echo "This build script targets Linux x86_64." >&2
    exit 1
fi

desktop_dir="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd -P)"
cd "$desktop_dir"

for tool in jpackage dpkg-deb dpkg fakeroot tar sha256sum; do
    if ! command -v "$tool" >/dev/null 2>&1; then
        echo "Required build tool not found: $tool" >&2
        exit 1
    fi
done

if [[ "$(dpkg --print-architecture)" != "amd64" ]]; then
    echo "This Debian package is intended for amd64." >&2
    exit 1
fi

jpackage_version="$(jpackage --version)"
if [[ ! "$jpackage_version" =~ ^21([.+-]|$) ]]; then
    echo "JDK 21 jpackage is required (found $jpackage_version)." >&2
    exit 1
fi

app_name="SmartATM"
package_name="smartatm"
package_release="1"
app_image="$desktop_dir/target/packaging/app-image/$app_name"
output_dir="$desktop_dir/target/packaging/deb"

if [[ ! -x "$app_image/bin/$app_name" ||
      ! -f "$app_image/lib/app/$app_name.cfg" ||
      ! -f "$app_image/lib/runtime/lib/modules" ]]; then
    echo "Validated Linux app image not found: $app_image" >&2
    echo "Run and validate build-app-image-linux.sh first." >&2
    exit 1
fi

shopt -s nullglob
app_jars=("$app_image/lib/app"/smartatm-desktop-*.jar)
if (( ${#app_jars[@]} != 1 )); then
    echo "Expected exactly one SmartATM application JAR in the app image." >&2
    exit 1
fi

main_jar="$(basename -- "${app_jars[0]}")"
app_version="${main_jar#smartatm-desktop-}"
app_version="${app_version%.jar}"
app_version="${app_version%-SNAPSHOT}"
if [[ ! "$app_version" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]]; then
    echo "Expected a numeric major.minor.patch version (found $app_version)." >&2
    exit 1
fi

# Remains optional for local builds; use a real public maintainer email for release.
maintainer_options=()
if [[ -n "${SMARTATM_DEB_MAINTAINER:-}" ]]; then
    maintainer_options=(--linux-deb-maintainer "$SMARTATM_DEB_MAINTAINER")
fi

mkdir -p "$output_dir"
build_dir="$(mktemp -d "$output_dir/.build.XXXXXX")"
trap 'rm -rf -- "$build_dir"' EXIT
# Do not install anything or run jpackage as root.

# JavaFX GTK/GL libraries in dependency JARs may not be visible to jpackage's
# automatic native dependency scan. Declare the additional GUI dependencies.
gui_dependencies="libgtk-3-0t64 | libgtk-3-0, libgl1, xdg-utils"

jpackage \
    --type deb \
    --name "$app_name" \
    --app-image "$app_image" \
    --dest "$build_dir" \
    --app-version "$app_version" \
    --description "SmartATM Simulator - educational ATM demonstration" \
    --vendor "Styve Ndabo" \
    --install-dir /opt \
    --linux-package-name "$package_name" \
    --linux-app-release "$package_release" \
    --linux-app-category utils \
    --linux-menu-group Utility \
    --linux-shortcut \
    --linux-package-deps "$gui_dependencies" \
    "${maintainer_options[@]}"

packages=("$build_dir"/*.deb)
if (( ${#packages[@]} != 1 )); then
    echo "Expected exactly one generated Debian package." >&2
    exit 1
fi

package="${packages[0]}"
expected_version="$app_version-$package_release"
if [[ "$(dpkg-deb -f "$package" Package)" != "$package_name" ||
      "$(dpkg-deb -f "$package" Version)" != "$expected_version" ||
      "$(dpkg-deb -f "$package" Architecture)" != "amd64" ]]; then
    echo "Unexpected Debian package metadata." >&2
    dpkg-deb --info "$package" >&2
    exit 1
fi

# Inspect the archive without installing it and require the key payload files.
manifest="$build_dir/payload.txt"
dpkg-deb --fsys-tarfile "$package" | tar -tf - > "$manifest"
for expected in '/bin/SmartATM$' '/lib/runtime/lib/modules$' '\.desktop$'; do
    if ! grep -Eq "$expected" "$manifest"; then
        echo "Missing expected package payload (pattern: $expected)." >&2
        exit 1
    fi
done

filename="${package_name}_${expected_version}_amd64.deb"
final_package="$output_dir/$filename"
mv -f -- "$package" "$final_package"
(
    cd "$output_dir"
    sha256sum "$filename" > "$filename.sha256"
)

printf '\nDebian installer: %s\n' "$final_package"
printf 'SHA-256 file: %s.sha256\n' "$final_package"
dpkg-deb -f "$final_package" Package Version Architecture Depends Maintainer
du -h "$final_package"
