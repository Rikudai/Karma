package com.rikudai.karma.avisos

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.rikudai.karma.MainActivity
import com.rikudai.karma.R
import com.rikudai.karma.dados.Aviso
import com.rikudai.karma.dados.KarmaRepo
import com.rikudai.karma.dados.instante
import com.rikudai.karma.dominio.Categoria
import com.rikudai.karma.dominio.tempoRestante
import com.rikudai.karma.grafo
import io.github.jan.supabase.auth.status.SessionStatus
import java.time.Instant
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** Texto de um aviso. Separado do Android para ser testado. */
data class TextoAviso(val titulo: String, val corpo: String)

fun textoDe(a: Aviso, agora: Instant): TextoAviso? {
  fun s(k: String) = (a.payload[k] as? JsonPrimitive)?.contentOrNull.orEmpty()
  fun prazo() = s("deadline_at").takeIf { it.isNotEmpty() }?.let { runCatching { instante(it) }.getOrNull() }
  return when (a.kind) {
    "tarefa_nova" -> TextoAviso((if (s("yours") == "true") "Nova tarefa para você: " else "Nova tarefa: ") + s("title"),
      "${s("points")} pontos em ${s("group")}" + (prazo()?.let { ", " + tempoRestante(it, agora) } ?: ""))
    "prazo" -> TextoAviso(s("title"), "Vale ${s("value")} pontos" + (prazo()?.let { ", " + tempoRestante(it, agora) } ?: ""))
    "tarefa_concluida" -> TextoAviso("${s("by")} concluiu: ${s("title")}", "Ganhou ${s("awarded")} pontos")
    "tarefa_atribuida" -> TextoAviso("${s("by")} deixou com você: ${s("title")}",
      "Vale ${s("points")} pontos" + (prazo()?.let { ", " + tempoRestante(it, agora) } ?: ""))
    "tarefa_perdida" -> TextoAviso(
      if (s("by").isEmpty()) "Prazo perdido: ${s("title")}" else "${s("by")} marcou como perdida: ${s("title")}", 
      when {
        s("who").isEmpty() -> "Todos do grupo receberam"
        s("mine") == "true" -> "Você recebeu"
        else -> "${s("who")} recebeu"
      } + " ${s("points")} de karma negativo")
    "categoria" -> TextoAviso("Agora você é ${Categoria.de(s("to")).nome}", "Antes: ${Categoria.de(s("from")).nome}")
    "titulo" -> TextoAviso("Título desbloqueado", s("name"))
    "convite" -> TextoAviso("Convite para ${s("group")}", "${s("from")} chamou você. Abra o Karma para aceitar.")
    else -> null
  }
}

class Avisos(private val context: Context, private val repo: KarmaRepo) {
  private val prefs = context.getSharedPreferences("avisos", Context.MODE_PRIVATE)
  private val nm = NotificationManagerCompat.from(context)

  fun criarCanais() {
    listOf("tarefas" to "Tarefas do grupo", "prazo" to "Prazos que soam", "karma" to "Karma e títulos", "convite" to "Convites")
      .forEach { (id, nome) -> nm.createNotificationChannel(NotificationChannel(id, nome, NotificationManager.IMPORTANCE_HIGH)) }
    nm.createNotificationChannel(NotificationChannel(SILENCIO, "Andamento e avisos sem som", NotificationManager.IMPORTANCE_LOW))
  }

  /** Busca avisos novos e mostra. Devolve true se chegou algum, para a tela se atualizar. */
  suspend fun buscar(): Boolean = trava.withLock {
    val eu = repo.eu ?: return false
    // Sem permissão não lê nada: assim os avisos não se perdem antes de a pessoa permitir.
    if (!permitido()) return false
    val chave = "ultimo-$eu"
    if (!prefs.contains(chave)) {
      // Primeiro acesso neste aparelho: não despeja o histórico.
      prefs.edit().putLong(chave, repo.avisos(null).firstOrNull()?.id ?: 0).apply()
      return false
    }
    val novos = repo.avisos(prefs.getLong(chave, 0))
    if (novos.isEmpty() || repo.eu != eu) return false
    val encerradas = novos.filter { it.kind == "tarefa_concluida" || it.kind == "tarefa_perdida" }.mapNotNull { it.tarefa }.toSet()
    // De cada tarefa, só o andamento mais recente interessa.
    val andamento = novos.filter { it.kind == "prazo" }.associateBy { it.tarefa }
    novos.filter { it.kind != "prazo" || (andamento[it.tarefa] == it && it.tarefa !in encerradas) }.forEach(::mostrar)
    prefs.edit().putLong(chave, novos.last().id).apply()
    return true
  }

  private fun permitido() = android.os.Build.VERSION.SDK_INT < 33 ||
    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

  fun tirarDaBarra(tarefa: String) = nm.cancel(tarefa, 1)

  fun limpar() = nm.cancelAll()

  private fun mostrar(a: Aviso) {
    val t = textoDe(a, Instant.now()) ?: return
    if (!permitido()) return
    val abrir = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java),
      PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    val canal = when {
      a.silent -> SILENCIO
      a.kind == "prazo" -> "prazo"
      a.kind == "convite" -> "convite"
      a.kind == "categoria" || a.kind == "titulo" -> "karma"
      else -> "tarefas"
    }
    val n = NotificationCompat.Builder(context, canal)
      .setSmallIcon(R.drawable.ic_aviso)
      .setContentTitle(t.titulo)
      .setContentText(t.corpo)
      .setStyle(NotificationCompat.BigTextStyle().bigText(t.corpo))
      .setContentIntent(abrir)
      .setAutoCancel(true)
      .setSilent(a.silent)
      .build()
    // Mesma tarefa, mesma notificação: o andamento atualiza em vez de empilhar.
    try {
      nm.notify(a.tarefa ?: "aviso-${a.id}", 1, n)
    } catch (_: SecurityException) {
      // A permissão foi retirada entre a checagem e o envio.
    }
  }

  companion object {
    private const val SILENCIO = "silencio"
    private val trava = Mutex()
  }
}

/** Enquanto não há Firebase: com o app fechado, o Android permite buscar no mínimo a cada 15 min. */
class AvisosWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
  override suspend fun doWork(): Result {
    val g = applicationContext.grafo
    val estado = withTimeoutOrNull(20_000) { g.repo.sessao.first { it !is SessionStatus.Initializing } }
    if (estado !is SessionStatus.Authenticated) return Result.success()
    return try {
      g.avisos.buscar()
      Result.success()
    } catch (e: CancellationException) {
      throw e
    } catch (_: Throwable) {
      Result.retry()
    }
  }

  companion object {
    fun agendar(context: Context) {
      val pedido = PeriodicWorkRequestBuilder<AvisosWorker>(15, TimeUnit.MINUTES)
        .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
      WorkManager.getInstance(context).enqueueUniquePeriodicWork("avisos", ExistingPeriodicWorkPolicy.KEEP, pedido)
    }
  }
}
