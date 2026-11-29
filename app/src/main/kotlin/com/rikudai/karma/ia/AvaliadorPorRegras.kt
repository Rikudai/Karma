package com.rikudai.karma.ia

import com.rikudai.karma.dominio.Motor
import com.rikudai.karma.dominio.Tipo
import java.text.Normalizer

/** Último recurso: palavras-chave. Responde sempre, na hora e sem rede. */
object AvaliadorPorRegras : AvaliadorDeTarefa {
  override suspend fun avaliar(titulo: String) = estimar(titulo)

  private class Regra(val tipo: Tipo, val e: Int, val d: Int, val u: Int, vararg val termos: String)

  // A primeira regra que casar vence: do mais específico para o mais geral.
  private val REGRAS = listOf(
    Regra(Tipo.ANIMAIS, 1, 2, 5, "caixa de areia", "coco do", "xixi do"),
    Regra(Tipo.ANIMAIS, 4, 4, 3, "banho no cachorro", "banho na cachorra", "banho no gato", "banho no pet"),
    Regra(Tipo.ANIMAIS, 3, 5, 3, "veterinari"),
    Regra(Tipo.ANIMAIS, 1, 2, 1, "regar", "racao do", "racao da", "racao pro", "agua do cachorro", "agua do gato", "comida para o gato", "comida para os gatos", "comida do cachorro"),
    Regra(Tipo.SAUDE, 1, 1, 1, "tomar remedio", "tomar o remedio", "vitamina"),
    Regra(Tipo.COMPRAS, 3, 5, 3, "compras do mes", "compra do mes"),
    Regra(Tipo.COMPRAS, 2, 4, 2, "comprar presente", "mercado", "supermercado", "feira", "shopping"),
    Regra(Tipo.COMPRAS, 1, 3, 2, "farmacia", "padaria", "comprar", "acougue"),
    Regra(Tipo.LAVANDERIA, 3, 4, 4, "passar roupa", "passar a roupa", "passar as roupas", "passar as camisas", "passar camisa"),
    Regra(Tipo.LAVANDERIA, 3, 3, 3, "lavar tenis", "lavar o tenis", "lavar os tenis", "a mao"),
    Regra(Tipo.LAVANDERIA, 2, 2, 2, "estender", "varal", "roupa de cama", "trocar lencol", "trocar a toalha"),
    Regra(Tipo.LAVANDERIA, 2, 3, 2, "dobrar", "lavar roupa", "lavar a roupa", "lavar as roupas", "roupa suja", "maquina de lavar", "roupa na maquina", "edredom", "cobertor"),
    Regra(Tipo.COZINHA, 3, 4, 4, "limpar a geladeira", "limpar geladeira", "limpar o forno", "limpar forno"),
    Regra(Tipo.COZINHA, 3, 3, 4, "limpar o fogao", "limpar fogao", "airfryer"),
    Regra(Tipo.COZINHA, 3, 5, 2, "marmita", "almoco de domingo", "churrasco", "fazer bolo"),
    Regra(Tipo.COZINHA, 1, 2, 1, "fazer cafe", "fazer o cafe", "descongelar", "guardar a louca", "guardar louca"),
    Regra(Tipo.COZINHA, 2, 3, 3, "louca", "panela", "pia da cozinha"),
    Regra(Tipo.COZINHA, 3, 4, 2, "cozinhar", "almoco", "jantar", "janta", "fazer comida", "fogao", "feijao", "arroz"),
    Regra(Tipo.LIMPEZA, 5, 5, 4, "faxina"),
    Regra(Tipo.LIMPEZA, 3, 3, 5, "vaso sanitario", "privada", "banheiro"),
    Regra(Tipo.LIMPEZA, 1, 1, 3, "lixo", "lixeira", "reciclavel"),
    Regra(Tipo.LIMPEZA, 4, 4, 3, "quintal", "garagem", "calcada", "lavar a area"),
    Regra(Tipo.LIMPEZA, 3, 4, 3, "passar pano", "janela", "vidro", "encerar"),
    Regra(Tipo.LIMPEZA, 2, 2, 2, "varrer", "aspirar", "aspirador", "tirar po", "tirar o po", "espanar"),
    Regra(Tipo.MANUTENCAO, 5, 5, 3, "pintar", "reforma"),
    Regra(Tipo.MANUTENCAO, 4, 5, 3, "montar", "instalar"),
    Regra(Tipo.MANUTENCAO, 3, 3, 5, "desentupir"),
    Regra(Tipo.MANUTENCAO, 4, 4, 2, "lavar o carro", "lavar carro", "lavar a moto"),
    Regra(Tipo.MANUTENCAO, 3, 4, 3, "consertar", "arrumar a torneira", "trocar a resistencia", "oficina", "troca de oleo"),
    Regra(Tipo.MANUTENCAO, 2, 2, 2, "lampada", "pneu", "botijao", "filtro", "abastecer"),
    Regra(Tipo.FINANCAS, 4, 5, 5, "imposto", "declarar", "cartorio"),
    Regra(Tipo.FINANCAS, 3, 5, 4, "renovar", "carteira de motorista", "passaporte", "documento", "detran", "poupatempo"),
    Regra(Tipo.FINANCAS, 3, 4, 3, "planilha", "orcamento"),
    Regra(Tipo.FINANCAS, 1, 1, 2, "pagar", "boleto", "fatura", "pix", "conta de"),
    Regra(Tipo.SAUDE, 1, 2, 2, "marcar consulta", "marcar medico", "marcar dentista", "agendar consulta"),
    Regra(Tipo.SAUDE, 4, 4, 3, "academia", "treino", "treinar", "correr", "corrida", "caminhada", "exercicio"),
    Regra(Tipo.SAUDE, 2, 4, 4, "exame", "vacina", "dentista", "medico", "consulta"),
    Regra(Tipo.FAMILIA, 3, 4, 2, "licao", "dever de casa", "banho nas criancas", "banho no bebe"),
    Regra(Tipo.FAMILIA, 2, 3, 1, "crianca", "escola", "filho", "filha", "bebe", "vovo", "avo", "mae", "pai", "aniversario", "namoro"),
    Regra(Tipo.ANIMAIS, 2, 3, 1, "passear com", "cachorr", "gato", "gata", "pet", "planta", "jardim", "grama", "vaso de"),
    Regra(Tipo.ESTUDO, 4, 5, 3, "relatorio", "apresentacao", "trabalho", "projeto", "tcc"),
    Regra(Tipo.ESTUDO, 3, 4, 2, "estudar", "estudo", "curso", "aula", "prova", "ingles"),
    Regra(Tipo.ESTUDO, 2, 3, 1, "ler", "livro", "leitura"),
    Regra(Tipo.ORGANIZACAO, 3, 5, 3, "guarda-roupa", "guarda roupa", "mudanca"),
    Regra(Tipo.ORGANIZACAO, 1, 1, 1, "arrumar a cama", "arrumar cama"),
    Regra(Tipo.ORGANIZACAO, 3, 4, 2, "despensa", "armario", "organizar", "doacao"),
    Regra(Tipo.ORGANIZACAO, 2, 3, 2, "arrumar", "guardar", "separar", "gaveta"),
    Regra(Tipo.LIMPEZA, 3, 3, 3, "limpar", "lavar", "limpeza"),
  )

