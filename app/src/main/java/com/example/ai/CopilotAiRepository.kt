package com.example.ai

import android.util.Log
import com.example.data.local.CopilotMessageEntity
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout

private const val TAG = "CopilotAiRepo"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

sealed interface CopilotStreamEvent {
    data class Delta(val accumulatedText: String) : CopilotStreamEvent
    data class Completed(
        val fullText: String,
        val tokenUsage: AiTokenUsage,
        val sources: List<GroundingSource> = emptyList(),
        val usedGroundedResearch: Boolean = false
    ) : CopilotStreamEvent
    data class Error(val message: String, val isTransientNetworkOrQuota: Boolean) : CopilotStreamEvent
}

class CopilotAiRepository {

    private fun createFlashLiteModel(maxTokens: Int): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = generationConfig {
                maxOutputTokens = maxTokens
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.MINIMAL
                }
            },
            systemInstruction = content { text(AiContextBuilder.buildSystemInstruction(groundedMode = false)) }
        )

    private fun createGroundedResearchModel(maxTokens: Int): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = generationConfig {
                maxOutputTokens = maxTokens
                thinkingConfig = thinkingConfig {
                    // gemini-4-hydrogen exige ThinkingLevel.LOW ou superior
                    thinkingLevel = ThinkingLevel.LOW
                }
            },
            tools = listOf(Tool.googleSearch()),
            systemInstruction = content { text(AiContextBuilder.buildSystemInstruction(groundedMode = true)) }
        )

    private val defaultChatModel by lazy { createFlashLiteModel(maxTokens = 650) }
    private val expandedChatModel by lazy { createFlashLiteModel(maxTokens = 1_200) }
    private val defaultGroundedModel by lazy { createGroundedResearchModel(maxTokens = 900) }
    private val expandedGroundedModel by lazy { createGroundedResearchModel(maxTokens = 1_400) }

    private val lightweightSummaryModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = generationConfig {
                maxOutputTokens = 220
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.MINIMAL
                }
            },
            systemInstruction = content {
                text("Resuma o histórico automotivo em no máximo 2 frases curtas em português brasileiro, focando apenas em fatos relevantes para economia de tokens.")
            }
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in msg }
        }
        val msg = e.message.orEmpty().lowercase()
        return "unable to resolve host" in msg || "timeout" in msg || "network" in msg
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Modelo principal excedeu ${PRIMARY_TIMEOUT_MS}ms; usando Flash-Lite fallback", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Erro transitório no modelo principal; usando Flash-Lite fallback", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    fun sendCopilotMessageStream(
        compactContext: String,
        userQuestion: String,
        trimmedHistory: List<CopilotMessageEntity>,
        executionTier: CopilotExecutionTier,
        maxOutputTokens: Int
    ): Flow<CopilotStreamEvent> = flow {
        val historyContent: List<Content> = trimmedHistory.map { msg ->
            content(role = if (msg.role == "user") "user" else "model") {
                text(msg.content)
            }
        }

        val promptPayload = buildString {
            appendLine("[CONTEXTO COMPACTO]")
            appendLine(compactContext)
            appendLine()
            appendLine("[MENSAGEM]")
            append(userQuestion.trim().take(600))
        }

        val flashModel = if (maxOutputTokens > 800) expandedChatModel else defaultChatModel
        val useGrounding = executionTier == CopilotExecutionTier.GROUNDED_RESEARCH
        val primaryModel = if (useGrounding) {
            if (maxOutputTokens > 1_000) expandedGroundedModel else defaultGroundedModel
        } else {
            flashModel
        }

        try {
            val result = runWithFallback(primary = primaryModel, fallback = flashModel) { model ->
                val chat = model.startChat(history = historyContent)
                val accumulated = StringBuilder()
                var lastUsage = AiTokenUsage()
                val foundSources = LinkedHashMap<String, GroundingSource>()

                chat.sendMessageStream(promptPayload).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        accumulated.append(delta)
                        emit(CopilotStreamEvent.Delta(accumulated.toString()))
                    }

                    chunk.usageMetadata?.let { meta ->
                        lastUsage = AiTokenUsage(
                            inputTokens = meta.promptTokenCount,
                            outputTokens = meta.candidatesTokenCount ?: 0,
                            thoughtTokens = meta.thoughtsTokenCount,
                            totalTokens = meta.totalTokenCount
                        )
                    }

                    chunk.candidates.firstOrNull()?.groundingMetadata?.groundingChunks?.forEach { gChunk ->
                        val web = gChunk.web
                        val uri = web?.uri
                        val title = web?.title
                        if (!uri.isNullOrBlank() && !title.isNullOrBlank()) {
                            foundSources[uri] = GroundingSource(title = title, uri = uri)
                        }
                    }
                }

                val finalText = accumulated.toString()
                val resolvedUsage = if (lastUsage.totalTokens > 0) {
                    lastUsage
                } else {
                    val estIn = CopilotRoutingPolicy.estimateTokens(promptPayload)
                    val estOut = CopilotRoutingPolicy.estimateTokens(finalText)
                    AiTokenUsage(
                        inputTokens = estIn,
                        outputTokens = estOut,
                        thoughtTokens = 0,
                        totalTokens = estIn + estOut
                    )
                }

                Triple(finalText, resolvedUsage, foundSources.values.toList())
            }

            val (finalReply, usage, sources) = result
            if (finalReply.isNotBlank()) {
                emit(
                    CopilotStreamEvent.Completed(
                        fullText = finalReply,
                        tokenUsage = usage,
                        sources = sources,
                        usedGroundedResearch = useGrounding && sources.isNotEmpty()
                    )
                )
            } else {
                emit(CopilotStreamEvent.Error("O modelo retornou uma resposta vazia.", false))
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Timeout após fallback no Copiloto", e)
            emit(
                CopilotStreamEvent.Error(
                    "Tempo limite atingido ao consultar a IA.",
                    isTransientNetworkOrQuota = true
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Falha ao consultar Firebase AI Logic", e)
            val isNetwork = isTransientAiFailure(e)
            emit(
                CopilotStreamEvent.Error(
                    e.localizedMessage ?: "Não foi possível obter resposta da IA online.",
                    isTransientNetworkOrQuota = isNetwork
                )
            )
        }
    }

    suspend fun summarizeCompactMemory(rawFacts: String): Result<String> {
        return try {
            val text = withTimeout(18_000L) {
                val sb = StringBuilder()
                lightweightSummaryModel.generateContentStream(rawFacts.take(800)).collect { chunk ->
                    sb.append(chunk.text.orEmpty())
                }
                sb.toString().trim()
            }
            if (text.isNotBlank()) Result.success(text) else Result.failure(IllegalStateException("Resumo vazio"))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Falha ao compactar memória via modelo leve", e)
            Result.failure(e)
        }
    }
}
