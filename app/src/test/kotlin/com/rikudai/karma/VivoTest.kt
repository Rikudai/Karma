package com.rikudai.karma

import com.rikudai.karma.palavras.Receita
import com.rikudai.karma.dados.Nota
import com.rikudai.karma.dados.KarmaRepo
import com.rikudai.karma.dados.Repeticao
import com.rikudai.karma.dados.mensagemDe
import com.rikudai.karma.dominio.Tipo
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.MemoryCodeVerifierCache
import io.github.jan.supabase.auth.MemorySessionManager
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.serializer.KotlinXSerializer
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Fala com o servidor de verdade. Só roda com contas descartáveis nas variáveis KARMA_VIVO_*. */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class VivoTest {
  private fun novo() = KarmaRepo(createSupabaseClient(BuildConfig.SUPABASE_URL, BuildConfig.SUPABASE_KEY) {
    defaultSerializer = KotlinXSerializer(Json { ignoreUnknownKeys = true; explicitNulls = true })
    install(Auth) {
      sessionManager = MemorySessionManager()
      codeVerifierCache = MemoryCodeVerifierCache()
      enableLifecycleCallbacks = false
    }
    install(Postgrest)
  })
  private suspend fun recusa(texto: String, bloco: suspend () -> Unit) {
    val e = runCatching { bloco() }.exceptionOrNull()
    assertNotNull("deveria recusar: $texto", e)
    assertTrue(mensagemDe(e!!), mensagemDe(e).contains(texto))
  }

  @Test fun deUmaPontaAOutra() = runBlocking {
    val contas = System.getenv("KARMA_VIVO_CONTAS")
    assumeTrue(contas != null)
    val (e1, s1, e2, s2) = contas!!.split("|")
    val a = novo()
    val b = novo()
    recusa("E-mail ou senha incorretos") { a.entrar(e1, "errada-mesmo") }
    a.entrar(e1, s1); b.entrar(e2, s2)
    val ida = a.eu!!
    val idb = b.eu!!
    assertEquals(20, a.painel(ida).titulos.size)
    val marca = b.avisos(null).firstOrNull()?.id ?: 0
    val g = a.criarGrupo("Prova \"viva\" 🧽")
    recusa("Convite inválido") { a.convidar(g, "sem-arroba") }
    a.convidar(g, e2.uppercase())
    assertEquals(1, a.painel(ida).enviados.size)
    val convite = b.painel(idb).convites.single()
    assertEquals("Prova \"viva\" 🧽", convite.grupo)
    b.aceitar(convite.id)
    var pb = b.painel(idb)
    assertEquals(2, pb.membrosDe(g).size)
    assertEquals(idb, pb.membrosDe(g).first().id)
    assertTrue("membro comum não vê e-mails", pb.enviados.isEmpty())
    val lista = pb.listas.single().id
    a.criarLista(g, "Mercado")
    val nota = Nota(Tipo.COZINHA, Receita(objetos = listOf("louca"), verbo = "lavar"))
    val t1 = b.criarTarefa(lista, "Lavar a louça", nota, Instant.now().plusSeconds(7200))
    val t2 = a.criarTarefa(lista, "Sem prazo", nota.copy(receita = Receita()), null)
    recusa("1 hora") { a.criarTarefa(lista, "x", nota, Instant.now().plusSeconds(60)) }
    recusa("120 caracteres") { a.criarTarefa(lista, "   ", nota, null) }
    pb = b.painel(idb)
    assertEquals(listOf(t1, t2), pb.abertas(g).map { it.id })
    val louca = pb.abertas(g)[0]
    assertEquals(12 to 25, louca.minimo to louca.maximo)
    assertEquals(1 to 100, pb.abertas(g)[1].let { it.minimo to it.maximo })
    val c = a.concluir(t1, listOf(ida))
    assertTrue("${c.points}", c.points in 12..25)
    assertEquals(listOf("primeira"), c.titulos)
    recusa("já foi concluída") { b.concluir(t1, listOf(idb)) }
    recusa("não faz parte") { b.cancelar(t2) }
    b.atribuir(t2, ida)
    assertEquals(ida, a.painel(ida).abertas(g).single { it.id == t2 }.responsavel)
    b.atribuir(t2, null)
    a.cancelar(t2)
    val t3 = a.criarTarefa(lista, "Dividida", nota, null, idb)
    assertEquals(idb, b.painel(idb).abertas(g).single().responsavel)
    b.perder(t3)
    recusa("já foi concluída") { a.perder(t3) }
    b.painel(idb).let { p -> assertEquals(listOf(0.0, 20.0), listOf(p.saldo(ida).negative, p.saldo(idb).negative)) }
    recusa("essa foto") { a.salvarFoto("nada") }
    a.salvarFoto(java.util.Base64.getEncoder().encodeToString(byteArrayOf(-1, -40, -1, -32) + ByteArray(400)))
    assertEquals(listOf(ida), b.painel(idb).fotos.map { it.pessoa })
    assertEquals(1, b.fotos(listOf(ida)).size)
    a.salvarFoto(null)
    assertTrue(b.painel(idb).fotos.isEmpty())
    a.usarTitulo("primeira", false)
    val pa = a.painel(ida)
    assertEquals("Primeira de muitas", pa.nomeTitulo(pa.perfil(ida)))
    assertEquals(20.0, b.painel(idb).saldo(ida).positive, 0.0)
    recusa("não desbloqueou") { b.usarTitulo("lenda", false) }
    assertEquals(1, b.realizadas().size)
    assertEquals(1, a.extrato().size)
    assertEquals("extrato é só da pessoa", listOf("perda"), b.extrato().map { it.kind })
    assertEquals("extrato mostra a tarefa", listOf("Dividida"), b.extrato().map { it.tarefa })
    val terca = Repeticao("semanal", listOf(2), null, LocalDate.now().toString(), null, "08:00", "hora", "23:59", null)
    a.agendar(lista, "Tirar o lixo", nota, terca, idb)
    val ag = b.painel(idb).agendas.single()
    assertEquals(listOf(2), ag.weekdays)
    assertEquals(idb, ag.responsavel)
    assertTrue(b.proximas(g).size in 1..3)
    recusa("Só quem criou") { b.pausarAgenda(ag.id, true) }
    recusa("pelo menos 1 hora") { a.agendar(lista, "x", nota, terca.copy(horaFim = "08:10")) }
    a.editarAgenda(ag.id, "Lixo reciclável", nota, terca.copy(tipo = "mensal", diaDoMes = 31))
    assertEquals(31, a.painel(ida).agendas.single().diaDoMes)
    a.agendar(lista, "Diária", nota, Repeticao("diaria", inicio = LocalDate.now().toString(), hora = "13:00", fim = "duracao", horas = 3))
    a.agendar(lista, "Uma vez", nota, Repeticao("uma_vez", inicio = LocalDate.now().plusDays(1).toString(), hora = "19:00", fim = "sem_prazo"))
    a.pularProxima(ag.id); a.pausarAgenda(ag.id, true); a.excluirAgenda(ag.id)
    assertEquals(2, a.painel(ida).agendas.size)
    a.salvarPerfil("Ana Ç", "America/Sao_Paulo", "23:00", "06:30")
    assertEquals("Ana Ç", b.painel(idb).perfil(ida)!!.name)
    val avisos = b.avisos(marca).map { it.kind }
    assertTrue(avisos.toString(), avisos.containsAll(listOf("convite", "tarefa_nova", "tarefa_concluida")))
    recusa("Só quem criou") { a.sairDoGrupo(g) }
    b.sairDoGrupo(g)
    assertFalse(b.painel(idb).grupos.any { it.id == g })
    a.excluirGrupo(g)
    assertEquals(1, a.realizadas().size)
    a.sair()
    assertEquals(null, a.eu)
  }
}
