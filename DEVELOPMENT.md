# Development guide

The build is Gradle (Kotlin DSL) with a version catalog and convention plugins. Everything below
assumes the wrapper, so no Gradle installation is required.

```
CraftEngineConverter/
├─ settings.gradle.kts          module list, plugin repositories, toolchain auto-provisioning
├─ build.gradle.kts             root (intentionally almost empty)
├─ gradle.properties            group/version, plugin metadata, runServer knobs
├─ gradle/libs.versions.toml    every dependency and plugin version
├─ gradle/gradle-daemon-jvm.properties   pins the Gradle daemon to Java 21
├─ build-logic/                 convention plugins (included build)
│  └─ src/main/kotlin/
│     ├─ catalog.kt                              version-catalog access helper
│     ├─ craftengineconverter.java-conventions.gradle.kts   toolchain, encoding, tests, REPOSITORIES
│     └─ craftengineconverter.hook-conventions.gradle.kts   shared deps for Hooks/*
├─ API/  Common/  Hooks/{BOM,PacketEvent,PlaceholderAPI,Nexo,ItemsAdder}/  Plugin/
```

## Everyday commands

| Command | What it does |
| --- | --- |
| `./gradlew build` | Compiles everything, runs the tests, produces `Plugin/build/libs/CraftEngineConverter-<version>.jar` |
| `./gradlew :Plugin:shadowJar` | Just the shaded plugin jar |
| `./gradlew runServer` | Downloads Paper, creates `run/`, installs the plugin, starts the server |
| `./gradlew test` | Tests only |
| `./gradlew build -PdevBuild` | Same as the old `-P dev-build` Maven profile: appends `-Dev` to the jar version |
| `./gradlew build -PdevSuffix=-RC1` | Arbitrary version suffix |
| `./gradlew cleanPaperCache` | Drops run-paper's cached Paper jars |

## The development server

`./gradlew runServer` needs nothing installed:

1. run-paper resolves the latest Paper build for `minecraft` in `libs.versions.toml` and runs it
   on the JDK named by `runServerJava` (21 for 1.21.x; set both to a 26.x version and 25 to test
   on 26.x). The plugin compiles against the oldest supported API (`paper`), so the same jar is
   what runs on every version.
2. It creates `run/` (git-ignored) and starts the server with `--nogui`.
3. The freshly built shaded jar is handed to Paper via `-add-plugin=...`, so nothing is copied into
   a plugins directory and there is no stale-jar problem.
4. `-Ddisable.watchdog=true` is set for you, so sitting on a breakpoint does not kill the server.

### Manual steps, once

Two things are still manual, once:

- **EULA.** The first run stops and writes `run/eula.txt`. Read it and set `eula=true` yourself -
  the build will not accept Mojang's licence on your behalf.
- **CraftEngine.** It is a hard dependency (`required: true` in `paper-plugin.yml`) and is not
  publicly downloadable, so drop its jar into `run/plugins/` once. Optional soft dependencies
  (PlaceholderAPI, packetevents) can be fetched automatically - see the commented `downloadPlugins`
  block at the bottom of [Plugin/build.gradle.kts](Plugin/build.gradle.kts).

### One server per supported version

Besides `runServer`, `:Plugin` has a dev server for each end of the supported range and for the Java
boundary: 1.21.4 (oldest), 1.21.11 (last 1.x, Java 21), 26.1.2 (first 26.x, Java 25) and 26.4.1
(newest). Each runs on the JDK its version needs, in its own directory (`Plugin/run-<version>/`,
git-ignored: a world cannot go back to an older version) and on its own port (25601-25604).
CraftEngine (`craftengineLatest`) is downloaded from Modrinth, so nothing has to be copied in.

| Task | What it does |
| --- | --- |
| `./gradlew :Plugin:run1_21_4` (`run1_21_11`, `run26_1_2`, `run26_4_1`) | Interactive server, like `runServer`. The first start stops at the EULA, as above. |
| `./gradlew :Plugin:smokeTest -Psmoke.acceptEula=true` | Boots every version in turn with the freshly built jar, stops each once started, and fails unless CraftEngineConverter enabled with no linkage error (`NoSuchMethodError`, `NoClassDefFoundError`, `UnsupportedClassVersionError`, ...) and no error from its classes. One version: `smoke26_4_1`. |

