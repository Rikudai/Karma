package com.rikudai.karma.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp

/** Só na versão de teste. */
@Composable
fun Entrar(ocupado: Boolean, entrar: (String, String) -> Unit) {
  var email by rememberSaveable { mutableStateOf("") }
  var senha by remember { mutableStateOf("") }
  var ver by remember { mutableStateOf(false) }
  val pode = !ocupado && email.contains('@') && senha.isNotEmpty()
  Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp, androidx.compose.ui.Alignment.CenterVertically)) {
    Text("Karma", style = MaterialTheme.typography.displaySmall)
    Text("Versão de teste. Entre com uma das contas criadas para você. O login com Google vem depois.",
      color = MaterialTheme.colorScheme.onSurfaceVariant)
    OutlinedTextField(email, { email = it.trim() }, Modifier.fillMaxWidth(), label = { Text("E-mail") }, singleLine = true,
      keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next))
    OutlinedTextField(senha, { senha = it }, Modifier.fillMaxWidth(), label = { Text("Senha") }, singleLine = true,
      visualTransformation = if (ver) VisualTransformation.None else PasswordVisualTransformation(),
      trailingIcon = { TextButton({ ver = !ver }) { Text(if (ver) "Ocultar" else "Mostrar") } },
      keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
      keyboardActions = KeyboardActions(onDone = { if (pode) entrar(email, senha) }))
    Button({ entrar(email, senha) }, Modifier.fillMaxWidth(), enabled = pode) { Text(if (ocupado) "Entrando…" else "Entrar") }
  }
}
