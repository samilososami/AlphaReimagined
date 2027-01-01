#!/bin/sh
# ONNX Runtime para iPhone, la misma versión que en Android. Sale del paquete oficial de Microsoft y se comprueba su huella.
set -e; cd "$(dirname "$0")"; V=1.32.0; H=a9150bc2992cbbb6722070da9910e1ffa989a8bfc67bdd5bb8e745ca755641db; D=build/onnx
[ -d "$D/onnxruntime.xcframework" ] && exit 0
mkdir -p "$D"; curl -fsSL --retry 3 -o "$D/ort.zip" "https://api.nuget.org/v3-flatcontainer/microsoft.ml.onnxruntime/$V/microsoft.ml.onnxruntime.$V.nupkg"
echo "$H  $D/ort.zip" | shasum -a 256 -c -
unzip -qoj "$D/ort.zip" runtimes/ios/native/onnxruntime.xcframework.zip LICENSE -d "$D"
unzip -qo "$D/onnxruntime.xcframework.zip" 'onnxruntime.xcframework/Info.plist' 'onnxruntime.xcframework/ios-arm64/*' 'onnxruntime.xcframework/ios-arm64_x86_64-simulator/*' -d "$D"
rm "$D/ort.zip" "$D/onnxruntime.xcframework.zip"
