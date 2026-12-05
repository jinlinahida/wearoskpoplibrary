package com.kpoplibrary.si

import com.kpoplibrary.si.provider.ClaudeSiProvider
import com.kpoplibrary.si.provider.CustomSiProvider
import com.kpoplibrary.si.provider.DeepSeekSiProvider
import com.kpoplibrary.si.provider.GeminiSiProvider
import com.kpoplibrary.si.provider.OpenAiSiProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf

class SiClient(
    private val adapters: Map<SiProtocol, SiProviderAdapter> = defaultAdapters(),
) {
    fun supports(protocol: SiProtocol): Boolean = adapters.containsKey(protocol)

    fun stream(request: SiRequest): Flow<SiEvent> {
        val adapter = adapters[request.profile.protocol]
            ?: return flowOf(SiEvent.Failed(SiError(SiErrorCode.UNSUPPORTED_PROVIDER, "当前 SI 服务商尚未支持")))
        return adapter.stream(request).bufferTextDeltas(90)
    }

    companion object {
        fun defaultAdapters(
            transport: SiTransport = OkHttpSiTransport(),
        ): Map<SiProtocol, SiProviderAdapter> = mapOf(
            SiProtocol.DEEPSEEK_CHAT to DeepSeekSiProvider(transport),
            SiProtocol.ANTHROPIC_MESSAGES to ClaudeSiProvider(transport),
            SiProtocol.OPENAI_RESPONSES to OpenAiSiProvider(transport),
            SiProtocol.GEMINI_INTERACTIONS to GeminiSiProvider(transport),
            SiProtocol.OPENAI_CHAT to CustomSiProvider(transport),
        )
    }
}

internal fun Flow<SiEvent>.bufferTextDeltas(windowMs: Long): Flow<SiEvent> = flow {
    val pending = StringBuilder()
    var lastEmitAt = 0L
    collect { event ->
        if (event is SiEvent.TextDelta) {
            pending.append(event.text)
            val now = System.currentTimeMillis()
            if (lastEmitAt == 0L) {
                lastEmitAt = now
            } else if (now - lastEmitAt >= windowMs) {
                emit(SiEvent.TextDelta(pending.toString()))
                pending.clear()
                lastEmitAt = now
            }
        } else {
            if (pending.isNotEmpty()) {
                emit(SiEvent.TextDelta(pending.toString()))
                pending.clear()
            }
            emit(event)
        }
    }
    if (pending.isNotEmpty()) emit(SiEvent.TextDelta(pending.toString()))
}
