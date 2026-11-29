package com.rikudai.karma.ia

import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.prompt.Generation
import com.rikudai.karma.dominio.Motor
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.collect

enum class EstadoNano { INCOMPATIVEL, BAIXAVEL, BAIXANDO, PRONTO }

/** Gemini Nano do sistema. Só em aparelhos compatíveis e com o app aberto. */
class Nano : AvaliadorDeTarefa {
  private val modelo by lazy { Generation.getClient() }

  suspend fun estado(): EstadoNano = try {
    when (modelo.checkStatus()) {
      FeatureStatus.AVAILABLE -> EstadoNano.PRONTO
      FeatureStatus.DOWNLOADABLE -> EstadoNano.BAIXAVEL
      FeatureStatus.DOWNLOADING -> EstadoNano.BAIXANDO
      else -> EstadoNano.INCOMPATIVEL
    }
  } catch (e: CancellationException) {
    throw e
  } catch (_: Throwable) {
    EstadoNano.INCOMPATIVEL
  }

  suspend fun baixar(): Boolean = try {
    modelo.download().collect()
    estado() == EstadoNano.PRONTO
  } catch (e: CancellationException) {
    throw e
  } catch (_: Throwable) {
    false
  }

  override suspend fun avaliar(titulo: String): Avaliacao? {
    if (estado() != EstadoNano.PRONTO) return null
    val r = modelo.generateContent(Prompt.SISTEMA + "\nResponda só com o JSON.\n" + Prompt.pergunta(titulo) + " ->")
    return r.candidates.firstOrNull()?.text?.let { Prompt.ler(it, Motor.NANO) }
  }
}
