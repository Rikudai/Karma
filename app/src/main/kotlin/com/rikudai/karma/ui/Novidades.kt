package com.rikudai.karma.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.rikudai.karma.BuildConfig
import com.rikudai.karma.R
import com.rikudai.karma.dados.Atualizacao
import com.rikudai.karma.dominio.Tipo

data class Novidade(@DrawableRes val icone: Int, val cor: Tipo, val titulo: String, val texto: String)

/** Por versionCode. Cada versão nova acrescenta uma entrada, e o painel junta tudo que a pessoa ainda não viu. */
val NOVIDADES: Map<Int, List<Novidade>> = mapOf(
  11 to listOf(
    Novidade(R.drawable.ui_titulo, Tipo.COMPRAS, "Profissional a partir de 550", "Com saldo de 550 ou mais você vira Profissional. Depois de entrar, só cai se o saldo ficar abaixo de 500."),
  ),
  10 to listOf(
    Novidade(R.drawable.ui_resumo, Tipo.FAMILIA, "Tarefa no extrato", "No extrato de karma do Perfil, cada movimento mostra a tarefa que gerou os pontos, com a medalha se ela desbloqueou um título."),
    Novidade(R.drawable.ui_lista, Tipo.COMPRAS, "Arraste entre as abas", "Arraste para o lado para passar de Tarefas para Agenda, Pessoas e Perfil. Tocar na barra de baixo continua valendo."),
  ),
  9 to listOf(
    Novidade(R.drawable.ui_grupo, Tipo.FAMILIA, "Histórico do grupo", "Em Perfil > Dos grupos, as tarefas concluídas e perdidas, com quem ganhou ou perdeu pontos e quanto."),
    Novidade(R.drawable.ui_titulo, Tipo.COMPRAS, "Medalha na tarefa", "A tarefa que desbloqueou um título mostra a medalha ao lado de quem a ganhou."),
  ),
  8 to listOf(
    Novidade(R.drawable.ui_titulo, Tipo.COMPRAS, "Progresso dos títulos", "Cada medalha ganhou um anel em pedaços, um por tarefa ou dia que falta. Ele vai se pintando conforme você avança."),
    Novidade(R.drawable.ui_raio, Tipo.FAMILIA, "Quase lá", "No seu perfil, os três títulos mais perto de sair, com quanto falta para cada um."),
  ),
  7 to listOf(
    Novidade(R.drawable.ui_grupo, Tipo.FAMILIA, "Prejuízo dividido", "Tarefa do grupo perdida ou zerada divide o karma negativo por igual, como os pontos de quem conclui."),
    Novidade(R.drawable.ui_raio, Tipo.COMPRAS, "Valor surpresa", "O Karma calcula sozinho quanto a tarefa vale e conta assim que você cria."),
  ),
  6 to listOf(
    Novidade(R.drawable.ui_editar, Tipo.ORGANIZACAO, "Pontos sorteados", "O Karma lê a tarefa e sorteia quanto ela vale."),
    Novidade(R.drawable.ui_raio, Tipo.COMPRAS, "Multiplicadores e valor oculto", "Às vezes a tarefa nasce valendo x1,5, x2 ou x3, que somam com o Bonus Rush. Às vezes o valor só aparece ao concluir."),
    Novidade(R.drawable.ui_repete, Tipo.ANIMAIS, "Tarefas Bônus", "Depois de 3 semanas, o Karma sugere de manhã o que vocês costumam fazer. Não dão prejuízo. Desligue em Ajustes."),
    Novidade(R.drawable.ui_titulo, Tipo.FAMILIA, "Temporadas", "Placar do mês em cada grupo: coroa para quem mais ganhou, chifres para quem ficou no negativo."),
    Novidade(R.drawable.ui_atualizar, Tipo.LIMPEZA, "Sem IA no aparelho", "A avaliação ficou instantânea, e o Gemma baixado foi apagado para liberar espaço."),
  ),
  5 to listOf(
    Novidade(R.drawable.ui_grupo, Tipo.FAMILIA, "Quem fez?", "Ao concluir, marque uma, várias ou todas as pessoas. Os pontos se dividem entre quem fez."),
    Novidade(R.drawable.ui_raio, Tipo.COMPRAS, "Bonus Rush", "Todo fim de semana, em um horário surpresa, as tarefas valem o dobro por 2 a 12 horas."),
  ),
  4 to listOf(
    Novidade(R.drawable.ui_titulo, Tipo.COMPRAS, "27 títulos novos", "Zoeiros e lendários, cada um com a sua medalha. O seu título aparece ao lado do nome."),
    Novidade(R.drawable.titulo_fundo_poco, Tipo.SAUDE, "Rostos de karma", "Do halo aos chifres: a cara muda com o seu saldo."),
    Novidade(R.drawable.ui_resumo, Tipo.COZINHA, "Resumo do dia", "De manhã e à tardinha, o que ainda está aberto. O horário você escolhe."),
    Novidade(R.drawable.titulo_boletos, Tipo.LIMPEZA, "Notificações do seu jeito", "Mais claras, e você decide quais recebe em Ajustes."),
    Novidade(R.drawable.ui_grupo, Tipo.FAMILIA, "Pontos divididos", "Tarefa sem responsável, ao ser concluída, divide os pontos por igual entre todos do grupo."),
    Novidade(R.drawable.titulo_meio_caminho, Tipo.LAVANDERIA, "Ranking", "Todos os níveis de karma, com a pontuação de cada um, em Perfil > Ajustes."),
    Novidade(R.drawable.ui_editar, Tipo.ANIMAIS, "Nomes editáveis", "Mude o seu nome e o nome dos seus grupos no Perfil."),
    Novidade(R.drawable.ui_atualizar, Tipo.ORGANIZACAO, "Atualização pelo app", "O Karma avisa quando há versão nova e baixa por aqui."),
  ),
)

