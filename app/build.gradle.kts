import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "app.coconut"
    compileSdk = 37
    ndkVersion = "29.0.14206865"
    defaultConfig {
        applicationId = "app.coconut"
        minSdk = 26
        // Deliberate: from 29 on, Android refuses to execute files an app downloaded, which is what
        // running a Linux distribution means. Termux stays on 28 for the same reason.
        //noinspection ExpiredTargetSdkVersion
        targetSdk = 28
        versionCode = 11
        versionName = "0.8.0"
        ndk { abiFilters += (findProperty("abi") as String?) ?: "arm64-v8a" }
        externalNativeBuild {
            cmake {
                arguments += listOf("-DANDROID_STL=c++_shared", "-DCMAKE_BUILD_TYPE=Release")
                targets += listOf("coconut_llm", "coconut_root")
            }
        }
    }
    externalNativeBuild { cmake { path = file("src/main/cpp/CMakeLists.txt"); version = "3.31.6" } }
    signingConfigs {
        System.getenv("COCONUT_KEYSTORE")?.let { path ->
            create("release") {
                storeFile = file(path)
                storePassword = System.getenv("COCONUT_KEYSTORE_PASSWORD")
                keyAlias = "coconut"
                keyPassword = System.getenv("COCONUT_KEYSTORE_PASSWORD")
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }
    buildFeatures { compose = true; aidl = true }
    // proot and the CPU backends must exist as real files on disk to be executed or dlopen-ed by path.
    packaging { jniLibs { useLegacyPackaging = true } }
    lint { disable += "ExpiredTargetSdkVersion" }
    testOptions { unitTests { isIncludeAndroidResources = true } }
}

/** The shell setup, as one file: a plugin has a folder called `→chroma`, a name neither every computer nor the app's assets can hold. */
abstract class ShareZip : DefaultTask() {
    @get:InputDirectory @get:PathSensitive(PathSensitivity.RELATIVE) abstract val from: DirectoryProperty
    @get:OutputDirectory abstract val into: DirectoryProperty
    @TaskAction fun pack() {
        into.get().asFile.mkdirs()
        val root = from.get().asFile
        ZipOutputStream(into.file("share.zip").get().asFile.outputStream()).use { zip ->
            root.walk().filter { it.isFile }.sortedBy { it.path }.forEach { f -> zip.putNextEntry(ZipEntry(f.relativeTo(root).invariantSeparatorsPath.replace("fsh/chroma/", "fsh/\u2192chroma/")).apply { time = 0 }); f.inputStream().use { it.copyTo(zip) } }
        }
    }
}
val shareZip = tasks.register<ShareZip>("shareZip") { from = layout.projectDirectory.dir("src/shell") }
androidComponents { onVariants { it.sources.assets?.addGeneratedSourceDirectory(shareZip, ShareZip::into) } }

dependencies {
    implementation(project(":core"))
    implementation(project(":terminal-view"))
    implementation("androidx.activity:activity-compose:1.13.1")
    implementation("androidx.compose.material3:material3:1.5.0")
    implementation("androidx.compose.material:material-icons-core:1.7.8")
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation("androidx.compose.ui:ui-test-junit4:1.12.0")
    debugImplementation("androidx.compose.ui:ui-test-manifest:1.12.0")
}
