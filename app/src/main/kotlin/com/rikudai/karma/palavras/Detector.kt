package com.rikudai.karma.palavras

import com.rikudai.karma.dominio.Tipo
import java.text.Normalizer
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Um modificador ligado na receita, com o grau (1 = normal, 1,5 = "muito", 0,5 = "meio"). */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class ModAplicado(val id: String, @EncodeDefault val grau: Double = 1.0)

/** O que o app manda ao servidor: objetos (o primeiro é o núcleo), verbo e modificadores. */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class Receita(
  @EncodeDefault val objetos: List<String> = emptyList(),
  @EncodeDefault val verbo: String? = null,
  @EncodeDefault val mods: List<ModAplicado> = emptyList(),
)

data class Modificador(val id: String, val rotulo: String, val soma: Double, val fator: Double, val tipos: List<String>) {
  fun valePara(t: Tipo) = "*" in tipos || t.slug in tipos
}

/** [motor] é "palavras" ou "sorte" (nada reconhecido: o servidor sorteia de 1 a 100). */
data class Faixa(val minimo: Int, val maximo: Int, val motor: String)

data class Deteccao(
  val tipo: Tipo,
  val receita: Receita,
  val faixa: Faixa,
  val correcoes: List<String>,
  val ignorados: List<String>,
  val chips: List<Modificador>,
)

/**
 * Porte de `docs/catalogo/lexico.py` (detectar, faixa, corrigir). O comportamento é o do Python: a referência
 * são os vetores de `docs/catalogo/vetores.json`. Cada palavra tem valor próprio e a frase soma ou multiplica.
 */
class Detector(json: String) {
  private class Objeto(val tipo: String, val min: Double, val max: Double)
  private class Verbo(val tipo: String, val min: Double, val max: Double, val neutro: Boolean, val tipos: List<String>)
  private class Achado(val pos: Int, val n: Int, val trecho: String, val entradas: List<Pair<String, String>>)
  private class ModAchado(val pos: Int, val n: Int, val trecho: String, val id: String)

  private val formas: Map<String, List<Pair<String, String>>>
  private val graus: Map<String, Double>
  private val negacao: Set<String>
  private val vazias: Set<String>
  private val objetos: Map<String, Objeto>
  private val verbos: Map<String, Verbo>
  private val mods: Map<String, Modificador>

  val modificadores: List<Modificador>

  /** Todas as palavras das formas, e as mesmas por inicial (ordenadas), para a correção não varrer tudo. */
  private val vocab: Set<String>
  private val porInicial: Map<Char, List<String>>

  init {
    val raiz = Json.parseToJsonElement(json).jsonObject
    formas = raiz.getValue("formas").jsonObject.mapValuesTo(LinkedHashMap<String, List<Pair<String, String>>>()) { (_, v) ->
      v.jsonArray.map { e -> e.jsonArray.let { it[0].jsonPrimitive.content to it[1].jsonPrimitive.content } }
    }
    graus = raiz.getValue("graus").jsonObject.mapValues { it.value.jsonPrimitive.double }
    negacao = raiz.getValue("negacao").jsonArray.map { it.jsonPrimitive.content }.toSet()
    vazias = raiz.getValue("vazias").jsonArray.map { it.jsonPrimitive.content }.toSet()
    objetos = raiz.getValue("objetos").jsonObject.mapValues { (_, v) ->
      v.jsonArray.let { Objeto(it[0].jsonPrimitive.content, it[1].jsonPrimitive.double, it[2].jsonPrimitive.double) }
    }
    verbos = raiz.getValue("verbos").jsonObject.mapValues { (_, v) ->
      v.jsonArray.let {
        Verbo(
          it[0].jsonPrimitive.content, it[1].jsonPrimitive.double, it[2].jsonPrimitive.double,
          it[3].jsonPrimitive.boolean, it[4].jsonArray.map { t -> t.jsonPrimitive.content },
        )
      }
    }
    modificadores = raiz.getValue("mods").jsonArray.map { e ->
      val o: JsonObject = e.jsonObject
      Modificador(
        o.getValue("id").jsonPrimitive.content, o.getValue("rotulo").jsonPrimitive.content,
        o["soma"]?.jsonPrimitive?.double ?: 0.0, o["fator"]?.jsonPrimitive?.double ?: 1.0,
        o.getValue("tipos").jsonArray.map { it.jsonPrimitive.content },
      )
    }
    mods = modificadores.associateBy { it.id }
    vocab = formas.keys.flatMap { it.split(' ') }.filter { it.isNotEmpty() }.toSet()
    porInicial = vocab.groupBy { it[0] }.mapValues { it.value.sorted() }
  }

