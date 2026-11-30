package com.rikudai.karma.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.rikudai.karma.BuildConfig
import com.rikudai.karma.R
import com.rikudai.karma.avisos.EscolhasAviso
import com.rikudai.karma.avisos.Periodo
import com.rikudai.karma.avisos.TipoAviso
import com.rikudai.karma.dados.Painel
import com.rikudai.karma.ia.EstadoModelo
import com.rikudai.karma.ia.EstadoNano
import java.time.LocalTime
import java.time.ZoneId

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Ajustes(e: Estado, p: Painel, vm: Acoes, voltar: () -> Unit, abrirRanking: () -> Unit = {}) {
  LaunchedEffect(Unit) { vm.acompanharModelo() }
  Scaffold(topBar = {
    TopAppBar({ Text("Ajustes") }, navigationIcon = { IconButton(voltar) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar") } })
  }) { borda ->
    Column(Modifier.padding(borda).fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp)) {
      PerfilAjustes(p, e.ocupado) { nome, tz, de, ate -> vm.salvarPerfil(nome, tz, de, ate) }
      CartaoIa(e.modelo, e.nano, { vm.baixarModelo(it) }, { vm.apagarModelo() }, { vm.baixarNano() })
      Card(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = abrirRanking)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          Icon(painterResource(R.drawable.ui_titulo), null)
          Column(Modifier.weight(1f)) {
            Text("Ranking", style = MaterialTheme.typography.titleMedium)
            Text("Todos os níveis de karma e quantos pontos cada um pede.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
          }
          Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
        }
      }
      EscolhaDeAvisos(e.avisos, vm::definirAviso, vm::definirHora)
      Text("Com o app aberto, os avisos chegam em até 20 segundos. Com ele fechado, nesta versão de teste, em até 15 minutos ou mais, " +
        "conforme a economia de bateria do aparelho.", color = MaterialTheme.colorScheme.onSurfaceVariant)
      if (BuildConfig.ATUALIZA) OutlinedButton({ vm.procurarAtualizacao() }) { Text("Procurar atualização") }
      TextButton({ vm.sair() }, enabled = !e.ocupado) { Text("Sair da conta") }
      Text("Karma ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
  }
}

/** Cada pessoa decide o que chega. Vale para este aparelho. */
@Composable
fun EscolhaDeAvisos(e: EscolhasAviso, mudar: (TipoAviso, Boolean) -> Unit, mudarHora: (Periodo, LocalTime) -> Unit) {
  Card(Modifier.fillMaxWidth()) {
    Column(Modifier.padding(16.dp)) {
      Text("Notificações", style = MaterialTheme.typography.titleMedium)
      Text("O que aparece para você, neste celular. Tarefas que você cria nunca avisam você.",
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
      TipoAviso.entries.groupBy { it.secao }.forEach { (secao, tipos) ->
        Secao(secao)
        tipos.forEach { t ->
          val ligado = e.quer(t)
          Row(Modifier.fillMaxWidth().toggleable(ligado, role = Role.Switch) { mudar(t, it) }.padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
              Text(t.nome, style = MaterialTheme.typography.bodyLarge)
              Text(t.explica, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(ligado, null)
          }
          Periodo.entries.firstOrNull { it.tipo == t && ligado }?.let { q ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Text("Perto das", color = MaterialTheme.colorScheme.onSurfaceVariant)
              BotaoHora(e.hora(q).toString()) { h -> runCatching { LocalTime.parse(h) }.getOrNull()?.let { mudarHora(q, it) } }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun PerfilAjustes(p: Painel, ocupado: Boolean, salvar: (String, String, String, String) -> Unit) {
  val eu = p.perfil(p.eu) ?: return
  var nome by rememberSaveable { mutableStateOf(eu.name) }
  var de by rememberSaveable { mutableStateOf(eu.silencioDe.take(5)) }
  var ate by rememberSaveable { mutableStateOf(eu.silencioAte.take(5)) }
  OutlinedTextField(nome, { nome = it.take(60) }, Modifier.fillMaxWidth(), label = { Text("Seu nome") }, singleLine = true)
  Text("Avisos sem som, de e até")
  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    BotaoHora(de) { de = it }
    BotaoHora(ate) { ate = it }
  }
  Button({ salvar(nome.trim(), ZoneId.systemDefault().id, de, ate) }, enabled = !ocupado && nome.isNotBlank()) { Text("Salvar perfil") }
}

@Composable
fun CartaoIa(m: EstadoModelo, n: EstadoNano, baixar: (Boolean) -> Unit, apagar: () -> Unit, baixarNano: () -> Unit) {
  var soWifi by rememberSaveable { mutableStateOf(true) }
  var confirmar by rememberSaveable { mutableStateOf(false) }
  Card(Modifier.fillMaxWidth()) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Text("Inteligência no aparelho", style = MaterialTheme.typography.titleMedium)
      Text("Avalia a dificuldade das tarefas sem enviar o texto para fora. Sem ela, o Karma estima por palavras-chave.",
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
      when (n) {
        EstadoNano.PRONTO -> Text("Gemini Nano: pronto e em uso.")
        EstadoNano.BAIXANDO -> Text("Gemini Nano: o Android está baixando.")
        EstadoNano.BAIXAVEL -> {
          Text("Gemini Nano: disponível neste aparelho.")
          Button(baixarNano) { Text("Ativar Gemini Nano") }
        }
        EstadoNano.INCOMPATIVEL -> Text("Gemini Nano: este aparelho não oferece.")
      }
      when (m) {
        EstadoModelo.Pronto -> {
          Text("Gemma 4: pronto" + if (n == EstadoNano.PRONTO) ", como reserva." else " e em uso.")
          TextButton({ confirmar = true }) { Text("Apagar e liberar 2,6 GB") }
        }
        is EstadoModelo.Baixando -> {
          Text(if (m.esperandoRede) "Gemma 4: esperando a rede (${m.porcento}%)" else "Gemma 4: baixando, ${m.porcento}%")
          LinearProgressIndicator({ m.porcento / 100f }, Modifier.fillMaxWidth().semantics { contentDescription = "Download do Gemma 4" })
          OutlinedButton(apagar) { Text("Cancelar download") }
        }
        EstadoModelo.Conferindo -> Text("Gemma 4: conferindo o arquivo…")
        EstadoModelo.Incompativel -> Text("Gemma 4: precisa de pelo menos 6 GB de memória.")
        EstadoModelo.SemEspaco -> Text("Gemma 4: libere 4 GB de espaço para baixar.")
        EstadoModelo.Ausente, EstadoModelo.Falhou -> {
          Text(if (m == EstadoModelo.Falhou) "Gemma 4: o download falhou. Tente de novo." else "Gemma 4: download único de 2,6 GB.")
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Só no Wi-Fi", Modifier.weight(1f))
            Switch(soWifi, { soWifi = it }, Modifier.semantics { contentDescription = "Baixar só no Wi-Fi" })
          }
          Button({ baixar(soWifi) }) { Text("Baixar Gemma 4") }
        }
      }
    }
  }
  if (confirmar) Confirmar("Apagar o Gemma 4?", "Para usar de novo será preciso baixar 2,6 GB.", "Apagar", { confirmar = false }, apagar)
}
