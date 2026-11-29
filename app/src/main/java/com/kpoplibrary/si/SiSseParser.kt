package com.kpoplibrary.si

import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

object SiSseParser {
    fun parse(input: InputStream): Flow<String> = flow {
        BufferedReader(InputStreamReader(input, Charsets.UTF_8)).use { reader ->
            val data = StringBuilder()
            while (true) {
                val line = reader.readLine() ?: break
                when {
                    line.isEmpty() -> {
                        if (data.isNotEmpty()) {
                            emit(data.toString())
                            data.clear()
                        }
                    }

                    line.startsWith(":") -> Unit
                    line.startsWith("data:") -> {
                        if (data.isNotEmpty()) data.append('\n')
                        data.append(line.removePrefix("data:").removePrefix(" "))
                    }
                }
            }
            if (data.isNotEmpty()) emit(data.toString())
        }
    }.flowOn(Dispatchers.IO)
}
