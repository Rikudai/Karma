package com.rikudai.karma.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

/** A versão final entra com Google (plano 6). O login de teste não existe aqui. */
@Suppress("UNUSED_PARAMETER")
@Composable
fun Entrar(ocupado: Boolean, entrar: (String, String) -> Unit) {
  Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Entrar com Google: em breve.") }
}
