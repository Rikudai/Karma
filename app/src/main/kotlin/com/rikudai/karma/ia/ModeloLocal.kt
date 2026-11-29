package com.rikudai.karma.ia

import android.app.ActivityManager
import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

sealed interface EstadoModelo {
  data object Incompativel : EstadoModelo
  data object SemEspaco : EstadoModelo
  data object Ausente : EstadoModelo
  data class Baixando(val porcento: Int, val esperandoRede: Boolean = false) : EstadoModelo
  data object Conferindo : EstadoModelo
  data object Pronto : EstadoModelo
  data object Falhou : EstadoModelo
}

/** Arquivo do Gemma 4 E2B: baixa pelo sistema, confere o SHA-256 e só então libera o uso. */
class ModeloLocal(private val context: Context) {
  private val prefs = context.getSharedPreferences("modelo", Context.MODE_PRIVATE)
  private val dm get() = context.getSystemService(DownloadManager::class.java)
  private val pasta: File? get() = context.getExternalFilesDir("modelos")
  private val parcial get() = File(pasta ?: context.filesDir, "gemma.parcial")
  val arquivo get() = File(pasta ?: context.filesDir, "gemma-$REVISAO.litertlm")

  val pronto get() = prefs.getString(CONFERIDO, null) == SHA256 && arquivo.length() == TAMANHO

  /** Há download em andamento ou terminado sem conferir. */
  val pendente get() = prefs.getLong(ID, -1) >= 0

  private val memoriaOk: Boolean get() {
    val m = ActivityManager.MemoryInfo()
    context.getSystemService(ActivityManager::class.java).getMemoryInfo(m)
    return m.totalMem >= 5_500_000_000L // 6 GB de fábrica aparecem como 5,5 ou mais
  }

  fun baixar(soWifi: Boolean) {
    val destino = pasta ?: return
    cancelar()
    val pedido = DownloadManager.Request(Uri.parse(URL))
      .setTitle("Karma: IA local")
      .setDescription("Gemma 4 E2B, 2,6 GB")
      .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
      .setDestinationUri(Uri.fromFile(File(destino, "gemma.parcial")))
      .setAllowedOverMetered(!soWifi)
      .setAllowedOverRoaming(false)
    prefs.edit().putLong(ID, dm.enqueue(pedido)).remove(FALHOU).apply()
  }

  @Synchronized
  fun cancelar() {
    val id = prefs.getLong(ID, -1)
    if (id >= 0) dm.remove(id)
    prefs.edit().remove(ID).remove(FALHOU).apply()
    parcial.delete()
  }

  @Synchronized
  fun apagar() {
    cancelar()
    prefs.edit().remove(CONFERIDO).apply()
    arquivo.delete()
  }

  /** Estado atual. Ao terminar o download, confere o arquivo (lê 2,6 GB, pode levar meio minuto). */
  suspend fun estado(aoConferir: () -> Unit = {}): EstadoModelo = withContext(Dispatchers.IO) {
    if (pronto) return@withContext EstadoModelo.Pronto
    val id = prefs.getLong(ID, -1)
    if (id >= 0) {
      dm.query(DownloadManager.Query().setFilterById(id))?.use { c ->
        if (c.moveToFirst()) {
          fun long(nome: String) = c.getLong(c.getColumnIndexOrThrow(nome))
          when (long(DownloadManager.COLUMN_STATUS).toInt()) {
            DownloadManager.STATUS_SUCCESSFUL -> {
              aoConferir()
              return@withContext conferir()
            }
            DownloadManager.STATUS_FAILED -> {
              cancelar()
              return@withContext falhou()
            }
            else -> {
              val total = long(DownloadManager.COLUMN_TOTAL_SIZE_BYTES).takeIf { it > 0 } ?: TAMANHO
              return@withContext EstadoModelo.Baixando(
                (long(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR) * 100 / total).toInt().coerceIn(0, 100),
                long(DownloadManager.COLUMN_STATUS).toInt() == DownloadManager.STATUS_PAUSED)
            }
          }
        }
      }
      cancelar()
    }
    when {
      !memoriaOk || pasta == null -> EstadoModelo.Incompativel
      (pasta?.usableSpace ?: 0) < 4_000_000_000L -> EstadoModelo.SemEspaco
      prefs.getBoolean(FALHOU, false) -> EstadoModelo.Falhou
      else -> EstadoModelo.Ausente
    }
  }

  @Synchronized
  private fun conferir(): EstadoModelo {
    if (pronto) return EstadoModelo.Pronto
    if (!pendente) return EstadoModelo.Ausente // cancelado enquanto esperava a vez
    val ok = parcial.length() == TAMANHO && sha256(parcial) == SHA256
    if (!ok || !parcial.renameTo(arquivo)) {
      cancelar()
      return falhou()
    }
    prefs.edit().putString(CONFERIDO, SHA256).remove(ID).apply()
    return EstadoModelo.Pronto
  }

  private fun falhou(): EstadoModelo {
    prefs.edit().putBoolean(FALHOU, true).apply()
    return EstadoModelo.Falhou
  }

  private fun sha256(f: File): String {
    val d = MessageDigest.getInstance("SHA-256")
    f.inputStream().use { e ->
      val b = ByteArray(1 shl 20)
      while (true) {
        val n = e.read(b)
        if (n < 0) break
        d.update(b, 0, n)
      }
    }
    return d.digest().joinToString("") { "%02x".format(it) }
  }

  companion object {
    private const val REVISAO = "2e12bfd869b2962984f97a1f2a26807316d534cc"
    private const val URL = "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/$REVISAO/gemma-4-E2B-it.litertlm"
    private const val SHA256 = "181938105e0eefd105961417e8da75903eacda102c4fce9ce90f50b97139a63c"
    private const val TAMANHO = 2_588_147_712L
    private const val ID = "download"
    private const val CONFERIDO = "conferido"
    private const val FALHOU = "falhou"
  }
}
