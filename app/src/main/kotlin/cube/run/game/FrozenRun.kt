package cube.run.game

import java.lang.reflect.Field
import java.lang.reflect.Modifier
import java.util.IdentityHashMap
import java.util.zip.CRC32

/**
 * The live run as bytes, and back into the same objects: every field of the
 * game's own classes (each row and obstacle mid-swing, every coin and pickup,
 * the cube mid-jump, the roadside, the bonus world, the timers, the camera…),
 * without a hand-written list that a new field could slip past.
 *
 * What it walks: the [Root]s' fields, and the fields of every object they reach
 * whose class is in `cube.run.game`, plus colours, vectors, the camera's pose and
 * the lists and arrays holding them. It leaves alone `@Transient` fields, statics
 * (except the [Root]'s own) and anything else: GL resources, Android, the HUD
 * session, lambdas. Those keep whatever the live game already holds, which is why
 * a restore writes into the existing objects instead of replacing them. Catalog
 * entries (skins, worlds, bonus worlds, sections) are kept by name and index, so
 * they come back as the very same objects.
 *
 * Every class is written with its field list. If any class reached by an image
 * has changed since (an app update), [restore] refuses the whole image before
 * touching anything, and the run resumes from its named keys instead (see `resume.md`).
 */
object FrozenRun {
    private const val MAGIC = 0x43524631 // "CRF1"
    private const val FORMAT = 1

    /** A starting point of the walk: an object's fields, or a Kotlin `object`'s statics ([instance] null). */
    class Root(val type: Class<*>, val instance: Any?)

    // ---- value tags
    private const val NULL = 0
    private const val REF = 1
    private const val OBJ = 2
    private const val STR = 3
    private const val ENUM = 4
    private const val CONST = 5
    private const val SKIP = 6
    private const val LIST = 7
    private const val ARRAY = 8
    private const val INT = 9
    private const val FLOAT = 10
    private const val BOOL = 11
    private const val LONG = 12
    private const val DOUBLE = 13
    private const val SINGLETON = 14

    // ---- field kinds
    private const val K_REF = 0
    private const val K_INT = 1
    private const val K_FLOAT = 2
    private const val K_BOOL = 3
    private const val K_LONG = 4
    private const val K_DOUBLE = 5
    private const val K_SHORT = 6
    private const val K_BYTE = 7
    private const val K_CHAR = 8

    /** Restoring could not use this value: leave the field as the live game has it. */
    private val SKIPPED = Any()

    /** The camera keeps only its pose: its matrices and frustum follow from it. */
    private val PARTIAL: Map<String, List<String>> = mapOf(
        "cube.run.core.Gdx3DGame" to listOf("bgBottom", "bgTop", "burstGravity", "calmWash", "cam", "flashColor",
            "preciseTime", "shakeMag", "shards", "slowLeft", "slowScale", "time", "timeScale"),
        "cube.run.core.gfx.ShardSystem" to listOf("live", "pool", "recycle"),
        "com.badlogic.gdx.graphics.PerspectiveCamera" to listOf("fieldOfView"),
        "com.badlogic.gdx.graphics.Camera" to listOf("direction", "far", "near", "position", "up"),
    )
    /** Plain values outside the game's package, kept whole (random generators too: the road ahead stays the same). */
    private val VALUES = setOf("com.badlogic.gdx.graphics.Color", "com.badlogic.gdx.math.Vector2",
        "com.badlogic.gdx.math.Vector3", "com.badlogic.gdx.math.Quaternion", "com.badlogic.gdx.math.Matrix4",
        "cube.run.core.gfx.ShardSystem\$Shard", "kotlin.random.XorWowRandom")

    /** Catalogs whose entries are shared by reference: written as where they live, never copied. */
    private val CATALOGS = listOf("cube.run.data.Skins", "cube.run.data.BubbleSkins", "cube.run.data.Trails",
        "cube.run.data.Shards", "cube.run.data.Worlds", "cube.run.data.Bonus", "cube.run.game.track.Sections",
        "cube.run.game.space.SpaceSections", "cube.run.game.world.biome.BiomeLooks")

    // ------------------------------------------------------------------ shapes

