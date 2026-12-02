# Catálogo de tarefas sem IA

Pesquisa e proposta de 2026-12-02 para trocar a IA local (Gemini Nano e Gemma) por um catálogo de tarefas
com pontos definidos, palavras-chave que mudam o valor e um detector inspirado no Scribblenauts.

| Arquivo | O que é |
|---|---|
| `tarefas.json` | O catálogo: 144 tarefas nas 12 categorias e 38 modificadores. É a fonte da verdade. |
| `TAREFAS.md` | A mesma lista em tabela, para revisar os valores. É gerada, não edite à mão. |
| `lexico.py` | Gerador de palavras-chave e detector de referência. Só usa a biblioteca padrão do Python. |
| `lexico.json` | Gerado: 7.986 formas escritas (conjugações, plurais, gênero) apontando para verbos, objetos e modificadores. |

```sh
python docs/catalogo/lexico.py gerar      # depois de editar tarefas.json
python docs/catalogo/lexico.py tabela     # atualiza TAREFAS.md
python docs/catalogo/lexico.py medir      # confere as 60 frases de docs/ia/gold.py
python docs/catalogo/lexico.py detectar "levar o lixo bem pesado pra fora"
```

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
| Substantivo → objeto | Verbo + objeto → tarefa do catálogo |
| Muitas grafias, um id | `lexico.json`: "tira", "tirei", "retirar", "jogar fora" → verbo `tirar` |
| Categoria com propriedades | Categoria com faixa de pontos e modificadores próprios |
| Adjetivo muda propriedades | Modificador soma ou multiplica a faixa |
| Adjetivo só onde faz sentido | Cada modificador lista as categorias em que vale |
| Pergunta no homônimo | Empate entre tarefas: o app pergunta qual era |
| Corretor ortográfico | Distância de edição com desempate pelo contexto |

## 3. O detector

`detectar()` em `lexico.py` é a referência para portar para Kotlin. Os passos:

1. **Normaliza:** minúsculas, sem acento, sem pontuação.
2. **Corrige erros de digitação.** Vale para palavras com 4 letras ou mais. A distância é 1 até 7 letras e 2 a partir de 8, com a mesma inicial.
   Desempata, nesta ordem: pela palavra vizinha ("casa intera" vira "casa inteira"), pelo único objeto ("lixu" vira "lixo"),
   pelo contexto ("lavr a louca" vira lavar, não lavrar) e por formas do mesmo verbo. Se ainda houver empate, só sugere.
3. **Casa o trecho mais longo primeiro** ("jogar fora" antes de "jogar"). São duas camadas independentes:
   tarefa (verbos e objetos) e modificadores. Assim "pano na casa" não engole "casa inteira".
4. **Escolhe a tarefa.** O objeto vale 3, com bônus para a expressão mais longa, para o objeto exclusivo de uma tarefa e para o primeiro
   objeto da frase. Verbo raro vale 2 e verbo genérico ("ir", "fazer") vale 1. Palavra que é verbo e substantivo ("consulta", "compra")
   é verbo no começo da frase e objeto depois de artigo ou de outro verbo. Se o 2º colocado ficar a menos de 1 ponto,
   o app pergunta. Empate exato: vence a que vem antes no catálogo.
5. **Aplica os modificadores.** Palavra de grau antes ("muito", "bem", "super") multiplica o efeito. "Não" até
   duas palavras antes cancela. Modificador de outra categoria é ignorado e informado.
6. **Calcula a faixa.** Primeiro a soma, depois o fator, nos dois extremos. O resultado fica entre 5 e 100.
   O servidor sorteia dentro da faixa. Tarefa fixa tem mínimo igual ao máximo.
7. **Sugere chips.** Os modificadores próprios da tarefa e os que valem para todas aparecem para tocar.
   Os que vieram do texto já chegam marcados. Cada toque refaz a faixa na hora.

Resultados reais:

