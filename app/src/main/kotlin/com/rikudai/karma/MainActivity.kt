package com.rikudai.karma

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.rikudai.karma.ui.App
import com.rikudai.karma.ui.AppVM
import com.rikudai.karma.ui.TemaKarma

class MainActivity : ComponentActivity() {
  private val vm: AppVM by viewModels()

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    if (savedInstanceState == null) abrirTarefa(intent)
    setContent { TemaKarma { App(vm) } }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    abrirTarefa(intent)
  }

  /** Veio de uma notificação. Só abre os detalhes de uma tarefa que a pessoa já vê: nada é feito sem toque. */
  private fun abrirTarefa(i: Intent?) {
    runCatching { i?.getStringExtra(TAREFA) }.getOrNull()?.let(vm::abrirTarefa)
  }

  companion object { const val TAREFA = "tarefa" }
}
