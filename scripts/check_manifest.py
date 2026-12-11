#!/usr/bin/env python3
"""Checks an AndroidManifest.xml (source or merged) against spec section 8.2a.

Usage: check_manifest.py <manifest.xml>   Exit 0 only if every rule holds.
"""
import sys
import xml.etree.ElementTree as ET

ANDROID = "{http://schemas.android.com/apk/res/android}"
P = "android.permission."

REQUIRED_PLAIN = [
    "INTERNET", "ACCESS_NETWORK_STATE", "ACCESS_WIFI_STATE", "CHANGE_WIFI_STATE",
    "CHANGE_NETWORK_STATE", "FOREGROUND_SERVICE", "FOREGROUND_SERVICE_CONNECTED_DEVICE",
    "POST_NOTIFICATIONS", "CAMERA", "WAKE_LOCK",
]
REQUIRED_ATTRS = {
    "NEARBY_WIFI_DEVICES": ("usesPermissionFlags", "neverForLocation"),
    "ACCESS_FINE_LOCATION": ("maxSdkVersion", "32"),
    "ACCESS_COARSE_LOCATION": ("maxSdkVersion", "32"),
}
FORBIDDEN = [
    "READ_EXTERNAL_STORAGE", "WRITE_EXTERNAL_STORAGE", "MANAGE_EXTERNAL_STORAGE",
    "READ_MEDIA_VIDEO", "READ_MEDIA_IMAGES", "READ_MEDIA_AUDIO",
    "ACCESS_BACKGROUND_LOCATION",
    "REQUEST_IGNORE_BATTERY_OPTIMIZATIONS", "FOREGROUND_SERVICE_DATA_SYNC",
]
SERVICE_SUFFIX = ".sharing.TransferService"


def check(path):
    errors = []
    root = ET.parse(path).getroot()
    perms = {}
    for el in root.iter("uses-permission"):
        name = el.get(ANDROID + "name", "")
        if name.startswith(P):
            perms[name[len(P):]] = el

    for name in REQUIRED_PLAIN:
        if name not in perms:
            errors.append(f"missing permission {name}")
    for name, (attr, value) in REQUIRED_ATTRS.items():
        el = perms.get(name)
        if el is None:
            errors.append(f"missing permission {name}")
        elif el.get(ANDROID + attr) != value:
            errors.append(f"{name} must have {attr}=\"{value}\" (found {el.get(ANDROID + attr)!r})")
    for name in FORBIDDEN:
        if name in perms:
            errors.append(f"forbidden permission {name}")

    features = {f.get(ANDROID + "name"): f.get(ANDROID + "required") for f in root.iter("uses-feature")}
    if features.get("android.hardware.wifi") != "true":
        errors.append("android.hardware.wifi must be declared required=true")
    if features.get("android.hardware.camera.any") != "false":
        errors.append("android.hardware.camera.any must be declared required=false")

    services = [s for s in root.iter("service") if s.get(ANDROID + "name", "").endswith(SERVICE_SUFFIX)]
    if not services:
        errors.append("TransferService is not declared")
    for s in services:
        if s.get(ANDROID + "foregroundServiceType") != "connectedDevice":
            errors.append("TransferService foregroundServiceType must be exactly connectedDevice")
    return errors


def main(argv):
    if len(argv) != 2:
        print(__doc__)
        return 2
    errors = check(argv[1])
    for e in errors:
        print("MANIFEST CHECK FAILED:", e)
    if not errors:
        print("manifest check passed")
    return 1 if errors else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
