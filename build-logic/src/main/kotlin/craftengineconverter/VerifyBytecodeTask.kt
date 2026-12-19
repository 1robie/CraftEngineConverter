package craftengineconverter

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import java.io.DataInputStream
import java.util.zip.ZipFile

/**
 * Fails the build if any class in [jar] was compiled for a newer Java than [javaRelease].
 *
 * `--release` only covers the classes this build compiles. A shaded dependency built for Java 25
 * would slip into the jar unnoticed and only fail with UnsupportedClassVersionError on a server
 * running Java 21. Classes under META-INF/versions/ (multi-release jars) are allowed to be newer,
 * since a Java 21 JVM never loads them.
 */
@CacheableTask
abstract class VerifyBytecodeTask : DefaultTask() {

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val jar: RegularFileProperty

    @get:Input
    abstract val javaRelease: Property<Int>

    /** Written on success so the task is up to date until the jar or the level changes. */
    @get:OutputFile
    abstract val report: RegularFileProperty

    @TaskAction
    fun verify() {
        val maxMajor = javaRelease.get() + 44
        val offenders = sortedMapOf<String, Int>()
        var checked = 0

        ZipFile(jar.get().asFile).use { zip ->
            for (entry in zip.entries()) {
                val name = entry.name
                if (!name.endsWith(".class") || name.startsWith("META-INF/versions/")) continue
                val major = DataInputStream(zip.getInputStream(entry)).use { input ->
                    if (input.readInt() != 0xCAFEBABE.toInt()) return@use null
                    input.readUnsignedShort() // minor
                    input.readUnsignedShort()
                } ?: continue
                checked++
                if (major > maxMajor) offenders[name] = major
            }
        }

        if (offenders.isNotEmpty()) {
            val sample = offenders.entries.take(20).joinToString("\n") { (name, major) ->
                "  $name (Java ${major - 44})"
            }
            throw GradleException(
                "${offenders.size} class(es) in ${jar.get().asFile.name} need a newer Java than " +
                    "${javaRelease.get()}:\n$sample"
            )
        }

        report.get().asFile.writeText("$checked classes, all Java ${javaRelease.get()} or older\n")
        logger.lifecycle("verifyBytecode: $checked classes, all Java ${javaRelease.get()} or older")
    }
}
