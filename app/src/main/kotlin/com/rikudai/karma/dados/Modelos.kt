package com.rikudai.karma.dados

import com.rikudai.karma.dominio.Categoria
import com.rikudai.karma.dominio.Regras
import com.rikudai.karma.dominio.Tipo
import com.rikudai.karma.palavras.Receita
import java.time.Instant
import java.time.OffsetDateTime
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.json.JsonObject

fun instante(s: String): Instant = OffsetDateTime.parse(s).toInstant()

@Serializable
data class Perfil(
  val id: String,
  val name: String,
  val tz: String = "America/Sao_Paulo",
  @SerialName("quiet_start") val silencioDe: String = "22:00:00",
  @SerialName("quiet_end") val silencioAte: String = "07:00:00",
  @SerialName("active_title") val titulo: String? = null,
  @SerialName("active_title_alt") val tituloAlt: Boolean = false,
  /** Foto da conta Google, usada só para oferecer a primeira foto da pessoa. */
  @SerialName("photo_url") val fotoGoogle: String? = null,
) {
  companion object { const val COLUNAS = "id,name,tz,quiet_start,quiet_end,active_title,active_title_alt,photo_url" }
}

@Serializable
data class Saldo(
  @SerialName("user_id") val pessoa: String,
  val positive: Double = 0.0,
  val negative: Double = 0.0,
  val category: String = "indiferente",
) {
  val total get() = positive - negative
  val categoria get() = Categoria.de(category)
  /** Pelo nível que o servidor gravou: o Profissional entre 500 e 549,99 só cai abaixo de 500. */
  val folga get() = Regras.folga(total, categoria)
}

@Serializable
data class Grupo(
  val id: String,
  val name: String,
  @SerialName("owner_id") val dono: String,
  /** Tarefas Bônus sugeridas pelo servidor. Qualquer membro liga ou desliga. */
  val suggestions: Boolean = true,
)

@Serializable data class Membro(@SerialName("group_id") val grupo: String, @SerialName("user_id") val pessoa: String)

@Serializable data class Lista(val id: String, @SerialName("group_id") val grupo: String, val name: String)

@Serializable
data class Tarefa(
  val id: String,
  @SerialName("list_id") val lista: String,
  @SerialName("group_id") val grupo: String,
  @SerialName("created_by") val criador: String? = null,
  val title: String,
  val type: String,
  val points: Int,
  val engine: String = "regras",
  @SerialName("starts_at") val inicioTexto: String,
  @SerialName("deadline_at") val prazoTexto: String? = null,
  val status: String = "aberta",
  @SerialName("schedule_id") val agenda: String? = null,
  @SerialName("assignee_id") val responsavel: String? = null,
  /** Faixa do sorteio. Nula nas tarefas do app antigo, que têm valor fixo. */
  @SerialName("points_min") val minimo: Int? = null,
  @SerialName("points_max") val maximo: Int? = null,
  /** x1,5, x2 ou x3, sorteado ao criar. Acumula com o Bonus Rush. */
  @SerialName("multiplier") val multiplicador: Double = 1.0,
  /** Valor escondido até a tarefa fechar. Enquanto isso, [points] é o piso da faixa. */
  @SerialName("hidden") val oculta: Boolean = false,
  /** O valor oculto, gravado pelo servidor quando a tarefa fecha. */
  @SerialName("revealed") val revelado: Int? = null,
  /** "bonus": sugerida pelo servidor. Não dá prejuízo e qualquer pessoa dispensa. */
  val origin: String = "pessoa",
  @SerialName("closed_at") val fechadaTexto: String? = null,
) {
  val inicio: Instant get() = instante(inicioTexto)
  val prazo: Instant? get() = prazoTexto?.let(::instante)
  val tipo get() = Tipo.de(type)
  val bonus get() = origin == "bonus"

  /** Valor de agora, já com o multiplicador da tarefa. Na oculta é só o piso: a tela mostra "?". */
  fun valor(agora: Instant, rush: Int = 1) =
    Regras.comMultiplicador(Regras.valorAtual(points, inicio, prazo, agora), multiplicador * rush)
  /** O valor cheio, sem o tempo: base de comparação da barra. */
  val cheio get() = Regras.comMultiplicador(points, multiplicador)
  fun podeCancelar(pessoa: String, agora: Instant) = !bonus && criador == pessoa &&
    (prazo == null || !agora.isAfter(inicio.plusSeconds(600)))

  companion object {
    const val COLUNAS = "id,list_id,group_id,created_by,title,type,points,engine,starts_at,deadline_at,status,schedule_id," +
      "assignee_id,points_min,points_max,multiplier,hidden,revealed,origin,closed_at"
  }
}

