package com.rikudai.karma.avisos

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.rikudai.karma.dados.Painel
import com.rikudai.karma.dados.Tarefa
import com.rikudai.karma.dominio.tempoRestante
import com.rikudai.karma.grafo
import io.github.jan.supabase.auth.status.SessionStatus
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

data class TextoResumo(val titulo: String, val corpo: String, val linhas: List<String>)

private const val LINHAS = 5

private fun tarefas(n: Int) = if (n == 1) "1 tarefa aberta" else "$n tarefas abertas"

/** Resumo de todos os grupos. Nulo quando não há nada aberto: silêncio também é boa notícia. */
fun resumoDe(p: Painel, q: Periodo, agora: Instant, zona: ZoneId): TextoResumo? {
  val grupos = p.grupos.map { it.id }.toSet()
  val abertas = p.tarefas.filter { it.grupo in grupos && it.prazo?.isAfter(agora) != false }
  if (abertas.isEmpty()) return null
  val (minhas, outras) = abertas.partition { it.responsavel == null || it.responsavel == p.eu || p.perfil(it.responsavel) == null }
  val hoje = agora.atZone(zona).toLocalDate()
  val vencem = minhas.count { t -> t.prazo?.atZone(zona)?.toLocalDate() == hoje }
  val nome = p.perfil(p.eu)?.name?.trim()?.substringBefore(' ').orEmpty()
  val comNome = if (nome.isEmpty()) "" else ", $nome"
  val titulo = when {
    minhas.isEmpty() -> if (q == Periodo.MANHA) "Bom dia$comNome! Nada com você hoje" else "Nada com você por agora$comNome"
    q == Periodo.MANHA -> "Bom dia$comNome! ${tarefas(minhas.size)}"
    else -> "Ainda dá tempo$comNome: ${tarefas(minhas.size)}"
  }
  val pontos = minhas.sumOf { p.valor(it, agora) }
  val corpo = listOfNotNull(
    when (vencem) { 0 -> null; 1 -> "1 vence hoje"; else -> "$vencem vencem hoje" },
    if (minhas.isEmpty()) null else if (pontos == 1) "1 ponto em jogo" else "$pontos pontos em jogo",
    when (outras.size) { 0 -> null; 1 -> "1 com outra pessoa"; else -> "${outras.size} com outras pessoas" },
  ).joinToString(" · ")
  val linhas = minhas.sortedWith(compareBy<Tarefa, Instant?>(nullsLast()) { it.prazo })
    .map { t -> t.title + (t.prazo?.let { " · " + tempoRestante(it, agora) } ?: "") }
  return TextoResumo(titulo, corpo, if (linhas.size <= LINHAS + 1) linhas else linhas.take(LINHAS) + "e mais ${linhas.size - LINHAS}")
}

object Resumo {
  const val ACAO = "com.rikudai.karma.RESUMO"
  const val PERIODO = "periodo"

  /** Arma os dois despertadores. Inexatos de propósito: não pedem permissão especial nem gastam bateria. */
  fun agendar(context: Context, e: EscolhasAviso = context.grafo.preferencias.avisos, agora: ZonedDateTime = ZonedDateTime.now()) {
    val am = context.getSystemService(AlarmManager::class.java) ?: return
    Periodo.entries.forEach { q ->
      val pi = PendingIntent.getBroadcast(context, 100 + q.ordinal,
        Intent(context, ResumoReceiver::class.java).setAction(ACAO).putExtra(PERIODO, q.chave),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
      if (e.quer(q.tipo)) am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, proximaVez(agora, e.hora(q)).toInstant().toEpochMilli(), pi)
      else am.cancel(pi)
    }
  }

  /** Lê do servidor; sem rede, usa a última leitura guardada. */
  suspend fun mostrar(context: Context, q: Periodo) {
    val g = context.grafo
    if (!g.preferencias.avisos.quer(q.tipo)) return
    val dia = ZonedDateTime.now().toLocalDate().toString()
    if (g.preferencias.resumoMostrado(q, dia)) return
    val sessao = withTimeoutOrNull(3_000) { g.repo.sessao.first { it !is SessionStatus.Initializing } }
    if (sessao is SessionStatus.NotAuthenticated) return
    val eu = g.repo.eu ?: g.cache.ultima() ?: return
    val p = withTimeoutOrNull(4_000) {
      if (g.repo.eu == null) null
      else try { g.repo.painel(eu) } catch (e: CancellationException) { throw e } catch (_: Throwable) { null }
    } ?: g.cache.ler(eu) ?: return
    // A conta pode ter saído ou mudado durante a leitura.
    if (g.repo.sessao.value is SessionStatus.NotAuthenticated || (g.repo.eu ?: eu) != eu) return
    val t = resumoDe(p, q, Instant.now(), ZoneId.systemDefault()) ?: return
    if (g.avisos.mostrarResumo(t, q, p)) g.preferencias.marcarResumo(q, dia)
  }
}

/** Despertador do resumo. Também rearma ao ligar o celular, atualizar o app ou mudar o relógio. Não exportado. */
class ResumoReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    val q = Periodo.entries.firstOrNull { intent.action == Resumo.ACAO && it.chave == intent.getStringExtra(Resumo.PERIODO) }
    Resumo.agendar(context)
    if (q == null) return
    val fim = goAsync()
    CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
      try {
        withTimeoutOrNull(9_000) { Resumo.mostrar(context.applicationContext, q) }
      } catch (_: Throwable) {
        // O resumo é um extra: falhar em silêncio é melhor que derrubar o app.
      } finally {
        fim.finish()
      }
    }
  }
}
