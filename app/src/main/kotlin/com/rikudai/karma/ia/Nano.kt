package com.rikudai.karma.ia

import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.prompt.Generation
import com.rikudai.karma.dominio.Motor
import kotlinx.coroutines.flow.collect

enum class EstadoNano { INCOMPATIVEL, BAIXAVEL, BAIXANDO, PRONTO }

/** Gemini Nano do sistema. Só em aparelhos compatíveis e com o app aberto. */
class Nano : AvaliadorDeTarefa {
  private val modelo by lazy { Generation.getClient() }

  suspend fun estado(): EstadoNano = runCatching {
    when (modelo.checkStatus()) {
      FeatureStatus.AVAILABLE -> EstadoNano.PRONTO
      FeatureStatus.DOWNLOADABLE -> EstadoNano.BAIXAVEL
      FeatureStatus.DOWNLOADING -> EstadoNano.BAIXANDO
      else -> EstadoNano.INCOMPATIVEL
    }
  }.getOrDefault(EstadoNano.INCOMPATIVEL)

  suspend fun baixar() { runCatching { modelo.download().collect() } }

  override suspend fun avaliar(titulo: String): Avaliacao? {
    if (estado() != EstadoNano.PRONTO) return null
    val r = modelo.generateContent(Prompt.SISTEMA + "\nResponda só com o JSON.\n" + Prompt.pergunta(titulo) + " ->")
    return r.candidates.firstOrNull()?.text?.let { Prompt.ler(it, Motor.NANO) }
  }
}
