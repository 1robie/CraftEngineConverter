import com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar
import craftengineconverter.VerifyApiLinkageTask
import craftengineconverter.VerifyBytecodeTask
import org.gradle.jvm.toolchain.JavaLanguageVersion
import org.gradle.jvm.toolchain.JvmVendorSpec
import xyz.jpenilla.runpaper.task.RunServer
import java.time.Duration

plugins {
    id("craftengineconverter.java-conventions")
    alias(libs.plugins.shadow)
    alias(libs.plugins.run.paper)
}

val pluginVersion: String = project.version.toString()

dependencies {
    // Plain paper-api, not a paperweight dev bundle: the plugin touches no server internals, so one
    // jar runs on every supported version without mappings or a per-version build.
    compileOnly(libs.paper.api)

    rootProject.subprojects
        .filter { it.path.startsWith(":Hooks:") }
        .sortedBy { it.path }
        .forEach { implementation(project(it.path)) }

    implementation(libs.message.flow) { isTransitive = false }

    implementation(libs.bstats.bukkit)
    implementation(libs.bstats.base)
    implementation(libs.yamllibrary)
    implementation(libs.yamllibrary.core)
    implementation(libs.paper.dispatch)

    compileOnly(libs.craftengine.core)
    compileOnly(libs.craftengine.bukkit)
    compileOnly(libs.reflections)
    compileOnly(libs.snakeyaml)

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
    testRuntimeOnly(libs.sqlite.jdbc)
}

val resourceTokens: Map<String, Any> = mapOf(
    "version" to project.version.toString(),
    "project" to mapOf(
        "version" to project.version.toString(),
        "artifactId" to project.name,
        "parent" to mapOf("artifactId" to rootProject.name),
    ),
    "plugin" to mapOf(
        "finalVersion" to pluginVersion,
        "author" to providers.gradleProperty("plugin.author").get(),
        "description" to providers.gradleProperty("plugin.description").get(),
        "apiVersion" to providers.gradleProperty("plugin.apiVersion").get(),
        "mainClass" to providers.gradleProperty("plugin.mainClass").get(),
        "bootstrapper" to providers.gradleProperty("plugin.bootstrapper").get(),
        "loader" to providers.gradleProperty("plugin.loader").get(),
    ),
)

tasks.processResources {
    val tokens = resourceTokens

    inputs.property("resourceTokens", tokens.toString())

    filesMatching(listOf("paper-plugin.yml", "translations/**/messages.yml")) {
        expand(tokens)
    }
}

tasks.named<ShadowJar>("shadowJar") {
    archiveBaseName = "CraftEngineConverter"
    archiveVersion = pluginVersion
    archiveClassifier = ""

    dependencies {
        include(dependency("fr.robie.craftengineconverter:.*"))
        include(dependency("com.tcoded:FoliaLib"))
        include(dependency("org.bstats:bstats-bukkit"))
        include(dependency("org.bstats:bstats-base"))
        include(dependency("fr.maxlego08.sarah:sarah"))
        include(dependency("com.github.1robie.MessageFlow:message-flow"))
        include(dependency("com.github.1robie.YamlLibrary:yamllibrary-core"))
        include(dependency("com.github.1robie.YamlLibrary:yamllibrary-paper"))
        include(dependency("com.github.1robie.paper-dispatch:paper-dispatch"))
    }

    relocate("com.tcoded.folialib", "fr.robie.craftengineconverter.lib.folialib")
    relocate("org.bstats", "fr.robie.craftengineconverter.lib.bstats")
    relocate("fr.maxlego08.sarah", "fr.robie.craftengineconverter.lib.sarah")
    relocate("fr.robie.messageflow", "fr.robie.craftengineconverter.lib.messageflow")
    relocate("fr.robie.paperdispatch", "fr.robie.craftengineconverter.lib.paperdispatch")
    relocate("fr.robie.yamllibrary", "fr.robie.craftengineconverter.lib.yamllibrary")

    duplicatesStrategy = DuplicatesStrategy.INCLUDE
    mergeServiceFiles()

    exclude("META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA")

    exclude("org/slf4j/**")
}

tasks.assemble {
    dependsOn(tasks.named("shadowJar"))
}

