package com.rikudai.karma.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedButton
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

/** Só nas versões de teste: entra com uma das contas criadas para testar, sem Google. */
@Composable
fun EntrarDeTeste(ocupado: Boolean, entrar: (String, String) -> Unit) {
  var aberto by rememberSaveable { mutableStateOf(false) }
  var email by rememberSaveable { mutableStateOf("") }
  var senha by remember { mutableStateOf("") }
  var ver by remember { mutableStateOf(false) }
  val pode = !ocupado && email.contains('@') && senha.isNotEmpty()
  Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
    if (!aberto) TextButton({ aberto = true }, Modifier.fillMaxWidth()) { Text("Usar conta de teste") }
    else {
      OutlinedTextField(email, { email = it.trim() }, Modifier.fillMaxWidth(), label = { Text("E-mail") }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next))
      OutlinedTextField(senha, { senha = it }, Modifier.fillMaxWidth(), label = { Text("Senha") }, singleLine = true,
        visualTransformation = if (ver) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = { TextButton({ ver = !ver }) { Text(if (ver) "Ocultar" else "Mostrar") } },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { if (pode) entrar(email, senha) }))
      OutlinedButton({ entrar(email, senha) }, Modifier.fillMaxWidth(), enabled = pode) { Text("Entrar com a conta de teste") }
    }
  }
}
