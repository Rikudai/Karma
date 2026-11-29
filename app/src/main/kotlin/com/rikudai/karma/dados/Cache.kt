package com.rikudai.karma.dados

import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

/** Última leitura, para ver sem internet. Um arquivo por pessoa, apagado ao sair. */
class Cache(private val pasta: File) {
  private val json = Json { ignoreUnknownKeys = true }

  suspend fun ler(eu: String): Painel? = withContext(Dispatchers.IO) {
    runCatching { json.decodeFromString<Painel>(arquivo(eu).readText()) }.getOrNull()?.takeIf { it.eu == eu }
  }

  suspend fun gravar(p: Painel): Unit = withContext(Dispatchers.IO) {
    runCatching {
      val novo = File(pasta, "painel-${p.eu}.tmp")
      novo.writeText(json.encodeToString(Painel.serializer(), p))
      novo.renameTo(arquivo(p.eu).also { it.delete() })
    }
  }

  fun limpar() { pasta.listFiles { f -> f.name.startsWith("painel-") }?.forEach { it.delete() } }

  private fun arquivo(eu: String) = File(pasta, "painel-$eu.json")
}