val verifyBytecode = tasks.register<VerifyBytecodeTask>("verifyBytecode") {
    group = "verification"
    description = "Fails if the shaded jar holds a class newer than the javaRelease bytecode level."
    jar = tasks.named<ShadowJar>("shadowJar").flatMap { it.archiveFile }
    javaRelease = libs.versions.javaRelease.map(String::toInt)
    report = layout.buildDirectory.file("reports/verifyBytecode.txt")
}

// The newest supported release of every plugin the hooks call into (the `...Latest` catalog versions).
// Not transitive: only the plugins' own classes are checked, and a supertype outside them is taken as
// unchanged. paper-api comes from latestPaperCompileClasspath.
val latestHookApis = configurations.create("latestHookApis") {
    isCanBeConsumed = false
    isCanBeResolved = true
    isTransitive = false
    attributes {
        attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.JAVA_API))
        attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category.LIBRARY))
        attribute(LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE, objects.named(LibraryElements.JAR))
        attribute(Bundling.BUNDLING_ATTRIBUTE, objects.named(Bundling.EXTERNAL))
        attribute(TargetJvmEnvironment.TARGET_JVM_ENVIRONMENT_ATTRIBUTE, objects.named(TargetJvmEnvironment.STANDARD_JVM))
        attribute(TargetJvmVersion.TARGET_JVM_VERSION_ATTRIBUTE, libs.versions.javaToolchain.get().toInt())
    }
}

dependencies {
    latestHookApis(libs.craftengine.core.latest)
    latestHookApis(libs.craftengine.bukkit.latest)
    latestHookApis(libs.itemsadder.latest)
    latestHookApis(libs.nexo.latest)
    latestHookApis(libs.packetevents.spigot.latest)
    latestHookApis(libs.packetevents.api.latest)
    latestHookApis(libs.placeholderapi.latest)
}

val linkageApiPackages = listOf(
    "org/bukkit/",
    "io/papermc/paper/",
    "com/destroystokyo/paper/",
    "net/kyori/",
    "com/mojang/brigadier/",
    "net/md_5/bungee/",
    "net/momirealms/craftengine/",
    "com/nexomc/",
    "dev/lone/itemsadder/",
    "com/github/retrooper/packetevents/",
    "io/github/retrooper/packetevents/",
    "me/clip/placeholderapi/",
)

// The jar is compiled against the oldest supported Paper and hook plugins; this proves its bytecode
// still links against the newest ones (see VerifyApiLinkageTask).
val verifyApiLinkage = tasks.register<VerifyApiLinkageTask>("verifyApiLinkage") {
    group = "verification"
    description = "Fails if the shaded jar calls an API that the newest supported Paper or hook plugin changed."
    jar = tasks.named<ShadowJar>("shadowJar").flatMap { it.archiveFile }
    // Hook APIs first: when a class is on both, the first wins, and latestPaperCompileClasspath also
    // carries the OLDEST CraftEngine (it is a compileOnly dependency of this module).
    apiClasspath.from(latestHookApis, configurations.named("latestPaperCompileClasspath"))
    apiPackages = linkageApiPackages
    allowedUnresolved = knownUnreachableReferences
    apiLabel = providers.provider {
        val v = libs.versions
        "paper-api ${v.paperLatest.get()}, CraftEngine ${v.craftengineLatest.get()}, " +
            "ItemsAdder ${v.itemsadderLatest.get()}, Nexo ${v.nexoLatest.get()}, " +
            "PacketEvents ${v.packeteventsLatest.get()}, PlaceholderAPI ${v.placeholderapiLatest.get()}"
    }
    report = layout.buildDirectory.file("reports/verifyApiLinkage.txt")
}

// Both ends of the range are not enough: Paper's API is not monotonic. MavenLibraryResolver's
// MAVEN_CENTRAL_DEFAULT_MIRROR is in the 1.21.4 API, gone in 1.21.5 and back in 1.21.6, and code using
// it compiled and linked against both ends while failing to load on 1.21.5. So the jar is also linked
// against every release line in between. (1.21.4 itself is what it compiles against; paperLatest is
// above.) Add a line here when a new Minecraft version comes out.
val intermediatePaperApis = listOf(
    "1.21.5-R0.1-SNAPSHOT",
    "1.21.6-R0.1-SNAPSHOT",
    "1.21.7-R0.1-SNAPSHOT",
    "1.21.8-R0.1-SNAPSHOT",
    "1.21.9-R0.1-SNAPSHOT",
    "1.21.10-R0.1-SNAPSHOT",
    "1.21.11-R0.1-SNAPSHOT",
    "26.1.2.build.+",
    "26.2.build.+",
    "26.3.build.+",
)

