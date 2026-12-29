package hyperframes.reader

import asciidoc.kernel.AsciiDocAdmonition
import asciidoc.kernel.AsciiDocBlock
import asciidoc.kernel.AsciiDocContainer
import asciidoc.kernel.AsciiDocDocument
import asciidoc.kernel.AsciiDocListing
import asciidoc.kernel.AsciiDocLiteral
import asciidoc.kernel.AsciiDocParagraph
import asciidoc.kernel.AsciiDocSection
import asciidoc.kernel.plainText
import hyperframes.media.BackgroundImage
import hyperframes.media.BackgroundImageParser
import hyperframes.notes.SpeakerNote
import hyperframes.notes.SpeakerNotesDocument
import hyperframes.notes.SpeakerNotesExtractor
import hyperframes.sound.MusicDeclaration
import hyperframes.sound.SfxDeclaration
import hyperframes.sound.SoundBlockParseResult
import hyperframes.sound.SoundBlockParser
import video.kernel.notes.SpeakerNoteBlockParser

/**
 * HF-AK-2 — one scene of the engine-neutral source, with the HyperFrames DSL
 * it carries (`[NOTE.speaker]`, `[.hyperframes-music]`, `[.hyperframes-sfx]`,
 * `[.hyperframes-background]`).
 */
public data class SourceScene(
    val title: String,
    val notes: List<SpeakerNote> = emptyList(),
    val music: MusicDeclaration? = null,
    val sfx: List<SfxDeclaration> = emptyList(),
    val background: BackgroundImage? = null,
)

/**
 * The HyperFrames-relevant view of an [AsciiDocDocument], independent of the
 * engine that produced it ([engineId]).
 *
 * Both adapters (`asciidoctorj`, `asciidoc-kmp`) expose the same neutral model,
 * so the same source yields the same [scenes] and [notes] — the guarantee that
 * the reader port is effective with either engine.
 */
public data class HyperframesSource(
    val engineId: String,
    val scenes: List<SourceScene> = emptyList(),
    val notes: SpeakerNotesDocument = SpeakerNotesDocument(),
)

/**
 * Extracts the HyperFrames DSL from the **neutral model** (not from a source
 * scan). This replaces the consumer-side source scanning (speaker notes, sound,
 * background, scenes) while the renderer stays AsciidoctorJ.
 *
 * Pure — no I/O, no Gradle, no renderer.
 */
public object HyperframesSourceExtractor {
    public const val MUSIC_ROLE: String = "hyperframes-music"
    public const val SFX_ROLE: String = "hyperframes-sfx"
    public const val BACKGROUND_ROLE: String = "hyperframes-background"

    public fun extract(
        document: AsciiDocDocument,
        source: String,
        engineId: String = AsciiDocReaders.DEFAULT_ENGINE_ID,
        headingLevel: Int = SpeakerNoteBlockParser.DEFAULT_HEADING_LEVEL,
        noteMarker: String = SpeakerNoteBlockParser.DEFAULT_NOTE_MARKER,
    ): HyperframesSource {
        val notes = SpeakerNotesExtractor.extract(document, source, headingLevel, noteMarker)
        val scenes =
            sceneSections(document, headingLevel).mapIndexed { index, section ->
                val blocks = flatten(section.blocks)
                SourceScene(
                    title = section.title.plainText().trim(),
                    notes = notes.notes.filter { it.sceneIndex == index + 1 },
                    music =
                        blocks.firstNotNullOfOrNull { block ->
                            roleText(block, MUSIC_ROLE)?.let { text ->
                                (SoundBlockParser.parseMusic(text) as? SoundBlockParseResult.Parsed)?.declaration
                            }
                        },
                    sfx =
                        blocks.mapNotNull { block ->
                            roleText(block, SFX_ROLE)?.let { text ->
                                (SoundBlockParser.parseSfx(text) as? SoundBlockParseResult.Parsed)?.declaration
                            }
                        },
                    background =
                        blocks.firstNotNullOfOrNull { block ->
                            roleText(block, BACKGROUND_ROLE)?.let(BackgroundImageParser::parse)
                        },
                )
            }
        return HyperframesSource(engineId = engineId, scenes = scenes, notes = notes)
    }

    /** Top-level scene sections (the `==` level), in document order. */
    private fun sceneSections(
        document: AsciiDocDocument,
        headingLevel: Int,
    ): List<AsciiDocSection> {
        require(headingLevel >= 1) { "headingLevel must be >= 1 (was $headingLevel)" }
        val modelLevel = headingLevel - 1
        val scenes = mutableListOf<AsciiDocSection>()

        fun visit(blocks: List<AsciiDocBlock>) {
            blocks.forEach { block ->
                if (block is AsciiDocSection) {
                    when {
                        block.level == modelLevel -> scenes += block
                        block.level < modelLevel -> visit(block.blocks)
                    }
                }
            }
        }
        visit(document.blocks)
        return scenes
    }

    /** Flattens the scene subtree so role blocks are found at any nesting. */
    private fun flatten(blocks: List<AsciiDocBlock>): List<AsciiDocBlock> =
        blocks.flatMap { block ->
            when (block) {
                is AsciiDocSection -> listOf(block) + flatten(block.blocks)
                is AsciiDocContainer -> listOf(block) + flatten(block.blocks)
                is AsciiDocAdmonition -> listOf(block) + flatten(block.blocks)
                else -> listOf(block)
            }
        }

    /** The text of [block] when it carries [role]; `null` otherwise. */
    private fun roleText(
        block: AsciiDocBlock,
        role: String,
    ): String? {
        if (block.metadata?.roles?.contains(role) != true) return null
        return blockText(block)
    }

    private fun blockText(block: AsciiDocBlock): String =
        when (block) {
            is AsciiDocListing -> block.text
            is AsciiDocLiteral -> block.text
            is AsciiDocParagraph -> block.inlines.plainText()
            is AsciiDocContainer -> block.blocks.joinToString("\n") { blockText(it) }
            is AsciiDocAdmonition -> block.blocks.joinToString("\n") { blockText(it) }
            else -> ""
        }
}
