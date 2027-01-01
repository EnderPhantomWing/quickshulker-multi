import org.gradle.api.Project
import org.gradle.api.GradleException
import org.gradle.api.JavaVersion
import java.io.File

fun Project.propOrNull(key: String) = findProperty(key)
fun Project.prop(key: String) = propOrNull(key) ?: throw GradleException("buildSrc: Property $key is not configured or value is empty")

fun Project.propStrOrNull(key: String): String? = propOrNull(key)?.toString()
fun Project.propStr(key: String): String = propStrOrNull(key)
    ?: throw GradleException("buildSrc: Property $key is not configured, value is empty, or cannot be converted to string")

@Suppress("unused")
fun Project.downloadDependencyMod(downloadUrl: String, fileName: String? = null): File? {
    return rootProject.downloadFile(
        downloadUrl = downloadUrl,
        outputDirPath = "${rootProject.projectDir}/libs",
        fileName = fileName
    )
}

val Project.modId get() = propStr("mod_id")
val Project.modName get() = propStr("mod_name")
val Project.modVersion get() = gitInfo.modVersion
val Project.modMavenGroup get() = propStr("mod_maven_group")
val Project.modArchivesBaseName get() = propStr("mod_archives_base_name")
val modBuildTypeEnv: String? = System.getenv("BUILD_TYPE")

val Project.modHomepage get() = propStrOrNull("mod_homepage")
val Project.modLicense get() = propStrOrNull("mod_license")
val Project.modSources get() = propStrOrNull("mod_sources")

val Project.mcDependency get() = propStrOrNull("minecraft_dependency")
val Project.mcVersion get() = propStrOrNull("minecraft_version")
val Project.mcVersionInt get() = parseMcVersionToNumber(mcVersion ?: "")
val Project.fabricLoaderVersion get() = propStrOrNull("loader_version")
val Project.fabricApiVersion get() = propStrOrNull("fabric_version")

val Project.javaVersion
    get() = when {
        mcVersionInt >= 260000  -> JavaVersion.VERSION_25
        mcVersionInt >= 12005   -> JavaVersion.VERSION_21
        mcVersionInt >= 11800   -> JavaVersion.VERSION_17
        mcVersionInt >= 11700   -> JavaVersion.VERSION_16
        else                    -> JavaVersion.VERSION_1_8
    }
val Project.mixinJavaVersion get() = "JAVA_${javaVersion}"

@Suppress("unused")
val Project.fullProjectVersionName: String get() = "v$fullProjectVersion"
val Project.fullProjectVersion: String get() = getFullProjectVersion(mcVersion, modVersion)

private const val GIT_INFO_KEY = "quickshulker.gitInfo"

private val Project.gitInfo: GitInfo
    get() {
        val extra = extensions.extraProperties
        if (extra.has(GIT_INFO_KEY)) return extra[GIT_INFO_KEY] as GitInfo
        val workDir = rootProject.projectDir
        val info = providers.of(GitInfoValueSource::class.java) {
            parameters.workDir.set(workDir.absolutePath)
            parameters.headState.set(readGitHeadState(rootProject))
        }.get()
        extra[GIT_INFO_KEY] = info
        return info
    }

/**
 * Reads the local HEAD/ref state so that the configuration cache is invalidated when a new commit or checkout happens.
 * These reads go through [ProviderFactory.fileContents] so Gradle tracks them as configuration inputs.
 */
private fun readGitHeadState(root: Project): String {
    val projectDir = root.layout.projectDirectory
    fun read(relativePath: String): String? = try {
        root.providers.fileContents(projectDir.file(relativePath)).asText.orNull
    } catch (e: Exception) {
        null
    }

    val state = StringBuilder()
    val head = read(".git/HEAD")?.trim()
    if (head == null) {
        // Not a git checkout (for example a source archive), fall back to a stable key.
        return "no-git"
    }
    state.append(head)
    if (head.startsWith("ref: ")) {
        val ref = head.removePrefix("ref: ").trim()
        state.append('\u0000').append(read(".git/$ref").orEmpty())
    }
    read(".git/packed-refs")?.let { state.append('\u0000').append(it) }
    return state.toString()
}

private fun Project.getFullProjectVersion(mcVersion: String?, modVersion: String?): String {
    val info = gitInfo
    return "${modVersion}-mc${mcVersion}-${info.commitCount}-${info.commitHash}-${buildType}"
}

val buildType: String? = when (modBuildTypeEnv) {
    "snapshot"  -> "snapshot"
    "pr"        -> "pr"
    "release"   -> "release"
    else        -> "development"
}

val Project.placeholderProps: Map<String, Any?>
    get() = mapOf(
        "mod_id" to modId,
        "mod_name" to modName,
        "mod_version" to fullProjectVersion,
        "mod_homepage" to modHomepage,
        "mod_license" to modLicense,
        "mod_sources" to modSources,
        "loader_version" to fabricLoaderVersion,
        "fabric_api_version" to fabricApiVersion,
        "minecraft_dependency" to mcDependency,
        "compatibility_level" to mixinJavaVersion,
    ).filterValues { it != null }.mapValues { it.value!! }
    