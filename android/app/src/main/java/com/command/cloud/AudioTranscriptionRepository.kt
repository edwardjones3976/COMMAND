package com.command.cloud

import android.content.Context
import com.command.BuildConfig
import kotlinx.coroutines.CancellationException
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.content
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "AudioTranscriptionRepo"
private val MODEL_NAME get() = BuildConfig.TRANSCRIPTION_MODEL

data class StructuredMissionNotes(
    val rawTranscript: String,
    val executiveSummary: String,
    val actionDirectives: List<String>,
    val targetMilestones: List<String>,
)

sealed interface TranscriptionState {
    data object Idle : TranscriptionState
    data object Transcribing : TranscriptionState
    data class Success(val notes: StructuredMissionNotes) : TranscriptionState
    data class Error(val message: String) : TranscriptionState
}

@Singleton
class AudioTranscriptionRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    val isConfigured: Boolean get() = BuildConfig.ENABLE_CLOUD_TRANSCRIPTION && MODEL_NAME.isNotBlank()

    private val model by lazy {
        Firebase.ai.generativeModel(modelName = MODEL_NAME)
    }

    suspend fun transcribeAudio(wavAudioBytes: ByteArray, uploadApproved: Boolean = false): Result<StructuredMissionNotes> = withContext(Dispatchers.IO) {
        if (!uploadApproved) return@withContext Result.failure(IllegalStateException("Explicit audio upload consent is required"))
        if (!isConfigured) return@withContext Result.failure(IllegalStateException("Cloud transcription is not configured or enabled"))
        if (wavAudioBytes.size > 9_600_044) return@withContext Result.failure(IllegalArgumentException("Recording exceeds five-minute limit"))
        try {
            withTimeoutOrNull(60_000L) {
                val promptText = """
                    You are the executive command voice transcriber for a military-precision ADHD focus system.
                    1. Transcribe all spoken words accurately and completely.
                    2. Analyze the spoken content and extract:
                       - An executive summary (1-2 crisp tactical sentences).
                       - High-priority action directives (bullet points of actionable tasks).
                       - Target milestones / deadlines mentioned.
                    
                    Format your response strictly as:
                    ---TRANSCRIPT---
                    [exact spoken transcription]
                    ---SUMMARY---
                    [concise executive summary]
                    ---DIRECTIVES---
                    - [Directive 1]
                    - [Directive 2]
                    ---MILESTONES---
                    - [Milestone 1]
                """.trimIndent()

                val prompt = content {
                    inlineData(wavAudioBytes, "audio/wav")
                    text(promptText)
                }

                val response = model.generateContent(prompt)
                val fullText = response.text.orEmpty()


                val notes = parseTranscription(fullText)
                Result.success(notes)
            } ?: Result.failure(IllegalStateException("Transcription timed out"))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun parseTranscription(rawText: String): StructuredMissionNotes {
        if (!rawText.contains("---TRANSCRIPT---")) {
            return StructuredMissionNotes(
                rawTranscript = rawText.trim(),
                executiveSummary = rawText.lines().firstOrNull().orEmpty(),
                actionDirectives = rawText.lines().filter { it.trim().startsWith("-") || it.trim().startsWith("Ã¢â‚¬Â¢") },
                targetMilestones = emptyList(),
            )
        }

        fun extractSection(startTag: String, endTags: List<String>): String {
            val startIndex = rawText.indexOf(startTag)
            if (startIndex == -1) return ""
            val contentStart = startIndex + startTag.length
            var contentEnd = rawText.length
            for (endTag in endTags) {
                val endIndex = rawText.indexOf(endTag, contentStart)
                if (endIndex != -1 && endIndex < contentEnd) {
                    contentEnd = endIndex
                }
            }
            return rawText.substring(contentStart, contentEnd).trim()
        }

        val transcript = extractSection("---TRANSCRIPT---", listOf("---SUMMARY---", "---DIRECTIVES---", "---MILESTONES---"))
        val summary = extractSection("---SUMMARY---", listOf("---DIRECTIVES---", "---MILESTONES---"))
        val directivesText = extractSection("---DIRECTIVES---", listOf("---MILESTONES---"))
        val milestonesText = extractSection("---MILESTONES---", emptyList())

        val directives = directivesText.lines()
            .map { it.trim().removePrefix("-").removePrefix("Ã¢â‚¬Â¢").trim() }
            .filter { it.isNotEmpty() }

        val milestones = milestonesText.lines()
            .map { it.trim().removePrefix("-").removePrefix("Ã¢â‚¬Â¢").trim() }
            .filter { it.isNotEmpty() }

        return StructuredMissionNotes(
            rawTranscript = transcript.ifEmpty { rawText.trim() },
            executiveSummary = summary.ifEmpty { "Transcribed command directive." },
            actionDirectives = directives,
            targetMilestones = milestones,
        )
    }
}
