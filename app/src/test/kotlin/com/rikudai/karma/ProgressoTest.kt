package com.rikudai.karma

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.unit.dp
import com.rikudai.karma.dados.ProgressoTitulo
import com.rikudai.karma.dados.Titulo
import com.rikudai.karma.ui.MedalhaComProgresso
import com.rikudai.karma.ui.MeuPerfil
import com.rikudai.karma.ui.TemaKarma
import com.rikudai.karma.ui.pedacos
import com.rikudai.karma.ui.pintados
import com.rikudai.karma.ui.quaseLa
import com.rikudai.karma.ui.textoProgresso
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 0.7.0: anel de progresso em pedaços ao redor de cada medalha. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w390dp-h844dp-xhdpi", application = android.app.Application::class)
class ProgressoTest {
  @get:Rule val tela = createAndroidComposeRule<ComponentActivity>()
  private val painel = Amostra.painel()

  private fun mostrar(nome: String, escuro: Boolean = true, conteudo: @Composable () -> Unit) {
    tela.setContent { TemaKarma(escuro) { Surface(Modifier.fillMaxSize()) { conteudo() } } }
    foto(nome)
  }
  private fun foto(nome: String) {
    tela.waitForIdle()
    File("build/capturas").mkdirs()
    File("build/capturas/$nome.png").outputStream().use {
      tela.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
    }
  }

  @Test fun umPedacoPorUnidadeAteSessenta() {
    assertEquals(1, pedacos(1))
    assertEquals(25, pedacos(25))
    assertEquals(60, pedacos(60))
    assertEquals(50, pedacos(100))
    assertEquals(50, pedacos(500))
    assertEquals(50, pedacos(50000))
    assertEquals(50, pedacos(365)) // sem divisão exata entre 30 e 60
    assertEquals(50, pedacos(1001))
  }

  @Test fun pintaSoPedacoInteiroEFechaSoNaMeta() {
    assertEquals(0, pintados(ProgressoTitulo("x", 0, 25)))
    assertEquals(7, pintados(ProgressoTitulo("x", 7, 25)))
    assertEquals(25, pintados(ProgressoTitulo("x", 25, 25)))
    assertEquals(0, pintados(ProgressoTitulo("x", 1, 100)))
    assertEquals(1, pintados(ProgressoTitulo("x", 2, 100)))
    assertEquals(49, pintados(ProgressoTitulo("x", 49999, 50000)))
    assertEquals(50, pintados(ProgressoTitulo("x", 50000, 50000)))
  }

  @Test fun textoDoQueFalta() {
    val t = Titulo("x", "X", null, "sequencia", null, 25, 1)
    assertEquals("Sequência atual: 12 de 25", textoProgresso(t, ProgressoTitulo("x", 12, 25)))
    assertEquals("6.380 de 50.000 pontos", textoProgresso(t.copy(rule = "pontos_total", threshold = 50000), ProgressoTitulo("x", 6380, 50000)))
    assertEquals("Hoje: 2 de 5", textoProgresso(t.copy(rule = "dia"), ProgressoTitulo("x", 2, 5)))
    assertNull(textoProgresso(t, ProgressoTitulo("x", 25, 25)))
    assertNull(textoProgresso(t.copy(rule = "fenix"), ProgressoTitulo("x", 0, 1)))
    assertNull(textoProgresso(t, null))
  }

  @Test fun quaseLaPegaOsMaisPertoQueAindaNaoTenho() {
    val meus = painel.ganhos.filter { it.pessoa == "a" }.map { it.slug }.toSet()
    assertEquals(listOf("chef_casa", "refem_louca", "maratonista"), quaseLa(painel, meus).map { it.slug })
    assertEquals(emptyList<Titulo>(), quaseLa(painel.copy(progresso = emptyList()), meus))
  }

  @Test fun quaseLaNaoIncentivaPerder() {
    val meus = painel.ganhos.filter { it.pessoa == "a" }.map { it.slug }.toSet()
    // Sócio do sofá a um passo de sair (4 de 5) ainda não entra: é título de levar prejuízo.
    val perto = painel.copy(progresso = painel.progresso.map { if (it.slug == "socio_sofa") it.copy(atual = 4) else it })
    assertEquals(listOf("chef_casa", "refem_louca", "maratonista"), quaseLa(perto, meus).map { it.slug })
  }

  @Test fun perfilComAneis() {
    mostrar("progresso-perfil") { MeuPerfil(painel, emptyList(), false) { _, _ -> } }
    tela.onNode(hasScrollAction()).performScrollToNode(hasText("Quase lá"))
    foto("progresso-quase-la")
    tela.onNodeWithText("Agora: 8 de 11").assertExists()
    tela.onNodeWithText("Agora: 21 de 30").assertExists()
    tela.onNode(hasScrollAction()).performScrollToNode(hasText("Ver as 9 medalhas"))
    tela.onNodeWithText("Ver as 9 medalhas").performClick()
    tela.onNode(hasScrollAction()).performScrollToNode(hasText("Lendários", substring = true))
    foto("progresso-todas")
    tela.onNode(hasScrollAction()).performScrollToNode(hasText("Clássicos", substring = true))
    foto("progresso-todas-2")
  }

  @Test fun perfilClaro() {
    mostrar("progresso-claro", escuro = false) { MeuPerfil(painel, emptyList(), false) { _, _ -> } }
    tela.onNode(hasScrollAction()).performScrollToNode(hasText("Quase lá"))
    foto("progresso-claro")
  }

  @Test fun perfilSemServidorNovoNaoQuebra() {
    mostrar("progresso-sem-servidor") { MeuPerfil(painel.copy(progresso = emptyList()), emptyList(), false) { _, _ -> } }
    tela.onNodeWithText("Quase lá").assertDoesNotExist()
  }

  /** Aneis grandes, para conferir de perto: 25 dias com 0, 7 e 25, meta de 100 em 50 pedaços, sim ou não. */
  @Test fun aneisDePerto() {
    val seq = Titulo("mes_sem_falhar", "Mês sem falhar", null, "sequencia", null, 25, 41, "lendario")
    val cem = Titulo("cem", "Cem por cento", null, "total", null, 100, 13)
    val cozinha = Titulo("refem_louca", "Refém da louça", null, "tipo", "cozinha", 30, 30, "zoeiro")
    val fenix = Titulo("fenix", "Fênix", null, "fenix", null, 1, 48, "lendario")
    mostrar("progresso-aneis") {
      Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          MedalhaComProgresso(seq, false, ProgressoTitulo(seq.slug, 0, 25), 110.dp)
          MedalhaComProgresso(seq, false, ProgressoTitulo(seq.slug, 7, 25), 110.dp)
          MedalhaComProgresso(seq, true, ProgressoTitulo(seq.slug, 25, 25), 110.dp)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          MedalhaComProgresso(cem, false, ProgressoTitulo(cem.slug, 63, 100), 110.dp)
          MedalhaComProgresso(cozinha, false, ProgressoTitulo(cozinha.slug, 21, 30), 110.dp)
          MedalhaComProgresso(fenix, false, ProgressoTitulo(fenix.slug, 0, 1), 110.dp)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          MedalhaComProgresso(seq, false, ProgressoTitulo(seq.slug, 7, 25))
          MedalhaComProgresso(cem, false, ProgressoTitulo(cem.slug, 63, 100))
          MedalhaComProgresso(cozinha, false, ProgressoTitulo(cozinha.slug, 21, 30))
          Text("tamanho real")
        }
      }
    }
  }
}