The smoke runs live in `Plugin/build/smoke/<version>/`. Passing `-Psmoke.acceptEula=true` is you
accepting [Mojang's EULA](https://aka.ms/MinecraftEULA) for those servers; without it the tasks stop
before starting anything. The smoke test is not part of `check`: it downloads a server jar per version
and takes minutes.

A helper plugin built from `Plugin/src/smoke/` (never shipped) stops each server five seconds after it
has started, once CraftEngine's and the converter's startup tasks have had time to log any error.

CraftEngine has to support the version too, or the converter (which requires it) cannot load; the task
then says so rather than blaming the converter. When the last CraftEngine release does not support the
newest Minecraft yet, test with a build of your own: `-Psmoke.craftEngineJar=C:/path/to/craftengine.jar`
(the `run<Version>` tasks take it too).

### JVM arguments

All configured from `gradle.properties`, or per invocation:

```bash
./gradlew runServer -PrunServer.jvmArgs="-Xms4G -Xmx4G -XX:+UseZGC"
```

| Property | Purpose |
| --- | --- |
| `runServer.jvmArgs` | Full JVM argument list for the dev server |
| `runServer.javaAgent` | Path to a `-javaagent:` jar (HotswapAgent, profiler, ...) |
| `runServer.javaVersion` | Run the server on a different JDK than `runServerJava` in the catalog |
| `runServer.javaVendor` | Toolchain vendor filter, e.g. `JETBRAINS` |

## Debugging in IntelliJ IDEA

1. Open the project directory. IntelliJ detects `settings.gradle.kts` and imports the Gradle build,
   including `build-logic` as a separate module.
2. In the Gradle tool window, open **CraftEngineConverter → Tasks → run paper → runServer**,
   right-click and choose **Debug 'runServer'**. IntelliJ attaches the debugger to the forked server
   JVM automatically - there is no remote-debug configuration or `-agentlib` flag to set up.
3. In **Settings → Build, Execution, Deployment → Compiler**, enable **Build project automatically**.

The intended loop:

```
Debug runServer  →  server starts  →  edit Java  →  Ctrl+F9 (Build)  →  changes are live
```

`Ctrl+F9` recompiles into `Plugin/build/classes`, and IntelliJ hot-swaps the changed classes into
the running server.

### Toolchains and the daemon JVM

`gradle/gradle-daemon-jvm.properties` pins the **Gradle daemon itself** to Java 21, and Gradle
downloads that JDK if it is missing. This makes the daemon JVM independent of IntelliJ's
"Gradle JVM" setting, so it does not matter what that is set to.

That file is not cosmetic. Without it the daemon runs on whatever JVM launched it, and on a JDK
newer than the embedded Kotlin compiler supports (JDK 26 at the time of writing) Kotlin silently
falls back to an older JVM target and warns `Inconsistent JVM-target compatibility ... 'compileJava'
(26) and 'compileKotlin' (25)`. Regenerate it with:

```bash
./gradlew updateDaemonJvm --jvm-version=21
```

The build compiles with a **JDK 25** toolchain (`javaToolchain` in `libs.versions.toml`) but emits
**Java 21 bytecode** (`javaRelease`, passed to `javac --release`), independently of the JDK running
Gradle. JDK 25 is needed to read the Java 25 class files of Paper 26.x and the hook APIs built for
it; Java 21 bytecode keeps one jar loadable on every supported server, 1.21.4 (Java 21) to 26.x
(Java 25). `./gradlew check` runs `:Plugin:verifyBytecode`, which fails if any class in the shaded
jar - shaded libraries included - is newer than Java 21.

The same `check` covers the other end of the supported range. Everything compiles against the
**oldest** supported Paper (`paper`, 1.21.4), so a newer API cannot slip in. Two tasks then test
against the **newest** (`paperLatest`, the newest build of the newest supported Minecraft version, e.g.
`26.4.1.build.+`):

- `compileJavaAgainstLatestPaper` (every module) compiles the same sources against it, and
  throws the output away. It fails if an API the code uses was removed or changed at source level.
- `:Plugin:verifyApiLinkage` reads the shaded jar's bytecode and resolves every Paper, Bukkit,
  Adventure and Brigadier class, method and field reference against the newest paper-api, the way
  the JVM links it. It catches what a source compile misses: a changed return type, a method that
  became static, a class that became an interface. Each of those is a `NoSuchMethodError` or
  `IncompatibleClassChangeError` on a 26.x server. It checks shaded libraries too.
  The plugins the hooks call into get the same treatment: the code compiles against the **oldest**
  supported CraftEngine, Nexo, ItemsAdder, PacketEvents and PlaceholderAPI (the plain catalog
  versions), and this task links it against the **newest** (`craftengineLatest`, `nexoLatest`,
  ...). Raise a `...Latest` version when that plugin ships a release, especially one for a new
  Minecraft version.
- `:Plugin:verifyApiLinkage<version>` (1.21.5 to 26.3) link the same jar against every Paper release
  line in between. Both ends are not enough: Paper's API is not monotonic. `MavenLibraryResolver`'s
  `MAVEN_CENTRAL_DEFAULT_MIRROR` is in the 1.21.4 API, gone in 1.21.5 and back in 1.21.6, and the
  loader that used it stopped every plugin from loading on 1.21.4 and 1.21.5 servers. Add a line to
  `intermediatePaperApis` in `Plugin/build.gradle.kts` for each new Minecraft version.
- A reference that cannot run - shaded paper-dispatch has a few, for Paper API this plugin never
  calls - is listed in `knownUnreachableReferences` as `calling method -> missing member`, with the
  reason. The task prints how many it allowed; anything else missing still fails the build.

When either fails, guard the call with a `MinecraftVersion` check (or reflection behind one helper),
or move it into a small version module that compiles against the newer API. Bump `paperLatest` when
a new Paper line comes out. If a JDK is missing, the foojay resolver
applied in `settings.gradle.kts` downloads it. Point IntelliJ at the Gradle JVM of your choice.

## HotSwap

### Level 1 - method bodies, nothing to install

Start the server with **Debug 'runServer'**, not Run. Edit a method body, press `Ctrl+F9`, and the
JVM's standard HotSwap replaces the code in the running server. This is plain JDK functionality and
needs no extra JVM, no agent and no configuration.

Its limit: **method bodies only**. Adding or removing a method or field, or changing a class
hierarchy, fails with "operation not supported by VM".

### Level 2 - structural changes, still nothing to install

IntelliJ bundles a JetBrains Runtime, and JBR has DCEVM built in. It sits outside the directories
Gradle scans, so `gradle.properties` registers it via `org.gradle.java.installations.paths`
(adjust the path if your IDE lives elsewhere). Then:

```bash
./gradlew runServer -PrunServer.javaVersion=25 -PrunServer.javaVendor=JetBrains \
  "-PrunServer.jvmArgs=-Xms2G -Xmx2G -XX:+AllowEnhancedClassRedefinition"
```

or make it permanent in `gradle.properties`:

```properties
runServer.javaVersion = 25
runServer.javaVendor  = JetBrains
runServer.jvmArgs     = -Xms2G -Xmx2G -Dfile.encoding=UTF-8 -XX:+AllowEnhancedClassRedefinition
```

Verified on this machine: the server reports
`Running Java 25 (... JetBrains s.r.o. JBR-25.0.3+1-329.124-jcef)` and the plugin initializes. Now
`Ctrl+F9` also handles added/removed methods and fields.

The dev server runs on 25 while the plugin still **compiles** against Java 21 - the toolchain is
unchanged, and Java 21 bytecode runs fine on a 25 JVM.

`-XX:+AllowEnhancedClassRedefinition` is **only valid on a JBR/DCEVM JVM**; a stock JDK refuses to
start with it. That is why it is not in the default `runServer.jvmArgs`.

### Level 3 - HotswapAgent (optional, rarely worth it here)

HotswapAgent adds *framework* reloading - Spring beans, Hibernate mappings, resource files. A Paper
plugin uses none of that, and DCEVM already covers the structural changes. Get `hotswap-agent.jar`
from <https://github.com/HotswapProjects/HotswapAgent/releases> (the HotSwapHelper IntelliJ plugin
also downloads one, to `~/.hotswap/hotswap-agent.jar`) and set:

