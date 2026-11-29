package com.rikudai.karma.ia

import android.content.Context
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.ResponseFormat
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.ThinkingConfig
import com.rikudai.karma.dominio.Motor
import java.io.File
import java.util.concurrent.Executors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Gemma 4 E2B pelo LiteRT-LM. Todo o trabalho nativo fica em uma única thread. */
class Gemma(context: Context, private val modelo: ModeloLocal) : AvaliadorDeTarefa {
  private val prefs = context.getSharedPreferences("ia", Context.MODE_PRIVATE)
  private val cache = File(context.cacheDir, "litert").apply { mkdirs() }
  private val escopo = CoroutineScope(
    SupervisorJob() + Executors.newSingleThreadExecutor { Thread(it, "gemma") }.asCoroutineDispatcher())
  private var motor: Engine? = null
  private var descarga: Job? = null

  /** Chamado ao abrir "Nova tarefa": o carregamento pode levar 10 s. */
  fun preparar() {
    descarga?.cancel()
    if (modelo.pronto) escopo.launch { runCatching { carregar() } }
  }

  /** Libera a memória um minuto depois de a tela fechar. */
  fun soltar() {
    descarga?.cancel()
    descarga = escopo.launch {
      delay(60_000)
      motor?.close()
      motor = null
    }
  }

  override suspend fun avaliar(titulo: String): Avaliacao? {
    if (!modelo.pronto) return null
    // A chamada nativa não é cancelável: se o tempo acabar, ela termina sozinha nesta thread.
    return escopo.async { perguntar(titulo) }.await()
  }

  private fun perguntar(titulo: String): Avaliacao? {
    val config = ConversationConfig(
      systemInstruction = Contents.of(Prompt.SISTEMA),
      samplerConfig = SamplerConfig(topK = 1, topP = 1.0, temperature = 0.0),
      thinkingConfig = ThinkingConfig(false, 0),
      enableResponseFormat = true,
    )
    return carregar().createConversation(config).use { c ->
      val r = c.sendMessage(Prompt.pergunta(titulo), maxOutputToken = 200, responseFormat = ResponseFormat.json(Prompt.ESQUEMA))
      Prompt.ler(r.toString(), Motor.GEMMA)
    }
  }

  private fun carregar(): Engine = motor ?: run {
    // Se a GPU derrubou o app da última vez, a marca ficou gravada e usamos a CPU.
    val novo = if (prefs.getBoolean(GPU_FALHOU, false)) iniciar(Backend.CPU()) else {
      prefs.edit().putBoolean(GPU_FALHOU, true).commit()
      runCatching { iniciar(Backend.GPU()) }
        .onSuccess { prefs.edit().putBoolean(GPU_FALHOU, false).commit() }
        .getOrElse { iniciar(Backend.CPU()) }
    }
    novo.also { motor = it }
  }

  private fun iniciar(backend: Backend): Engine {
    val e = Engine(EngineConfig(modelPath = modelo.arquivo.path, backend = backend, maxNumTokens = 2048, cacheDir = cache.path))
    try {
      e.initialize()
    } catch (t: Throwable) {
      runCatching { e.close() }
      throw t
    }
    return e
  }

  private companion object { const val GPU_FALHOU = "gpu_falhou" }
}
