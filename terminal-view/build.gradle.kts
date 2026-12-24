plugins { id("com.android.library") }
android {
    namespace = "com.termux.view"
    compileSdk = 37
    defaultConfig { minSdk = 26 }
    lint { abortOnError = false }
}
dependencies {
    api(project(":terminal-emulator"))
    implementation("androidx.annotation:annotation:1.9.1")
}
