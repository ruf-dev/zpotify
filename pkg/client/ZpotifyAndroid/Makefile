ANDROID_HOME ?= $(HOME)/Library/Android/sdk
ANDROID_JAVA_HOME ?= /opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home

.PHONY: build
build:
	ANDROID_HOME="$(ANDROID_HOME)" \
	ANDROID_SDK_ROOT="$(ANDROID_HOME)" \
	JAVA_HOME="$(ANDROID_JAVA_HOME)" \
	./gradlew :app:installDevDebug
	$(ANDROID_HOME)/platform-tools/adb shell am start -n ru.zpotify.dev/ru.zpotify.MainActivity
