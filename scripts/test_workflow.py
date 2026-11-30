import pathlib
import yaml

ROOT = pathlib.Path(__file__).resolve().parent.parent
WF = ROOT / ".github" / "workflows" / "android.yml"


def load():
    return yaml.safe_load(WF.read_text(encoding="utf-8"))


def steps():
    return load()["jobs"]["build"]["steps"]


def step_text(s):
    return " ".join(str(v) for v in s.values())


def index_of(needle):
    for i, s in enumerate(steps()):
        if needle in step_text(s):
            return i
    raise AssertionError("no step containing " + needle)


def test_triggers_on_push_to_main():
    on = load().get("on") or load().get(True)
    assert "main" in on["push"]["branches"]


def test_uses_jdk_17():
    assert any(str(s.get("with", {}).get("java-version")) == "17" for s in steps())


def test_core_tests_run_before_assemble():
    assert index_of(":core:test") < index_of("assembleDebug")


def test_manifest_check_runs_before_assemble():
    assert index_of("check_manifest.py") < index_of("assembleDebug")


def test_uploads_debug_apk_artifact():
    i = index_of("upload-artifact")
    s = steps()[i]
    assert s["with"]["name"] == "movora-debug-apk"
    assert "apk" in s["with"]["path"]


def test_sdk_step_looks_up_37_1_platform_and_names_fallback():
    i = index_of("sdkmanager")
    txt = step_text(steps()[i])
    assert "--list" in txt and "android-37" in txt and "2026.04.01" in txt
