package com.luc4n3x.levyra.desktop.player

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.NativeLibrary
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import uk.co.caprica.vlcj.factory.discovery.NativeDiscovery

data class VlcDiscovery(
    val available: Boolean,
    val path: String,
    val searchedDirectories: List<String>,
    val pluginsDirectory: Path? = null,
    val dataDirectory: Path? = null
)

internal fun vlcRuntimeDirectories(libraryPath: Path): Pair<Path, Path> {
    val directory = libraryPath.toAbsolutePath().parent ?: libraryPath.toAbsolutePath()
    return if (directory.fileName?.toString().equals("lib", ignoreCase = true)) {
        directory.resolve("../plugins").normalize() to directory.resolve("../share").normalize()
    } else {
        directory.resolve("plugins") to directory.resolve("share")
    }
}

object VlcNativeLocator {
    private const val JNA_LIBRARY_PATH = "jna.library.path"

    fun discover(preferredDirectory: String = "", bundledDirectory: Path? = null): VlcDiscovery {
        val candidates = candidateDirectories(preferredDirectory, bundledDirectory)
        if (candidates.isNotEmpty()) {
            prependJnaLibraryPath(candidates)
        }
        if (System.getProperty("os.name").orEmpty().startsWith("Mac", true)) {
            runCatching { NativeLibrary.getInstance("vlc") }.getOrNull()?.let { library ->
                return discoveryResult(true, library.file.absolutePath, candidates.map(Path::toString))
            }
        }
        val discovery = NativeDiscovery()
        val found = runCatching { discovery.discover() }.getOrDefault(false)
        return discoveryResult(
            available = found,
            path = if (found) discovery.discoveredPath().orEmpty() else "",
            searchedDirectories = candidates.map(Path::toString)
        )
    }

    private fun discoveryResult(
        available: Boolean,
        path: String,
        searchedDirectories: List<String>
    ): VlcDiscovery {
        if (!available || path.isBlank()) {
            return VlcDiscovery(false, "", searchedDirectories)
        }
        val (plugins, data) = vlcRuntimeDirectories(Path.of(path))
        configureRuntime(plugins, data)
        return VlcDiscovery(
            available = true,
            path = path,
            searchedDirectories = searchedDirectories,
            pluginsDirectory = plugins.takeIf(Files::isDirectory),
            dataDirectory = data.takeIf(Files::isDirectory)
        )
    }

    fun candidateDirectories(preferredDirectory: String, bundledDirectory: Path?): List<Path> {
        val candidates = LinkedHashSet<Path>()
        preferredDirectory.trim().takeIf { it.isNotEmpty() }?.let { candidates.add(Paths.get(it)) }
        bundledDirectory?.let(candidates::add)
        System.getenv("LEVYRA_VLC_PATH")?.trim()?.takeIf { it.isNotEmpty() }?.let { candidates.add(Paths.get(it)) }
        System.getenv("VLC_HOME")?.trim()?.takeIf { it.isNotEmpty() }?.let { candidates.add(Paths.get(it)) }
        wellKnownDirectories().forEach(candidates::add)
        return candidates.filter { Files.isDirectory(it) }
    }

    private fun wellKnownDirectories(): List<Path> {
        val osName = System.getProperty("os.name").orEmpty().lowercase()
        if (osName.contains("mac")) {
            val fixed = listOf(
                Paths.get("/Applications/VLC.app/Contents/MacOS/lib"),
                Paths.get("/opt/homebrew/lib/vlc"),
                Paths.get("/usr/local/lib/vlc")
            )
            val homebrew = listOf("/opt/homebrew/Cellar/vlc", "/usr/local/Cellar/vlc").flatMap { root ->
                val directory = Paths.get(root)
                if (!Files.isDirectory(directory)) emptyList() else runCatching {
                    Files.find(directory, 5, { path, _ -> path.fileName?.toString() == "libvlc.dylib" })
                        .use { paths -> paths.map { it.parent }.toList() }
                }.getOrDefault(emptyList())
            }
            return fixed + homebrew
        }
        if (!osName.contains("win")) return emptyList()
        val programFiles = System.getenv("ProgramFiles").orEmpty().ifBlank { "C:\\Program Files" }
        val programFilesX86 = System.getenv("ProgramFiles(x86)").orEmpty().ifBlank { "C:\\Program Files (x86)" }
        return listOf(
            Paths.get(programFiles, "VideoLAN", "VLC"),
            Paths.get(programFilesX86, "VideoLAN", "VLC")
        )
    }

    fun factoryArguments(base: Array<String>, pluginsDirectory: Path?): Array<String> {
        if (System.getProperty("os.name").orEmpty().startsWith("Mac", true)) return base
        val plugins = pluginsDirectory?.takeIf { Files.isDirectory(it) } ?: return base
        return base + "--plugin-path=${plugins.toAbsolutePath()}"
    }

    private fun configureRuntime(plugins: Path, data: Path) {
        runCatching {
            val libc = Native.load("c", CLibrary::class.java)
            if (Files.isDirectory(plugins)) {
                libc.setenv("VLC_PLUGIN_PATH", plugins.toAbsolutePath().toString(), 1)
            }
            if (Files.isDirectory(data)) {
                libc.setenv("VLC_DATA_PATH", data.toAbsolutePath().toString(), 1)
            }
        }
    }

    private interface CLibrary : Library {
        fun setenv(name: String, value: String, overwrite: Int): Int
    }

    private fun prependJnaLibraryPath(directories: List<Path>) {
        val existing = System.getProperty(JNA_LIBRARY_PATH).orEmpty()
        val merged = LinkedHashSet<String>()
        directories.forEach { merged.add(it.toAbsolutePath().toString()) }
        existing.split(java.io.File.pathSeparator)
            .filter { it.isNotBlank() }
            .forEach(merged::add)
        System.setProperty(JNA_LIBRARY_PATH, merged.joinToString(java.io.File.pathSeparator))
    }
}
