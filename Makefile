# JDK 17 from Homebrew (keg-only, so /usr/libexec/java_home does not see it).
JAVA_HOME ?= $(shell /usr/libexec/java_home -v 17 2>/dev/null || echo /opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home)
ANDROID_HOME ?= $(HOME)/Library/Android/sdk
export JAVA_HOME ANDROID_HOME

ADB := $(ANDROID_HOME)/platform-tools/adb
GRADLE := ./gradlew --console=plain
VERSION := $(shell sed -n 's/.*versionName = "\(.*\)"/\1/p' app/build.gradle.kts)

.PHONY: check debug release install keystore logs clean

check: local.properties ## unit tests and lint (warnings fail)
	$(GRADLE) testDebugUnitTest lintDebug

debug: local.properties ## debug APK for a test phone: dist/robot-waiter-screen-VERSION-debug.apk
	$(GRADLE) assembleDebug
	@mkdir -p dist && cp app/build/outputs/apk/debug/robot-waiter-screen-debug.apk dist/robot-waiter-screen-$(VERSION)-debug.apk
	@echo dist/robot-waiter-screen-$(VERSION)-debug.apk

release: local.properties ## signed APK for the robot's 8080 page (run `make keystore` once first)
	@test -f signing.properties || { echo "no signing.properties: run make keystore" >&2; exit 1; }
	$(GRADLE) assembleRelease
	@mkdir -p dist && cp app/build/outputs/apk/release/robot-waiter-screen-release.apk dist/robot-waiter-screen-$(VERSION).apk
	@echo dist/robot-waiter-screen-$(VERSION).apk

install: debug ## install the debug APK on the phone connected over USB and open it
	$(ADB) install -r dist/robot-waiter-screen-$(VERSION)-debug.apk
	$(ADB) shell am start -n uz.robotwaiter.screen/.ScreenActivity

keystore: ## create the release key once; back up release.jks and signing.properties
	scripts/keystore.sh

logs: ## the shell's log lines from the connected device
	$(ADB) logcat -s RobotScreen chromium

clean:
	$(GRADLE) clean
	rm -rf dist

local.properties:
	@echo "sdk.dir=$(ANDROID_HOME)" > $@
