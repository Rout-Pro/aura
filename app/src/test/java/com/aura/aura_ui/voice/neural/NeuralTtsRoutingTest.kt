package com.aura.aura_ui.voice.neural

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NeuralTtsRoutingTest {

    private fun input(
        mode: TtsEngineMode = TtsEngineMode.AUTO,
        language: SpeechLanguage = SpeechLanguage.ENGLISH,
        key: Boolean = true,
        network: Boolean = true,
        downloaded: Boolean = true,
        offlineLanguage: String? = "en",
    ) = TtsRouteInput(mode, language, key, network, downloaded, offlineLanguage)

    @Test
    fun `auto prefers premium online, then offline, never device voice`() {
        val route = NeuralTtsRouting.route(input())
        assertEquals(
            listOf(TtsEngineId.ELEVENLABS, TtsEngineId.PIPER),
            route.engines,
        )
        assertEquals(TtsEngineId.ELEVENLABS, route.primary)
        assertTrue(route.canSpeak)
        assertTrue(route.skipped.isEmpty())
    }

    @Test
    fun `auto without key or network falls to offline with reasons`() {
        val noKey = NeuralTtsRouting.route(input(key = false))
        assertEquals(listOf(TtsEngineId.PIPER), noKey.engines)
        assertTrue(noKey.skipped.getValue(TtsEngineId.ELEVENLABS).contains("key"))

        val noNetwork = NeuralTtsRouting.route(input(network = false))
        assertEquals(listOf(TtsEngineId.PIPER), noNetwork.engines)
        assertTrue(noNetwork.skipped.getValue(TtsEngineId.ELEVENLABS).contains("internet"))
    }

    @Test
    fun `online mode never falls back to piper or device voice`() {
        val ok = NeuralTtsRouting.route(input(mode = TtsEngineMode.ONLINE))
        assertEquals(listOf(TtsEngineId.ELEVENLABS), ok.engines)

        for (broken in listOf(
            input(mode = TtsEngineMode.ONLINE, key = false),
            input(mode = TtsEngineMode.ONLINE, network = false),
            input(mode = TtsEngineMode.ONLINE, key = false, network = false),
        )) {
            val route = NeuralTtsRouting.route(broken)
            assertTrue(route.engines.isEmpty())
            assertFalse(route.canSpeak)
            assertNull(route.primary)
            assertTrue(route.explanation.contains("cannot speak"))
            assertTrue(route.skipped.containsKey(TtsEngineId.PIPER))
            assertTrue(route.explanation.contains("device voice is never used"))
            assertTrue(route.explanation.contains("ElevenLabs key"))
        }
    }

    @Test
    fun `offline mode never uses the online voice`() {
        val route = NeuralTtsRouting.route(input(mode = TtsEngineMode.OFFLINE))
        assertEquals(listOf(TtsEngineId.PIPER), route.engines)
        assertTrue(route.skipped.getValue(TtsEngineId.ELEVENLABS).contains("Offline mode"))
    }

    @Test
    fun `devanagari hindi never goes to an english piper voice`() {
        val englishPiper = NeuralTtsRouting.route(
            input(
                mode = TtsEngineMode.OFFLINE,
                language = SpeechLanguage.DEVANAGARI_HINDI,
                offlineLanguage = "en",
            ),
        )
        assertTrue(englishPiper.engines.isEmpty())
        assertTrue(englishPiper.skipped.getValue(TtsEngineId.PIPER).contains("Hindi"))

        val hindiPiper = NeuralTtsRouting.route(
            input(
                mode = TtsEngineMode.OFFLINE,
                language = SpeechLanguage.DEVANAGARI_HINDI,
                offlineLanguage = "hi-IN",
            ),
        )
        assertEquals(listOf(TtsEngineId.PIPER), hindiPiper.engines)

        // Mixed text contains Devanagari, so it needs the Hindi voice too.
        val mixed = NeuralTtsRouting.route(
            input(
                mode = TtsEngineMode.AUTO,
                language = SpeechLanguage.MIXED,
                key = false,
                offlineLanguage = "en",
            ),
        )
        assertTrue(mixed.engines.isEmpty())
    }

    @Test
    fun `roman hinglish uses the english piper voice, not the hindi one`() {
        assertTrue(
            NeuralTtsRouting.offlineLanguageMatches(SpeechLanguage.ROMAN_HINGLISH, "en-US"),
        )
        assertFalse(
            NeuralTtsRouting.offlineLanguageMatches(SpeechLanguage.ROMAN_HINGLISH, "hi"),
        )
        assertFalse(
            NeuralTtsRouting.offlineLanguageMatches(SpeechLanguage.ENGLISH, "hi-IN"),
        )
        assertFalse(
            NeuralTtsRouting.offlineLanguageMatches(SpeechLanguage.DEVANAGARI_HINDI, null),
        )
    }

    @Test
    fun `not downloaded offline voice is skipped with an honest reason`() {
        // No Piper downloaded and no device voice allowed: honest silence.
        val route = NeuralTtsRouting.route(
            input(mode = TtsEngineMode.OFFLINE, downloaded = false, offlineLanguage = null),
        )
        assertTrue(route.engines.isEmpty())
        assertFalse(route.canSpeak)
        assertTrue(route.skipped.getValue(TtsEngineId.PIPER).contains("not downloaded"))
        assertTrue(route.explanation.contains("cannot speak"))
        assertTrue(route.explanation.contains("download the offline Piper voice"))
    }

    @Test
    fun `auto hindi with key speaks online first even if only english piper downloaded`() {
        val route = NeuralTtsRouting.route(
            input(language = SpeechLanguage.DEVANAGARI_HINDI, offlineLanguage = "en"),
        )
        assertEquals(listOf(TtsEngineId.ELEVENLABS), route.engines)
    }

    @Test
    fun `no mode or availability combination ever selects a device voice`() {
        // v35 hard rule: the only engines that exist are ElevenLabs and
        // Piper. Sweep every mode/language/availability combination and
        // prove no route can contain anything else, and that an empty
        // route always carries the honest silent prompt.
        val allowed = setOf(TtsEngineId.ELEVENLABS, TtsEngineId.PIPER)
        assertEquals(allowed, TtsEngineId.entries.toSet())
        for (mode in TtsEngineMode.entries) {
            for (language in SpeechLanguage.entries) {
                for (key in listOf(true, false)) {
                    for (network in listOf(true, false)) {
                        for (downloaded in listOf(true, false)) {
                            for (offlineLanguage in listOf("en", "hi", null)) {
                                val route = NeuralTtsRouting.route(
                                    input(mode, language, key, network, downloaded, offlineLanguage),
                                )
                                assertTrue(
                                    "route $route escaped the neural engines",
                                    route.engines.all { it in allowed },
                                )
                                assertTrue(route.skipped.keys.all { it in allowed })
                                if (route.engines.isEmpty()) {
                                    assertTrue(route.explanation.contains("stays silent"))
                                    assertTrue(
                                        route.explanation.contains("device voice is never used"),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------- metrics

    @Test
    fun `metrics summary is one honest line`() {
        val metrics = TtsSpeechMetrics(
            engine = TtsEngineId.ELEVENLABS,
            characterCount = 240,
            sentenceCount = 4,
            timeToFirstAudioMs = 820,
            totalDurationMs = 6400,
            interruptionCount = 0,
        )
        val summary = metrics.summary()
        assertTrue(summary.contains("ElevenLabs"))
        assertTrue(summary.contains("240 characters"))
        assertTrue(summary.contains("first audio in 820 ms"))
        assertTrue(summary.contains("total 6.4 s"))
        assertTrue(summary.contains("no interruptions"))
        assertEquals(37.5, metrics.charactersPerSecond!!, 0.01)
    }

    @Test
    fun `unmeasured first audio is reported as unmeasured, not invented`() {
        val metrics = TtsSpeechMetrics(
            engine = TtsEngineId.PIPER,
            characterCount = 50,
            sentenceCount = 1,
            timeToFirstAudioMs = null,
            totalDurationMs = 900,
            interruptionCount = 1,
            completed = false,
        )
        val summary = metrics.summary()
        assertTrue(summary.contains("first audio not measured"))
        assertTrue(summary.contains("1 interruption"))
        assertTrue(summary.contains("stopped early"))
        assertTrue(summary.contains("total 900 ms"))
    }

    @Test
    fun `aggregate summary averages only measured replies`() {
        val summary = listOf(
            TtsSpeechMetrics(TtsEngineId.ELEVENLABS, 100, 2, 800, 3000, 0),
            TtsSpeechMetrics(TtsEngineId.PIPER, 60, 1, null, 2000, 2),
            TtsSpeechMetrics(TtsEngineId.ELEVENLABS, 40, 1, 1000, 1500, 1),
        ).summarize()
        assertEquals(3, summary.replyCount)
        assertEquals(200, summary.totalCharacters)
        assertEquals(900L, summary.averageTimeToFirstAudioMs)
        assertEquals(3, summary.totalInterruptions)
        assertEquals(2, summary.repliesByEngine[TtsEngineId.ELEVENLABS])
        assertTrue(summary.summaryLine().contains("average first audio in 900 ms"))

        val empty = emptyList<TtsSpeechMetrics>().summarize()
        assertEquals("No speech measured yet.", empty.summaryLine())
        assertNull(empty.averageTimeToFirstAudioMs)
    }
}
