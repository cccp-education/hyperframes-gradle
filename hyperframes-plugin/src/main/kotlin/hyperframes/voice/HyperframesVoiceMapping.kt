package hyperframes.voice

import contracts.i18n.LanguageCatalog
import video.kernel.voice.VoiceCatalog
import video.kernel.voice.VoiceSpec
import video.kernel.voice.VoiceTier

/**
 * Piper TTS models + espeak voices per language code, and their projection as
 * the neutral N1 [VoiceCatalog] (HF-VOICE-PROVIDER A-5).
 *
 * The kernel carries the **voice model** (`VoiceSpec`/`VoiceCatalog`, N1); each
 * engine carries its own per-language mapping. This is a deliberate **N2
 * verbatim duplication** of `capsule`'s `VoiceMapping` (doctrine S-162,
 * "implementation N2 duplication is tolerated"), exactly like
 * [hyperframes.post.HyperframesTtsCommand] duplicates capsule's TTS command: a
 * second engine needs the same table, and N2 must never import another N2.
 *
 * Covers all [LanguageCatalog] languages (22). Piper model keys are validated
 * against the rhasspy/piper-voices registry (`voices.json`).
 */
object HyperframesVoiceMapping {
    private val piperModelByCode: Map<String, String> =
        mapOf(
            "fr" to "fr_FR-siwis-medium",
            "en" to "en_US-lessac-medium",
            "es" to "es_ES-carlfm-x_low",
            "de" to "de_DE-thorsten-medium",
            "zh" to "zh_CN-huayan-medium",
            "hi" to "hi_IN-cmu-medium",
            "ar" to "ar_JO-kareem-medium",
            "bn" to "bn_IN-mms-medium",
            "pt" to "pt_BR-francisca-medium",
            "ru" to "ru_RU-irina-medium",
            "ur" to "ur_PK-gul-medium",
            "it" to "it_IT-paola-medium",
            "nl" to "nl_NL-pim-medium",
            "el" to "el_GR-rapunzelina-medium",
            "tr" to "tr_TR-dfki-medium",
            "vi" to "vi_VN-vais1000-medium",
            "th" to "th_TH-tsync2-medium",
            "id" to "id_ID-news_tts-medium",
            "ko" to "ko_KR-kss-medium",
            "ja" to "ja_JA-hi_fi_captain-medium",
            "sr" to "sr_RS-serbski_institut-medium",
            "fa" to "fa_IR-amir-medium",
        )

    /** espeak accepts the bare ISO 639-1 code for every supported language. */
    fun espeakVoice(code: String): String? = if (piperModelByCode.containsKey(code)) code else null

    fun piperModel(code: String): String? = piperModelByCode[code]

    fun supportedCodes(): Set<String> = piperModelByCode.keys

    /**
     * Exposes the mapping as the neutral N1 [VoiceCatalog]: one Piper (`NEURAL`)
     * + one espeak (`FORMANT`) voice per [LanguageCatalog] language.
     */
    fun voiceCatalog(): VoiceCatalog =
        VoiceCatalog(
            voices =
                LanguageCatalog.ALL.flatMap { language ->
                    val code = language.code
                    listOfNotNull(
                        piperModel(code)?.let {
                            VoiceSpec(
                                id = "piper-$code",
                                name = "Piper (${language.nativeName})",
                                language = language,
                                provider = "piper",
                                tier = VoiceTier.NEURAL,
                            )
                        },
                        espeakVoice(code)?.let {
                            VoiceSpec(
                                id = "espeak-$code",
                                name = "espeak (${language.nativeName})",
                                language = language,
                                provider = "espeak",
                                tier = VoiceTier.FORMANT,
                            )
                        },
                    )
                },
        )
}
