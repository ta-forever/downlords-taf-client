#!/bin/sh
# Installs an update of TAF.app once the running client has ended. Started by MacAppUpdater.
# Arguments: pid of the client, installed application, unpacked new application, marker removed by a version that starts
pid="$1"
app="$2"
new="$3"
marker="$4"
previous="$app.previous"
staging=$(dirname "$new")
: "${TAF_QUIT_TIMEOUT:=120}"
: "${TAF_START_TIMEOUT:=120}"
: "${TAF_OPEN:=/usr/bin/open -n}"

cleanup() {
  rm -rf "$staging"
}

i=0
while kill -0 "$pid" 2>/dev/null; do
  if [ "$i" -ge "$TAF_QUIT_TIMEOUT" ]; then
    echo "The client did not quit, nothing was changed"
    cleanup
    exit 1
  fi
  sleep 1
  i=$((i + 1))
done

rm -rf "$previous"
if ! mv "$app" "$previous"; then
  echo "Could not set the installed version aside, nothing was changed"
  cleanup
  $TAF_OPEN "$app"
  exit 1
fi
touch "$marker"
if ! mv "$new" "$app"; then
  echo "Could not install the new version, putting the previous one back"
  mv "$previous" "$app"
  rm -f "$marker"
  cleanup
  $TAF_OPEN "$app"
  exit 1
fi
cleanup

# True while any process of the installed application is alive
running() {
  # The launcher runs java with relative paths, only -Dtaf.appBundle names the application
  ps -axww -o command= | grep -F -e "-Dtaf.appBundle=$app -" -e "$app/Contents/" | grep -v -e grep -e apply-update >/dev/null
}

$TAF_OPEN "$app"
i=0
while [ -e "$marker" ] && [ "$i" -lt "$TAF_START_TIMEOUT" ]; do
  sleep 1
  i=$((i + 1))
  # The application gets a few seconds to appear, then ending without removing the marker is a failed start
  if [ "$i" -ge 15 ] && ! running; then
    break
  fi
done

if [ ! -e "$marker" ]; then
  echo "Update installed, the previous version is in $previous"
elif running; then
  # Slow, or waiting for the network: do not pull the application from under it
  rm -f "$marker"
  echo "The new version is running but has not finished starting, the previous version is in $previous"
else
  echo "The new version did not start, putting the previous one back"
  rm -rf "$app"
  mv "$previous" "$app"
  rm -f "$marker"
  $TAF_OPEN "$app"
  exit 1
fi
