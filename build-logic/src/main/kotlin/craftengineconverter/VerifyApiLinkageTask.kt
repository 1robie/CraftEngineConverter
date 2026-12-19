package craftengineconverter

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Classpath
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.objectweb.asm.ClassReader
import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.FieldVisitor
import org.objectweb.asm.Handle
import org.objectweb.asm.MethodVisitor
import org.objectweb.asm.Opcodes
import org.objectweb.asm.Type
import java.io.File
import java.util.zip.ZipFile

/**
 * Checks that the plugin jar, compiled against the oldest supported Paper, still links against the
 * newest one.
 *
 * Compiling the sources against the newest paper-api proves they are source compatible, but the
 * shipped bytecode was compiled against the oldest. It still breaks at runtime if a method it calls
 * changed its return type, became static, moved to an interface, or was removed - none of which a
 * source compile notices. This task reads every class of [jar] and resolves each class, method and
 * field reference whose owner lives in [apiPackages] against [apiClasspath], walking superclasses and
 * interfaces like the JVM does. A reference that would throw NoSuchMethodError, NoSuchFieldError,
 * NoClassDefFoundError or IncompatibleClassChangeError on that server fails the build.
 *
 * Shaded libraries in the jar are checked too: they call Bukkit as well.
 */
@CacheableTask
abstract class VerifyApiLinkageTask : DefaultTask() {

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val jar: RegularFileProperty

    /** The newest supported paper-api with its dependencies. */
    @get:Classpath
    abstract val apiClasspath: ConfigurableFileCollection

    /** Internal-name prefixes of the server API, e.g. `org/bukkit/`. */
    @get:Input
    abstract val apiPackages: ListProperty<String>

    @get:Input
    abstract val apiLabel: org.gradle.api.provider.Property<String>

    /**
     * References known not to run, as `caller -> member`: a problem is allowed when the method using
     * the reference contains `caller` and the description of the problem contains `member`. The JVM
     * links a call site only when it first runs, so an unreachable reference to a missing member is
     * harmless; list each one with the reason it cannot run.
     */
    @get:Input
    abstract val allowedUnresolved: ListProperty<String>

    @get:OutputFile
    abstract val report: RegularFileProperty

    private class Member(val name: String, val desc: String, val isStatic: Boolean)

    private class ClassInfo(
        val name: String,
        val isInterface: Boolean,
        val superName: String?,
        val interfaces: List<String>,
        val methods: List<Member>,
        val fields: List<Member>,
    )

    private class Index {
        val classes = HashMap<String, ClassInfo>()

        fun add(bytes: ByteArray) {
            val reader = ClassReader(bytes)
            val methods = ArrayList<Member>()
            val fields = ArrayList<Member>()
            reader.accept(object : ClassVisitor(Opcodes.ASM9) {
                override fun visitMethod(access: Int, name: String, desc: String, sig: String?, ex: Array<out String>?): MethodVisitor? {
                    methods += Member(name, desc, access and Opcodes.ACC_STATIC != 0)
                    return null
                }

                override fun visitField(access: Int, name: String, desc: String, sig: String?, value: Any?): FieldVisitor? {
                    fields += Member(name, desc, access and Opcodes.ACC_STATIC != 0)
                    return null
                }
            }, ClassReader.SKIP_CODE or ClassReader.SKIP_DEBUG or ClassReader.SKIP_FRAMES)
            classes.putIfAbsent(
                reader.className,
                ClassInfo(
                    reader.className,
                    reader.access and Opcodes.ACC_INTERFACE != 0,
                    reader.superName,
                    reader.interfaces.toList(),
                    methods,
                    fields,
                ),
            )
        }

        fun addJar(file: File, skipVersioned: Boolean = true) {
            ZipFile(file).use { zip ->
                for (entry in zip.entries()) {
                    val name = entry.name
                    if (!name.endsWith(".class") || name == "module-info.class") continue
                    if (skipVersioned && name.startsWith("META-INF/versions/")) continue
                    add(zip.getInputStream(entry).readBytes())
                }
            }
        }
    }

    /** One way the jar would fail to link. */
    private data class Problem(val where: String, val what: String)