    private class Shape(val type: Class<*>, val fields: Array<Field>, val kinds: IntArray, val statics: Boolean) {
        /** Field names and types: an image is only read into classes that still have exactly these. */
        val signature: String = buildString {
            append(type.name)
            for (f in fields) append(';').append(f.name).append(':').append(f.type.name)
        }
        /** Every field it has is kept, so a fresh instance can stand in for one the live game lacks. */
        var whole = true
    }

    private val shapes = HashMap<Class<*>, Shape>()
    private val staticShapes = HashMap<Class<*>, Shape>()

    private fun kindOf(t: Class<*>) = when (t) {
        Int::class.javaPrimitiveType -> K_INT
        Float::class.javaPrimitiveType -> K_FLOAT
        Boolean::class.javaPrimitiveType -> K_BOOL
        Long::class.javaPrimitiveType -> K_LONG
        Double::class.javaPrimitiveType -> K_DOUBLE
        Short::class.javaPrimitiveType -> K_SHORT
        Byte::class.javaPrimitiveType -> K_BYTE
        Char::class.javaPrimitiveType -> K_CHAR
        else -> K_REF
    }

    private val walkables = HashMap<Class<*>, Boolean>()
    private val singletons = HashMap<Class<*>, Any?>()

    /** Plain run data whose fields the walk follows. */
    private fun walkable(t: Class<*>): Boolean = walkables.getOrPut(t) { isWalkable(t) }

    private fun isWalkable(t: Class<*>): Boolean {
        val name = t.name
        if (name in VALUES || name in PARTIAL) return true
        if (!name.startsWith("cube.run.game.")) return false
        if (t.isAnonymousClass || t.isSynthetic || name.contains("\$\$") || name.contains("Lambda")) return false
        if (Function::class.java.isAssignableFrom(t) || Runnable::class.java.isAssignableFrom(t)) return false
        if (singleton(t) != null) return false
        return true
    }

    private fun singleton(t: Class<*>): Any? = if (singletons.containsKey(t)) singletons[t] else findSingleton(t).also { singletons[t] = it }

    private fun findSingleton(t: Class<*>): Any? = runCatching {
        val f = t.getDeclaredField("INSTANCE")
        if (Modifier.isStatic(f.modifiers) && f.type == t) { f.isAccessible = true; f.get(null) } else null
    }.getOrNull()

    private fun shape(t: Class<*>): Shape = shapes.getOrPut(t) {
        val list = ArrayList<Field>()
        var c: Class<*>? = t
        while (c != null && c != Any::class.java) {
            val only = PARTIAL[c.name]
            if (only != null || c.name.startsWith("cube.run.game.") || c.name in VALUES) {
                val own = c.declaredFields.filter { f ->
                    val m = f.modifiers
                    !Modifier.isStatic(m) && !Modifier.isTransient(m) && (only == null || f.name in only)
                }.sortedBy { it.name }
                own.forEach { it.isAccessible = true }
                list.addAll(0, own)
            }
            c = c.superclass
        }
        Shape(t, list.toTypedArray(), IntArray(list.size) { kindOf(list[it].type) }, statics = false).also { s ->
            s.whole = t.name !in PARTIAL && list.size == countFields(t) && list.all { kept(it.type) }
        }
    }

    /** A field of type [t] can be rebuilt from an image (a fresh instance would otherwise lack it). */
    private fun kept(t: Class<*>): Boolean = t.isPrimitive || t == String::class.java || t.isEnum || t == Any::class.java ||
        walkable(t) || t.name.startsWith("cube.run.data.") || List::class.java.isAssignableFrom(t) ||
        java.util.Collection::class.java.isAssignableFrom(t) || t.isArray && kept(t.componentType!!)

    /** Every instance field the class has, kept or not. */
    private fun countFields(t: Class<*>): Int {
        var n = 0
        var c: Class<*>? = t
        while (c != null && c != Any::class.java) { n += c.declaredFields.count { !Modifier.isStatic(it.modifiers) }; c = c.superclass }
        return n
    }