  // ---------- Correção de digitação ----------

  private fun tiposDe(forma: String): Set<String> {
    val r = HashSet<String>()
    for ((papel, lema) in formas[forma].orEmpty()) {
      if (papel == "o") objetos[lema]?.let { r.add(it.tipo) }
      else if (papel == "v") verbos[lema]?.let { r.addAll(it.tipos) }
    }
    return r
  }

  /** Troca palavras fora do vocabulário pela mais próxima; muda [toks] no lugar e devolve as correções. */
  private fun corrigir(toks: MutableList<String>): List<String> {
    val correcoes = ArrayList<String>()
    for (k in toks.indices) {
      val tk = toks[k]
      if (tk.length < 4 || tk in vocab || tk in vazias || tk in graus || tk in negacao) continue
      val lim = if (tk.length < 8) 1 else 2
      var cands = porInicial[tk[0]].orEmpty().filter { damerau(tk, it, lim) <= lim }
      val antes = if (k > 0) toks[k - 1] else ""
      val depois = if (k + 1 < toks.size) toks[k + 1] else ""
      val vizinhas = cands.filter { "$antes $it" in formas || "$it $depois" in formas }
      val objs = cands.filter { c -> formas[c].orEmpty().any { it.first == "o" } }
      for (filtro in listOf(vizinhas, objs)) {
        if (cands.size > 1 && filtro.size == 1) cands = filtro
      }
      if (cands.size > 1 && cands.any { it in formas }) { // palavra solta vence pedaço de expressão
        cands = cands.filter { it in formas }
      }
      if (cands.size > 1) { // "lavr a louca": lavar (cozinha e limpeza), não lavrar (finanças)
        val contexto = HashSet<String>()
        for ((j, w) in toks.withIndex()) if (j != k) contexto.addAll(tiposDe(w))
        val noContexto = cands.filter { c -> tiposDe(c).any { it in contexto } }
        if (noContexto.isNotEmpty() && noContexto.map { formas[it].orEmpty() }.toSet().size == 1) {
          cands = noContexto
        }
      }
      if (cands.size > 1) {
        val comuns = cands.map { formas[it].orEmpty().toSet() }.reduce { x, y -> x.intersect(y) }
        if (comuns.isNotEmpty()) { // "lavr": lava, lavar, lave e lavo são todos o verbo lavar
          cands = listOf(cands.firstOrNull { c -> comuns.any { c == it.second } } ?: cands[0])
        }
      }
      if (cands.size == 1) {
        toks[k] = cands[0]
        correcoes.add("$tk -> ${cands[0]}")
      } else if (cands.isNotEmpty()) {
        correcoes.add("$tk: ${cands.take(4).joinToString(", ")}?")
      }
    }
    return correcoes
  }

  // ---------- Detecção ----------

