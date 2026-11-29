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
import kotlinx.coroutines.Deferred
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
  private var pendente: Deferred<Avaliacao?>? = null
  private var gpuProvada = false

  /** Chamado ao abrir "Nova tarefa": o carregamento pode levar 10 s. */
  fun preparar() {
    descarga?.cancel()
    escopo.launch { if (modelo.pronto) runCatching { carregar() } }
  }

  /** Libera a memória um minuto depois de a tela fechar. */
  fun soltar() {
    descarga?.cancel()
    descarga = escopo.launch {
      delay(60_000)
      fechar()
    }
  }

  /** Fecha já, para apagar o arquivo com segurança. Espera a resposta em andamento terminar. */
  suspend fun fecharAgora() {
    descarga?.cancel()
    pendente?.cancel()
    escopo.async { fechar() }.await()
  }

  private fun fechar() {
    val m = motor ?: return
    motor = null
    runCatching { m.close() }
    // Fechou em paz sem chegar a responder: não conta como queda da GPU.
    if (!gpuProvada) prefs.edit().putInt(QUEDAS_GPU, (prefs.getInt(QUEDAS_GPU, 0) - 1).coerceAtLeast(0)).commit()
  }

  override suspend fun avaliar(titulo: String): Avaliacao? {
    if (!modelo.pronto) return null
    descarga?.cancel()
    pendente?.cancel() // o pedido velho que ainda está na fila não atrasa este
    // A chamada nativa não é cancelável: se o tempo acabar, ela termina sozinha nesta thread.
    val tarefa = escopo.async { perguntar(titulo) }
    pendente = tarefa
    return try { tarefa.await() } finally { tarefa.cancel() }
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
      if (!gpuProvada) {
        gpuProvada = true
        prefs.edit().putInt(QUEDAS_GPU, 0).commit()
      }
      Prompt.ler(r.toString(), Motor.GEMMA)
    }
  }

  private fun carregar(): Engine = motor ?: run {
    // Conta a tentativa antes: se o driver da GPU derrubar o app, a conta fica. Com duas quedas, só CPU.
    val quedas = prefs.getInt(QUEDAS_GPU, 0)
    val novo = if (quedas >= 2) iniciar(Backend.CPU()).also { gpuProvada = true } else {
      prefs.edit().putInt(QUEDAS_GPU, quedas + 1).commit()
      runCatching { iniciar(Backend.GPU()) }.getOrElse {
        prefs.edit().putInt(QUEDAS_GPU, 2).commit()
        gpuProvada = true // a partir daqui é CPU; não zera a conta
        iniciar(Backend.CPU())
      }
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

  private companion object { const val QUEDAS_GPU = "quedas_gpu" }
}
