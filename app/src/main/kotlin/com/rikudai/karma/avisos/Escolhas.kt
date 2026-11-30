package com.rikudai.karma.avisos

import com.rikudai.karma.dados.Aviso
import com.rikudai.karma.dados.InfoTarefa
import java.time.LocalTime
import java.time.ZonedDateTime
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** O que a pessoa pode ligar e desligar. A ordem é a da tela. */
enum class TipoAviso(val chave: String, val secao: String, val nome: String, val explica: String, val padrao: Boolean = true) {
  MINHA("minha", "Tarefas", "Deixadas com você", "Quando alguém escolhe você para fazer."),
  NOVA("nova", "Tarefas", "Novas no grupo", "Criadas por outra pessoa ou por agendamento."),
  CONCLUIDA("concluida", "Tarefas", "Concluídas", "Quando outra pessoa conclui."),
  PERDIDA("perdida", "Tarefas", "Perdidas", "Quando uma tarefa zera ou é marcada como perdida."),
  PRAZO("prazo", "Prazos", "Lembretes com som", "Na metade, no último quarto e nos 30 minutos finais."),
  ANDAMENTO("andamento", "Prazos", "Andamento sem som", "A contagem na barra e os lembretes no horário de silêncio."),
  SO_MEUS("so_meus", "Prazos", "Só das que posso fazer", "Esconde os prazos das tarefas de outra pessoa.", false),
  KARMA("karma", "Você", "Mudança de categoria", "Quando o seu karma sobe ou desce de nível."),
  TITULO("titulo", "Você", "Títulos desbloqueados", "Quando você ganha uma medalha."),
  RUSH("rush", "Você", "Bonus Rush", "Quando começam as horas de pontos em dobro."),
  CONVITE("convite", "Você", "Convites", "Quando chamam você para um grupo."),
  RESUMO_MANHA("resumo_manha", "Resumo do dia", "De manhã", "As tarefas abertas para começar o dia."),
  RESUMO_TARDE("resumo_tarde", "Resumo do dia", "À tardinha", "O que ainda falta antes da noite."),
}

enum class Periodo(val chave: String, val tipo: TipoAviso, val padrao: LocalTime) {
  MANHA("manha", TipoAviso.RESUMO_MANHA, LocalTime.of(8, 0)),
  TARDE("tarde", TipoAviso.RESUMO_TARDE, LocalTime.of(18, 0)),
}

data class EscolhasAviso(
  val ligados: Set<TipoAviso> = TipoAviso.entries.filter { it.padrao }.toSet(),
  val horas: Map<Periodo, LocalTime> = Periodo.entries.associateWith { it.padrao },
) {
  fun quer(t: TipoAviso) = t in ligados
  fun hora(p: Periodo) = horas[p] ?: p.padrao
}

fun Aviso.texto(k: String) = (payload[k] as? JsonPrimitive)?.contentOrNull.orEmpty()

fun tipoDe(a: Aviso): TipoAviso? = when (a.kind) {
  "tarefa_nova" -> if (a.texto("yours") == "true") TipoAviso.MINHA else TipoAviso.NOVA
  "tarefa_atribuida" -> TipoAviso.MINHA
  "tarefa_concluida" -> TipoAviso.CONCLUIDA
  "tarefa_perdida" -> TipoAviso.PERDIDA
  "prazo" -> if (a.silent) TipoAviso.ANDAMENTO else TipoAviso.PRAZO
  "categoria" -> TipoAviso.KARMA
  "titulo" -> TipoAviso.TITULO
  "rush" -> TipoAviso.RUSH
  "convite" -> TipoAviso.CONVITE
  else -> null
}

/** Os avisos que a pessoa quer ver. De cada tarefa, só o andamento mais recente, e nenhum se ela já acabou. */
fun paraMostrar(novos: List<Aviso>, e: EscolhasAviso, info: Map<String, InfoTarefa>, eu: String): List<Aviso> {
  val acabaram = novos.filter { it.kind == "tarefa_concluida" || it.kind == "tarefa_perdida" }.mapNotNull { it.tarefa }.toSet()
  val quer = novos.filter { a ->
    val t = tipoDe(a) ?: return@filter false
    val i = info[a.tarefa]
    e.quer(t) &&
      !(a.kind == "tarefa_nova" && i?.criador == eu) &&
      !(a.kind == "prazo" && e.quer(TipoAviso.SO_MEUS) && i?.responsavel != null && i.responsavel != eu)
  }
  val andamento = quer.filter { it.kind == "prazo" }.associateBy { it.tarefa }
  return quer.filter { it.kind != "prazo" || (andamento[it.tarefa] === it && it.tarefa !in acabaram) }
}

/** Próxima vez que o relógio da pessoa marca [hora]. */
fun proximaVez(agora: ZonedDateTime, hora: LocalTime): ZonedDateTime =
  agora.with(hora).let { if (it.isAfter(agora)) it else agora.plusDays(1).with(hora) }