    /** A Kotlin `object`'s state lives in its class's static fields. */
    private fun staticShape(t: Class<*>): Shape = staticShapes.getOrPut(t) {
        val own = t.declaredFields.filter { f ->
            val m = f.modifiers
            Modifier.isStatic(m) && !Modifier.isFinal(m) && !Modifier.isTransient(m) && f.name != "INSTANCE"
        }.sortedBy { it.name }
        own.forEach { it.isAccessible = true }
        Shape(t, own.toTypedArray(), IntArray(own.size) { kindOf(own[it].type) }, statics = true)
    }

    // ------------------------------------------------------------------ constants

    private class Constants(val byObject: IdentityHashMap<Any, Pair<String, Int>>, val byName: HashMap<String, Any>)
    private val constants: Constants by lazy {
        val byObject = IdentityHashMap<Any, Pair<String, Int>>()
        val byName = HashMap<String, Any>()
        for (name in CATALOGS) {
            val t = runCatching { Class.forName(name) }.getOrNull() ?: continue
            val holder = singleton(t)
            for (f in t.declaredFields.sortedBy { it.name }) {
                if (!Modifier.isStatic(f.modifiers) || f.type.isPrimitive || f.name == "INSTANCE") continue
                f.isAccessible = true
                val v = runCatching { f.get(holder) }.getOrNull() ?: continue
                val key = "$name#${f.name}"
                val items: List<Any?> = when (v) {
                    is List<*> -> v
                    is Array<*> -> v.toList()
                    is String, is Number, is Boolean, is Function<*> -> continue
                    else -> listOf(v)
                }
                for ((i, item) in items.withIndex()) {
                    if (item == null || item is String || item is Number || item is Boolean || item is IntArray) continue
                    if (!byObject.containsKey(item)) byObject[item] = key to i
                    byName["$key[$i]"] = item
                }
            }
        }
        Constants(byObject, byName)
    }

    // ------------------------------------------------------------------ capture

    private class Out {
        var buf = ByteArray(64 * 1024)
        var size = 0
        fun room(n: Int) { if (size + n > buf.size) buf = buf.copyOf(maxOf(buf.size * 2, size + n)) }
        fun byte(v: Int) { room(1); buf[size++] = v.toByte() }
        fun int(v: Int) { room(4); buf[size++] = (v ushr 24).toByte(); buf[size++] = (v ushr 16).toByte(); buf[size++] = (v ushr 8).toByte(); buf[size++] = v.toByte() }
        fun long(v: Long) { int((v ushr 32).toInt()); int(v.toInt()) }
        fun varInt(value: Int) { var v = value; while (v and 0x7F.inv() != 0) { byte(v and 0x7F or 0x80); v = v ushr 7 }; byte(v) }
        fun float(v: Float) = int(java.lang.Float.floatToRawIntBits(v))
        fun double(v: Double) = long(java.lang.Double.doubleToRawLongBits(v))
        fun string(s: String) { val b = s.toByteArray(Charsets.UTF_8); varInt(b.size); room(b.size); System.arraycopy(b, 0, buf, size, b.size); size += b.size }
    }

    private class Writer {
        val out = Out()
        val ids = IdentityHashMap<Any, Int>()
        val classes = HashMap<Class<*>, Int>()
        val classOrder = ArrayList<Class<*>>()
        val names = HashMap<String, Int>()
        val nameOrder = ArrayList<String>()
        var report: StringBuilder? = null
        var trace: MutableList<String>? = null
        val tracing: Boolean get() = report != null || trace != null
        fun classId(t: Class<*>): Int = classes.getOrPut(t) { classOrder.add(t); classOrder.size - 1 }
        fun nameId(s: String): Int = names.getOrPut(s) { nameOrder.add(s); nameOrder.size - 1 }
    }

    /** The writer of the last capture, kept so a capture every few seconds does not grow a fresh buffer. */
    private var spare: Writer? = null

