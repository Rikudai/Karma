package com.rikudai.karma

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.rikudai.karma.dados.Agenda
import com.rikudai.karma.dados.Cache
import com.rikudai.karma.dados.Grupo
import com.rikudai.karma.dados.KarmaRepo
import com.rikudai.karma.dados.Lista
import com.rikudai.karma.dados.Painel
import com.rikudai.karma.dados.Perfil
import com.rikudai.karma.dados.Saldo
import com.rikudai.karma.dominio.Motor
import com.rikudai.karma.dominio.Tipo
import com.rikudai.karma.ia.Avaliacao
import com.rikudai.karma.ui.Formulario
import com.rikudai.karma.ui.FormularioTarefa
import com.rikudai.karma.ui.MeuPerfil
import com.rikudai.karma.ui.TemaKarma
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.MemoryCodeVerifierCache
import io.github.jan.supabase.auth.MemorySessionManager
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.user.UserSession
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Regressões da revisão independente do app, de 2026-11-29. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-xhdpi", application = android.app.Application::class)
class RevisaoTest {
  @get:Rule val tela = createAndroidComposeRule<ComponentActivity>()
  @get:Rule val pasta = TemporaryFolder()
  private val g = Grupo("g", "Casa", "a")
  private val painel = Painel("a", grupos = listOf(g), perfis = listOf(Perfil("a", "Ana")), listas = listOf(Lista("l", "g", "Casa")))

  @Test fun semInternetAbreAUltimaConta() = runBlocking {
    val c = Cache(pasta.root)
    assertNull(c.ultima())
    c.gravar(painel)
    assertEquals("a", c.ultima())
    assertEquals(painel, c.ler("a"))
    assertNull(c.ler("b"))
    c.limpar()
    assertNull(c.ultima())
  }

  @Test fun gravacaoAtrasadaNaoRessuscitaContaQueSaiu() = runBlocking {
    val c = Cache(pasta.root)
    c.gravar(painel) { false }
    assertNull(c.ultima())
    File(pasta.root, "painel-x.json").writeText("{quebrado")
    assertNull(c.ler("x"))
  }

  @Test fun saiDaContaSemInternet() = runBlocking {
    // Porta fechada: toda chamada falha, como em modo avião.
    val sb = createSupabaseClient("http://127.0.0.1:9", "chave") {
      install(Auth) {
        sessionManager = MemorySessionManager()
        codeVerifierCache = MemoryCodeVerifierCache()
        enableLifecycleCallbacks = false
        alwaysAutoRefresh = false
      }
      install(Postgrest)
    }
    sb.auth.importSession(UserSession(accessToken = "a", refreshToken = "r", expiresIn = 3600, tokenType = "bearer"), autoRefresh = false)
    assertNotNull(sb.auth.currentSessionOrNull())
    KarmaRepo(sb).sair()
    assertNull(sb.auth.currentSessionOrNull())
  }

  @Test fun limiteDaCategoriaNaoQuebraNemDizZeroPontos() {
    tela.setContent { TemaKarma { MeuPerfil(painel.copy(saldos = listOf(Saldo("a", 0.0, 100.0, "indiferente"))), emptyList(), false) { _, _ -> } } }
    tela.onNodeWithText("No limite para cair para Amador.").assertExists()
  }

  @Test fun desleixadoComSaldoNoLimiteNaoFechaOApp() {
    tela.setContent { TemaKarma { MeuPerfil(painel.copy(saldos = listOf(Saldo("a", 0.0, 600.0, "desleixado"))), emptyList(), false) { _, _ -> } } }
    tela.onNodeWithText("−600 negativo").assertExists()
  }

  @Test fun editarPreservaADataFinal() {
    val a = Agenda("s", "l", "g", "a", "Lixo", "limpeza", 1, 1, 3, 6, "litert", "semanal", listOf(2), null, "2026-11-30", "2027-01-31",
      "08:00:00", "hora", "23:59:00")
    val f = Formulario.de(a, LocalDate.of(2026, 12, 1))
    assertEquals("2027-01-31", f.repeticao().ate)
    assertNull(f.copy(quando = 1).repeticao().ate)
  }

  @Test fun formularioSobreviveAProcessoMorto() {
    val r = StateRestorationTester(tela)
    var salvo: Formulario? = null
    r.setContent {
      TemaKarma {
        FormularioTarefa(painel, g, false, false, Formulario.novo("l", LocalDate.now()), null,
          { Avaliacao(Tipo.LIMPEZA, 1, 1, 3, Motor.GEMMA) }, {}) { f, _ -> salvo = f }
      }
    }
    tela.onNodeWithText("O que precisa ser feito?").performTextInput("Tirar o lixo")
    tela.onNodeWithText("Avaliar tarefa").performClick()
    tela.onNodeWithText("Repetir").performScrollTo().performClick()
    tela.onNodeWithText("ter").performScrollTo().performClick()
    r.emulateSavedInstanceStateRestore()
    tela.onNodeWithText("6 pontos").assertExists()
    tela.onNodeWithText("Agendar tarefa").performScrollTo().performClick()
    assertEquals(listOf("Tirar o lixo", listOf(2)), listOf(salvo?.titulo, salvo?.dias))
  }
}