@Serializable
data class Agenda(
  val id: String,
  @SerialName("list_id") val lista: String,
  @SerialName("group_id") val grupo: String,
  @SerialName("created_by") val criador: String? = null,
  val title: String,
  val type: String,
  val effort: Int,
  val duration: Int,
  val unpleasant: Int,
  val points: Int,
  val engine: String,
  val repeat: String,
  val weekdays: List<Int>? = null,
  @SerialName("month_day") val diaDoMes: Int? = null,
  @SerialName("start_date") val inicio: String,
  @SerialName("until_date") val ate: String? = null,
  @SerialName("start_time") val hora: String,
  @SerialName("end_kind") val fim: String,
  @SerialName("end_time") val horaFim: String? = null,
  @SerialName("end_hours") val horas: Int? = null,
  val paused: Boolean = false,
  @SerialName("skip_date") val pulada: String? = null,
  @SerialName("assignee_id") val responsavel: String? = null,
  /** O que o app reconheceu no título, para refazer a faixa ao editar. */
  val words: Receita? = null,
  @SerialName("points_min") val minimo: Int? = null,
  @SerialName("points_max") val maximo: Int? = null,
) {
  companion object {
    const val COLUNAS = "id,list_id,group_id,created_by,title,type,effort,duration,unpleasant,points,engine,repeat," +
      "weekdays,month_day,start_date,until_date,start_time,end_kind,end_time,end_hours,paused,skip_date,assignee_id," +
      "words,points_min,points_max"
  }
}

@Serializable
data class Proxima(
  @SerialName("schedule_id") val agenda: String,
  val title: String,
  val points: Int,
  @SerialName("starts_at") val inicioTexto: String,
  @SerialName("deadline_at") val prazoTexto: String? = null,
)

@Serializable
data class Realizada(
  val id: String,
  @SerialName("user_id") val pessoa: String,
  @SerialName("group_id") val grupo: String? = null,
  val title: String,
  val type: String,
  val points: Int,
  val awarded: Int,
  @SerialName("completed_at") val quando: String,
  /** Nula quando a tarefa foi apagada junto com o grupo. */
  @SerialName("task_id") val tarefa: String? = null,
)

/** Quem ganhou (na concluída) ou perdeu (na perdida) pontos com uma tarefa, e os títulos que ela desbloqueou para a pessoa. */
@Serializable
data class Afetado(
  @SerialName("user_id") val pessoa: String,
  val points: Int = 0,
  @SerialName("titles") val titulos: List<String> = emptyList(),
)

/** Uma tarefa concluída ou perdida no histórico dos grupos. Pode vir sem [pessoas]: Bônus perdida não tira de ninguém. */
@Serializable
data class ItemHistorico(
  @SerialName("task_id") val tarefa: String,
  @SerialName("group_id") val grupo: String,
  val title: String,
  val type: String,
  val status: String,
  @SerialName("closed_at") val quando: String,
  val bonus: Boolean = false,
  @SerialName("people") val pessoas: List<Afetado> = emptyList(),
) {
  val perdida get() = status == "perdida"
}

@Serializable
data class Titulo(
  val slug: String,
  val name: String,
  @SerialName("name_alt") val alternativo: String? = null,
  val rule: String,
  val type: String? = null,
  val threshold: Int,
  val sort: Int,
  @SerialName("tier") val nivel: String = "comum",
  @SerialName("hint") val dica: String? = null,
) {
  fun nome(alt: Boolean) = if (alt) alternativo ?: name else name
  val condicao get() = dica ?: when (rule) {
    "tipo" -> "$threshold tarefas de ${Tipo.de(type).nome.lowercase()}"
    "primeira" -> "Primeira tarefa concluída"
    "total" -> "$threshold tarefas concluídas"
    "dia" -> "$threshold tarefas em um dia"
    "sequencia" -> "$threshold dias seguidos com tarefa"
    "ultimo_minuto" -> "Concluir com menos de $threshold% do prazo"
    "pontos_tarefa" -> "Uma tarefa de $threshold pontos ou mais"
    "pontos_total" -> "$threshold pontos ganhos no total"
    else -> "De Desleixado a Gente Boa"
  }
}

