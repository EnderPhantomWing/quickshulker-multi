import org.gradle.api.provider.Property
import org.gradle.api.provider.ValueSource
import org.gradle.api.provider.ValueSourceParameters
import org.gradle.api.tasks.Input
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

const val DEFAULT_MOD_VERSION = "1.0.0"

data class GitInfo(
    val modVersion: String,
    val commitCount: Int?,
    val commitHash: String?
)

/**
 * Resolves version metadata from the git repository.
 *
 * Uses a [ValueSource] so it is compatible with Gradle's configuration cache, and caches the result per
 * work tree + HEAD state so the git commands only run once per build no matter how many projects are configured.
 */
abstract class GitInfoValueSource : ValueSource<GitInfo, GitInfoValueSource.Parameters> {
    interface Parameters : ValueSourceParameters {
        @get:Input
        val workDir: Property<String>

        @get:Input
        val headState: Property<String>
    }

    override fun obtain(): GitInfo {
        val workDir = File(parameters.workDir.get())
        val key = workDir.absolutePath + '\u0000' + parameters.headState.get()
        return cache.computeIfAbsent(key) { load(workDir) }
    }

    private fun load(workDir: File): GitInfo {
        val modVersion = git(workDir, "describe", "--tags", "--always", "--abbrev=0", "origin/mojmaps/preprocessor")
            ?.takeIf { it.isNotEmpty() } ?: DEFAULT_MOD_VERSION
        val commitCount = git(workDir, "rev-list", "--count", "HEAD")?.toIntOrNull()
        val commitHash = git(workDir, "rev-parse", "--short", "HEAD")?.takeIf { it.isNotEmpty() }
        return GitInfo(modVersion, commitCount, commitHash)
    }

    private fun git(workDir: File, vararg args: String): String? {
        return try {
            val process = ProcessBuilder(listOf("git") + args)
                .directory(workDir)
                .redirectErrorStream(true)
                .start()
            val output = process.inputStream.bufferedReader().use { it.readText() }.trim()
            if (process.waitFor(30, TimeUnit.SECONDS) && process.exitValue() == 0) output else null
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    private companion object {
        private val cache = ConcurrentHashMap<String, GitInfo>()
    }
}
