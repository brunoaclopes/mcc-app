package mcc.phone

/** Every text a phone strings object can produce for a fixed set of arguments. */
object PhoneTextDump {
    private fun samples(t: Class<*>): List<Any?> = when (t) {
        Int::class.javaPrimitiveType -> listOf(0, 1, 2, 5, 61, 3600)
        Int::class.javaObjectType -> listOf(0, 1, 2, 61, null)
        String::class.java -> listOf("Alpha", "4", "b c", "12")
        else -> if (t.isEnum) t.enumConstants.toList() else error("no samples for $t")
    }

    fun dump(obj: Any): String = buildString {
        val methods = obj.javaClass.methods.filter {
            it.returnType == String::class.java && it.declaringClass != Any::class.java && it.name != "toString"
        }.sortedBy { it.name }
        for (m in methods) {
            val pools = m.parameterTypes.map { samples(it) }
            val n = if (pools.isEmpty()) 1 else pools.maxOf { it.size }
            for (i in 0 until n) {
                val args = pools.mapIndexed { j, p -> p[(i * (j + 1) + j) % p.size] }
                if (m.name == "importStage" && (args[0] as Int) > 5) continue
                val out = try { m.invoke(obj, *args.toTypedArray()) } catch (e: java.lang.reflect.InvocationTargetException) { "!" + e.cause }
                append(m.name).append(args).append(" = ").append(out).append('\n')
            }
            if (m.name == "importStage") for (k in 0..5) append("importStage ").append(k).append(" = ").append(m.invoke(obj, k, 7)).append('\n')
        }
    }
}
