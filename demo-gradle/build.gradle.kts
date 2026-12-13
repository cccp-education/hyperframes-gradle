plugins {
    id("education.cccp.hyperframes")
}

// Voice: Fish Audio when FISH_API_KEY is set (FISH_VOICE_ID = a cloned voice,
// optional), otherwise the free edge-tts voices. Never commit a key.
val fishKey: String = providers.environmentVariable("FISH_API_KEY").orElse("").get()

hyperframes {
    inputDir.set(layout.projectDirectory.dir("src/docs"))
    outputDir.set(layout.buildDirectory.dir("hyperframes"))
    width.set(1920)
    height.set(1080)
    fps.set(30)
    outputName.set("un-document-une-video")
    cliScript.set(layout.projectDirectory.file("node_modules/hyperframes/bin/hyperframes.mjs").asFile.absolutePath)
    renderTimeoutMs.set(1_800_000L)

    chromeEnabled.set(true)
    chromeLabel.set("HYPERFRAMES · DEMO")
    entrancesEnabled.set(true)

    if (fishKey.isNotBlank()) {
        ttsProvider.set("fish")
        fishAudioApiKey.set(fishKey)
        fishAudioVoiceId.set(providers.environmentVariable("FISH_VOICE_ID").orElse(""))
    } else {
        ttsProvider.set("edge")
        edgeTtsVoice.set("fr-FR-HenriNeural")
        edgeTtsExecutable.set(providers.environmentVariable("EDGE_TTS").orElse("edge-tts"))
    }
}