    /**
     * Freeze [roots] into bytes. GL thread, between frames. [report] (tests) receives
     * every class written with its instance count, and every value left out with where it was;
     * [trace] (tests) every value written, as `path=value`, to compare two runs field by field.
     */
    fun capture(roots: List<Root>, report: StringBuilder? = null, trace: MutableList<String>? = null): ByteArray {
        val w = spare?.also { it.out.size = 0; it.ids.clear(); it.classes.clear(); it.classOrder.clear(); it.names.clear(); it.nameOrder.clear() } ?: Writer()
        spare = null
        w.report = report
        w.trace = trace
        try {
            w.out.varInt(roots.size)
            for (root in roots) {
                if (root.instance == null) {
                    val s = staticShape(root.type)
                    w.out.varInt(w.classId(root.type))
                    writeFields(w, s, null, root.type.simpleName)
                } else {
                    writeAny(w, root.instance, root.type.simpleName)
                }
            }
            // The header (class table, names) goes first so a reader can refuse an image before touching anything.
            val head = Out()
            head.int(MAGIC); head.int(FORMAT)
            head.varInt(w.classOrder.size)
            for (t in w.classOrder) {
                head.string(t.name)
                head.string(if (roots.any { it.instance == null && it.type == t }) staticShape(t).signature else signatureOf(t))
            }
            head.varInt(w.nameOrder.size)
            for (n in w.nameOrder) head.string(n)
            val crc = CRC32().apply { update(w.out.buf, 0, w.out.size) }
            head.long(crc.value)
            head.int(w.out.size)
            val bytes = ByteArray(head.size + w.out.size)
            System.arraycopy(head.buf, 0, bytes, 0, head.size)
            System.arraycopy(w.out.buf, 0, bytes, head.size, w.out.size)
            if (report != null) {
                report.append("bytes ").append(bytes.size).append('\n')
                val counts = HashMap<String, Int>()
                for (o in w.ids.keys) counts.merge(o.javaClass.name, 1, Int::plus)
                counts.entries.sortedByDescending { it.value }.forEach { report.append("  ").append(it.value).append(" × ").append(it.key).append('\n') }
            }
            return bytes
        } finally {
            w.report = null; w.trace = null
            w.ids.clear()
            spare = w
        }
    }

    private fun signatureOf(t: Class<*>): String = when {
        t.isArray -> t.name
        List::class.java.isAssignableFrom(t) || java.util.Collection::class.java.isAssignableFrom(t) -> t.name
        t.isEnum || t.superclass?.isEnum == true -> t.name
        singleton(t) != null -> t.name
        else -> shape(t).signature
    }

    private fun writeFields(w: Writer, s: Shape, obj: Any?, path: String) {
        val o = w.out
        for (i in s.fields.indices) {
            val f = s.fields[i]
            if (w.trace != null && s.kinds[i] != K_REF) w.trace!!.add("$path.${f.name}=${f.get(obj)}")
            when (s.kinds[i]) {
                K_INT -> o.int(f.getInt(obj))
                K_FLOAT -> o.float(f.getFloat(obj))
                K_BOOL -> o.byte(if (f.getBoolean(obj)) 1 else 0)
                K_LONG -> o.long(f.getLong(obj))
                K_DOUBLE -> o.double(f.getDouble(obj))
                K_SHORT -> o.int(f.getShort(obj).toInt())
                K_BYTE -> o.byte(f.getByte(obj).toInt())
                K_CHAR -> o.int(f.getChar(obj).code)
                // A `by lazy` property is kept as its value (built now if it has not been yet).
                else -> f.get(obj).let { v -> writeAny(w, if (v is Lazy<*>) v.value else v, if (w.tracing) path + "." + f.name else path) }
            }
        }
    }

    /** Can [v] be written as something a restore can rebuild (not [SKIP])? */
    private fun writable(v: Any?): Boolean {
        if (v == null || v is String || v is Enum<*> || v is Int || v is Float || v is Boolean || v is Long || v is Double) return true
        if (constants.byObject.containsKey(v)) return true
        val t = v.javaClass
        if (t.isArray) return t.componentType!!.isPrimitive || (v as Array<*>).all { writable(it) }
        if (v is ArrayList<*> || v is kotlin.collections.ArrayDeque<*> || v is java.util.ArrayDeque<*>) return (v as Collection<*>).all { writable(it) }
        return walkable(t) || (t.name.startsWith("cube.run.") && singleton(t) != null)
    }

