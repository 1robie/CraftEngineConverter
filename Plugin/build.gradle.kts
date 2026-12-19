import com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar
import craftengineconverter.VerifyApiLinkageTask
import craftengineconverter.VerifyBytecodeTask
import org.gradle.jvm.toolchain.JavaLanguageVersion
import org.gradle.jvm.toolchain.JvmVendorSpec
import xyz.jpenilla.runpaper.task.RunServer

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

// The jar is compiled against the oldest supported Paper and hook plugins; this proves its bytecode
// still links against the newest ones (see VerifyApiLinkageTask).
val verifyApiLinkage = tasks.register<VerifyApiLinkageTask>("verifyApiLinkage") {
    group = "verification"
    description = "Fails if the shaded jar calls an API that the newest supported Paper or hook plugin changed."
    jar = tasks.named<ShadowJar>("shadowJar").flatMap { it.archiveFile }
    // Hook APIs first: when a class is on both, the first wins, and latestPaperCompileClasspath also
    // carries the OLDEST CraftEngine (it is a compileOnly dependency of this module).
    apiClasspath.from(latestHookApis, configurations.named("latestPaperCompileClasspath"))
    apiPackages = listOf(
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
    apiLabel = providers.provider {
        val v = libs.versions
        "paper-api ${v.paperLatest.get()}, CraftEngine ${v.craftengineLatest.get()}, " +
            "ItemsAdder ${v.itemsadderLatest.get()}, Nexo ${v.nexoLatest.get()}, " +
            "PacketEvents ${v.packeteventsLatest.get()}, PlaceholderAPI ${v.placeholderapiLatest.get()}"
    }
    report = layout.buildDirectory.file("reports/verifyApiLinkage.txt")
}

tasks.check {
    dependsOn(verifyBytecode, verifyApiLinkage)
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
