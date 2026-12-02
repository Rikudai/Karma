# Banco de palavras

Desde a 0.6.0 o Karma não usa IA para avaliar tarefas. Cada palavra conhecida tem um valor, a frase soma ou multiplica
os valores e o servidor sorteia os pontos dentro da faixa. A ideia vem do Scribblenauts (seção 2).
Desenho completo: `docs/superpowers/specs/2026-12-02-sorteio-palavras-sugestoes.md`.

| Arquivo | O que é |
|---|---|
| `palavras.json` | A fonte da verdade, editada à mão: 1.210 objetos, 356 verbos, 38 modificadores, graus e negação. |
| `lexico.py` | Gera as flexões (conjugação, plural, gênero) e todas as saídas abaixo, e tem o detector de referência. |
| `PALAVRAS.md` | O banco em tabela, para revisar valores. Gerado. |
| `vetores.json` | Frases com a receita e a faixa esperadas. O teste do app e o do banco conferem contra elas. Gerado. |
| `app/src/main/assets/palavras.json` | O que o app lê: 8.006 formas escritas e os valores. Gerado. |
| `supabase/migrations/20261202000015_palavras.sql` | O banco de palavras no servidor (`private.words`). Gerado. |

```sh
python docs/catalogo/lexico.py gerar      # depois de editar palavras.json
python docs/catalogo/lexico.py medir      # confere as 60 frases de docs/ia/gold.py
python docs/catalogo/lexico.py detectar "levar o lixo bem pesado pra fora"
```

Mudou o banco? Rode `gerar` e publique o SQL gerado como **migração nova** (copie o arquivo com o próximo número). A 15
já foi aplicada e não roda de novo. O app precisa de uma versão nova com o asset atualizado; o servidor recusa palavra
que não conhece (`palavras_invalidas`).

## 1. O que os outros apps fazem

Levantamento de 18 apps. As fontes estão no relatório da pesquisa. Nenhum publica uma tabela de pontos por tarefa.

| App | Como dá pontos | O que vale copiar |
|---|---|---|
| Sweepy | Esforço de 1 a 3 por tarefa, tarefas prontas por cômodo | Biblioteca pronta, agenda refeita à meia-noite |
| Tody | Sem pontos; mede a "sujeira" acumulada por cômodo | Cômodo como etiqueta, pausar tarefas sazonais, FairShare |
| OurHome | O dono escolhe o valor | Desconto por atraso longo, meta semanal, loja de recompensas |
| Flatastic | Pontos de esforço (plano pago) | Rodízio automático, desfazer conclusão |
| Habitica | Dificuldade trivial, fácil, média ou difícil | Vida que se perde ao faltar, chefes em grupo |
| S'moresUp, Joon | Os pais definem o valor | Prova por foto opcional, aprovação |
| Nipto | O usuário define o valor | Vencedor da semana e placar zerado no domingo |
| Pontuei, TidyHome, LarFeito (BR) | Pontos positivos e negativos, ranking semanal | Recompensas como "folga da louça" |

**Categorias.** As 12 do Karma cobrem o que os outros usam. A lacuna é o **cômodo** (cozinha, banheiro, quarto,
área externa), que Sweepy e Tody usam como eixo principal. Faltam também **hábitos pessoais** e tarefas **sazonais**.
Proposta: o cômodo vira etiqueta opcional, não uma 13ª categoria.

**Valor aleatório.** Nenhum app sorteia pontos. A ideia do "lixo de 5 a 60" é original. Ela contraria o
princípio do design de que a pontuação não é arbitrária (spec, seção 1). Por isso o sorteio precisa ser
visível: mostre a faixa antes e o valor sorteado depois.

## 2. Como o Scribblenauts reconhecia palavras

Fatos com fonte, do relatório da pesquisa:

- **Dicionário feito à mão.** Cinco pessoas passaram seis meses lendo dicionários e enciclopédias. O resultado foram cerca de 22.800 entradas
  ([Wikipedia](https://en.wikipedia.org/wiki/Scribblenauts_(video_game)),
  [Engadget](https://www.engadget.com/2009-06-16-5th-cell-had-five-people-research-words-for-six-months-for-scrib.html)).
  Muitas grafias e sinônimos apontam para o mesmo objeto: "gouda" vira uma fatia de queijo
  ([Game Developer](https://gamedeveloper.com/design/fountain-of-scribbles-5th-cell-s-jeremiah-slaczka-speaks)).
- **Erros e homônimos.** Um corretor sugere a palavra próxima. Para palavras com dois sentidos, o jogo
  pergunta qual o jogador quis (balão de festa ou balão de ar quente).
- **Objectnaut.** Cada objeto entra numa hierarquia de categorias com propriedades herdadas: peso, se voa,
  se queima, do que tem medo. Depois o objeto é ajustado à mão. A herança precisou de muitas exceções manuais
  ([Game Developer, 2017](https://gamedeveloper.com/design/-i-scribblenauts-i-dev-shares-lessons-learned-in-making-its-huge-object-library)).
- **Adjetivos (Super Scribblenauts).** Empilham ("enormous fire-breathing pink kangaroo") e mudam tamanho,
  aparência e comportamento do objeto já reconhecido
  ([NBC](https://www.nbcnews.com/tech/tech-news/super-scribblenauts-gigantic-whimsical-hairy-green-fun-flna126767)).
  Não há fonte pública sobre limite, ordem ou cancelamento de adjetivos. O que segue sobre isso é decisão nossa.

O que trouxemos para o Karma:

| Scribblenauts | Karma |
|---|---|
| Substantivo → objeto | Cada palavra → um lema com valor próprio |
| Muitas grafias, um id | Formas geradas: "tira", "tirei", "tirando" → verbo `tirar` |
| Categoria com propriedades | Objeto e verbo com faixa e categoria |
| Adjetivo muda propriedades | Modificador soma ou multiplica a faixa |
| Adjetivo só onde faz sentido | Cada modificador lista as categorias em que vale |
| Pergunta no homônimo | Palavra que é verbo e objeto: decide pela posição na frase |
| Corretor ortográfico | Distância de edição com desempate pelo contexto |

## 3. Como a pontuação funciona

| Palavra | Valor | Exemplo |
|---|---|---|
| Objeto | Faixa própria | lixo 5 a 60, louça 12 a 25, faxina 70 a 100 |
| Verbo | Faixa própria; com objeto, vale a média das duas | regar 11 a 24 |
| Verbo genérico | Nenhum: o objeto decide | tirar, levar, fazer, ir, lavar |
| Outro objeto | Soma 30% da faixa dele, até 2 | "louça e panelas" |
| Modificador | Soma ou multiplica, só nas categorias dele | pesado +10, grande x1,3, rápido −5 |
| Grau | Amplia o modificador seguinte | muito x1,5, mega x2, meio x0,5 |
| Negação | Cancela o modificador até 3 palavras depois | "não está pesado" |

- **Repetição não soma:** "lixo lixo pesado pesado" conta "lixo" e "pesado" uma vez, com o grau mais forte.
- **Só modificador:** "algo bem pesado" vale de 5 a 40, com os modificadores aplicados.
- **Nada conhecido:** sorteio livre de 1 a 100.
- O resultado fica entre 5 e 100 (exceto o sorteio livre). O detector corrige erros de digitação pelo contexto
  ("lavr a louca" vira lavar) e decide verbo ou substantivo pela posição ("compra do mês", "lava a louça").

**Medição** contra as 60 frases de `docs/ia/gold.py`: a categoria saiu certa em 55, e os pontos que a IA antiga dava
caem dentro da faixa em 41. As que ficam fora quase sempre erram por poucos pontos.

## 4. Sorteio, valor oculto e multiplicador

O servidor sorteia o valor ao criar a tarefa. Num segundo sorteio, 5% das tarefas ficam com **valor oculto** e 10% ganham
**multiplicador** x1,5, x2 ou x3, com pesos 60, 32 e 8. O multiplicador acumula com o Bonus Rush, até 300 pontos por tarefa.
Na tarefa oculta o prejuízo é só o piso da faixa, e o valor aparece com efeito na tela quando ela fecha.

## 5. Tarefas Bônus e temporadas

Ver as seções 6 e 7 do desenho. Em resumo:

- **Tarefas Bônus:** depois de 3 semanas, o servidor sugere de manhã tarefas que o grupo já repetiu, de 1 a 3 por semana. Elas valem
  até o fim do dia e não dão prejuízo.
- **Temporadas:** cada mês é uma temporada, com placar por grupo, coroa para quem mais ganhou e chifres para quem ficou no negativo.

## 6. Sugestões de melhoria

Vindas dos concorrentes, em ordem de quanto ajudam o Karma:

1. **Biblioteca de tarefas prontas** com busca e frequência sugerida (Sweepy, Chap). É este catálogo.
2. **Revelar o sorteio** com uma animação de roleta ao criar a tarefa. Isso torna o valor aleatório divertido e transparente.
3. **Cômodo como etiqueta** (Tody, Sweepy), para filtrar sem mexer nas 12 categorias.
4. **Rodízio automático** de tarefas repetidas entre as pessoas (Flatastic, Chap).
5. **Desfazer conclusão** por alguns minutos (Flatastic). Um toque errado hoje custa caro.
6. **Vencedor da semana** com placar zerado no domingo (Nipto). Combina com o Bonus Rush.
7. **Prova por foto opcional** em tarefas marcadas (S'moresUp, Joon). O Karma já tem foto.
8. **Destacar tarefas sem dono**, para qualquer um pegar (OurHome).
9. **Pausar tarefas sazonais** com um atalho (Tody).
10. **Desconto parcial por atraso longo** antes de zerar (OurHome).
11. **Recompensas do grupo**, como "folga da louça" (OurHome, LarFeito). É um não objetivo da v1, mas é o pedido mais comum.
12. **Aprender com o grupo.** Quando alguém corrige a tarefa detectada, guardar a frase como sinônimo daquele grupo.
    É o "dicionário cresce com o uso" que o Scribblenauts fez à mão.