// Shaded paper-dispatch references Paper API that some versions lack. None of it runs in this plugin,
// and the JVM only links a call when it first runs. Each entry is `calling method -> missing member`;
// anything else missing still fails the build.
val knownUnreachableReferences = listOf(
    // Only called for a sub-command with setRequiresConfirmation(true); none of ours sets it (the
    // world-converter restore command has a `confirm` flag of its own). Missing on 1.21.5.
    "paperdispatch/command/SubCommand.buildCommandNode -> Commands.restricted",
    // Flag factories for argument types newer Paper versions added; this plugin only uses Flags.intFlag.
    "paperdispatch/flag/Flags.hexColorFlag -> ArgumentTypes.hexColor",
    "paperdispatch/flag/Flags.angleFlag -> ArgumentTypes.angle",
    "paperdispatch/flag/Flags.axesFlag -> ArgumentTypes.axes",
    "paperdispatch/flag/Flags.columnBlockPositionFlag -> ArgumentTypes.columnBlockPosition",
    "paperdispatch/flag/Flags.columnFinePositionFlag -> ArgumentTypes.columnFinePosition",
    "paperdispatch/flag/Flags.blockInWorldPredicateFlag -> ArgumentTypes.blockInWorldPredicate",
)

val intermediateLinkageChecks = intermediatePaperApis.map { paperVersion ->
    val minecraft = paperVersion.substringBefore("-R0").substringBefore(".build")
    val suffix = minecraft.replace('.', '_')
    val paperApi = configurations.create("paper${suffix}LinkageClasspath") {
        isCanBeConsumed = false
        isCanBeResolved = true
        attributes {
            attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.JAVA_API))
            attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category.LIBRARY))
            attribute(LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE, objects.named(LibraryElements.JAR))
            attribute(Bundling.BUNDLING_ATTRIBUTE, objects.named(Bundling.EXTERNAL))
            attribute(TargetJvmEnvironment.TARGET_JVM_ENVIRONMENT_ATTRIBUTE, objects.named(TargetJvmEnvironment.STANDARD_JVM))
            attribute(TargetJvmVersion.TARGET_JVM_VERSION_ATTRIBUTE, libs.versions.javaToolchain.get().toInt())
        }
    }
    dependencies.add(paperApi.name, "io.papermc.paper:paper-api:$paperVersion")

    tasks.register<VerifyApiLinkageTask>("verifyApiLinkage$suffix") {
        group = "verification"
        description = "Fails if the shaded jar calls a Paper API that Minecraft $minecraft does not have."
        jar = tasks.named<ShadowJar>("shadowJar").flatMap { it.archiveFile }
        apiClasspath.from(latestHookApis, paperApi)
        apiPackages = linkageApiPackages
        apiLabel = "paper-api $paperVersion"
        allowedUnresolved = knownUnreachableReferences
        report = layout.buildDirectory.file("reports/verifyApiLinkage-$minecraft.txt")
    }
}

tasks.check {
    dependsOn(verifyBytecode, verifyApiLinkage, intermediateLinkageChecks)
}

val runServerJvmArgs: Provider<List<String>> = providers.gradleProperty("runServer.jvmArgs")
    .map { args -> args.split(' ').filter(String::isNotBlank) }
    .orElse(emptyList())

val runServerJvmArgsExtra: Provider<List<String>> = providers.gradleProperty("runServer.jvmArgsExtra")
    .map { args -> args.split(' ').filter(String::isNotBlank) }
    .orElse(emptyList())

val runServerJavaAgent: Provider<String> = providers.gradleProperty("runServer.javaAgent")

val runServerJavaAgentArgs: Provider<String> = providers.gradleProperty("runServer.javaAgentArgs")

val runServerJavaVersion: Provider<Int> = providers.gradleProperty("runServer.javaVersion")
    .map(String::toInt)
    .orElse(libs.versions.runServerJava.map(String::toInt))

val runServerJavaVendor: Provider<String> = providers.gradleProperty("runServer.javaVendor")

