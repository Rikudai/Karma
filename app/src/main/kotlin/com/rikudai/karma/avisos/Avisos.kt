package com.rikudai.karma.avisos

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.ui.graphics.toArgb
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
import com.rikudai.karma.dados.Fotos
import com.rikudai.karma.dados.InfoTarefa
import com.rikudai.karma.dados.KarmaRepo
import com.rikudai.karma.dados.Painel
import com.rikudai.karma.dados.Preferencias
import com.rikudai.karma.dados.instante
import com.rikudai.karma.dominio.Categoria
import com.rikudai.karma.dominio.Tipo
import com.rikudai.karma.dominio.hora
import com.rikudai.karma.dominio.tempoRestante
import com.rikudai.karma.grafo
import com.rikudai.karma.ui.CORES_DESTAQUE
import com.rikudai.karma.ui.Nivel
import com.rikudai.karma.ui.frase
import io.github.jan.supabase.auth.status.SessionStatus
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/** Texto de um aviso. Separado do Android para ser testado. */
data class TextoAviso(val titulo: String, val corpo: String, val assunto: String)

private fun Aviso.prazo(campo: String = "deadline_at") = texto(campo).takeIf { it.isNotEmpty() }?.let { runCatching { instante(it) }.getOrNull() }
private fun pts(n: String) = if (n == "1") "1 ponto" else "$n pontos"

fun textoDe(a: Aviso, agora: Instant): TextoAviso? {
  fun s(k: String) = a.texto(k)
  fun linha(vararg partes: String?) = partes.filter { !it.isNullOrEmpty() }.joinToString(" · ")
  val falta = a.prazo()?.let { tempoRestante(it, agora) }
  return when (a.kind) {
    "tarefa_nova" -> TextoAviso(s("title"),
      linha(if (s("hidden") == "true") "valor oculto" else pts(s("points")) + (s("multiplier").takeIf { it.isNotEmpty() }?.let { " x" + it.removeSuffix(".0").replace('.', ',') } ?: ""),
        falta, s("group")),
      when { s("bonus") == "true" -> "Tarefa Bônus"; s("yours") == "true" -> "Nova para você"; else -> "Nova tarefa" })
    "prazo" -> TextoAviso(s("title"), linha("Agora vale ${pts(s("value"))}", falta), "Prazo correndo")
    "tarefa_concluida" -> {
      // Sem "people", quem concluiu usa a 0.4.0, que não pergunta quem fez.
      val varias = (s("people").toIntOrNull() ?: 1) > 1
      TextoAviso(when {
        s("mine") == "true" -> "${s("marker")} marcou que você fez"
        varias -> "${s("by")} concluíram"
        else -> "${s("by")} concluiu"
      }, linha(s("title"), when {
        s("people").isEmpty() && s("shared") == "true" -> "pontos divididos com você"
        varias -> "+${pts(s("awarded"))} para cada"
        else -> "+${pts(s("awarded"))}"
      }, "Bonus Rush".takeIf { s("bonus") == "true" }), "Tarefa concluída")
    }
    "rush" -> a.prazo("ends_at")?.takeIf { it.isAfter(agora) }?.let { fim ->
      val horas = s("hours").toIntOrNull()
      TextoAviso("Começou! Pontos em dobro", (if (horas == null) "Até " else if (horas == 1) "Por 1 hora, até " else "Por $horas horas, até ") +
        "${hora(fim, ZoneId.systemDefault())}. Corre que o sofá não dá ponto.", "Bonus Rush")
    }
    "tarefa_atribuida" -> TextoAviso(s("title"), linha(pts(s("points")), falta), "${s("by")} deixou com você")
    // Sem "people", o banco ainda não dividia o prejuízo: cada pessoa recebia o valor cheio.
    "tarefa_perdida" -> TextoAviso(s("title"), (if (s("by").isEmpty()) "O prazo acabou. " else "${s("by")} marcou como perdida. ") + when {
      s("who").isEmpty() && (s("people").toIntOrNull() ?: 1) > 1 ->
        "O grupo dividiu ${pts(s("total"))}: ${pts(s("points"))} de karma negativo para cada."
      s("who").isEmpty() -> "Todos do grupo receberam ${pts(s("points"))} de karma negativo."
      s("mine") == "true" -> "Você recebeu ${pts(s("points"))} de karma negativo."
      else -> "${s("who")} recebeu ${pts(s("points"))} de karma negativo."
    }, "Tarefa perdida")
    "categoria" -> {
      val (de, para) = Categoria.de(s("from")) to Categoria.de(s("to"))
      TextoAviso("Agora você é ${para.nome}", (if (para < de) "Subiu de ${de.nome}. " else "Caiu de ${de.nome}. ") + para.frase,
        if (para < de) "Karma em alta" else "Karma em queda")
    }
    "titulo" -> TextoAviso(s("name"), "Use no seu perfil para todo mundo ver.", when (Nivel.de(s("tier"))) {
      Nivel.LENDARIO -> "Título lendário desbloqueado"
      Nivel.ZOEIRO -> "Título zoeiro desbloqueado"
      Nivel.COMUM -> "Título desbloqueado"
    })
    "convite" -> TextoAviso(s("group"), "${s("from").ifEmpty { "Alguém" }} chamou você para dividir as tarefas.", "Convite para um grupo")
    else -> null
  }
}

