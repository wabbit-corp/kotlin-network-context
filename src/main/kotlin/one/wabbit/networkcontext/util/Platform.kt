package one.wabbit.networkcontext.util

enum class OsFamily { MAC, LINUX, WINDOWS, OTHER }

object Platform {
    val osFamily: OsFamily by lazy {
        val os = System.getProperty("os.name")?.lowercase() ?: return@lazy OsFamily.OTHER
        when {
            os.contains("mac") || os.contains("darwin") -> OsFamily.MAC
            os.contains("linux") -> OsFamily.LINUX
            os.contains("win") -> OsFamily.WINDOWS
            else -> OsFamily.OTHER
        }
    }
}
