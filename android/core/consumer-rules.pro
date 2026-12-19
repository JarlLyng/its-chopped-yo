# R8 rules the app takes from the audio core.
#
# resampler_jni.c exports Java_com_iamjarl_itschoppedyo_core_NativeResampler_simple, so the class
# and its native method keep their names. The C code calls nothing back in Kotlin.
-keep class com.iamjarl.itschoppedyo.core.NativeResampler {
    native <methods>;
}