class Avisos(private val context: Context, private val repo: KarmaRepo, private val preferencias: Preferencias, private val fotos: Fotos) {
  private val prefs = context.getSharedPreferences("avisos", Context.MODE_PRIVATE)
  private val nm = NotificationManagerCompat.from(context)
  private val figuras = Figuras(context)

  fun criarCanais() {
    fun canal(id: String, nome: String, descricao: String, importancia: Int) = nm.createNotificationChannel(
      NotificationChannel(id, nome, importancia).apply { description = descricao })
    canal("tarefas", "Tarefas do grupo", "Novas, deixadas com você, concluídas e perdidas", NotificationManager.IMPORTANCE_HIGH)
    canal("prazo", "Prazos com som", "Na metade, no último quarto e nos 30 minutos finais", NotificationManager.IMPORTANCE_HIGH)
    canal("karma", "Karma e títulos", "Mudança de categoria e medalhas", NotificationManager.IMPORTANCE_HIGH)
    canal("rush", "Bonus Rush", "Quando começam as horas de pontos em dobro", NotificationManager.IMPORTANCE_HIGH)
    canal("convite", "Convites", "Quando chamam você para um grupo", NotificationManager.IMPORTANCE_HIGH)
    canal(RESUMO, "Resumo do dia", "As tarefas abertas, de manhã e à tardinha", NotificationManager.IMPORTANCE_DEFAULT)
    canal(SILENCIO, "Andamento e avisos sem som", "Contagem dos prazos e o que chega no horário de silêncio", NotificationManager.IMPORTANCE_LOW)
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
    val info = try {
      repo.infoDe(novos.mapNotNull { it.tarefa }.distinct()).associateBy { it.id }
    } catch (e: CancellationException) {
      throw e
    } catch (_: Throwable) {
      emptyMap() // só enfeita: o aviso sai mesmo assim
    }
    if (repo.eu != eu) return false
    // Uma tarefa que acabou sai da barra mesmo com o aviso de conclusão desligado.
    novos.filter { it.kind == "tarefa_concluida" || it.kind == "tarefa_perdida" }.forEach { a -> a.tarefa?.let(::tirarDaBarra) }
    paraMostrar(novos, preferencias.avisos, info, eu).forEach { mostrar(it, info[it.tarefa]) }
    prefs.edit().putLong(chave, novos.last().id).apply()
    return true
  }

  private fun permitido() = android.os.Build.VERSION.SDK_INT < 33 ||
    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

  fun tirarDaBarra(tarefa: String) {
    nm.cancel(tarefa, 1)
    // Sem nenhuma tarefa, o cabeçalho do conjunto não fica sozinho na barra.
    if (nm.activeNotifications.none { it.notification.group == CONJUNTO && it.tag != CONJUNTO && it.tag != tarefa }) nm.cancel(CONJUNTO, 1)
  }

  fun limpar() = nm.cancelAll()

  private fun abrir(tarefa: String?) = PendingIntent.getActivity(context, tarefa.hashCode(),
    Intent(context, MainActivity::class.java).setAction("abrir:${tarefa.orEmpty()}").putExtra(MainActivity.TAREFA, tarefa),
    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

  private fun base(canal: String, t: TextoAviso) = NotificationCompat.Builder(context, canal)
    .setSmallIcon(R.drawable.ic_aviso)
    .setSubText(t.assunto)
    .setContentTitle(t.titulo)
    .setContentText(t.corpo)
    .setStyle(NotificationCompat.BigTextStyle().bigText(t.corpo))
    .setAutoCancel(true)
    .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)

