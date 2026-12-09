Release signing for settings-test
=================================

To produce a signed release build you must provide TWO files in this folder
(both are git-ignored and must never be committed or shared):

  1) release.keystore    - your keystore
  2) release.properties  - keyAlias / keyPassword / storePassword
                           (copy release.properties.sample and fill in)

Create the keystore (keytool ships with the JDK), from this folder:

  keytool -genkeypair -v \
    -keystore release.keystore \
    -alias settingstest \
    -keyalg RSA -keysize 2048 -validity 10000

Use the SAME alias and passwords in release.properties.

Then build the signed APK:

  ./gradlew :app:assembleRelease -Dorg.gradle.java.home="C:/Program Files/Android/Android Studio2/jbr"

Output: app/build/outputs/apk/release/app-release.apk

If the two files are absent, debug builds still work and assembleRelease
produces an UNSIGNED app-release-unsigned.apk.