fun novidadesDesde(vista: Int, atual: Int = BuildConfig.VERSION_CODE, todas: Map<Int, List<Novidade>> = NOVIDADES): List<Novidade> =
  todas.filterKeys { it in (vista + 1)..atual }.toSortedMap(compareByDescending { it }).values.flatten()

/** Aparece uma vez, na primeira abertura depois de atualizar. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PainelDeNovidades(itens: List<Novidade>, fechar: () -> Unit) {
  val k = LocalKarma.current
  ModalBottomSheet(fechar, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
    Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 16.dp)) {
      Text("O que há de novo", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
      Text("Karma ${BuildConfig.VERSION_NAME.substringBefore('-')}", color = MaterialTheme.colorScheme.onSurfaceVariant)
      Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        itens.forEach { n ->
          Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(k.de(n.cor)), contentAlignment = Alignment.Center) {
              Icon(painterResource(n.icone), null, Modifier.size(24.dp), tint = k.sobreTipo)
            }
            Column(Modifier.weight(1f)) {
              Text(n.titulo, style = MaterialTheme.typography.titleMedium)
              Text(n.texto, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
          }
        }
      }
      Button(fechar, Modifier.fillMaxWidth()) { Text("Entendi") }
    }
  }
}

/** Há versão nova no GitHub. Nada é baixado nem instalado sem a pessoa tocar. */
@Composable
fun PainelDeAtualizacao(a: Atualizacao, atualizar: () -> Unit, permitir: () -> Unit, depois: () -> Unit) {
  val mega = (a.versao.tamanho / 1_000_000).coerceAtLeast(1)
  AlertDialog(
    // Um toque fora não interrompe o download.
    onDismissRequest = { if (a !is Atualizacao.Baixando) depois() },
    icon = { Icon(painterResource(R.drawable.ui_atualizar), null, Modifier.size(32.dp), tint = LocalKarma.current.positivo) },
    title = { Text(if (a is Atualizacao.Permitir) "Permita a instalação" else "Karma ${a.versao.numero} disponível") },
    text = {
      Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        when (a) {
          is Atualizacao.Disponivel -> {
            if (a.versao.notas.isNotEmpty()) Text(a.versao.notas)
            Text("Download de $mega MB. Seus dados continuam no lugar.", color = MaterialTheme.colorScheme.onSurfaceVariant)
          }
          is Atualizacao.Baixando -> {
            Text("Baixando: ${a.porcento}%")
            LinearProgressIndicator({ a.porcento / 100f }, Modifier.fillMaxWidth().semantics { contentDescription = "Download da atualização" },
              color = LocalKarma.current.positivo)
          }
          is Atualizacao.Permitir -> Text("O Android precisa da sua autorização para o Karma instalar a própria atualização. " +
            "Ative a opção na tela que vai abrir, volte para cá e toque em Atualizar.")
          is Atualizacao.Instalando -> Text("Pronto para instalar. Confirme na tela do Android.")
          is Atualizacao.Falhou -> Text(a.recado)
        }
      }
    },
    confirmButton = {
      when (a) {
        is Atualizacao.Disponivel -> Button(atualizar) { Text("Atualizar") }
        is Atualizacao.Permitir -> Button(permitir) { Text("Abrir permissão") }
        is Atualizacao.Falhou -> Button(atualizar) { Text("Tentar de novo") }
        is Atualizacao.Instalando -> TextButton(atualizar) { Text("Abrir de novo") }
        is Atualizacao.Baixando -> Unit
      }
    },
    dismissButton = { TextButton(depois) { Text(if (a is Atualizacao.Baixando) "Cancelar" else "Depois") } },
  )
}
