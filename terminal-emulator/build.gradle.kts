plugins { id("com.android.library") }
android {
    namespace = "com.termux.emulator"
    compileSdk = 37
    ndkVersion = "29.0.14206865"
    defaultConfig {
        minSdk = 26
        ndk { abiFilters += (findProperty("abi") as String?) ?: "arm64-v8a" }
        externalNativeBuild { ndkBuild { cFlags("-std=c11", "-Os", "-Wl,--gc-sections") } }
    }
    externalNativeBuild { ndkBuild { path = file("src/main/jni/Android.mk") } }
    lint { abortOnError = false }
}
dependencies { implementation("androidx.annotation:annotation:1.9.1") }
