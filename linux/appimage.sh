#!/bin/bash
# Pack the application folder made by jpackage into an AppImage, a single file that runs without being installed. GTK,
# OpenGL and the sound library are taken from the system. Runs from any folder after the build of the module:
# linux/appimage.sh [folder of the application] [folder for the result]
# Needs curl and desktop-file-validate. Downloads the tools of the AppImage project, in versions that are named here.
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
app="${1:-$root/linux/target/release/Cyberduck}"
dest="${2:-$root/linux/target/release}"

tool_version=1.9.1
runtime_version=20251108
arch="$(uname -m)"
case "$arch" in
    x86_64)
        tool_sum=ed4ce84f0d9caff66f50bcca6ff6f35aae54ce8135408b3fa33abfc3cb384eb0
        runtime_sum=2fca8b443c92510f1483a883f60061ad09b46b978b2631c807cd873a47ec260d
        ;;
    aarch64)
        tool_sum=f0837e7448a0c1e4e650a93bb3e85802546e60654ef287576f46c71c126a9158
        runtime_sum=00cbdfcf917cc6c0ff6d3347d59e0ca1f7f45a6df1a428a0d6d8a78664d87444
        ;;
    *)
        echo "No AppImage is made for $arch" >&2
        exit 1
        ;;
esac

version="$(sed -n 's/^java-options=-Djpackage\.app-version=//p' "$app/lib/app/Cyberduck.cfg")"
if [ -z "$version" ]; then
    echo "No version found in $app" >&2
    exit 1
fi
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT

download() {
    curl --fail --silent --show-error --location --retry 5 --output "$2" "$1"
    echo "$3  $2" | sha256sum --check --quiet -
}
download "https://github.com/AppImage/appimagetool/releases/download/$tool_version/appimagetool-$arch.AppImage" "$work/appimagetool" "$tool_sum"
# The part of the file that mounts the rest and starts it. The tool would download the newest one.
download "https://github.com/AppImage/type2-runtime/releases/download/$runtime_version/runtime-$arch" "$work/runtime" "$runtime_sum"
chmod +x "$work/appimagetool"

dir="$work/AppDir"
mkdir -p "$dir/usr/lib" "$dir/usr/share/doc/cyberduck"
cp -a "$app" "$dir/usr/lib/cyberduck"
cp "$root/LICENSE.txt" "$dir/usr/share/doc/cyberduck/"
cp "$root/cyberduck-application.png" "$dir/cyberduck.png"
ln -s cyberduck.png "$dir/.DirIcon"
sed -e 's/APPLICATION_LAUNCHER/cyberduck/' -e 's/APPLICATION_ICON/cyberduck/' "$root/setup/linux/Cyberduck.desktop" > "$dir/cyberduck.desktop"
desktop-file-validate "$dir/cyberduck.desktop"
cat > "$dir/AppRun" <<'RUN'
#!/bin/sh
# Set by the runtime. A shell started from the application, such as zsh, would take it as its own name.
unset ARGV0
exec "$(dirname "$(readlink -f "$0")")/usr/lib/cyberduck/bin/Cyberduck" "$@"
RUN
chmod 755 "$dir/AppRun"

mkdir -p "$dest"
file="$(cd "$dest" && pwd)/cyberduck-$version-$arch.AppImage"
rm -f "$file"
# The tool is an AppImage too. Do not depend on FUSE to run it.
ARCH="$arch" VERSION="$version" APPIMAGE_EXTRACT_AND_RUN=1 "$work/appimagetool" --no-appstream --runtime-file "$work/runtime" "$dir" "$file"
echo "$file"
