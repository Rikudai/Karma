package com.rikudai.karma

import com.rikudai.karma.avisos.textoDe
import com.rikudai.karma.dados.Aviso
import com.rikudai.karma.dados.mensagemDe
import com.rikudai.karma.dominio.Categoria
import com.rikudai.karma.dominio.Regras
import com.rikudai.karma.dominio.Tipo
import com.rikudai.karma.dominio.comSinal
import com.rikudai.karma.dominio.diaPorExtenso
import com.rikudai.karma.dominio.tempoRestante
import com.rikudai.karma.dados.LinhaPlacar
import com.rikudai.karma.dados.Temporada
import com.rikudai.karma.palavras.Detector
import com.rikudai.karma.ui.Formulario
import com.rikudai.karma.ui.faltaParaReset
import com.rikudai.karma.ui.nota
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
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

  @Test fun categorias() = listOf(550.0 to "profissional", 549.99 to "gente_boa", 300.01 to "gente_boa", 300.0 to "indiferente",
    0.0 to "indiferente", -100.0 to "indiferente", -100.01 to "amador", -300.0 to "amador", -300.01 to "preguicoso",
    -600.0 to "preguicoso", -600.01 to "desleixado").forEach { (n, c) -> assertEquals("$n", c, Regras.categoria(n).slug) }

  /** Mesmos vetores de supabase/tests/profissional.test.mjs. */
  @Test fun profissionalComHisterese() {
    val p = Categoria.PROFISSIONAL
    val g = Categoria.GENTE_BOA
    listOf(
      Triple(550.0, g, p), Triple(549.99, g, g), Triple(500.0, g, g), // vindo de baixo: só entra com 550
      Triple(549.0, p, p), Triple(500.0, p, p), Triple(499.99, p, g), // já Profissional: só cai abaixo de 500
      Triple(250.0, p, Categoria.INDIFERENTE), Triple(-700.0, p, Categoria.DESLEIXADO),
      Triple(549.99, Categoria.INDIFERENTE, g), Triple(549.99, null, g), Triple(550.0, null, p),
    ).forEach { (saldo, antes, depois) -> assertEquals("$saldo vindo de $antes", depois, Regras.categoria(saldo, antes)) }
  }

  @Test fun sequenciaDeSaldosSobeECai() {
    var c = Categoria.GENTE_BOA
    val vistos = listOf(540.0, 549.0, 550.0, 549.0, 520.0, 500.0, 499.99, 549.99, 550.0).map { c = Regras.categoria(it, c); c.slug }
    assertEquals(listOf("gente_boa", "gente_boa", "profissional", "profissional", "profissional", "profissional", "gente_boa",
      "gente_boa", "profissional"), vistos)
  }

  @Test fun folga() {
    assertEquals(20, Regras.folga(520.0, Categoria.PROFISSIONAL)); assertEquals(0, Regras.folga(500.0, Categoria.PROFISSIONAL))
    assertEquals(220, Regras.folga(520.0, Categoria.GENTE_BOA)); assertEquals(1, Regras.folga(300.2)); assertNull(Regras.folga(-700.0))
    assertEquals(500, Regras.folga(1000.0))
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

  private val detector by lazy { Detector(File("src/main/assets/palavras.json").readText()) }

  @Test fun notaLeOsAdjetivosSozinha() {
    val n = nota(detector, "levar o lixo bem pesado pra fora")
    assertEquals(Tipo.LIMPEZA, n.tipo)
    assertEquals(listOf("pesado"), n.receita.mods.map { it.id })
    assertEquals(20 to 75, detector.faixa(n.receita).let { it.minimo to it.maximo })
    assertEquals(5 to 60, detector.faixa(nota(detector, "retirar o lixo").receita).let { it.minimo to it.maximo })
    // Categoria escolhida à mão vence a do dicionário, e adjetivo de outra categoria cai fora.
    assertEquals(Tipo.FAMILIA, nota(detector, "retirar o lixo", Tipo.FAMILIA).tipo)
    val outra = nota(detector, "levar o lixo bem pesado pra fora", Tipo.FINANCAS)
    assertTrue(outra.receita.mods.all { m -> detector.modificadores.first { it.id == m.id }.valePara(outra.tipo) })
  }

  @Test fun fraseDesconhecidaSorteiaDeUmACem() {
    val f = detector.faixa(nota(detector, "xyzzy qwerty").receita)
    assertEquals(Triple(1, 100, "sorte"), Triple(f.minimo, f.maximo, f.motor))
  }

  @Test fun multiplicadorArredondaComoOServidorEComTeto() {
    assertEquals(50, Regras.comMultiplicador(33, 1.5))
    assertEquals(132, Regras.comMultiplicador(33, 4.0))
    assertEquals(300, Regras.comMultiplicador(100, 6.0))
    assertEquals(20, Regras.comMultiplicador(20, 1.0))
  }

  @Test fun temporada() {
    val t = Temporada("2026-12-01", "2026-12-01T03:00:00Z", "2027-01-01T03:00:00Z",
      listOf(LinhaPlacar("a", 120.0, 10.0), LinhaPlacar("b", 30.0, 90.0), LinhaPlacar("c", 0.0, 0.0)))
    assertEquals("Temporada de Dezembro", t.nome)
    assertEquals("a", t.coroa)
    assertTrue(t.chifres("b")); assertTrue(!t.chifres("a")); assertTrue(!t.chifres("c"))
    assertNull("empate não tem coroa", t.copy(placar = listOf(LinhaPlacar("a", 5.0), LinhaPlacar("b", 5.0))).coroa)
    assertNull("ninguém ganhou nada", t.copy(placar = listOf(LinhaPlacar("a"))).coroa)
    assertEquals("termina em 31 dias", faltaParaReset(t.fim, Instant.parse("2026-12-01T03:00:00Z")))
    assertEquals("termina em 2 dias", faltaParaReset(t.fim, Instant.parse("2026-12-30T04:00:00Z")))
    assertEquals("último dia", faltaParaReset(t.fim, Instant.parse("2026-12-31T12:00:00Z")))
    assertEquals("terminou", faltaParaReset(t.fim, t.fim))
  }

  @Test fun textosDosAvisos() {
    fun a(k: String, p: String) = textoDe(Aviso(1, k, null, Json.parseToJsonElement(p).jsonObject), agora)
    assertEquals("20 pontos · zera em 2h · Nós", a("tarefa_nova", """{"title":"Louça","points":20,"group":"Nós","deadline_at":"2026-12-01T14:00:00+00:00"}""")!!.corpo)
    assertEquals("20 pontos · Nós", a("tarefa_nova", """{"title":"Louça","points":20,"group":"Nós","deadline_at":null}""")!!.corpo)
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