  /** Lê a frase e devolve a receita (o que o app manda ao servidor) e a faixa de pontos. */
  fun detectar(frase: String, tipoEscolhido: Tipo = Tipo.OUTROS): Deteccao {
    val toks = normalizar(frase).split(' ').filter { it.isNotEmpty() }.toMutableList()
    val correcoes = corrigir(toks)

    // Maior trecho primeiro, em duas camadas independentes: tarefa (verbos e objetos) e modificadores.
    val achados = ArrayList<Achado>()
    for (camada in listOf(setOf("v", "o"), setOf("m"))) {
      var i = 0
      while (i < toks.size) {
        var achou = false
        for (n in min(5, toks.size - i) downTo 1) {
          val trecho = toks.subList(i, i + n).joinToString(" ")
          val entradas = formas[trecho].orEmpty().filter { it.first in camada }
          if (entradas.isNotEmpty()) {
            achados.add(Achado(i, n, trecho, entradas))
            i += n
            achou = true
            break
          }
        }
        if (!achou) i++
      }
    }
    val ordenados = achados.sortedBy { it.pos } // estável: tarefa antes de modificador na mesma posição

    // Palavra que é verbo e objeto ("compra", "lixo" de lixar): no começo e seguida de artigo é verbo; depois de
    // artigo, preposição ou de outro verbo, é objeto. Cada palavra conta uma vez, mesmo repetida.
    val objs = ArrayList<Pair<Int, String>>() // posição, lema
    val vbs = ArrayList<String>()
    val achadosMods = ArrayList<ModAchado>()
    var viuVerbo = false
    for (a in ordenados) {
      var papeis = a.entradas.map { it.first }.toSet()
      if ("v" in papeis && "o" in papeis) {
        val seguinte = if (a.pos + a.n < toks.size) toks[a.pos + a.n] else ""
        papeis = if (a.entradas.any { it.first == "o" && objs.any { o -> o.second == it.second } }) {
          setOf("o") // repetida: já foi lida como objeto
        } else if (a.pos == 0) {
          if (seguinte in ARTIGOS) setOf("v") else setOf("o")
        } else {
          if (viuVerbo || toks[a.pos - 1] in vazias) setOf("o") else setOf("v", "o")
        }
      }
      for ((papel, lema) in a.entradas) {
        if (papel !in papeis) continue
        if (papel == "o" && objs.none { it.second == lema }) objs.add(a.pos to lema)
        else if (papel == "v" && lema !in vbs) vbs.add(lema)
        else if (papel == "m") achadosMods.add(ModAchado(a.pos, a.n, a.trecho, lema))
      }
      viuVerbo = viuVerbo || "v" in papeis
    }

    // Núcleo: o objeto de expressão mais longa; empate fica com o primeiro da frase.
    var nucleoObj: Pair<Int, String>? = null
    for (o in objs) {
      val n = nucleoObj
      if (n == null || o.second.split(' ').size > n.second.split(' ').size) nucleoObj = o
    }
    val nucleo = nucleoObj?.second
    var tipo = when {
      nucleo != null -> objetos.getValue(nucleo).tipo
      vbs.isNotEmpty() -> verbos.getValue(vbs[0]).tipo
      else -> tipoEscolhido.slug
    }
    // Verbo: o que tem valor próprio e combina com a categoria; senão o primeiro com valor; senão um genérico.
    val fortes = vbs.filter { !verbos.getValue(it).neutro }
    val verbo = fortes.firstOrNull { tipo in verbos.getValue(it).tipos } ?: fortes.firstOrNull() ?: vbs.firstOrNull()
    if (nucleo != null && verbo != null && verbo in fortes && tipo !in verbos.getValue(verbo).tipos) {
      tipo = verbos.getValue(verbo).tipo // "comprar pão" é compras, mesmo que pão seja da cozinha
    }
    val extras = objs.map { it.second }.filter { it != nucleo }.take(MAX_EXTRAS)

    val aplicados = ArrayList<ModAplicado>()
    val ignorados = ArrayList<String>()
    for (m in achadosMods) {
      val mod = mods.getValue(m.id)
      val antes = toks.subList(max(0, m.pos - 3), m.pos)
      if (antes.any { it in negacao }) {
        ignorados.add("${m.trecho} (negado)")
        continue
      }
      if ("*" !in mod.tipos && tipo !in mod.tipos) {
        ignorados.add("${m.trecho} (não vale para $tipo)")
        continue
      }
      var grau = antes.takeLast(2).asReversed().firstNotNullOfOrNull { graus[it] } ?: 1.0
      val seguinte = toks.getOrNull(m.pos + m.n)
      if (seguinte != null) {
        val g = graus[seguinte]
        if (g != null && g > 1) grau = max(grau, g) // "sujo demais"
      }
      val idx = aplicados.indexOfFirst { it.id == m.id }
      if (idx >= 0) { // repetido não soma de novo; fica o grau mais forte
        aplicados[idx] = aplicados[idx].copy(grau = max(aplicados[idx].grau, grau))
      } else {
        aplicados.add(ModAplicado(m.id, grau))
      }
    }

    val receita = Receita(listOfNotNull(nucleo) + extras, verbo, aplicados)
    return Deteccao(
      tipo = Tipo.de(tipo),
      receita = receita,
      faixa = faixa(receita),
      correcoes = correcoes,
      ignorados = ignorados,
      chips = modificadores.filter { "*" in it.tipos || tipo in it.tipos },
    )
  }