    private fun writeAny(w: Writer, v: Any?, path: String) {
        val o = w.out
        if (v == null) { o.byte(NULL); w.trace?.add("$path=null"); return }
        w.ids[v]?.let { o.byte(REF); o.varInt(it); w.trace?.add("$path=@$it"); return }
        if (w.trace != null && (v is String || v is Enum<*> || v is Number || v is Boolean)) w.trace!!.add("$path=$v")
        when (v) {
            is String -> { o.byte(STR); o.string(v); return }
            is Enum<*> -> { o.byte(ENUM); o.varInt(w.classId(v.declaringJavaClass)); o.string(v.name); return }
            is Int -> { o.byte(INT); o.int(v); return }
            is Float -> { o.byte(FLOAT); o.float(v); return }
            is Boolean -> { o.byte(BOOL); o.byte(if (v) 1 else 0); return }
            is Long -> { o.byte(LONG); o.long(v); return }
            is Double -> { o.byte(DOUBLE); o.double(v); return }
        }
        constants.byObject[v]?.let { (name, index) -> o.byte(CONST); o.varInt(w.nameId(name)); o.varInt(index); w.trace?.add("$path=$name[$index]"); return }
        val t = v.javaClass
        if (t.isArray) {
            if (!writable(v)) { skip(w, v, path); return }
            o.byte(ARRAY); o.varInt(w.classId(t)); w.ids[v] = w.ids.size
            when (v) {
                is FloatArray -> { o.varInt(v.size); for (x in v) o.float(x) }
                is IntArray -> { o.varInt(v.size); for (x in v) o.int(x) }
                is BooleanArray -> { o.varInt(v.size); for (x in v) o.byte(if (x) 1 else 0) }
                is LongArray -> { o.varInt(v.size); for (x in v) o.long(x) }
                is DoubleArray -> { o.varInt(v.size); for (x in v) o.double(x) }
                is ShortArray -> { o.varInt(v.size); for (x in v) o.int(x.toInt()) }
                is ByteArray -> { o.varInt(v.size); for (x in v) o.byte(x.toInt()) }
                is CharArray -> { o.varInt(v.size); for (x in v) o.int(x.code) }
                else -> { val a = v as Array<*>; o.varInt(a.size); for ((i, x) in a.withIndex()) writeAny(w, x, if (w.tracing) "$path[$i]" else path) }
            }
            w.trace?.let { t -> if (v !is Array<*>) t.add("$path=" + java.lang.reflect.Array.getLength(v).let { n -> (0 until n).joinToString(",") { java.lang.reflect.Array.get(v, it).toString() } }) }
            return
        }
        if (v is ArrayList<*> || v is kotlin.collections.ArrayDeque<*> || v is java.util.ArrayDeque<*>) {
            if (!writable(v)) { skip(w, v, path); return }
            val c = v as Collection<*>
            o.byte(LIST); o.varInt(w.classId(t)); w.ids[v] = w.ids.size
            o.varInt(c.size)
            var i = 0
            w.trace?.add("$path.size=${c.size}")
            for (x in c) writeAny(w, x, if (w.tracing) "$path[${i++}]" else path)
            return
        }
        if (walkable(t)) {
            o.byte(OBJ); o.varInt(w.classId(t)); w.ids[v] = w.ids.size
            writeFields(w, shape(t), v, path)
            return
        }
        if (t.name.startsWith("cube.run.") && singleton(t) != null) { o.byte(SINGLETON); o.varInt(w.classId(t)); return }
        skip(w, v, path)
    }

    private fun skip(w: Writer, v: Any, path: String) {
        w.out.byte(SKIP)
        w.report?.append("  left out ")?.append(path)?.append(": ")?.append(v.javaClass.name)?.append('\n')
    }

    // ------------------------------------------------------------------ restore

    private class In(val buf: ByteArray, var pos: Int) {
        fun byte(): Int = buf[pos++].toInt() and 0xFF
        fun int(): Int = (byte() shl 24) or (byte() shl 16) or (byte() shl 8) or byte()
        fun long(): Long = (int().toLong() shl 32) or (int().toLong() and 0xFFFFFFFFL)
        fun varInt(): Int { var shift = 0; var r = 0; while (true) { val b = byte(); r = r or ((b and 0x7F) shl shift); if (b and 0x80 == 0) return r; shift += 7 } }
        fun float(): Float = java.lang.Float.intBitsToFloat(int())
        fun double(): Double = java.lang.Double.longBitsToDouble(long())
        fun string(): String { val n = varInt(); val s = String(buf, pos, n, Charsets.UTF_8); pos += n; return s }
    }

