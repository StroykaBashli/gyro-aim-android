"""Guard against regressions that previously broke the app on real devices."""
import re
import sys

MANIFEST = "/home/nikvaisis/gyro-mod/GyroAim/AndroidManifest.xml"
CONFIG = "/home/nikvaisis/gyro-mod/GyroAim/res/xml/accessibility_service_config.xml"
SRC = "/home/nikvaisis/gyro-mod/GyroAim/src/com/gyroaim"
RES = "/home/nikvaisis/gyro-mod/GyroAim/res"

errors = []
m = open(MANIFEST).read()
c = open(CONFIG).read()

if 'android:name=".GyroAimService"' not in m:
    errors.append("Accessibility service missing")
svc = re.search(r'<service\s+android:name="\.GyroAimService".*?/>', m, re.S)
if svc:
    block = svc.group(0)
    if 'android:exported="true"' not in block:
        errors.append("GyroAimService must be exported=true")
    if 'android.permission.BIND_ACCESSIBILITY_SERVICE' not in block:
        errors.append("GyroAimService missing BIND_ACCESSIBILITY_SERVICE permission")
if 'android:canPerformGestures="true"' not in c:
    errors.append("canPerformGestures must be true")
if 'android:canRetrieveWindowContent="true"' not in c:
    errors.append("canRetrieveWindowContent must be true")
if 'com.mojang.minecraftpe' in m:
    errors.append("Official package must not be hardcoded as a dependency")
if 'android.permission.HIGH_SAMPLING_RATE_SENSORS' not in m:
    errors.append("HIGH_SAMPLING_RATE_SENSORS permission missing")
code = re.search(r'android:versionCode="(\d+)"', m)
name = re.search(r'android:versionName="([^"]+)"', m)
if not code or not name:
    errors.append("versionCode/versionName missing")

# Every R.id.<name> used in Java must be declared in a layout resource
import glob
ids = set()
for path in glob.glob(RES + "/layout/*.xml"):
    ids.update(re.findall(r'@\+id/([A-Za-z0-9_]+)', open(path).read()))
for path in glob.glob(SRC + "/*.java"):
    for used in re.findall(r'R\.id\.([A-Za-z0-9_]+)', open(path).read()):
        if used not in ids:
            errors.append("Missing layout id R.id.%s (used in %s)" % (used, path.split("/")[-1]))

ov = open(SRC + "/OverlayService.java").read()
for forbidden, why in [
    ("startAutoCalibration", "auto-calibration must never run on launch/in game"),
    ("collectAutoCalibration", "auto-calibration must never run on launch/in game"),
    ("updateSlowDrift", "automatic drift calibration must never run in game"),
]:
    if forbidden in ov:
        errors.append("Forbidden calibration code: %s (%s)" % (forbidden, why))
for path in glob.glob(SRC + "/*.java"):
    if path.endswith("DiagnosticsActivity.java"):
        continue
    if path.endswith("OverlayService.java"):
        continue
    if "requestCalibration" in open(path).read():
        errors.append("Calibration entry outside Diagnostics: " + path.split("/")[-1])

# No stale in-game calibration hints in UI strings
for path in glob.glob(RES + "/layout/*.xml") + glob.glob(SRC + "/*.java"):
    text = open(path).read()
    for stale in ("двойной тап — калибровка", "2x-калибр"):
        if stale in text:
            errors.append("Stale calibration hint %r in %s" % (stale, path.split("/")[-1]))

if errors:
    print("INVARIANT FAILURES:")
    for e in errors:
        print(" -", e)
    sys.exit(1)
print("Manifest/config invariants: OK (v%s, code %s)" % (name.group(1), code.group(1)))
