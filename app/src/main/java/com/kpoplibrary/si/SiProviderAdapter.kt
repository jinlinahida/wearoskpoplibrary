package com.kpoplibrary.si

import kotlinx.coroutines.flow.Flow

interface SiProviderAdapter {
    val protocol: SiProtocol

    fun stream(request: SiRequest): Flow<SiEvent>
}