    private class Reader(val inp: In, val classes: Array<Class<*>>, val names: Array<String>) {
        val objects = ArrayList<Any>()
        val claimed = IdentityHashMap<Any, Boolean>()
        /** Stand-ins read only to get past them (see [OBJ]): every reference to one is left alone too. */
        val dummies = IdentityHashMap<Any, Boolean>()
    }

    /** Why the last [restore] refused its image (tests and logs). */
    @Volatile var lastRefusal: String? = null
        private set

    /**
     * Thaw [bytes] into [roots] (the same list, in the same order, that [capture] froze).
     * False when the image is damaged or was written by a build whose classes differ: then
     * nothing has been changed. GL thread. An image that passed its checks and still
     * fails halfway throws, and the caller must treat the run as unusable.
     */
    fun restore(bytes: ByteArray, roots: List<Root>): Boolean {
        val inp = In(bytes, 0)
        val reader = try {
            if (inp.int() != MAGIC || inp.int() != FORMAT) return refuse("format")
            val classes = Array<Class<*>>(inp.varInt()) { Any::class.java }
            for (i in classes.indices) {
                val name = inp.string(); val sig = inp.string()
                val t = Class.forName(name)
                val local = if (roots.any { it.instance == null && it.type == t }) staticShape(t).signature else signatureOf(t)
                if (local != sig) return refuse("changed: $name")
                classes[i] = t
            }
            val names = Array(inp.varInt()) { inp.string() }
            for (n in names) if (constants.byName.keys.none { it.startsWith("$n[") }) return refuse("catalog: $n")
            val crc = inp.long(); val size = inp.int()
            if (size != bytes.size - inp.pos) return refuse("size")
            if (CRC32().apply { update(bytes, inp.pos, size) }.value != crc) return refuse("checksum")
            Reader(inp, classes, names)
        } catch (e: Exception) { return refuse("header: $e") }
        val inp2 = reader.inp
        if (inp2.varInt() != roots.size) return refuse("roots")
        for (root in roots) {
            if (root.instance == null) {
                val t = reader.classes[inp2.varInt()]
                if (t != root.type) throw IllegalStateException("root ${root.type.name} is ${t.name}")
                readFields(reader, staticShape(t), null)
            } else {
                val v = readAny(reader, root.instance)
                if (v !== root.instance) throw IllegalStateException("root ${root.type.name} not restored in place")
            }
        }
        lastRefusal = null
        return true
    }

    private fun refuse(why: String): Boolean { lastRefusal = why; return false }

    private fun readFields(r: Reader, s: Shape, obj: Any?) {
        val i0 = r.inp
        for (i in s.fields.indices) {
            val f = s.fields[i]
            when (s.kinds[i]) {
                K_INT -> f.setInt(obj, i0.int())
                K_FLOAT -> f.setFloat(obj, i0.float())
                K_BOOL -> f.setBoolean(obj, i0.byte() != 0)
                K_LONG -> f.setLong(obj, i0.long())
                K_DOUBLE -> f.setDouble(obj, i0.double())
                K_SHORT -> f.setShort(obj, i0.int().toShort())
                K_BYTE -> f.setByte(obj, i0.byte().toByte())
                K_CHAR -> f.setChar(obj, i0.int().toChar())
                else -> {
                    val held = f.get(obj)
                    // A `by lazy` property is restored into its live value; the delegate itself stays.
                    if (held is Lazy<*>) { readAny(r, held.value); continue }
                    val current = held
                    val v = readAny(r, current)
                    if (v !== SKIPPED && v !== current) f.set(obj, v)
                }
            }
        }
    }

    /** The live object [current] is reused for the value read if it is of the same class and still unclaimed. */
    private fun reuse(r: Reader, current: Any?, t: Class<*>): Any? =
        if (current != null && current.javaClass == t && !r.claimed.containsKey(current)) current else null