  /** A mesma conta do servidor (`private.word_range`). */
  fun faixa(receita: Receita): Faixa {
    val objs = receita.objetos.filter { it in objetos }
    val verbo = receita.verbo?.let { verbos[it] }
    var lo: Double
    var hi: Double
    if (objs.isNotEmpty()) {
      val o = objetos.getValue(objs[0])
      lo = o.min
      hi = o.max
      if (verbo != null && !verbo.neutro) { // verbo e objeto: a média das duas faixas
        lo = (lo + verbo.min) / 2
        hi = (hi + verbo.max) / 2
      }
    } else if (verbo != null) {
      lo = verbo.min
      hi = verbo.max
    } else if (receita.mods.isNotEmpty()) {
      lo = SO_MODS.first.toDouble()
      hi = SO_MODS.second.toDouble()
    } else {
      return Faixa(SORTE.first, SORTE.second, "sorte")
    }
    for (e in objs.drop(1).take(MAX_EXTRAS)) {
      lo += EXTRA * objetos.getValue(e).min
      hi += EXTRA * objetos.getValue(e).max
    }
    var soma = 0.0
    var fator = 1.0
    for (a in receita.mods) {
      val m = mods[a.id] ?: continue
      soma += m.soma * a.grau
      fator *= 1 + (m.fator - 1) * a.grau
    }
    fator = min(max(fator, FATOR.first), FATOR.second)
    fun ajustar(v: Double) = max(5, min(100, arredondar((v + soma) * fator)))
    return Faixa(ajustar(lo), ajustar(hi), "palavras")
  }

  /** A mesma receita com o modificador ligado (grau 1) ou desligado. */
  fun alternar(receita: Receita, mod: String): Receita =
    if (receita.mods.any { it.id == mod }) receita.copy(mods = receita.mods.filter { it.id != mod })
    else receita.copy(mods = receita.mods + ModAplicado(mod, 1.0))

  companion object {
    const val EXTRA = 0.3 // cada objeto além do núcleo soma 30% da faixa dele
    const val MAX_EXTRAS = 2
    val SO_MODS = 5 to 40 // frase só com modificadores
    val SORTE = 1 to 100 // frase sem nenhuma palavra conhecida
    val FATOR = 0.25 to 3.0 // limites do produto dos fatores
    val ARTIGOS = setOf("o", "a", "os", "as", "um", "uma", "uns", "umas")

    @Volatile private var instancia: Detector? = null

    /** Lê `assets/palavras.json` uma vez só. */
    fun doAsset(context: android.content.Context): Detector = instancia ?: synchronized(this) {
      instancia ?: Detector(
        context.applicationContext.assets.open("palavras.json").bufferedReader(Charsets.UTF_8).use { it.readText() },
      ).also { instancia = it }
    }

    private val MARCAS = Regex("[\\u0300-\\u036f]+")
    private val FORA = Regex("[^a-z0-9-]+")

    fun normalizar(s: String): String {
      val d = Normalizer.normalize(s.lowercase(java.util.Locale.ROOT), Normalizer.Form.NFD)
      return FORA.replace(MARCAS.replace(d, ""), " ").trim()
    }

    /** Meio para cima, igual em Python, Kotlin e SQL: floor(x + 0,5). */
    fun arredondar(x: Double): Int = floor(x + 0.5 + 1e-9).toInt()

    /** Distância de Damerau (transposição de vizinhas); acima do [limite] devolve limite + 1. */
    fun damerau(a: String, b: String, limite: Int): Int {
      if (kotlin.math.abs(a.length - b.length) > limite) return limite + 1
      val d = Array(a.length + 1) { IntArray(b.length + 1) }
      for (i in 0..a.length) d[i][0] = i
      for (j in 0..b.length) d[0][j] = j
      for (i in 1..a.length) {
        for (j in 1..b.length) {
          val c = if (a[i - 1] == b[j - 1]) 0 else 1
          d[i][j] = min(min(d[i - 1][j] + 1, d[i][j - 1] + 1), d[i - 1][j - 1] + c)
          if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) {
            d[i][j] = min(d[i][j], d[i - 2][j - 2] + 1)
          }
        }
      }
      return d[a.length][b.length]
    }
  }
}