  fun estimar(titulo: String): Avaliacao {
    val texto = " " + normalizar(titulo) + " "
    val r = REGRAS.firstOrNull { regra -> regra.termos.any { casa(texto, it) } }
    val base = r?.let { Avaliacao(it.tipo, it.e, it.d, it.u, Motor.REGRAS) } ?: Avaliacao(Tipo.OUTROS, 2, 3, 2, Motor.REGRAS)
    return duracaoDita(texto)?.let { base.copy(duracao = it) } ?: base
  }

  // Termos curtos precisam ser a palavra inteira ("ler" não casa com "atender").
  private fun casa(texto: String, termo: String) =
    if (termo.length <= 4) texto.contains(" $termo ") else texto.contains(" $termo")

  /** "por 1 hora", "40 min": o tempo escrito vale mais que a estimativa. */
  private fun duracaoDita(texto: String): Int? {
    val m = Regex(" (\\d{1,3}) ?(h|hora|horas|min|minuto|minutos) ").find(texto) ?: return null
    val min = m.groupValues[1].toInt() * if (m.groupValues[2].startsWith("h")) 60 else 1
    return when {
      min <= 5 -> 1
      min <= 15 -> 2
      min <= 30 -> 3
      min <= 60 -> 4
      else -> 5
    }
  }

  private fun normalizar(s: String) = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD)
    .replace(Regex("\\p{M}+"), "").replace(Regex("[^a-z0-9-]+"), " ").trim()
}