    private fun readAny(r: Reader, current: Any?): Any? {
        val inp = r.inp
        return when (val tag = inp.byte()) {
            NULL -> null
            REF -> r.objects[inp.varInt()].let { if (r.dummies.containsKey(it)) SKIPPED else it }
            STR -> inp.string()
            ENUM -> {
                val t = r.classes[inp.varInt()]
                val name = inp.string()
                t.enumConstants!!.first { (it as Enum<*>).name == name }
            }
            INT -> inp.int()
            FLOAT -> inp.float()
            BOOL -> inp.byte() != 0
            LONG -> inp.long()
            DOUBLE -> inp.double()
            CONST -> {
                val name = r.names[inp.varInt()]; val index = inp.varInt()
                constants.byName["$name[$index]"] ?: throw IllegalStateException("no $name[$index]")
            }
            SINGLETON -> singleton(r.classes[inp.varInt()])
            SKIP -> SKIPPED
            ARRAY -> readArray(r, r.classes[inp.varInt()], current)
            LIST -> readList(r, r.classes[inp.varInt()], current)
            OBJ -> {
                val t = r.classes[inp.varInt()]
                val s = shape(t)
                val existing = reuse(r, current, t)
                val target = existing ?: allocate(t)
                r.objects.add(target); r.claimed[target] = true
                readFields(r, s, target)
                // A fresh stand-in for a class with parts the image leaves out would lack them: keep the live value.
                if (existing == null && !s.whole) { r.dummies[target] = true; SKIPPED } else target
            }
            else -> throw IllegalStateException("tag $tag")
        }
    }

    private fun readArray(r: Reader, t: Class<*>, current: Any?): Any {
        val inp = r.inp
        val n = inp.varInt()
        val c = t.componentType!!
        val existing = reuse(r, current, t)?.takeIf { java.lang.reflect.Array.getLength(it) == n }
        val a = existing ?: java.lang.reflect.Array.newInstance(c, n)
        r.objects.add(a); r.claimed[a] = true
        when (a) {
            is FloatArray -> for (i in 0 until n) a[i] = inp.float()
            is IntArray -> for (i in 0 until n) a[i] = inp.int()
            is BooleanArray -> for (i in 0 until n) a[i] = inp.byte() != 0
            is LongArray -> for (i in 0 until n) a[i] = inp.long()
            is DoubleArray -> for (i in 0 until n) a[i] = inp.double()
            is ShortArray -> for (i in 0 until n) a[i] = inp.int().toShort()
            is ByteArray -> for (i in 0 until n) a[i] = inp.byte().toByte()
            is CharArray -> for (i in 0 until n) a[i] = inp.int().toChar()
            else -> {
                @Suppress("UNCHECKED_CAST") val arr = a as Array<Any?>
                for (i in 0 until n) { val v = readAny(r, arr[i]); if (v !== SKIPPED) arr[i] = v }
            }
        }
        return a
    }

    private fun readList(r: Reader, t: Class<*>, current: Any?): Any {
        val inp = r.inp
        val existing = reuse(r, current, t)
        @Suppress("UNCHECKED_CAST")
        val list = (existing ?: allocateList(t)) as MutableCollection<Any?>
        r.objects.add(list); r.claimed[list] = true
        val old = list.toTypedArray()
        list.clear()
        val n = inp.varInt()
        for (i in 0 until n) {
            val v = readAny(r, old.getOrNull(i))
            if (v !== SKIPPED) list.add(v) else old.getOrNull(i)?.let { list.add(it) }
        }
        return list
    }

    private fun allocateList(t: Class<*>): Any = t.getDeclaredConstructor().newInstance()

    private val unsafe: Any? by lazy {
        runCatching {
            val u = Class.forName("sun.misc.Unsafe")
            val f = u.getDeclaredField("theUnsafe"); f.isAccessible = true; f.get(null)
        }.getOrNull()
    }
    private val allocateInstance by lazy { unsafe?.javaClass?.getMethod("allocateInstance", Class::class.java) }

    /** A blank instance: every field is about to be written, so no constructor runs. */
    private fun allocate(t: Class<*>): Any =
        allocateInstance?.invoke(unsafe, t) ?: t.getDeclaredConstructor().apply { isAccessible = true }.newInstance()
}
