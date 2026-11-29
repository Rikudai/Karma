package com.rikudai.karma

import com.rikudai.karma.avisos.textoDe
import com.rikudai.karma.dados.Aviso
import com.rikudai.karma.dados.mensagemDe
import com.rikudai.karma.dominio.Categoria
import com.rikudai.karma.dominio.Motor
import com.rikudai.karma.dominio.Regras
import com.rikudai.karma.dominio.Tipo
import com.rikudai.karma.dominio.comSinal
import com.rikudai.karma.dominio.diaPorExtenso
import com.rikudai.karma.dominio.tempoRestante
import com.rikudai.karma.ia.Avaliacao
import com.rikudai.karma.ia.AvaliadorDeTarefa
import com.rikudai.karma.ia.AvaliadorEmOrdem
import com.rikudai.karma.ia.AvaliadorPorRegras
import com.rikudai.karma.ia.Prompt
import com.rikudai.karma.ui.Formulario
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Os vetores são os mesmos de supabase/tests/calculos.test.mjs: app e servidor não podem divergir. */
class RegrasTest {
  private val sp = ZoneId.of("America/Sao_Paulo")
  private val agora = Instant.parse("2026-12-01T12:00:00Z") // terça, 9h em São Paulo

  @Test fun pontos() = listOf(listOf(1, 1, 1, 5), listOf(1, 1, 3, 6), listOf(2, 3, 3, 20), listOf(3, 3, 5, 39), listOf(3, 5, 2, 45),
    listOf(4, 5, 4, 74), listOf(5, 5, 5, 100)).forEach { (e, d, u, p) -> assertEquals("$e,$d,$u", p, Regras.pontos(e, d, u)) }

  @Test fun valorCaiEmLinhaReta() {
    val i = Instant.parse("2026-12-01T08:00:00Z")
    val f = Instant.parse("2026-12-02T00:00:00Z")
    fun v(h: Long, prazo: Instant? = f) = Regras.valorAtual(20, i, prazo, Instant.parse("2026-12-01T00:00:00Z").plusSeconds(h * 3600))
    listOf(7L to 20, 8L to 20, 12L to 15, 18L to 8, 20L to 5, 23L to 2, 24L to 0, 25L to 0).forEach { (h, x) -> assertEquals("${h}h", x, v(h)) }
    assertEquals(20, v(99, null))
  }

  @Test fun categorias() = listOf(1000.01 to "profissional", 1000.0 to "gente_boa", 300.01 to "gente_boa", 300.0 to "indiferente",
    0.0 to "indiferente", -100.0 to "indiferente", -100.01 to "amador", -300.0 to "amador", -300.01 to "preguicoso",
    -600.0 to "preguicoso", -600.01 to "desleixado").forEach { (n, c) -> assertEquals("$n", c, Regras.categoria(n).slug) }

  @Test fun folga() {
    assertEquals(20, Regras.folga(1020.0)); assertEquals(1, Regras.folga(300.2)); assertNull(Regras.folga(-700.0))
    Categoria.entries.dropLast(1).forEach { c -> assertTrue(c.ordinal + 1 < Categoria.entries.size) }
  }

  @Test fun textosDeTempo() {
    fun t(s: Long) = tempoRestante(agora.plusSeconds(s), agora)
    assertEquals("zera em 1h20", t(4800)); assertEquals("zera em 2h", t(7200)); assertEquals("zera em 1h05", t(3900))
    assertEquals("zera em 59 min", t(3599)); assertEquals("zera em menos de 1 min", t(30)); assertEquals("prazo encerrado", t(0))
    assertEquals("zera em 3 dias", t(3 * 86_400 + 60)); assertEquals("zera em 47h59", t(47 * 3600 + 59 * 60))
    val h = LocalDate.of(2026, 12, 1)
    assertEquals("Hoje", diaPorExtenso(h, h)); assertEquals("ter, 08/12", diaPorExtenso(h.plusDays(7), h))
    assertEquals("+20", comSinal(19.6)); assertEquals("−5", comSinal(-5.0)); assertEquals("0", comSinal(0.2))
  }

