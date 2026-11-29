package com.rikudai.karma.dados

import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

/** Última leitura, para ver sem internet. Um arquivo por pessoa, apagado ao sair. */
class Cache(private val pasta: File) {
  private val trava = Mutex()
  private val json = Json { ignoreUnknownKeys = true }

  suspend fun ler(eu: String): Painel? = withContext(Dispatchers.IO) {
    runCatching { json.decodeFromString<Painel>(arquivo(eu).readText()) }.getOrNull()?.takeIf { it.eu == eu }
  }

  /** Última pessoa que usou o app neste aparelho, para abrir sem internet quando a sessão não pôde ser renovada. */
  suspend fun ultima(): String? = withContext(Dispatchers.IO) {
    pasta.listFiles { f -> f.name.startsWith("painel-") && f.name.endsWith(".json") }?.maxByOrNull { it.lastModified() }
      ?.name?.removePrefix("painel-")?.removeSuffix(".json")
  }

  /** [aindaVale] é conferido com a trava na mão: uma gravação atrasada não ressuscita a conta que saiu. */
  suspend fun gravar(p: Painel, aindaVale: () -> Boolean = { true }): Unit = trava.withLock {
    withContext(Dispatchers.IO) {
      if (aindaVale()) runCatching {
        val novo = File(pasta, "painel-${p.eu}.tmp")
        novo.writeText(json.encodeToString(Painel.serializer(), p))
        novo.renameTo(arquivo(p.eu))
      }
    }
  }

  suspend fun limpar(): Unit = trava.withLock {
    withContext(Dispatchers.IO) { pasta.listFiles { f -> f.name.startsWith("painel-") || f.name.startsWith(Fotos.PREFIXO) }?.forEach { it.delete() } }
  }

  private fun arquivo(eu: String) = File(pasta, "painel-$eu.json")
}
