import pathlib, subprocess, sys, tempfile

ROOT = pathlib.Path(__file__).resolve().parent.parent
SCRIPT = ROOT / "scripts" / "check_manifest.py"
MANIFEST = ROOT / "app" / "src" / "main" / "AndroidManifest.xml"


def run(text: str) -> subprocess.CompletedProcess:
    with tempfile.NamedTemporaryFile("w", suffix=".xml", delete=False) as f:
        f.write(text)
    return subprocess.run([sys.executable, str(SCRIPT), f.name], capture_output=True, text=True)


def real() -> str:
    return MANIFEST.read_text(encoding="utf-8")


def test_real_manifest_passes():
    r = subprocess.run([sys.executable, str(SCRIPT), str(MANIFEST)], capture_output=True, text=True)
    assert r.returncode == 0, r.stdout + r.stderr


def test_missing_change_wifi_state_fails():
    text = "\n".join(l for l in real().splitlines() if "CHANGE_WIFI_STATE" not in l)
    r = run(text)
    assert r.returncode != 0 and "CHANGE_WIFI_STATE" in (r.stdout + r.stderr)


def test_forbidden_storage_permission_fails():
    text = real().replace("<application", '<uses-permission android:name="android.permission.READ_EXTERNAL_STORAGE"/>\n<application', 1)
    r = run(text)
    assert r.returncode != 0 and "READ_EXTERNAL_STORAGE" in (r.stdout + r.stderr)


def test_fine_location_without_max_sdk_fails():
    text = real().replace(' android:maxSdkVersion="32"', "")
    r = run(text)
    assert r.returncode != 0 and "ACCESS_FINE_LOCATION" in (r.stdout + r.stderr)


def test_coarse_location_without_max_sdk_fails():
    text = real().replace('ACCESS_COARSE_LOCATION" android:maxSdkVersion="32"', 'ACCESS_COARSE_LOCATION"')
    r = run(text)
    assert r.returncode != 0 and "ACCESS_COARSE_LOCATION" in (r.stdout + r.stderr)


def test_service_must_be_connected_device_only():
    text = real().replace('android:foregroundServiceType="connectedDevice"', 'android:foregroundServiceType="connectedDevice|dataSync"')
    assert run(text).returncode != 0
