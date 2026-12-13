package hyperframes.voice

import contracts.i18n.LanguageCatalog
import video.kernel.voice.VoiceSelector
import video.kernel.voice.VoiceTier
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/**
 * HF-VOICE-PROVIDER A-5 — [HyperframesVoiceMapping.voiceCatalog] exposes the
 * per-language Piper/espeak mapping as the neutral N1 `VoiceCatalog`.
 */
class HyperframesVoiceMappingTest {
    @Test
    fun `the catalog has one neural and one formant voice per language`() {
        val catalog = HyperframesVoiceMapping.voiceCatalog()

        assertEquals(LanguageCatalog.ALL.size * 2, catalog.voices.size)
        LanguageCatalog.ALL.forEach { language ->
            val piper = catalog.find("piper-${language.code}")
            val espeak = catalog.find("espeak-${language.code}")
            assertNotNull(piper, "missing piper voice for ${language.code}")
            assertNotNull(espeak, "missing espeak voice for ${language.code}")
            assertEquals(VoiceTier.NEURAL, piper.tier)
            assertEquals(VoiceTier.FORMANT, espeak.tier)
        }
    }

    @Test
    fun `a language selection prefers the neural piper voice`() {
        val selection = VoiceSelector.select(HyperframesVoiceMapping.voiceCatalog(), languageCode = "fr")

        val selected = selection as video.kernel.voice.VoiceSelection.Selected
        assertEquals("piper-fr", selected.voice.id)
    }

    @Test
    fun `the fr piper model and espeak voice are defined`() {
        assertEquals("fr_FR-siwis-medium", HyperframesVoiceMapping.piperModel("fr"))
        assertEquals("fr", HyperframesVoiceMapping.espeakVoice("fr"))
    }
}
