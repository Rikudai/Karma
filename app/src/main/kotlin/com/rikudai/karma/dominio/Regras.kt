package com.rikudai.karma.dominio

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.ceil
import kotlin.math.floor

/** Espelho das regras do servidor, só para desenhar. O servidor é quem decide (spec, seção 3). */
object Regras {
  const val MAXIMO = 1500.0
  /** Quanto as tarefas rendem durante o Bonus Rush. */
  const val DOBRO = 2

  /** Valor com o multiplicador da tarefa, arredondado como no servidor (meio para cima). */
  fun comMultiplicador(pontos: Int, multiplicador: Double): Int = minOf(TETO, floor(pontos * multiplicador + 0.5).toInt())
  /** Teto de uma tarefa com multiplicador e Rush, antes de dividir. */
  const val TETO = 300

  /** Fórmula das tarefas criadas pelo app antigo, que ainda chegam ao servidor. */
  fun pontos(esforco: Int, duracao: Int, desagrado: Int): Int {
    val x = (2 * (esforco - 1) + 2 * (duracao - 1) + (desagrado - 1)) / 20.0
    return floor(5 + 95 * x * x + 0.5).toInt()
  }

  fun valorAtual(pontos: Int, inicio: Instant, prazo: Instant?, agora: Instant): Int = when {
    prazo == null || !agora.isAfter(inicio) -> pontos
    !agora.isBefore(prazo) -> 0
    else -> ceil(pontos.toDouble() * Duration.between(agora, prazo).toMillis() /
      Duration.between(inicio, prazo).toMillis()).toInt()
  }

  /** Saldo com que se entra no Profissional. */
  const val ENTRA_PROFISSIONAL = 550.0
  /** Quem já é Profissional só cai abaixo disto. */
  const val CAI_PROFISSIONAL = 500.0

  /**
   * Nível do saldo, como private.category no servidor (migração 21). [anterior] é o nível que a pessoa já tinha:
   * entre 500 e 549,99 quem já era Profissional continua, e quem não era ainda não entra.
   */
  fun categoria(saldo: Double, anterior: Categoria? = null): Categoria = when {
    saldo >= ENTRA_PROFISSIONAL -> Categoria.PROFISSIONAL
    anterior == Categoria.PROFISSIONAL && saldo >= CAI_PROFISSIONAL -> Categoria.PROFISSIONAL
    saldo > 300 -> Categoria.GENTE_BOA
    saldo >= -100 -> Categoria.INDIFERENTE
    saldo >= -300 -> Categoria.AMADOR
    saldo >= -600 -> Categoria.PREGUICOSO
    else -> Categoria.DESLEIXADO
  }

  /** Parte de cada pessoa, cortada no centavo como no servidor. */
  fun parte(valor: Int, pessoas: Int): Double = floor(valor * 100.0 / pessoas.coerceAtLeast(1)) / 100

  /** Quantos pontos faltam para cair do nível [atual], ou nulo se não há para onde cair. */
  fun folga(saldo: Double, atual: Categoria = categoria(saldo)): Int? = when (atual) {
    Categoria.PROFISSIONAL -> saldo - CAI_PROFISSIONAL
    Categoria.GENTE_BOA -> saldo - 300
    Categoria.INDIFERENTE -> saldo + 100
    Categoria.AMADOR -> saldo + 300
    Categoria.PREGUICOSO -> saldo + 600
    Categoria.DESLEIXADO -> null
  }?.let { ceil(it).toInt() }
}

enum class Categoria(val slug: String, val nome: String) {
  PROFISSIONAL("profissional", "Profissional"),
  GENTE_BOA("gente_boa", "Gente Boa"),
  INDIFERENTE("indiferente", "Indiferente"),
  AMADOR("amador", "Amador"),
  PREGUICOSO("preguicoso", "Preguiçoso"),
  DESLEIXADO("desleixado", "Desleixado");

  companion object {
    fun de(slug: String?) = entries.firstOrNull { it.slug == slug } ?: INDIFERENTE
  }
}

enum class Tipo(val slug: String, val nome: String) {
  LIMPEZA("limpeza", "Limpeza"),
  COZINHA("cozinha", "Cozinha"),
  LAVANDERIA("lavanderia", "Lavanderia"),
  COMPRAS("compras", "Compras"),
  ORGANIZACAO("organizacao", "Organização"),
  MANUTENCAO("manutencao", "Manutenção"),
  ANIMAIS("animais", "Animais e plantas"),
  FAMILIA("familia", "Família"),
  FINANCAS("financas", "Finanças e burocracia"),
  SAUDE("saude", "Saúde"),
  ESTUDO("estudo", "Estudo e trabalho"),
  OUTROS("outros", "Outros");

  companion object {
    fun de(slug: String?) = entries.firstOrNull { it.slug == slug } ?: OUTROS
  }
}

val DURACOES = listOf("até 5 min", "até 15 min", "até 30 min", "até 1 h", "mais de 1 h")
val DIAS = listOf("seg", "ter", "qua", "qui", "sex", "sáb", "dom")

fun tempoRestante(prazo: Instant, agora: Instant): String {
  val min = Duration.between(agora, prazo).toMinutes()
  return when {
    !agora.isBefore(prazo) -> "prazo encerrado"
    min < 1 -> "zera em menos de 1 min"
    min < 60 -> "zera em $min min"
    min < 48 * 60 -> "zera em ${min / 60}h" + if (min % 60 > 0) "%02d".format(min % 60) else ""
    else -> "zera em ${min / 1440} dias"
  }
}

fun diaPorExtenso(d: LocalDate, hoje: LocalDate): String = when (d) {
  hoje -> "Hoje"
  hoje.plusDays(1) -> "Amanhã"
  hoje.minusDays(1) -> "Ontem"
  else -> "${DIAS[d.dayOfWeek.value - 1]}, %02d/%02d".format(d.dayOfMonth, d.monthValue) +
    if (d.year != hoje.year) "/${d.year}" else ""
}

fun hora(i: Instant, zona: ZoneId): String = i.atZone(zona).let { "%02d:%02d".format(it.hour, it.minute) }

/** 10, 6,66 ou 0,5: sem zeros sobrando. */
fun decimal(v: Double): String = "%.2f".format(java.util.Locale.ROOT, v).trimEnd('0').trimEnd('.').replace('.', ',')

fun comSinal(v: Double): String = Math.round(v).let { if (it > 0) "+$it" else if (it < 0) "−${-it}" else "0" }
