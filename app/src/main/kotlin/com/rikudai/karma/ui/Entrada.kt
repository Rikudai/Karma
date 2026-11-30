package com.rikudai.karma.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.rikudai.karma.R
import com.rikudai.karma.dominio.Tipo

/** Primeira tela. [deTeste] só desenha algo nas versões de teste. */
@Composable
fun Entrada(ocupado: Boolean, entrarComGoogle: () -> Unit, deTeste: @Composable () -> Unit) {
  Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      listOf(Tipo.LIMPEZA, Tipo.COZINHA, Tipo.COMPRAS, Tipo.ANIMAIS, Tipo.SAUDE).forEach { Selo(it, 40.dp) }
    }
    Text("Karma", style = MaterialTheme.typography.displaySmall)
    Text("As tarefas da casa, divididas e contando pontos.", style = MaterialTheme.typography.titleMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.size(4.dp))
    Button(entrarComGoogle, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = !ocupado) {
      Image(painterResource(R.drawable.google_g), null, Modifier.size(20.dp))
      Espaco(12.dp)
      Text(if (ocupado) "Entrando…" else "Entrar com Google")
    }
    Text("O Karma recebe só o seu nome, e-mail e foto.", style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant)
    deTeste()
  }
}
