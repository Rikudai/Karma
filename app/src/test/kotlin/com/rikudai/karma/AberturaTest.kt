package com.rikudai.karma

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Abre o app com a Application real: pega erro de inicialização que o compilador não vê. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w390dp-h844dp-xhdpi")
class AberturaTest {
  @get:Rule val tela = createAndroidComposeRule<MainActivity>()

  @Test fun abreNoLogin() {
    tela.waitUntilAtLeastOneExists(hasText("Entrar com Google"), 10_000)
    tela.onNodeWithText("Usar conta de teste").assertExists()
    val app = tela.activity.application as KarmaApp
    assertTrue(app.grafo.repo.eu == null)
    // O dicionário carrega do asset do APK e reconhece a tarefa do exemplo.
    assertTrue(app.grafo.detector.detectar("retirar o lixo").faixa.let { it.minimo == 5 && it.maximo == 60 })
  }
}
