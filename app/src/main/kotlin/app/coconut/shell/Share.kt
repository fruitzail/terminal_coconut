package app.coconut.shell

import android.content.Context
import java.io.File
import java.util.zip.ZipInputStream

/** The shell setup and scripts that appear inside every Linux. Unpacked again after each update of the app. */
object Share {
    @Synchronized fun dir(context: Context): File {
        val at = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
        val dir = File(context.filesDir, "share-$at")
        if (File(dir, ".done").exists()) return dir
        // Tabs that are open keep reading the old folder, so only what an earlier run of the app left is removed.
        context.filesDir.listFiles().orEmpty().filter { it.name.startsWith("share-") }.forEach { it.deleteRecursively() }
        dir.mkdirs()
        ZipInputStream(context.assets.open("share.zip")).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                val f = File(dir, e.name)
                if (e.isDirectory) { f.mkdirs(); continue }
                f.parentFile!!.mkdirs()
                f.outputStream().use { zip.copyTo(it) }
                if (f.parentFile!!.name == "bin" || f.parentFile!!.name == "standin") f.setExecutable(true, false)
            }
        }
        File(dir, ".done").createNewFile()
        return dir
    }
}