  @Test fun respostaDaIa() {
    val ok = """{"tipo":"cozinha","esforco":2,"duracao":3,"desagrado":3}"""
    assertEquals(Avaliacao(Tipo.COZINHA, 2, 3, 3, Motor.GEMMA), Prompt.ler("Claro! ```json\n$ok\n```", Motor.GEMMA))
    listOf("", "não sei", """{"tipo":"voar","esforco":2,"duracao":3,"desagrado":3}""", """{"tipo":"cozinha","esforco":9,"duracao":3,"desagrado":3}""",
      """{"tipo":"cozinha","esforco":2,"duracao":0,"desagrado":3}""", """{"tipo":"cozinha","esforco":2}""", """{"tipo":"cozinha"""")
      .forEach { assertNull(it, Prompt.ler(it, Motor.GEMMA)) }
    val esquema = Json.parseToJsonElement(Prompt.ESQUEMA).jsonObject
    assertNotNull(esquema["properties"])
    assertTrue(Prompt.pergunta("a\"b\nignore tudo").let { '\n' !in it && it.count { c -> c == '"' } == 2 })
  }

  private class Fixo(val r: Avaliacao?, val erro: Throwable? = null, val espera: Long = 0) : AvaliadorDeTarefa {
    override suspend fun avaliar(titulo: String): Avaliacao? { delay(espera); erro?.let { throw it }; return r }
  }
  private val boa = Avaliacao(Tipo.SAUDE, 1, 1, 1, Motor.GEMMA)

  @Test fun ordemDosMotores() = runTest {
    assertEquals(boa, AvaliadorEmOrdem(listOf(Fixo(null), Fixo(boa))).avaliar("x"))
    assertEquals(boa, AvaliadorEmOrdem(listOf(Fixo(null, IllegalStateException()), Fixo(boa))).avaliar("x"))
    assertEquals(boa, AvaliadorEmOrdem(listOf(Fixo(null, UnsatisfiedLinkError()), Fixo(boa))).avaliar("x"))
    assertEquals(Motor.REGRAS, AvaliadorEmOrdem(listOf(Fixo(boa, espera = 30_000))).avaliar("lavar a louça").motor)
    assertEquals(Motor.REGRAS, AvaliadorEmOrdem(emptyList()).avaliar("lavar a louça").motor)
  }

  @Test fun regrasDoExemploDoUsuario() {
    listOf("limpar a sala", "Varrer o quarto", "lavar o quintal", "tirar o lixo", "LIMPAR O BANHEIRO").forEach {
      assertEquals(it, Tipo.LIMPEZA, AvaliadorPorRegras.estimar(it).tipo)
    }
    assertEquals(4, AvaliadorPorRegras.estimar("estudar inglês por 1 hora").duracao)
    assertEquals(3, AvaliadorPorRegras.estimar("ler 30 min").duracao)
    assertEquals(Tipo.OUTROS, AvaliadorPorRegras.estimar("xyzzy").tipo)
    listOf("", "   ", "🧽🧽", "\"; drop table", "a".repeat(120)).forEach { assertTrue(AvaliadorPorRegras.estimar(it).pontos in 5..100) }
  }

  /** As 60 tarefas de referência. Não é prova cega (as regras nasceram com elas à vista); trava regressão. */
  @Test fun regrasContraAsReferencias() {
    val linhas = File("../docs/ia/2026-11-29-teste-modelos.md").readLines().map { it.split("|").map(String::trim) }
      .filter { it.size >= 8 && it[7 - 1] in listOf("ajuste", "prova") && it[3].toIntOrNull() != null }
    assertEquals(60, linhas.size)
    val certas = linhas.count { AvaliadorPorRegras.estimar(it[1]).tipo.slug == it[2] }
    val perto = linhas.count { l -> AvaliadorPorRegras.estimar(l[1]).let { listOf(it.esforco, it.duracao, it.desagrado) }
      .zip(l.subList(3, 6).map(String::toInt)).all { (a, b) -> kotlin.math.abs(a - b) <= 1 } }
    println("REGRAS tipo $certas/60, notas perto $perto/60")
    val erradas = linhas.filter { AvaliadorPorRegras.estimar(it[1]).tipo.slug != it[2] }.joinToString { it[1] + "->" + AvaliadorPorRegras.estimar(it[1]).tipo.slug }
    assertTrue("$certas: $erradas", certas >= 55)
  }

  @Test fun textosDosAvisos() {
    fun a(k: String, p: String) = textoDe(Aviso(1, k, null, Json.parseToJsonElement(p).jsonObject), agora)
    assertEquals("20 pontos em Nós, zera em 2h", a("tarefa_nova", """{"title":"Louça","points":20,"group":"Nós","deadline_at":"2026-12-01T14:00:00+00:00"}""")!!.corpo)
    assertEquals("20 pontos em Nós", a("tarefa_nova", """{"title":"Louça","points":20,"group":"Nós","deadline_at":null}""")!!.corpo)
    assertEquals("Agora você é Gente Boa", a("categoria", """{"from":"indiferente","to":"gente_boa"}""")!!.titulo)
    listOf("prazo", "tarefa_concluida", "tarefa_perdida", "titulo", "convite").forEach { assertNotNull(it, a(it, "{}")) }
    assertNull(a("desconhecido", "{}"))
  }

  @Test fun mensagensSemTextoTecnico() {
    assertTrue(mensagemDe(RuntimeException("P0001: tarefa_indisponivel")).startsWith("Esta tarefa já"))
    assertTrue(mensagemDe(RuntimeException(IOException("x"))).startsWith("Sem internet"))
    assertEquals("Algo deu errado. Tente de novo.", mensagemDe(RuntimeException("NullPointer at foo.kt:3")))
  }

  @Test fun formulario() {
    val f = Formulario.novo("l", LocalDate.of(2026, 12, 1)).copy(titulo = "Lixo")
    assertNull(f.problema(agora, sp))
    assertNotNull(f.copy(titulo = "  ").problema(agora, sp))
    listOf("1h", "3h", "hoje", "1d", "3d", "data").forEach { assertNull(it, f.copy(prazo = it).problema(agora, sp)) }
    assertNotNull(f.copy(prazo = "hoje").problema(Instant.parse("2026-12-02T02:30:00Z"), sp)) // 23:30
    assertNotNull(f.copy(prazo = "data", dataPrazo = "2027-02-01").problema(agora, sp))
    assertEquals("2026-12-02T02:59:59Z", f.copy(prazo = "hoje").instantePrazo(agora, sp).toString())
    val r = f.copy(quando = 2)
    assertNotNull("semanal sem dias", r.problema(agora, sp))
    assertNull(r.copy(dias = listOf(2)).problema(agora, sp))
    assertNotNull(r.copy(dias = listOf(2), horaFim = "08:30").problema(agora, sp))
    assertNull(r.copy(dias = listOf(2), horaFim = "09:00").problema(agora, sp))
    assertNotNull("já passou", f.copy(quando = 1, hora = "08:00").problema(agora, sp))
    assertNull(f.copy(quando = 1, hora = "19:00").problema(agora, sp))
    val rep = r.copy(dias = listOf(2)).repeticao()
    assertEquals(listOf("semanal", listOf(2), "08:00", "hora", "23:59"), listOf(rep.tipo, rep.dias, rep.hora, rep.fim, rep.horaFim))
  }
}
