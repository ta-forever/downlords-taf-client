#!/bin/zsh
# Starts the client from TAF.app, with the settings of downlords-taf-client.install4j
bundle="${0:A:h:h:h}"
cd "$bundle/Contents/Resources" || exit 1
# JNA has to come first on the classpath; its version is left to the build
jna=(lib/jna-[0-9]*.jar(N))
exec java/bin/java -Xdock:name=TAF -Xdock:icon=TAF.icns \
  -Dtaf.appBundle="$bundle" \
  -DnativeDir=native -Dprism.dirtyopts=false -Dprism.forceGPU=true \
  -Xmx1024m -XX:+UseG1GC -XX:ConcGCThreads=1 -XX:ParallelGCThreads=1 \
  -XX:+HeapDumpOnOutOfMemoryError -XX:HeapDumpPath="$HOME/.taforever/logs" \
  -javaagent:lib/webview-patch.jar \
  -cp "${(j.:.)jna}:lib/*" com.faforever.client.Main "$@"