```properties
runServer.javaVersion   = 25
runServer.javaVendor    = JetBrains
runServer.javaAgent     = C:/Users/you/.hotswap/hotswap-agent.jar
runServer.javaAgentArgs = disablePlugin=Log4j2
runServer.jvmArgs       = -Xms2G -Xmx2G -XX:+AllowEnhancedClassRedefinition -XX:HotswapAgent=external
```

`runServer.javaAgent` contributes the `-javaagent:` flag and `runServer.javaAgentArgs` is appended
after it as `-javaagent:<jar>=<args>`; `-XX:HotswapAgent=external` stays in `runServer.jvmArgs`
because it too is JBR-only.

**`disablePlugin=Log4j2` is not optional.** HotswapAgent's Log4j2 plugin tries to instrument
`org.apache.logging.log4j.core.LoggerContext`, but Paper loads log4j2 in a separate `URLClassLoader`
that cannot see `org.hotswap.agent.config.PluginManager`, so every startup prints
`CannotCompileException: no such class` stack traces. The server still boots, but the noise is
constant. Note the key is `disablePlugin` (singular) - `disabledPlugins` is the
`hotswap-agent.properties` key and is ignored as an agent argument.

Verified end to end: agent loads (`Loading Hotswap agent {2.0.2} - unlimited runtime class
redefinition`), zero HotswapAgent errors, plugin initializes.

### About the HotSwapHelper IntelliJ plugin

