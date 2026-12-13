package com.rikudai.karma.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.rikudai.karma.dados.Painel
import com.rikudai.karma.dominio.Categoria
import com.rikudai.karma.dominio.Regras
import com.rikudai.karma.dominio.comSinal

/** Faixa de saldo de cada nível, como em Regras.categoria. */
val Categoria.faixa: String get() = when (this) {
  Categoria.PROFISSIONAL -> "Entra com 550 ou mais e só cai abaixo de 500"
  Categoria.GENTE_BOA -> "Mais de 300, abaixo de 550"
  Categoria.INDIFERENTE -> "De −100 a 300"
  Categoria.AMADOR -> "De −300 até menos de −100"
  Categoria.PREGUICOSO -> "De −600 até menos de −300"
  Categoria.DESLEIXADO -> "Menos de −600"
}

val Categoria.descricao: String get() = when (this) {
  Categoria.PROFISSIONAL -> "O topo. Faz a sua parte, cobre a dos outros e quase não deixa prazo vencer. Manter exige constância: cada dia sem tarefa tira 10 pontos."
  Categoria.GENTE_BOA -> "Dá para contar com essa pessoa. Faz bem mais do que perde, e uma semana ruim não derruba."
  Categoria.INDIFERENTE -> "É onde todo mundo começa. O que faz e o que perde se equilibram, e poucas tarefas bastam para mudar de lado."
  Categoria.AMADOR -> "Os chifres apareceram. Algumas tarefas zeraram ou ficaram pelo caminho, mas um bom fim de semana resolve."
  Categoria.PREGUICOSO -> "O prejuízo virou hábito. Cada tarefa concluída ainda apaga 5% do karma negativo: comece pelas curtas."
  Categoria.DESLEIXADO -> "O fundo do poço. Dá para sair, e quem volta daqui até Gente Boa ganha o título Volta por cima."
}

/** Quanto falta, a partir do nível [atual], para o nível de cima. Nulo no topo. */
fun faltaParaSubir(saldo: Double, atual: Categoria = Regras.categoria(saldo)): Pair<Categoria, Int>? {
  val acima = Categoria.entries.getOrNull(atual.ordinal - 1) ?: return null
  val piso = when (acima) {
    Categoria.PROFISSIONAL -> Regras.ENTRA_PROFISSIONAL
    Categoria.GENTE_BOA -> 300.0
    Categoria.INDIFERENTE -> -100.0
    Categoria.AMADOR -> -300.0
    else -> -600.0
  }
  // Para Gente Boa é preciso passar do piso; nos outros basta alcançá-lo.
  val falta = piso - saldo
  return acima to (if (acima == Categoria.GENTE_BOA) kotlin.math.floor(falta).toInt() + 1 else kotlin.math.ceil(falta).toInt()).coerceAtLeast(1)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Ranking(p: Painel, voltar: () -> Unit) {
  val saldo = p.saldo(p.eu)
  val minha = saldo.categoria
  Scaffold(topBar = {
    TopAppBar({ Text("Ranking") }, navigationIcon = { IconButton(voltar) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar") } })
  }) { borda ->
    Column(Modifier.padding(borda).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
      Text("O nível vem do saldo: karma positivo menos karma negativo.", color = MaterialTheme.colorScheme.onSurfaceVariant)
      Text("Seu saldo: ${comSinal(saldo.total)}" + (faltaParaSubir(saldo.total, minha)?.let { (c, n) -> ". Faltam ${pontos(n)} para ${c.nome}." } ?: ". Você está no topo."),
        style = MaterialTheme.typography.titleMedium)
      Card(Modifier.fillMaxWidth()) {
        Categoria.entries.forEachIndexed { i, c ->
          if (i > 0) HorizontalDivider()
          val cor = LocalKarma.current.de(c)
          Row((if (c == minha) Modifier.border(2.dp, cor, RoundedCornerShape(14.dp)) else Modifier).fillMaxWidth().padding(14.dp)
            .semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            IconeCategoria(c, 44.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
              Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(c.nome, style = MaterialTheme.typography.titleMedium, color = cor)
                if (c == minha) Text("você está aqui", style = MaterialTheme.typography.labelLarge)
              }
              Text(c.faixa, style = MaterialTheme.typography.labelLarge)
              Text(c.descricao, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
          }
        }
      }
      Secao("Como o saldo muda")
      listOf(
        "Concluir uma tarefa" to "Ao concluir, o app pergunta quem fez. Quem fez ganha o valor do momento e apaga 5% do próprio karma negativo.",
        "Fazer em mais gente" to "O valor é dividido por igual entre quem fez. Cada pessoa conta a tarefa como sua.",
        "Bonus Rush" to "Em todo fim de semana, por 2 a 12 horas sorteadas, concluir vale o dobro. O horário é surpresa.",
        "Perder ou deixar zerar" to "Custa o valor cheio em karma negativo para quem ficou com a tarefa. Sem ninguém, o grupo divide o valor por igual.",
        "Dia sem concluir nada" to "Tira 10 pontos do karma positivo.",
        "Limite" to "Cada lado vai de 0 a 1500.",
      ).forEach { (t, d) ->
        Column {
          Text(t, style = MaterialTheme.typography.bodyLarge)
          Text(d, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
      }
    }
  }
}
