package hyperframes.reader

import asciidoc.kernel.AsciiDocCapability
import asciidoc.kernel.AsciiDocEngine
import asciidoc.kernel.AsciiDocEngineResolver
import asciidoc.kernel.AsciiDocReadOptions
import asciidoc.kernel.AsciiDocResult
import asciidoc.kernel.AsciiDocSource
import asciidoc.kernel.engine.AsciidocKmpEngine
import asciidoc.kernel.engine.AsciidoctorJEngine

/**
 * HF-ASCIIDOC-KERNEL (HF-AK-1) — engine-neutral reader port.
 *
 * HyperFrames reads the source document once per generation. The *reading*
 * engine is a configuration detail: AsciidoctorJ is the reference
 * (`asciidoctorj`), `asciidoc-kmp` is the opt-in (`-Pasciidoc.engine=kmp`).
 * The renderer stays AsciidoctorJ: only the neutral model produced here is
 * engine-independent.
 *
 * The port re-exposes the N1 contract (`AsciiDocEngine`) without leaking the
 * engine types into callers; adapters live in this package.
 */
fun interface AsciiDocReader {
    fun read(
        source: AsciiDocSource,
        options: AsciiDocReadOptions,
    ): AsciiDocResult
}

/** Convenience overload: reads with the engine defaults. */
fun AsciiDocReader.read(source: AsciiDocSource): AsciiDocResult = read(source, AsciiDocReadOptions())

/**
 * Adapter from an N1 [AsciiDocEngine] to the HyperFrames reader port.
 *
 * The engine id is kept for diagnostics; callers never depend on it.
 */
class KernelAsciiDocReader(
    private val engine: AsciiDocEngine,
) : AsciiDocReader {
    val engineId: String get() = engine.id

    override fun read(
        source: AsciiDocSource,
        options: AsciiDocReadOptions,
    ): AsciiDocResult = engine.read(source, options)
}

/**
 * Registration and selection of the available N1 engines.
 *
 * Selection is explicit: an unknown id is rejected by the N1 resolver, never
 * silently degraded to the default.
 */
object AsciiDocReaders {
    /** Reference engine — the workspace default. */
    const val DEFAULT_ENGINE_ID: String = "asciidoctorj"

    /** Opt-in engine (`-Pasciidoc.engine=kmp`); its preprocessor is not released yet. */
    const val KMP_ENGINE_ID: String = "asciidoc-kmp"

    /** Engine ids accepted by [create], in canonical form. */
    fun availableEngineIds(): Set<String> = setOf(DEFAULT_ENGINE_ID, KMP_ENGINE_ID)

    /** A resolver wired with both adapters, defaulting to the reference engine. */
    fun resolver(defaultId: String = DEFAULT_ENGINE_ID): AsciiDocEngineResolver =
        AsciiDocEngineResolver(
            engines = listOf(AsciidoctorJEngine(), AsciidocKmpEngine()),
            defaultId = canonical(defaultId),
        )

    /**
     * Creates a reader for [engineId].
     *
     * @throws asciidoc.kernel.AsciiDocEngineException when the id is unknown.
     */
    fun create(engineId: String?): AsciiDocReader {
        val selected = canonical(engineId)
        val engine = resolver().require(AsciiDocCapability.READER, selected)
        return KernelAsciiDocReader(engine)
    }

    /**
     * Normalises the accepted spellings used by the DSL/CLI to the canonical
     * engine id. Unknown values are returned lowercased so the resolver can
     * reject them with an actionable message.
     */
    fun canonical(engineId: String?): String =
        when (val id = engineId?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }) {
            null -> DEFAULT_ENGINE_ID
            "kmp", "asciidoc-kmp", "asciidoc.kmp" -> KMP_ENGINE_ID
            "asciidoctorj", "asciidoctor-j", "default" -> DEFAULT_ENGINE_ID
            else -> id
        }
}
