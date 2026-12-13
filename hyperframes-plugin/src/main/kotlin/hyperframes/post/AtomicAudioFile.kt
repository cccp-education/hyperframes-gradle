package hyperframes.post

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING

/**
 * Atomic audio writes for the narration engines.
 *
 * A take is first written to a sibling `<name>.part` file, then moved onto its
 * final name in one step. A reader (the mux task, a watcher, a second build) can
 * therefore never see a half-written take, and an interrupted synthesis never
 * leaves a truncated `narration-<n>.wav` behind that the next build would reuse
 * as if it were complete.
 *
 * Never throws (the TTS port contract): any I/O failure yields `false` and the
 * temporary file is removed.
 */
internal object AtomicAudioFile {
    /** Writes [bytes] to [output] atomically; `false` on an empty payload or I/O failure. */
    fun write(
        output: File,
        bytes: ByteArray,
    ): Boolean {
        if (bytes.isEmpty()) return false
        return publish(output) { part ->
            part.writeBytes(bytes)
            true
        }
    }

    /**
     * Runs [producer] against a temporary `.part` file, then moves it onto
     * [output] only when the producer reports success and actually wrote a
     * non-empty file. A failing producer (or an empty/missing result) discards
     * the temporary file and leaves [output] untouched.
     */
    fun publish(
        output: File,
        producer: (File) -> Boolean,
    ): Boolean {
        val part = partFileFor(output)
        return runCatching {
            output.parentFile?.mkdirs()
            part.delete()
            val produced = producer(part)
            if (!produced || !part.isFile || part.length() == 0L) {
                part.delete()
                return false
            }
            moveOnto(part, output)
            output.isFile && output.length() > 0L
        }.getOrElse {
            part.delete()
            false
        }
    }

    /** The temporary sibling used while [output] is being written. */
    fun partFileFor(output: File): File = File(output.parentFile ?: File("."), output.name + ".part")

    private fun moveOnto(
        part: File,
        output: File,
    ) {
        try {
            Files.move(part.toPath(), output.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
        } catch (e: Exception) {
            // Some file systems refuse ATOMIC_MOVE: a plain replace is still
            // far safer than writing the final file in place.
            Files.move(part.toPath(), output.toPath(), REPLACE_EXISTING)
        }
    }
}
