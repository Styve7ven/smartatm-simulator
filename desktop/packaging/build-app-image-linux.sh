#!/usr/bin/env bash
# Build the Linux desktop app image, not the installer or backend.
# Run from any directory. Maven clean recreates desktop/target.
set -euo pipefail

if [[ "$(uname -s)" != "Linux" || "$(uname -m)" != "x86_64" ]]; then
    echo "This build script targets Linux x86_64." >&2
    exit 1
fi

desktop_dir="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd -P)"
cd "$desktop_dir"

for tool in mvn jpackage; do
    if ! command -v "$tool" >/dev/null 2>&1; then
        echo "Required build tool not found: $tool" >&2
        exit 1
    fi
done

jpackage_version="$(jpackage --version)"
if [[ ! "$jpackage_version" =~ ^21([.+-]|$) ]]; then
    echo "JDK 21 jpackage is required (found $jpackage_version)." >&2
    exit 1
fi

target_dir="$desktop_dir/target"
input_dir="$target_dir/packaging/input"
output_dir="$target_dir/packaging/app-image"
app_name="SmartATM"

# Keep the ordinary Maven tests enabled, and copy only runtime dependencies.
# The separate JARs preserve JavaFX native resources and Ikonli service metadata.
mvn -B clean package \
    org.apache.maven.plugins:maven-dependency-plugin:3.8.1:copy-dependencies \
    -DincludeScope=runtime \
    -DincludeTypes=jar \
    "-DoutputDirectory=$input_dir"

shopt -s nullglob
app_jars=("$target_dir"/smartatm-desktop-*.jar)
if (( ${#app_jars[@]} != 1 )); then
    echo "Expected exactly one smartatm-desktop application JAR in target/." >&2
    exit 1
fi

native_jars=("$input_dir"/javafx-graphics-*-linux.jar)
if (( ${#native_jars[@]} == 0 )); then
    echo "No Linux x86_64 JavaFX graphics JAR found in the runtime dependencies." >&2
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

mkdir -p "$input_dir" "$output_dir"
cp -- "${app_jars[0]}" "$input_dir/$main_jar"

# Keep a broad Java SE runtime for the non-modular MVP, including modules
# used by native integrations, locale support, charset support, and TLS.
runtime_modules="java.se,jdk.unsupported,jdk.crypto.ec,jdk.localedata,jdk.charsets,jdk.zipfs,jdk.management"

jpackage \
    --type app-image \
    --name "$app_name" \
    --app-version "$app_version" \
    --description "SmartATM Simulator - educational ATM demonstration" \
    --vendor "Styve Ndabo" \
    --input "$input_dir" \
    --dest "$output_dir" \
    --main-jar "$main_jar" \
    --main-class com.smartatm.desktop.SmartATMLauncher \
    --add-modules "$runtime_modules"

launcher="$output_dir/$app_name/bin/$app_name"
runtime="$output_dir/$app_name/lib/runtime"
if [[ ! -x "$launcher" || ! -f "$runtime/lib/modules" ]]; then
    echo "Packaging completed without the expected launcher or runtime image." >&2
    exit 1
fi

printf '\nLinux app image: %s\n' "$output_dir/$app_name"
printf 'Launcher: %s\n' "$launcher"
printf 'Bundled runtime: %s\n' "$runtime"
du -sh "$output_dir/$app_name"
