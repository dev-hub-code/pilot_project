#!/usr/bin/env bash
# Releases the Android app: raises its version, builds the signed APK, and writes android.json (version, size, SHA-256,
# notes) and assetlinks.json next to it in android/build/release/. With --publish they go to the server, where the
# website offers the APK for download and installed apps find the update.
#
#   android/release.sh 0.2.0 --note "Support requests in the app" [--note …] [--required] [--publish]
#
#   --required  versions older than this one must update before they can be used (a breaking API change, a security
#               fix). Without it, installed apps offer the update and can put it off.
#   --publish   copy the release to the server (/opt/sealease/downloads). The APK goes first and the description last,
#               so nobody is offered a file that is not there yet.
#
# Needs .secrets/android-release.properties (see app/build.gradle.kts). First time only, create the key (keep the
# file and both passwords backed up: without them no update can ever be installed over the app people have):
#   keytool -genkeypair -v -keystore ~/sealease-release.jks -alias sealease -keyalg RSA -keysize 4096 -validity 10000
# Commit android/version.properties after a release, so the next one counts on from it.
set -euo pipefail
cd "$(dirname "$0")"

usage() { sed -n '2,13p' "$0" | sed 's/^# \{0,1\}//'; exit 1; }
[[ $# -ge 1 ]] || usage
name=$1; shift
[[ $name =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]] || { echo "The version name looks like 1.2.3, not '$name'." >&2; exit 1; }
notes=(); required=false; publish=false
while [[ $# -gt 0 ]]; do
  case $1 in
    --note) [[ $# -ge 2 ]] || usage; notes+=("$2"); shift 2 ;;
    --required) required=true; shift ;;
    --publish) publish=true; shift ;;
    *) usage ;;
  esac
done

signing=../.secrets/android-release.properties
[[ -f $signing ]] || { echo "No release key settings at .secrets/android-release.properties: see the top of this script." >&2; exit 1; }
store=$(grep '^storeFile=' "$signing" | cut -d= -f2-)
[[ -f $store ]] || { echo "The keystore $store (storeFile in $signing) is not there." >&2; exit 1; }

prop() { grep "^$1=" version.properties | cut -d= -f2-; }
code=$(( $(prop VERSION_CODE) + 1 ))
min=$(prop MIN_VERSION_CODE || true); min=${min:-1}
$required && min=$code
echo "Releasing $name (versionCode $code; versions below $min must update)"

# Build with the new version first; version.properties changes only once the build has worked.
backup=$(mktemp); cp version.properties "$backup"
trap 'cp "$backup" version.properties; rm -f "$backup"' ERR
{
  sed -n '1,/^VERSION_CODE=/{/^VERSION_CODE=/d;p}' version.properties
  echo "VERSION_CODE=$code"
  echo "VERSION_NAME=$name"
  echo "MIN_VERSION_CODE=$min"
} > version.properties.new
mv version.properties.new version.properties
./gradlew -q clean assembleRelease
trap - ERR; rm -f "$backup"

apk=app/build/outputs/apk/release/app-release.apk
[[ -f $apk ]] || { echo "No signed APK at $apk: check the signing settings." >&2; exit 1; }
sdk=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$(sed -n 's/^sdk.dir=//p' local.properties)}}
apksigner=$(ls -d "$sdk"/build-tools/*/apksigner | sort -V | tail -1)
certs=$("$apksigner" verify --print-certs "$apk")
fingerprint=$(sed -n 's/.*certificate SHA-256 digest: //p' <<<"$certs" | head -1 | sed 's/../&:/g; s/:$//' | tr a-f A-F)
[[ -n $fingerprint ]] || { echo "Could not read the APK's signing certificate." >&2; exit 1; }

out=build/release
rm -rf "$out"; mkdir -p "$out"
cp "$apk" "$out/sealease.apk"
NAME=$name CODE=$code MIN=$min FINGERPRINT=$fingerprint python3 - "$out" "${notes[@]}" <<'PY'
import hashlib, json, os, sys
from datetime import datetime, timezone
out, notes = sys.argv[1], sys.argv[2:]
apk = os.path.join(out, "sealease.apk")
data = open(apk, "rb").read()
release = {
    "versionCode": int(os.environ["CODE"]), "versionName": os.environ["NAME"], "minVersionCode": int(os.environ["MIN"]),
    "url": "/downloads/sealease.apk", "sizeBytes": len(data), "sha256": hashlib.sha256(data).hexdigest(),
    "publishedAt": datetime.now(timezone.utc).isoformat(timespec="seconds"), "notes": notes,
}
json.dump(release, open(os.path.join(out, "android.json"), "w"), indent=2)
# Lets links in SeaLease emails open in the app (Android checks this file on the website).
links = [{"relation": ["delegate_permission/common.handle_all_urls"],
          "target": {"namespace": "android_app", "package_name": "com.sealease.app",
                     "sha256_cert_fingerprints": [os.environ["FINGERPRINT"]]}}]
json.dump(links, open(os.path.join(out, "assetlinks.json"), "w"), indent=2)
print(json.dumps(release, indent=2))
PY
echo "Built $out/sealease.apk, signed by $fingerprint"

if $publish; then
  host=$(terraform -chdir=../infra/lightsail output -raw static_ip)
  ssh_opts=(-i ~/.ssh/sealease_lightsail -o StrictHostKeyChecking=accept-new -o ConnectTimeout=15)
  dest=/opt/sealease/downloads
  ssh "${ssh_opts[@]}" "ubuntu@$host" "mkdir -p $dest"
  # Each file under a temporary name, then renamed: a download never sees half a file.
  for f in sealease.apk assetlinks.json android.json; do
    scp -q "${ssh_opts[@]}" "$out/$f" "ubuntu@$host:$dest/.$f.new"
    ssh "${ssh_opts[@]}" "ubuntu@$host" "chmod 644 $dest/.$f.new && mv $dest/.$f.new $dest/$f"
  done
  echo "Published $name: https://www.sealease.in/#app"
else
  echo "Not published (add --publish to put it on the server)."
fi
echo "Commit android/version.properties."