| Texto | Tarefa | Faixa | Conta |
|---|---|---|---|
| levar o lixo bem pesado pra fora | Retirar o lixo | 20 a 75 | 5-60, Pesado +10 ×1,5 |
| tirar o lixo reciclável, não está pesado | Retirar o lixo | 10 a 65 | 5-60, Reciclável +5 ("pesado" negado) |
| lixu do banheiro nojento | Retirar o lixo | 15 a 70 | corrigiu "lixu", Nojento +10 |
| passar pano na casa intera | Passar pano no chão | 43 a 60 | corrigiu "intera", Vários cômodos +15 |
| louça do churrasco | Lavar a louça | 24 a 37 | Para muita gente +12; pergunta se era guardar |
| marcar consulta no dentista | Marcar consulta | 7 | fixo |
| trocar a lâmpada do quarto rapidinho | Trocar lâmpada | 5 a 9 | Rápido −5 |

**Medição** contra as 60 frases de `docs/ia/gold.py`: a categoria saiu certa em 59 de 60, e todas as frases foram reconhecidas.
Os pontos que a IA dava ficaram dentro da faixa do catálogo em 56 de 60. As diferenças são casos em que o modificador
do texto mudou a faixa de propósito, como "lavar os tênis **na mão**".

## 4. Pontos fixos, variáveis e modificadores

- **Fixo** (15 tarefas): ato curto e previsível. Arrumar a cama vale 5, tomar remédio vale 5, marcar consulta vale 7.
- **Variável** (129 tarefas): esforço incerto. Retirar o lixo vale de 5 a 60, faxina de 70 a 100, louça de 12 a 25.
- As faixas foram calibradas pela fórmula atual (`Regras.pontos`). Faxina fica perto de 100 e guardar o controle perto de 5.
- **Modificadores:** são 38, com 26 que sobem e 12 que descem. Quase todos somam pontos e poucos multiplicam ("Grande" ×1,3, "Em dobro" ×1,5).
  Cada um lista as palavras que o ativam e as categorias em que vale.

Para mudar um valor, edite `tarefas.json` e rode `gerar`, `tabela` e `medir`.

## 5. O que muda no app e no servidor

Hoje o servidor calcula os pontos a partir de esforço, duração e desagrado (`private.points`). O app não manda
os pontos, e isso precisa continuar assim, senão qualquer um inventa o valor. Proposta:

1. **Migração 15.** Uma tabela `task_catalog` e outra de modificadores, preenchidas a partir de `tarefas.json`
   por um script gerador, como `lexico.py`. As colunas novas em `tasks` e `task_schedules` são `catalog_id`, `modifiers text[]`,
   `points_min` e `points_max`. `create_task` passa a aceitar `p_catalog_id` e `p_modifiers`. O servidor confere
   se cada modificador vale para a tarefa, refaz a faixa e sorteia com `random()`. A restrição atual de 5 a 100 já serve.
2. **Tarefa repetida** sorteia de novo a cada ocorrência, no `tick`. Assim "Retirar o lixo" vale diferente toda vez.
3. **Texto sem tarefa reconhecida:** o app pede a categoria e os três controles atuais (esforço, duração,
   desagrado). A fórmula antiga continua valendo para esses casos, sem IA.
4. **App.** É preciso portar `detectar()` para `ia/Detector.kt` e trocar `AvaliadorEmOrdem` por ele. `lexico.json` vai em `assets`
   (267 KB, cerca de 40 KB comprimido no APK). Em `CartaoNota`, os chips de modificador aparecem com a faixa ao vivo.
   Os testes de unidade usam as mesmas frases de `medir`.
5. **Remoção da IA.** Saem `Gemma.kt`, `Nano.kt`, `ModeloLocal.kt`, o download do modelo e as dependências
   do LiteRT e do ML Kit. O APK fica menor e a criação de tarefa fica instantânea.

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

## 7. Decisões em aberto

- Sortear ao **criar** (o valor aparece na lista) ou ao **concluir** (surpresa)? A recomendação é ao criar, porque o valor que cai até o prazo precisa de um ponto de partida.
- Mostrar os modificadores só como chips (o usuário escolhe) ou também aplicar os que vieram do texto?
  A recomendação é aplicar os do texto já marcados e deixar desmarcar.
- Apagar e recriar a tarefa permite sortear de novo. Dá para limitar com uma janela, por exemplo a mesma tarefa
  do catálogo na mesma lista em 10 minutos reaproveita o sorteio.