tasks.withType<RunServer>().configureEach {
    minecraftVersion(libs.versions.minecraft.get())

    // Lets the dev server run on a different JDK than the compilation toolchain - useful for
    // pointing it at a JetBrains Runtime / DCEVM install for HotSwap.
    javaLauncher = javaToolchains.launcherFor {
        languageVersion = runServerJavaVersion.map(JavaLanguageVersion::of)
        if (runServerJavaVendor.isPresent) {
            vendor = JvmVendorSpec.matching(runServerJavaVendor.get())
        }
    }

    jvmArgs(runServerJvmArgs.get() + runServerJvmArgsExtra.get())
    runServerJavaAgent.orNull?.let { agent ->
        val agentArgs = runServerJavaAgentArgs.orNull?.takeIf(String::isNotBlank)
        jvmArgs(if (agentArgs == null) "-javaagent:$agent" else "-javaagent:$agent=$agentArgs")
    }

    // downloadPlugins {
    //     hangar("PlaceholderAPI", "2.11.6")
    //     modrinth("packetevents", "2.9.1")
    // }
}

// --- One server per supported Minecraft version --------------------------------------------------
//
// `runServer` above is the everyday dev server (catalog `minecraft`, in run/). These are the ends and
// the Java-version boundary of the supported range. Each gets its own run directory (a world cannot go
// back to an older version), its own port, and the JDK that version needs.
//
//   run<Version>    interactive, like runServer:  ./gradlew :Plugin:run26_4_1
//   smoke<Version>  boots the server with the plugin, stops it once started, and fails unless the
//                   plugin enabled cleanly:     ./gradlew :Plugin:smokeTest -Psmoke.acceptEula=true
//
// CraftEngine is required and comes from Modrinth (craftengineLatest). Starting a server means
// accepting Mojang's EULA (https://aka.ms/MinecraftEULA): the build never does that on its own, so the
// smoke tasks need -Psmoke.acceptEula=true, and the run tasks stop on first start until eula.txt says so.

data class ServerTarget(val minecraft: String, val java: Int, val port: Int) {
    val taskSuffix: String get() = minecraft.replace('.', '_')
}

val serverTargets = listOf(
    ServerTarget("1.21.4", 21, 25601),  // oldest supported
    ServerTarget("1.21.11", 21, 25602), // last 1.x, last on Java 21
    ServerTarget("26.1.2", 25, 25603),  // first 26.x: Java 25, unobfuscated
    ServerTarget("26.4.1", 25, 25604),  // newest supported (paperLatest)
)

// The helper plugin that stops each smoke server once it has started (src/smoke). Never shipped.
val smokeSourceSet = sourceSets.create("smoke")
dependencies {
    "smokeCompileOnly"(libs.paper.api)
}
val smokePluginJar = tasks.register<Jar>("smokePluginJar") {
    archiveBaseName = "CraftEngineConverterSmokeTest"
    from(smokeSourceSet.output)
}

val smokeAcceptEula: Provider<Boolean> = providers.gradleProperty("smoke.acceptEula").map(String::toBoolean).orElse(false)
val craftEngineForServers: String = libs.versions.craftengineLatest.get()
// A CraftEngine jar of your own instead of the Modrinth release, e.g. a snapshot that supports a newer
// Minecraft version than the last release: -Psmoke.craftEngineJar=C:/path/to/craft-engine-paper-plugin.jar
val craftEngineJarOverride: Provider<String> = providers.gradleProperty("smoke.craftEngineJar")
val shadowJarFile = tasks.named<ShadowJar>("shadowJar").flatMap { it.archiveFile }

/** Log lines that mean the jar does not work on that server, whoever logged them. */
val linkageFailures = Regex(
    "UnsupportedClassVersionError|NoSuchMethodError|NoSuchFieldError|NoClassDefFoundError|" +
        "IncompatibleClassChangeError|AbstractMethodError|ClassCastException"
)

