SDK ?= $(HOME)/android-sdk
PLATFORM ?= android-35
BUILD_TOOLS ?= 35.0.0

ANDROID_JAR := $(SDK)/platforms/$(PLATFORM)/android.jar
TOOLS := $(SDK)/build-tools/$(BUILD_TOOLS)
AAPT := $(TOOLS)/aapt
D8 := $(TOOLS)/d8
ZIPALIGN := $(TOOLS)/zipalign
APKSIGNER := $(TOOLS)/apksigner

PACKAGE := com.benfreedomwalker.msm8916sms
APK := build/msm8916-sms.apk
KEYSTORE := build/debug.keystore

.PHONY: all build install logcat clean

all: build

build: $(APK)

$(APK): AndroidManifest.xml src/com/benfreedomwalker/msm8916sms/SmsReceiver.java src/com/benfreedomwalker/msm8916sms/MainActivity.java
	@test -f "$(ANDROID_JAR)" || { echo "Missing $(ANDROID_JAR)"; exit 1; }
	@test -x "$(AAPT)" || { echo "Missing Android build-tools $(BUILD_TOOLS)"; exit 1; }
	mkdir -p build/classes build/dex
	$(AAPT) package -f -M AndroidManifest.xml -I "$(ANDROID_JAR)" -F build/unsigned.apk
	javac -source 8 -target 8 -bootclasspath "$(ANDROID_JAR)" -d build/classes src/com/benfreedomwalker/msm8916sms/SmsReceiver.java src/com/benfreedomwalker/msm8916sms/MainActivity.java
	jar cf build/classes.jar -C build/classes .
	$(D8) --min-api 19 --output build/dex build/classes.jar
	cd build/dex && zip -q ../unsigned.apk classes.dex
	@if [ ! -f "$(KEYSTORE)" ]; then \
		keytool -genkeypair -keystore "$(KEYSTORE)" -storepass android -keypass android \
			-alias msm8916 -dname "CN=MSM8916 SMS" -keyalg RSA -keysize 2048 -validity 10000; \
	fi
	$(ZIPALIGN) -f 4 build/unsigned.apk build/aligned.apk
	$(APKSIGNER) sign --ks "$(KEYSTORE)" --ks-pass pass:android --key-pass pass:android --out "$(APK)" build/aligned.apk
	$(APKSIGNER) verify "$(APK)"
	@echo "Built $(APK)"

install: build
	adb install -r "$(APK)"
	adb shell am start -n $(PACKAGE)/.MainActivity

logcat:
	adb logcat -v time -s MSM8916SMS:I '*:S'

clean:
	rm -rf build
