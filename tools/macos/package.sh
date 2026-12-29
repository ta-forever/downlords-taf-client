#!/bin/zsh
# Builds TAF.app and the archive the client downloads to update itself. Run on an Apple silicon Mac, with JAVA_HOME
# set to a JDK that can run Gradle (19 or 20), and a JDK 21, which compiles the client and is put into the application.
# The JDK 21 is taken from JAVA_HOME_21_ARM64, or else from the ones installed on this Mac:
#   tools/macos/package.sh 2026.12.28
# Result: build/macos/tafclient_macos_arm64_<version>.zip. It must not be a .tar.gz: Linux clients on the pre-release
# channel update to the first .tar.gz of the release. Publish it with its .sig (tools/SignUpdate.java) and put
# its address in macUrl of the client configuration.
set -e
version="${1:?usage: tools/macos/package.sh <version>}"
: "${JAVA_HOME:?JAVA_HOME is not set}"
jdk21="${JAVA_HOME_21_ARM64:-$(/usr/libexec/java_home -v 21)}"
if ! grep -q '^JAVA_VERSION="21[."]' "$jdk21/release"; then
  echo "Not a JDK 21: $jdk21" >&2
  exit 1
fi
here="${0:A:h}"
root="${here:h:h}"
out="$root/build/macos"
app="$out/TAF.app"
cd "$root"

# A clean native folder, so that nothing built for another platform ends up in the application
rm -rf build/resources/native build/install "$out"
./gradlew -Pversion="$version" installDist

mkdir -p "$app/Contents/MacOS" "$app/Contents/Resources"
sed "s/@VERSION@/$version/" "$here/Info.plist" > "$app/Contents/Info.plist"
cp "$here/launcher.sh" "$app/Contents/MacOS/TAF"
chmod +x "$app/Contents/MacOS/TAF"
# The client only starts if this folder is named "lib", as in the other releases
cp -R build/install/downlords-faf-client "$app/Contents/Resources/lib"
# The separate tools stay apart: mixed into "lib" they keep the client from starting
cp -R build/resources/native "$app/Contents/Resources/native"
cp LICENSE "$app/Contents/Resources/"

iconset="$out/TAF.iconset"
mkdir "$iconset"
for size in 16 32 128 256; do
  sips -z $size $size src/media/appicon/256.png --out "$iconset/icon_${size}x${size}.png" >/dev/null
done
iconutil -c icns "$iconset" -o "$app/Contents/Resources/TAF.icns"
rm -rf "$iconset"

# Java without the developer tools
java_modules=$("$jdk21/bin/java" --list-modules | cut -d@ -f1 \
  | grep -vE '^jdk\.(attach|compiler|editpad|hotspot\.agent|incubator.*|internal\.(ed|jvmstat|le|opt|vm.*)|jartool|javadoc|jcmd|jconsole|jdeps|jdi|jdwp\.agent|jlink|jpackage|jshell|jstatd)$' \
  | paste -sd, -)
"$jdk21/bin/jlink" --add-modules "$java_modules" --strip-debug --no-man-pages --no-header-files \
  --compress=2 --output "$app/Contents/Resources/java"
# macOS shows its own dialogs (choosing a file) in a language declared here, otherwise in English
for language in en fr de es it nl pt pl ru cs ko ca uk tr he zh-Hans; do
  mkdir "$app/Contents/Resources/java/bin/$language.lproj"
  echo '"CFBundleName" = "TAF";' > "$app/Contents/Resources/java/bin/$language.lproj/InfoPlist.strings"
done

archive="$out/tafclient_macos_arm64_$version.zip"
ditto -c -k --norsrc --keepParent "$app" "$archive"
echo "Done: $archive"