val smokeTasks = serverTargets.map { target ->
    val launcher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(target.java) }

    tasks.register<RunServer>("run${target.taskSuffix}") {
        group = "run paper"
        description = "Runs a ${target.minecraft} dev server with the plugin, on Java ${target.java}."
        minecraftVersion(target.minecraft)
        runDirectory(layout.projectDirectory.dir("run-${target.minecraft}").asFile)
        pluginJars(shadowJarFile)
        javaLauncher = launcher
        args("--port", target.port.toString())
        if (craftEngineJarOverride.isPresent) {
            pluginJars(file(craftEngineJarOverride.get()))
        } else {
            downloadPlugins { modrinth("craftengine", craftEngineForServers) }
        }
    }

    tasks.register<RunServer>("smoke${target.taskSuffix}") {
        group = "verification"
        description = "Boots a ${target.minecraft} server with the plugin and checks it enabled cleanly."
        minecraftVersion(target.minecraft)
        val runDir = layout.buildDirectory.dir("smoke/${target.minecraft}")
        runDirectory(runDir.get().asFile)
        pluginJars(shadowJarFile, smokePluginJar.flatMap { it.archiveFile })
        javaLauncher = launcher
        // Replace runServer's JVM arguments: no HotSwap agent or debugger flags in a smoke run.
        setJvmArgs(listOf("-Xms1G", "-Xmx2G", "-Dfile.encoding=UTF-8"))
        args("--port", target.port.toString())
        if (craftEngineJarOverride.isPresent) {
            pluginJars(file(craftEngineJarOverride.get()))
        } else {
            downloadPlugins { modrinth("craftengine", craftEngineForServers) }
        }
        // The helper plugin shuts the server down 5 seconds after "Done"; this is only a safety net.
        timeout = Duration.ofMinutes(10)

        // Locals only inside doFirst/doLast: a top-level script value would drag the script object into
        // the configuration cache.
        val acceptEula = smokeAcceptEula
        val version = target.minecraft
        val craftEngineVersion = craftEngineJarOverride.map { "from $it" }.getOrElse(craftEngineForServers)
        val failurePattern = linkageFailures
        doFirst {
            if (!acceptEula.get()) {
                throw GradleException(
                    "Starting a Minecraft server means accepting Mojang's EULA (https://aka.ms/MinecraftEULA). " +
                        "Re-run with -Psmoke.acceptEula=true if you accept it."
                )
            }
            val dir = runDir.get().asFile
            dir.mkdirs()
            dir.resolve("eula.txt").writeText("eula=true\n")
            dir.resolve("logs/latest.log").delete()
        }
        doLast {
            val log = runDir.get().asFile.resolve("logs/latest.log")
            if (!log.isFile) throw GradleException("Minecraft $version: the server wrote no log.")
            val lines = log.readLines()
            val problems = buildList {
                if (lines.none { "Done (" in it }) add("the server never finished starting")
                if (lines.none { "[smoke]" in it }) add("the smoke helper never reported (did the server stop early?)")
                if (lines.none { "Enabling CraftEngine v" in it || "Enabling CraftEngine " in it }) {
                    val unsupported = lines.firstOrNull { "Unsupported version: $version" in it }
                    add(
                        if (unsupported != null) {
                            "CraftEngine $craftEngineVersion does not support Minecraft $version yet, so the " +
                                "converter cannot load. Raise craftengineLatest once a release does, or pass " +
                                "-Psmoke.craftEngineJar=<a CraftEngine build that does>."
                        } else {
                            "CraftEngine $craftEngineVersion did not enable (the converter cannot load without it)"
                        }
                    )
                }
                if (lines.none { "Enabling CraftEngineConverter" in it }) add("CraftEngineConverter did not enable")
                lines.filter { failurePattern.containsMatchIn(it) }.forEach { add("linkage: ${it.trim()}") }
                lines.filter { ("ERROR" in it || "SEVERE" in it) && ("CraftEngineConverter" in it || "fr.robie" in it) }
                    .forEach { add("error: ${it.trim()}") }
                lines.filter { "Error occurred while enabling CraftEngineConverter" in it || "Could not load plugin" in it }
                    .forEach { add(it.trim()) }
            }.distinct()
            if (problems.isNotEmpty()) {
                throw GradleException(
                    "Minecraft $version smoke test failed (log: $log):\n" + problems.take(30).joinToString("\n") { "  $it" }
                )
            }
            logger.lifecycle("smoke $version: server started, CraftEngineConverter enabled, no linkage errors")
        }
    }
}

// One server at a time: they would fight over memory, and the downloads are shared.
smokeTasks.zipWithNext { earlier, later -> later.configure { mustRunAfter(earlier) } }

tasks.register("smokeTest") {
    group = "verification"
    description = "Boots every supported Minecraft version with the plugin (needs -Psmoke.acceptEula=true)."
    dependsOn(smokeTasks)
}
