package com.rikudai.karma

import com.rikudai.karma.palavras.Detector
import com.rikudai.karma.palavras.ModAplicado
import com.rikudai.karma.palavras.Receita
import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** O detector em Kotlin precisa dar o mesmo que `docs/catalogo/lexico.py` (vetores.json). O diretório de trabalho é app/. */
class DetectorTest {
  private val detector = Detector(File("src/main/assets/palavras.json").readText())

  @Test fun vetoresDoPython() {
    val vetores = Json.parseToJsonElement(File("../docs/catalogo/vetores.json").readText()).jsonArray
    assertTrue("sem vetores", vetores.isNotEmpty())
    val erros = ArrayList<String>()
    for (v in vetores) {
      val o = v.jsonObject
      val frase = o.getValue("frase").jsonPrimitive.content
      val r = o.getValue("receita").jsonObject
      val esperada = Receita(
        objetos = r.getValue("objetos").jsonArray.map { it.jsonPrimitive.content },
        verbo = r["verbo"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content,
        mods = r.getValue("mods").jsonArray.map {
          ModAplicado(it.jsonObject.getValue("id").jsonPrimitive.content, it.jsonObject.getValue("grau").jsonPrimitive.double)
        },
      )
      val faixa = o.getValue("faixa").jsonArray.map { it.jsonPrimitive.int }
      val motor = o.getValue("motor").jsonPrimitive.content
      val tipo = o.getValue("tipo").jsonPrimitive.content

      val d = detector.detectar(frase)
      if (d.tipo.slug != tipo) erros += "$frase: tipo ${d.tipo.slug}, esperado $tipo"
      if (d.receita != esperada) erros += "$frase: receita ${d.receita}, esperada $esperada"
      if (listOf(d.faixa.minimo, d.faixa.maximo) != faixa || d.faixa.motor != motor) {
        erros += "$frase: faixa ${d.faixa}, esperada $faixa $motor"
      }
      val f = detector.faixa(esperada)
      if (listOf(f.minimo, f.maximo) != faixa || f.motor != motor) erros += "$frase: faixa(receita) $f, esperada $faixa $motor"
    }
    assertTrue("${erros.size} de ${vetores.size} vetores divergem:\n" + erros.joinToString("\n"), erros.isEmpty())
  }

  @Test fun retirarOLixoVale5a60() {
    val d = detector.detectar("retirar o lixo")
    assertEquals(5, d.faixa.minimo)
    assertEquals(60, d.faixa.maximo)
    assertEquals("palavras", d.faixa.motor)
  }

  @Test fun semPalavraConhecidaSorteiaDe1a100() {
    val d = detector.detectar("xyzzy qwerty")
    assertEquals(1, d.faixa.minimo)
    assertEquals(100, d.faixa.maximo)
    assertEquals("sorte", d.faixa.motor)
    assertEquals(Receita(), d.receita)
  }

  @Test fun repetirUmaPalavraContaUmaVez() {
    val d = detector.detectar("lixo lixo pesado pesado")
    assertEquals(listOf("lixo"), d.receita.objetos)
    assertEquals(listOf("pesado"), d.receita.mods.map { it.id })
    assertEquals(detector.detectar("lixo pesado").faixa, d.faixa)
  }

  @Test fun alternarLigaEDesligaUmModificador() {
    val base = detector.detectar("tirar o lixo").receita
    assertTrue(base.mods.none { it.id == "pesado" })
    val ligada = detector.alternar(base, "pesado")
    assertEquals(listOf(ModAplicado("pesado", 1.0)), ligada.mods)
    assertTrue(detector.faixa(ligada).maximo > detector.faixa(base).maximo)
    assertEquals(base, detector.alternar(ligada, "pesado"))
  }

  @Test fun normalizaComoOPython() {
    assertEquals("lixo reciclavel nao esta pesado", Detector.normalizar("  Lixo reciclável,  NÃO está pesado! "))
    assertEquals("a-b 12", Detector.normalizar("a-b_12"))
  }

  @Test fun arredondaMeioParaCima() {
    assertEquals(3, Detector.arredondar(2.5))
    assertEquals(2, Detector.arredondar(2.49))
  }

  @Test fun receitaVaiAoServidorComTodosOsCampos() {
    val json = Json.encodeToString(Receita.serializer(), Receita(listOf("lixo"), null, listOf(ModAplicado("pesado"))))
    assertEquals("""{"objetos":["lixo"],"verbo":null,"mods":[{"id":"pesado","grau":1.0}]}""", json)
  }

  @Test fun chipsSoDaCategoria() {
    val d = detector.detectar("tirar o lixo")
    assertTrue(d.chips.isNotEmpty())
    assertTrue(d.chips.all { it.valePara(d.tipo) })
  }
}
