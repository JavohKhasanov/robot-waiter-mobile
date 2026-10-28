#!/bin/sh
# Creates the release key once. Every APK installed on a robot must be signed
# with the same key, or Android refuses the update, so back up both files
# this writes (signing.properties and release.jks) somewhere safe.
set -eu
cd "$(dirname "$0")/.."

if [ -e signing.properties ] || [ -e release.jks ]; then
  echo "signing.properties or release.jks already exists; not overwriting" >&2
  exit 1
fi

: "${JAVA_HOME:?set JAVA_HOME to a JDK 17}"
pass=$(openssl rand -base64 24 | tr -d '/+=')

umask 077
"$JAVA_HOME/bin/keytool" -genkeypair -noprompt \
  -keystore release.jks -storetype PKCS12 -storepass "$pass" \
  -alias screen -keyalg RSA -keysize 3072 -validity 10000 \
  -dname "CN=Robot Waiter Screen" >/dev/null 2>&1

cat > signing.properties <<EOF
storeFile=release.jks
storePassword=$pass
keyAlias=screen
keyPassword=$pass
EOF

echo "Wrote release.jks and signing.properties. Back them up; they are not in git."
