package movora.shim

import java.io.File
import java.lang.reflect.InvocationTargetException
import java.net.URLClassLoader

// Sandbox-only reflection runner: args = <compiled-tests-dir> [class-name-filter]
fun main(args: Array<String>) {
    val dir = File(args[0])
    val filter = args.getOrNull(1)
    val loader = URLClassLoader(arrayOf(dir.toURI().toURL()), Thread.currentThread().contextClassLoader)
    val classNames = dir.walkTopDown().filter { it.isFile && it.name.endsWith(".class") && !it.name.contains('$') }
        .map { it.relativeTo(dir).path.removeSuffix(".class").replace(File.separatorChar, '.') }.sorted().toList()
    var passed = 0
    val failed = mutableListOf<String>()
    for (cn in classNames) {
        if (filter != null && !cn.substringAfterLast('.').contains(filter)) continue
        val cls = loader.loadClass(cn)
        fun annotated(simple: String) = cls.declaredMethods.filter { m -> m.annotations.any { it.annotationClass.java.name == "org.junit.jupiter.api.$simple" } }
        val tests = annotated("Test").sortedBy { it.name }
        for (t in tests) {
            val id = "${cls.simpleName}.${t.name}"
            try {
                val inst = cls.getDeclaredConstructor().newInstance()
                annotated("BeforeEach").forEach { it.isAccessible = true; it.invoke(inst) }
                try { t.isAccessible = true; t.invoke(inst) } finally { annotated("AfterEach").forEach { it.isAccessible = true; it.invoke(inst) } }
                passed++
                println("PASS  $id")
            } catch (e: InvocationTargetException) {
                failed += id
                println("FAIL  $id: ${e.targetException}")
            } catch (e: Throwable) {
                failed += id
                println("ERROR $id: $e")
            }
        }
    }
    println("\n${passed + failed.size} tests, $passed passed, ${failed.size} failed")
    if (passed + failed.size == 0) { println("NO TESTS RAN"); System.exit(2) }
    System.exit(if (failed.isEmpty()) 0 else 1)
}
