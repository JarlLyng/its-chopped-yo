# R8 rules for the app's release build (proguard-android-optimize.txt comes first).
#
# The audio core brings the rule for its JNI bridge (core/consumer-rules.pro), and Google Play
# Billing, Sentry, Compose and AndroidX bring their own. Presets are read with Android's own
# org.json by key, so nothing is found by reflection.
#
# Keep file and line numbers, so a stack trace can be read back with the build's mapping.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