    @TaskAction
    fun verify() {
        val prefixes = apiPackages.get()
        fun isApi(owner: String) = prefixes.any(owner::startsWith)

        val own = Index().apply { addJar(jar.get().asFile) }
        val api = Index().apply { apiClasspath.files.filter { it.isFile && it.name.endsWith(".jar") }.forEach(::addJar) }

        // JDK classes (java.lang.Object, Enum, Record, ...) are read from the JDK running this build, so
        // a lookup walks through them instead of giving up there: every hierarchy ends at Object.
        val jdk = Index()
        val jdkMissing = HashSet<String>()
        fun jdkLookup(name: String): ClassInfo? {
            jdk.classes[name]?.let { return it }
            if (name in jdkMissing) return null
            val bytes = ClassLoader.getSystemResourceAsStream("$name.class")?.use { it.readBytes() }
            if (bytes == null) {
                jdkMissing += name
                return null
            }
            jdk.add(bytes)
            return jdk.classes[name]
        }

        fun lookup(name: String): ClassInfo? = own.classes[name] ?: api.classes[name] ?: jdkLookup(name)

        /**
         * Resolves [name]+[desc] from [owner] up through superclasses and interfaces, JDK classes
         * included. Returns the declaring member, or `null` if not found. Reaching a class that is
         * nowhere (a dependency of a hook plugin left off [apiClasspath]) means "cannot tell", and is
         * not reported.
         */
        fun resolve(owner: String, name: String, desc: String, field: Boolean): Pair<Member?, Boolean> {
            val seen = HashSet<String>()
            val queue = ArrayDeque(listOf(owner))
            var reachedUnknown = false
            while (queue.isNotEmpty()) {
                val current = queue.removeFirst()
                if (!seen.add(current)) continue
                val info = lookup(current)
                if (info == null) {
                    reachedUnknown = true
                    continue
                }
                val members = if (field) info.fields else info.methods
                members.firstOrNull { it.name == name && it.desc == desc }?.let { return it to false }
                info.superName?.let(queue::add)
                queue.addAll(info.interfaces)
            }
            return null to reachedUnknown
        }

        val problems = LinkedHashSet<Problem>()
        var checked = 0

        fun checkClass(where: String, owner: String) {
            val name = Type.getObjectType(owner).let { if (it.sort == Type.ARRAY) it.elementType.internalName else owner }
            if (!isApi(name) || own.classes.containsKey(name)) return
            checked++
            if (api.classes[name] == null) problems += Problem(where, "class $name does not exist")
        }

        fun checkMember(where: String, opcode: Int, owner: String, name: String, desc: String, ownerIsInterface: Boolean) {
            if (owner.startsWith("[")) return // array clone() and the like
            val field = opcode == Opcodes.GETFIELD || opcode == Opcodes.PUTFIELD ||
                opcode == Opcodes.GETSTATIC || opcode == Opcodes.PUTSTATIC
            // Only references that end up in the API: a call on our own subclass of an API type
            // resolves into the API too, and is checked.
            // Only API owners, and our own classes that inherit from an API type (their inherited
            // members resolve into the API). JDK owners are the same on every server.
            val ours = own.classes.containsKey(owner)
            if (!isApi(owner) && !(ours && inheritsApi(owner, ::lookup, ::isApi))) return
            val ownerInfo = lookup(owner)
            checked++
            if (ownerInfo == null) {
                problems += Problem(where, "class $owner does not exist (needed for $name)")
                return
            }
            if (isApi(owner) && opcode != -1 && !field && ownerInfo.isInterface != ownerIsInterface) {
                val now = if (ownerInfo.isInterface) "an interface" else "a class"
                problems += Problem(where, "$owner is now $now (called as $name$desc)")
                return
            }
            val (member, reachedUnknown) = resolve(owner, name, desc, field)
            if (member == null) {
                if (!reachedUnknown) {
                    val kind = if (field) "field" else "method"
                    problems += Problem(where, "$kind $owner.$name $desc does not exist")
                }
                return
            }
            val wantsStatic = opcode == Opcodes.INVOKESTATIC || opcode == Opcodes.GETSTATIC || opcode == Opcodes.PUTSTATIC
            if (opcode != -1 && member.isStatic != wantsStatic) {
                val now = if (member.isStatic) "static" else "an instance member"
                problems += Problem(where, "$owner.$name $desc is now $now")
            }
        }

        ZipFile(jar.get().asFile).use { zip ->
            for (entry in zip.entries()) {
                val entryName = entry.name
                if (!entryName.endsWith(".class") || entryName.startsWith("META-INF/versions/") || entryName == "module-info.class") continue
                val reader = ClassReader(zip.getInputStream(entry).readBytes())
                val className = reader.className
                reader.accept(object : ClassVisitor(Opcodes.ASM9) {
                    override fun visit(version: Int, access: Int, name: String, sig: String?, superName: String?, interfaces: Array<out String>?) {
                        superName?.let { checkClass(className, it) }
                        interfaces?.forEach { checkClass(className, it) }
                    }

                    override fun visitMethod(access: Int, name: String, desc: String, sig: String?, ex: Array<out String>?): MethodVisitor {
                        val where = "$className.$name"
                        return object : MethodVisitor(Opcodes.ASM9) {
                            override fun visitMethodInsn(opcode: Int, owner: String, mName: String, mDesc: String, itf: Boolean) =
                                checkMember(where, opcode, owner, mName, mDesc, itf)

                            override fun visitFieldInsn(opcode: Int, owner: String, fName: String, fDesc: String) =
                                checkMember(where, opcode, owner, fName, fDesc, false)

                            override fun visitTypeInsn(opcode: Int, type: String) = checkClass(where, type)

                            override fun visitLdcInsn(value: Any?) {
                                if (value is Type && value.sort == Type.OBJECT) checkClass(where, value.internalName)
                            }

                            override fun visitInvokeDynamicInsn(n: String, d: String, bsm: Handle, vararg args: Any?) {
                                for (arg in args) {
                                    if (arg is Handle) {
                                        val op = when (arg.tag) {
                                            Opcodes.H_INVOKESTATIC -> Opcodes.INVOKESTATIC
                                            Opcodes.H_INVOKEINTERFACE -> Opcodes.INVOKEINTERFACE
                                            Opcodes.H_INVOKESPECIAL, Opcodes.H_NEWINVOKESPECIAL -> Opcodes.INVOKESPECIAL
                                            Opcodes.H_GETFIELD -> Opcodes.GETFIELD
                                            Opcodes.H_GETSTATIC -> Opcodes.GETSTATIC
                                            Opcodes.H_PUTFIELD -> Opcodes.PUTFIELD
                                            Opcodes.H_PUTSTATIC -> Opcodes.PUTSTATIC
                                            else -> Opcodes.INVOKEVIRTUAL
                                        }
                                        checkMember(where, op, arg.owner, arg.name, arg.desc, arg.isInterface)
                                    }
                                }
                            }
                        }
                    }
                }, ClassReader.SKIP_DEBUG or ClassReader.SKIP_FRAMES)
            }
        }

        val allowed = allowedUnresolved.getOrElse(emptyList()).map { entry ->
            val (caller, member) = entry.split("->").map(String::trim)
            caller to member
        }
        val allowedProblems = problems.filter { problem ->
            allowed.any { (caller, member) -> caller in problem.where && member in problem.what }
        }.toSet()
        problems.removeAll(allowedProblems)

        if (problems.isNotEmpty()) {
            val byWhat = problems.groupBy({ it.what }, { it.where })
            val text = byWhat.entries.take(40).joinToString("\n") { (what, wheres) ->
                "  $what\n    used by ${wheres.distinct().take(3).joinToString()}" +
                    if (wheres.distinct().size > 3) " and ${wheres.distinct().size - 3} more" else ""
            }
            throw GradleException(
                "${byWhat.size} API reference(s) in ${jar.get().asFile.name} would fail to link on " +
                    "${apiLabel.get()}:\n$text"
            )
        }

        val allowedNote = if (allowedProblems.isEmpty()) "" else " (${allowedProblems.size} known-unreachable reference(s) allowed)"
        val summary = "$checked API references, all linking on ${apiLabel.get()}$allowedNote"
        report.get().asFile.writeText("$summary\n")
        logger.lifecycle("verifyApiLinkage: $summary")
    }

    /** Whether [name], one of our own classes, has an API type somewhere above it. */
    private fun inheritsApi(name: String, lookup: (String) -> ClassInfo?, isApi: (String) -> Boolean): Boolean {
        val seen = HashSet<String>()
        val queue = ArrayDeque(listOf(name))
        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            if (!seen.add(current)) continue
            if (current != name && isApi(current)) return true
            val info = lookup(current) ?: continue
            info.superName?.let(queue::add)
            queue.addAll(info.interfaces)
        }
        return false
    }
}
