package local.photoframe.core.testing

/**
 * Loads test fixtures as classpath resources (design D2). Never read fixtures by
 * a path in the repository: these tests also run on the device, where only the
 * classpath exists.
 */
object Fixtures {
    /** Returns the bytes of the resource at [path], relative to the resources root. */
    fun bytes(path: String): ByteArray {
        val stream =
            Fixtures::class.java.classLoader?.getResourceAsStream(path)
                ?: throw IllegalArgumentException("fixture not on the classpath: $path")
        return stream.use { it.readBytes() }
    }

    /** Returns the resource at [path] decoded as UTF-8 text. */
    fun text(path: String): String = String(bytes(path), Charsets.UTF_8)
}