@Serializable
data class TituloGanho(@SerialName("user_id") val pessoa: String, val slug: String)

/** Quanto falta para um título: [meta] pedaços no anel, [atual] pintados. Título ganho vem cheio. */
@Serializable
data class ProgressoTitulo(val slug: String, @SerialName("current") val atual: Int, @SerialName("goal") val meta: Int) {
  val fracao get() = if (meta <= 0) 0f else (atual.coerceIn(0, meta).toFloat() / meta)
  val completo get() = meta > 0 && atual >= meta
}

@Serializable
data class Evento(
  val id: Long,
  val kind: String,
  @SerialName("delta_positive") val positivo: Double,
  @SerialName("delta_negative") val negativo: Double,
  val at: String,
  @SerialName("task_id") val idTarefa: String? = null,
  /** A tarefa que gerou os pontos, como o servidor devolve no select embutido. */
  @SerialName("tasks") val daTarefa: TituloDeTarefa? = null,
  /** Nome da tarefa quando o select embutido não alcança (grupo que deixei): o que ficou na minha realizada. */
  @Transient val nomeGuardado: String? = null,
  /** Títulos que esta tarefa me desbloqueou. */
  @Transient val titulos: List<String> = emptyList(),
) {
  /** Nulo no "dia" e quando a tarefa sumiu ou ficou sem nome: a linha volta a ser só o tipo. */
  val tarefa: String? get() = (daTarefa?.title ?: nomeGuardado)?.trim()?.takeIf { it.isNotEmpty() }
}

@Serializable
data class TituloDeTarefa(val title: String? = null)

/** Título ganho com a tarefa que o desbloqueou (migração 20). */
@Serializable
data class TituloPorTarefa(val slug: String, @SerialName("task_id") val tarefa: String? = null)

/** O nome que a tarefa tinha quando concluí. */
@Serializable
data class NomeRealizada(@SerialName("task_id") val tarefa: String? = null, val title: String? = null)

@Serializable
data class Convite(
  val id: String,
  @SerialName("group_name") val grupo: String,
  @SerialName("inviter_name") val de: String? = null,
)

@Serializable
data class ConviteEnviado(val id: String, @SerialName("group_id") val grupo: String, val email: String, val status: String)

@Serializable
data class Aviso(
  val id: Long,
  val kind: String,
  @SerialName("task_id") val tarefa: String? = null,
  val payload: JsonObject = JsonObject(emptyMap()),
  val silent: Boolean = false,
)

@Serializable
data class Conclusao(
  val awarded: Int,
  val positive: Double,
  val negative: Double,
  val category: String,
  @SerialName("new_titles") val titulos: List<String> = emptyList(),
  /** Valor inteiro da tarefa e entre quantas pessoas foi dividido. */
  val total: Int = 0,
  @SerialName("people") val pessoas: Int = 1,
  /** A pessoa que apertou o botão está entre as que ganharam. */
  @SerialName("mine") val minha: Boolean = true,
  val bonus: Boolean = false,
  /** Valor sorteado da tarefa (o revelado, se era oculta) e o multiplicador dela. */
  val points: Int = 0,
  @SerialName("multiplier") val multiplicador: Double = 1.0,
  @SerialName("hidden") val oculta: Boolean = false,
)

/** Uma pessoa no placar da temporada: o que ganhou e o que perdeu no mês, só neste grupo. */
@Serializable
data class LinhaPlacar(@SerialName("user_id") val pessoa: String, val positive: Double = 0.0, val negative: Double = 0.0) {
  val saldo get() = positive - negative
}

/** Temporada: o mês, no horário de São Paulo. O placar recomeça no dia 1º; o karma de cada pessoa não. */
@Serializable
data class Temporada(
  @SerialName("month") val mes: String,
  @SerialName("starts_at") val inicioTexto: String,
  @SerialName("ends_at") val fimTexto: String,
  @SerialName("board") val placar: List<LinhaPlacar> = emptyList(),
) {
  val fim: Instant get() = instante(fimTexto)
  val nome get() = "Temporada de " + MESES[java.time.LocalDate.parse(mes).monthValue - 1]
  /** A coroa: quem mais ganhou, se ganhou alguma coisa. Empate não tem rei. */
  val coroa: String? get() = placar.filter { it.positive > 0 }.let { l ->
    val topo = l.maxOfOrNull { it.positive } ?: return null
    l.singleOrNull { it.positive == topo }?.pessoa
  }
  /** Chifres: quem perdeu mais do que ganhou na temporada. */
  fun chifres(pessoa: String) = placar.firstOrNull { it.pessoa == pessoa }?.let { it.negative > it.positive } == true
  fun linha(pessoa: String) = placar.firstOrNull { it.pessoa == pessoa } ?: LinhaPlacar(pessoa)

  companion object {
    val MESES = listOf("Janeiro", "Fevereiro", "Março", "Abril", "Maio", "Junho", "Julho", "Agosto", "Setembro", "Outubro",
      "Novembro", "Dezembro")
  }
}