  fun montar(a: Aviso, i: InfoTarefa?, agora: Instant = Instant.now()): Notification? {
    val t = textoDe(a, agora) ?: return null
    val canal = when {
      a.silent -> SILENCIO
      a.kind == "prazo" -> "prazo"
      a.kind == "convite" -> "convite"
      a.kind == "rush" -> "rush"
      a.kind == "categoria" || a.kind == "titulo" -> "karma"
      else -> "tarefas"
    }
    val tipo = Tipo.de(i?.type)
    val b = base(canal, t).setSilent(a.silent).setContentIntent(abrir(a.tarefa.takeIf { a.kind in ABRE_TAREFA }))
      .setCategory(when (a.kind) {
        "prazo" -> NotificationCompat.CATEGORY_REMINDER
        "convite" -> NotificationCompat.CATEGORY_SOCIAL
        else -> NotificationCompat.CATEGORY_STATUS
      })
      .setColor((when {
        a.kind == "categoria" -> CORES_DESTAQUE.de(Categoria.de(a.texto("to")))
        a.kind == "tarefa_perdida" -> CORES_DESTAQUE.negativo
        a.kind == "rush" -> CORES_DESTAQUE.urgente
        i != null -> CORES_DESTAQUE.de(tipo)
        else -> CORES_DESTAQUE.positivo
      }).toArgb())
    when (a.kind) {
      "categoria" -> b.setLargeIcon(figuras.rosto(Categoria.de(a.texto("to"))))
      "rush" -> b.setLargeIcon(figuras.rush())
      "titulo" -> b.setLargeIcon(figuras.medalha(a.texto("slug"), Nivel.de(a.texto("tier"))))
      "tarefa_concluida" -> b.setLargeIcon(i?.fechou?.let(fotos::guardada)?.let(figuras::redonda) ?: i?.let { figuras.selo(tipo) })
      else -> if (i != null) b.setLargeIcon(figuras.selo(tipo))
    }
    if (a.tarefa != null) b.setGroup(CONJUNTO).setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
    a.prazo("ends_at")?.takeIf { a.kind == "rush" }?.let { contarAte(b, it, agora) }
    val prazo = a.prazo()
    if (a.kind == "prazo" && prazo != null && prazo.isAfter(agora)) {
      val valor = a.texto("value").toIntOrNull()
      if (i != null && valor != null) b.setProgress(i.points, valor.coerceIn(0, i.points), false)
      contarAte(b, prazo, agora)
    }
    return b.build()
  }

  /** O relógio do Android conta sozinho até zerar, e a notificação some no fim. */
  private fun contarAte(b: NotificationCompat.Builder, fim: Instant, agora: Instant) {
    val falta = Duration.between(agora, fim)
    if (falta < Duration.ofHours(24)) b.setWhen(fim.toEpochMilli()).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true)
    b.setTimeoutAfter(falta.toMillis())
  }

  private fun mostrar(a: Aviso, i: InfoTarefa?) {
    val n = montar(a, i) ?: return
    // Mesma tarefa, mesma notificação: o andamento atualiza em vez de empilhar.
    notificar(a.tarefa ?: "aviso-${a.id}", n)
    if (a.tarefa != null) notificar(CONJUNTO, NotificationCompat.Builder(context, SILENCIO).setSmallIcon(R.drawable.ic_aviso)
      .setColor(CORES_DESTAQUE.positivo.toArgb()).setSubText("Tarefas").setGroup(CONJUNTO).setGroupSummary(true)
      .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN).setContentIntent(abrir(null)).setAutoCancel(true).build())
  }

  fun mostrarResumo(t: TextoResumo, q: Periodo, p: Painel): Boolean {
    val eu = p.perfil(p.eu)
    val calado = eu != null && emSilencio(eu.silencioDe, eu.silencioAte, LocalTime.now())
    return notificar("resumo", montarResumo(t, q, calado))
  }

  fun montarResumo(t: TextoResumo, q: Periodo, calado: Boolean): Notification =
    base(if (calado) SILENCIO else RESUMO, TextoAviso(t.titulo, t.corpo, if (q == Periodo.MANHA) "Resumo da manhã" else "Resumo da tardinha"))
      .setStyle(if (t.linhas.isEmpty()) NotificationCompat.BigTextStyle().bigText(t.corpo)
        else NotificationCompat.InboxStyle().setSummaryText(t.corpo).also { s -> t.linhas.forEach(s::addLine) })
      .setLargeIcon(figuras.resumo(q))
      .setColor(CORES_DESTAQUE.de(if (q == Periodo.MANHA) Categoria.AMADOR else Categoria.PREGUICOSO).toArgb())
      .setCategory(NotificationCompat.CATEGORY_REMINDER)
      .setSilent(calado)
      .setContentIntent(abrir(null))
      .build()

  private fun notificar(tag: String, n: Notification): Boolean {
    if (!permitido()) return false
    return try {
      nm.notify(tag, 1, n)
      true
    } catch (_: SecurityException) {
      false // A permissão foi retirada entre a checagem e o envio.
    }
  }

  companion object {
    const val CONJUNTO = "karma-tarefas"
    private const val SILENCIO = "silencio"
    private const val RESUMO = "resumo"
    private val ABRE_TAREFA = setOf("tarefa_nova", "tarefa_atribuida", "prazo")
    private val trava = Mutex()

    fun emSilencio(de: String, ate: String, agora: LocalTime): Boolean {
      val a = runCatching { LocalTime.parse(de) }.getOrNull() ?: return false
      val b = runCatching { LocalTime.parse(ate) }.getOrNull() ?: return false
      return if (a == b) false else if (a < b) agora >= a && agora < b else agora >= a || agora < b
    }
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
