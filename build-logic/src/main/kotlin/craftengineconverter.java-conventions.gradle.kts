import org.gradle.api.tasks.testing.logging.TestExceptionFormat

plugins {
    `java-library`
}

repositories {
    mavenLocal {
        content { includeModule("fr.robie", "yamllibrary") }
    }

    mavenCentral()

    // Paper
    maven("https://repo.papermc.io/repository/maven-public/") {
        name = "papermc"
    }

    // CraftEngine
    maven("https://repo.momirealms.net/releases") {
        name = "momirealmsReleases"
        mavenContent { releasesOnly() }
        content { includeGroup("net.momirealms") }
    }
    maven("https://repo.momirealms.net/snapshots") {
        name = "momirealmsSnapshots"
        mavenContent { snapshotsOnly() }
        content { includeGroup("net.momirealms") }
    }

    // PacketEvents
    maven("https://repo.codemc.io/repository/maven-releases/") {
        name = "codemcReleases"
        mavenContent { releasesOnly() }
        content { includeGroup("com.github.retrooper") }
    }

    // PlaceholderAPI
    maven("https://repo.extendedclip.com/releases/") {
        name = "extendedclip"
        mavenContent { releasesOnly() }
        content { includeGroup("me.clip") }
    }

    // Nexo
    maven("https://repo.nexomc.com/releases") {
        name = "nexo"
        mavenContent { releasesOnly() }
        content {
            includeGroup("com.nexomc")
            includeGroup("team.unnamed")
            includeGroupByRegex("me\\.gabytm\\.util.*")
        }
    }

    // ItemsAdder
    maven("https://maven.devs.beer/") {
        name = "matteodev"
        content { includeGroup("dev.lone") }
    }

    // FoliaLib
    maven("https://repo.tcoded.com/releases") {
        name = "tcodedReleases"
        mavenContent { releasesOnly() }
        content { includeGroup("com.tcoded") }
    }

    // Sarah (database library)
    maven("https://repo.groupez.dev/releases") {
        name = "groupez"
        mavenContent { releasesOnly() }
        content { includeGroupByRegex("fr\\.maxlego08.*") }
    }

    // MessageFlow, paper-dispatch
    maven("https://jitpack.io") {
        name = "jitpack"
        content { includeGroupByRegex("com\\.github\\.1robie.*") }
        metadataSources { artifact() }
    }

    maven("https://central.sonatype.com/repository/maven-snapshots/") {
        name = "centralSnapshots"
        mavenContent { snapshotsOnly() }
    }
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(libs.version("javaToolchain").toInt())
    }
}

configurations {
    testImplementation {
        extendsFrom(compileOnly.get())
    }
}

// The same sources, compiled against the newest supported Paper instead of the oldest. The output is
// thrown away: only whether it compiles matters. Code that needs an API from one end of the range
// only belongs behind MinecraftVersion checks or reflection, and this task is what finds it.
val latestPaperCompileClasspath = configurations.create("latestPaperCompileClasspath") {
    isCanBeConsumed = false
    isCanBeResolved = true
    // compileOnly and implementation cover api/compileOnlyApi too: extendsFrom is transitive.
    extendsFrom(configurations.compileOnly.get(), configurations.implementation.get())
    resolutionStrategy.force("io.papermc.paper:paper-api:${libs.version("paperLatest")}")
    attributes {
        attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.JAVA_API))
        attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category.LIBRARY))
        attribute(LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE, objects.named(LibraryElements.CLASSES))
        attribute(Bundling.BUNDLING_ATTRIBUTE, objects.named(Bundling.EXTERNAL))
        attribute(TargetJvmEnvironment.TARGET_JVM_ENVIRONMENT_ATTRIBUTE, objects.named(TargetJvmEnvironment.STANDARD_JVM))
        // paper-api 26.x is published for Java 25 only, and Gradle would refuse it on a Java 21
        // classpath. Nothing compiled here is shipped, so the check may ask for 25.
        attribute(TargetJvmVersion.TARGET_JVM_VERSION_ATTRIBUTE, libs.version("javaToolchain").toInt())
    }
}

val compileJavaAgainstLatestPaper = tasks.register<JavaCompile>("compileJavaAgainstLatestPaper") {
    group = "verification"
    description = "Compiles the main sources against the newest supported paper-api."
    val main = sourceSets.main.get()
    source = main.java
    classpath = latestPaperCompileClasspath
    destinationDirectory = layout.buildDirectory.dir("classes/java/latestPaper")
    javaCompiler = javaToolchains.compilerFor {
        languageVersion = JavaLanguageVersion.of(libs.version("javaToolchain").toInt())
    }
    options.annotationProcessorPath = main.annotationProcessorPath
}

tasks.named("check") {
    dependsOn(compileJavaAgainstLatestPaper)
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    // Compiled by the JDK 25 toolchain, but for Java 21: see javaRelease in libs.versions.toml.
    options.release = libs.version("javaRelease").toInt()
}

tasks.withType<Javadoc>().configureEach {
    (options as StandardJavadocDocletOptions).encoding = "UTF-8"
}

tasks.withType<ProcessResources>().configureEach {
    filteringCharset = "UTF-8"
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
    testLogging {
        events("failed")
        exceptionFormat = TestExceptionFormat.FULL
        showStackTraces = true
    }
}

tasks.withType<AbstractArchiveTask>().configureEach {
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
    dirPermissions { unix("rwxr-xr-x") }
    filePermissions { unix("rw-r--r--") }
}