HotSwapHelper works by cloning a **run configuration** and relaunching it on a DCEVM JVM with the
agent attached. `runServer` is a Gradle task whose server JVM is forked by the Gradle daemon, not a
process IntelliJ launches, so HotSwapHelper cannot inject into it. That is fine - this build does
the same job through `runServer.javaVersion` / `javaVendor` / `javaAgent` / `jvmArgs`. The plugin is
still useful for the `hotswap-agent.jar` it downloads.

### What HotSwap can never do

Redefinition swaps bytecode. It does not re-run anything or rebuild existing objects, so a restart
is still required for:

- `onEnable` / `onDisable` / bootstrapper / loader changes - they already ran
- registering or unregistering event listeners, commands or bStats charts
- `paper-plugin.yml` changes (dependencies, api-version, main class)
- new fields on objects that already exist - they get default values, not your initialiser
- anything already cached or held by CraftEngine through `join-classpath: true`

### Where it pays off in this project

The converter code (`converter/**`, mappers, geometry, textures) is pure logic triggered by a
command, which is the ideal shape for HotSwap: edit a mapper, `Ctrl+F9`, re-run the convert command.

For that same code the *fastest* loop is often no server at all. The suite is pure unit tests and runs in about a
second:

```bash
./gradlew :Plugin:test --tests '*KeyRegistryTest*'
```

The suite runs the same way: one test class at a time is the fastest feedback loop.

## Migration notes (Maven → Gradle)

- The ten `pom.xml` files have been deleted; Gradle is the only build system. They remain in git
  history if you ever need to compare - `git show 84ce318:pom.xml` for the old root POM.
  If IntelliJ still shows the project as Maven, unlink it in the Maven tool window and re-import
  from `settings.gradle.kts`.
- Maven's `provided` scope maps to Gradle's `compileOnly`, but Maven also puts `provided`
  dependencies on the test classpath. `craftengineconverter.java-conventions` restores that with
  `testImplementation.extendsFrom(compileOnly)`.
- Resource filtering is applied only to `paper-plugin.yml` and `translations/**/messages.yml` - the
  only resources that ever contained `${...}` tokens. The resource files themselves are unchanged.
- Repositories live in `craftengineconverter.java-conventions`, not in `settings.gradle.kts`, so
  there is a single declaration site.
- There is no paperweight-userdev: the plugin uses no server internals, so `:Plugin` compiles
  against plain `paper-api` like every other module. Brigadier comes with `paper-api`. Tests that
  need a library the server jar used to bundle (the SQLite driver) declare it as `testRuntimeOnly`.
- `fr.robie:yamllibrary:1.0-SNAPSHOT` is published to no remote repository; it is `mvn install`ed
  into `~/.m2` by hand. Maven resolved it implicitly, Gradle cannot, so the convention plugin has a
  `mavenLocal()` entry **restricted to that one module**. Publishing yamllibrary somewhere real is
  the only thing standing between this build and a clean-machine CI run - see
  `craftengineconverter.java-conventions.gradle.kts`.

## Known upstream defect: JitPack parent-POM case collision

`MessageFlow` and `Paper-Dispatch` are published to JitPack with **both** the root aggregator and
the child module, whose artifactIds differ only in case:

| module | declared parent |
| --- | --- |
| `com.github.1robie.MessageFlow:message-flow` | `com.github.1robie.MessageFlow:Message-Flow` |
| `com.github.1robie.paper-dispatch:paper-dispatch` | `com.github.1robie.paper-dispatch:Paper-Dispatch` |

On a case-insensitive filesystem (Windows, default macOS) the parent resolves back to the child, so
Gradle walks an infinite parent chain and dies with a bare `java.lang.StackOverflowError` deep in
`GradlePomModuleDescriptorParser`. It is order-dependent: a warm metadata cache hides it, which is
why a CLI build can pass while an IntelliJ sync fails.

The workaround lives in `craftengineconverter.java-conventions.gradle.kts`: the jitpack repository
(already scoped to `com.github.1robie.*`) declares `metadataSources { artifact() }`, so Gradle takes
the jars and never reads those POMs. Nothing is lost - both are shaded fat jars, and the only
dependency either POM declares is `paper-api` at `provided` scope.

**The real fix is upstream.** In the `MessageFlow` and `Paper-Dispatch` repos, rename the root
aggregator's `artifactId` so it no longer collides case-insensitively with its child module (e.g.
`message-flow-parent`). Once republished, delete the `metadataSources` block.

To check whether any dependency has a cyclic parent chain, look for two POMs in the same cache
directory whose names differ only in case:

```bash
find ~/.gradle/caches/modules-2/files-2.1 -name '*.pom' -printf '%f\n' | sort -f | uniq -Di
```