/** Horas de pontos em dobro. O servidor só mostra depois que começa. */
@Serializable
data class Rush(@SerialName("starts_at") val inicioTexto: String, @SerialName("ends_at") val fimTexto: String) {
  val inicio: Instant get() = instante(inicioTexto)
  val fim: Instant get() = instante(fimTexto)
}

/** Só a data: a imagem é baixada quando muda (ver Fotos). */
@Serializable
data class VersaoFoto(@SerialName("user_id") val pessoa: String, @SerialName("updated_at") val em: String)

@Serializable
data class Foto(@SerialName("user_id") val pessoa: String, val jpeg: String, @SerialName("updated_at") val em: String)

/** O que a notificação precisa saber da tarefa. */
@Serializable
data class InfoTarefa(
  val id: String,
  val type: String,
  @SerialName("group_id") val grupo: String,
  val points: Int,
  @SerialName("created_by") val criador: String? = null,
  @SerialName("closed_by") val fechou: String? = null,
  @SerialName("assignee_id") val responsavel: String? = null,
) {
  companion object { const val COLUNAS = "id,type,group_id,points,created_by,closed_by,assignee_id" }
}

/** Tudo que as telas principais precisam. Também é o que fica em cache para ver sem internet. */
@Serializable
data class Painel(
  val eu: String,
  val grupos: List<Grupo> = emptyList(),
  val membros: List<Membro> = emptyList(),
  val perfis: List<Perfil> = emptyList(),
  val saldos: List<Saldo> = emptyList(),
  val listas: List<Lista> = emptyList(),
  val tarefas: List<Tarefa> = emptyList(),
  val agendas: List<Agenda> = emptyList(),
  val titulos: List<Titulo> = emptyList(),
  val ganhos: List<TituloGanho> = emptyList(),
  /** Meu progresso em cada título. Vazio quando o servidor ainda não tem a migração 19. */
  val progresso: List<ProgressoTitulo> = emptyList(),
  val convites: List<Convite> = emptyList(),
  val enviados: List<ConviteEnviado> = emptyList(),
  val fotos: List<VersaoFoto> = emptyList(),
  val rushes: List<Rush> = emptyList(),
  /** Placar do mês, por grupo. */
  val temporadas: Map<String, Temporada> = emptyMap(),
  /** Tarefas ocultas que fecharam há pouco, com o valor revelado. */
  val reveladas: List<Tarefa> = emptyList(),
) {
  /** O Bonus Rush que está valendo agora. */
  fun rush(agora: Instant) = rushes.firstOrNull { !agora.isBefore(it.inicio) && agora.isBefore(it.fim) }
  /** Quanto a tarefa rende agora, já em dobro durante o rush. */
  fun valor(t: Tarefa, agora: Instant) = t.valor(agora, if (rush(agora) != null) Regras.DOBRO else 1)
  /** Grupo com sugestão de tarefas desligada? */
  fun sugestoes(grupo: String) = grupos.firstOrNull { it.id == grupo }?.suggestions ?: true
  fun perfil(id: String?) = perfis.firstOrNull { it.id == id }
  fun saldo(id: String) = saldos.firstOrNull { it.pessoa == id } ?: Saldo(id)
  fun progresso(slug: String) = progresso.firstOrNull { it.slug == slug }
  fun nomeTitulo(p: Perfil?) = p?.titulo?.let { s -> titulos.firstOrNull { it.slug == s }?.nome(p.tituloAlt) }
  fun membrosDe(grupo: String) = membros.filter { it.grupo == grupo }.mapNotNull { perfil(it.pessoa) }
    .sortedWith(compareBy({ it.id != eu }, { it.name }))
  fun abertas(grupo: String) = tarefas.filter { it.grupo == grupo }
    .sortedWith(compareBy(nullsLast<Instant>()) { it.prazo })
}
