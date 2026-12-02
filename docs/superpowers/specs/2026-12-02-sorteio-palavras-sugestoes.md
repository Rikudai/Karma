# Karma 0.6: banco de palavras, sorteio de pontos e tarefas Bônus

Proposta de 2026-12-02 para revisão, antes de qualquer código. Pesquisa de apoio: `docs/catalogo/README.md`.
Números marcados com (calibrar) são pontos de partida sem base empírica: ajusta-se com dados reais.

## 1. Os pedidos, em termos técnicos

| # | Pedido | Termo técnico |
|---|---|---|
| A | Banco de palavras com valores que somam ou multiplicam | Pontuação aditiva por léxico (*lexicon-based scoring*), como VADER e SO-CAL: valência por palavra, intensificadores multiplicam, negação cancela |
| B | Frase fora do dicionário vale 1 a 100 aleatório | *Fallback* com distribuição uniforme discreta U{1..100} |
| C | Sorteio ao criar a tarefa | RNG autoritativo no servidor (*server-authoritative RNG*), resultado gravado, sem *reroll* |
| D | Chance baixa de valor oculto até concluir | Recompensa misteriosa (*mystery reward*), reforço de razão variável |
| E | Chance rara de multiplicador visível, acumulando com o Rush | *Critical roll* com tabela de pesos (*loot table*) e empilhamento (*stacking*) de multiplicadores |
| F | Remover Gemma e Gemini Nano | Remoção de inferência local (LiteRT-LM e ML Kit GenAI) |
| G | Sugestão de tarefas após 3 semanas, baseada no histórico | Recomendação de consumo repetido (*repeat consumption*), com detecção de periodicidade e ranqueamento recência × frequência (RFM) |
| H | Ranquear utilidade e raridade, e retomar hábitos abandonados | Re-engajamento de hábito abandonado (*lapsed*), com decaimento exponencial e penalidade por repetição de sugestão |
| I | De 1 a 3 Bônus por semana, sorteados no domingo | Cota semanal Q ~ U{1,2,3} |
| J | Sorteio diário de manhã, que cai com a carga do dia | Bernoulli diário com probabilidade dependente da carga e da cota restante (*selection sampling*, Knuth Algoritmo S) |
| K | Bônus sem prejuízo, com prazo no próprio dia, só de manhã | Tarefa com origem `bonus`, sem penalidade na expiração e com prazo no fim do dia local |

## 2. Como outros projetos fazem

- **Léxico.** A VADER soma valências de -4 a +4 por palavra. Intensificadores ajustam a palavra seguinte e a negação até 3 palavras antes inverte o valor.
  O SO-CAL soma valores de -5 a +5 e trata intensificador como fator multiplicativo. Para pontos de tarefa, inverter o sinal na negação não faz sentido.
  Aqui a negação **cancela** o modificador. Um léxico pré-expandido (conjugações e plurais gerados offline) vence um stemmer
  em runtime (RSLP ou Snowball) num vocabulário fechado: não junta palavras sem relação e já alimenta o corretor.
- **Sorteio.** Jogos sorteiam no servidor e gravam o resultado (Metaplay). O cliente só pede a ação.
  O crítico do Habitica é de cerca de 3%, e gachas usam *pity* (garantia depois de N tentativas sem sorte).
  A boa prática é mostrar as chances, garantir o piso da faixa e não pressionar com "use agora".
- **Empilhar multiplicadores.** Bônus da mesma categoria somam, categorias diferentes multiplicam, e sempre há teto
  (Diablo 4, Warframe).
- **Sugestão recorrente.** Nenhum app de tarefas conhecido (Todoist, Google Calendar, Apple Reminders) cria tarefas a partir do histórico.
  O Todoist só sugere datas. Na literatura de recomendação de cesta, repetir o que o usuário já repete explica a maior parte do
  ganho (TIFU-KNN). Por isso a sugestão nasce só de tarefas que o grupo já fez. Isso também atende ao seu pedido.

## 3. Banco de palavras (A, B)

`docs/catalogo/palavras.json` substitui `tarefas.json`. Uma linha por lema, e as flexões continuam geradas pelo `lexico.py`:

| Papel | Campos | Exemplos |
|---|---|---|
| `objeto` | categoria, faixa `min..max` | lixo 5..60, louça 12..25, faxina 70..100 |
| `verbo` | fator; faixa própria quando funciona sozinho | lavar ×1, guardar ×0,4, tirar ×1, estudar 25..40 |
| `mod` | soma ou fator; categorias onde vale | pesado +10, nojento +10, grande ×1,3, rápido −5 |
| `grau` | multiplicador do mod seguinte | muito ×1,5, mega ×2, pouco ×0,5 |
| `neg` | janela de 3 palavras | não, nem, nada |

**Fórmula:**

1. O núcleo é o objeto de maior peso, com a mesma regra de especificidade do detector atual. Sem objeto, vale o verbo que tem faixa própria.
2. A faixa é a do núcleo vezes o fator do verbo. "Guardar a louça" dá 12..25 × 0,4, que vira 5..10.
3. Cada objeto extra soma 30% da própria faixa, até 2 extras (calibrar).
4. Modificadores: soma `S = Σ soma·grau` e fator `F = Π(1 + (fator−1)·grau)`, com F limitado a 0,25..3. A negação zera o mod.
5. A faixa final é `round((faixa + S)·F)`, limitada a 5..100. O servidor sorteia um inteiro uniforme dentro dela.
6. **Nenhum objeto nem verbo reconhecido:** U{1..100}. A restrição `points between 5 and 100` passa a ser 1..100.

`palavras.json` nasce automaticamente de `tarefas.json`. A faixa do objeto vem da tarefa principal dele, e o fator do verbo
vem da razão entre as médias. Depois a curadoria é feita com `lexico.py medir` sobre as 60 frases de `gold.py`, como hoje.
O "Retirar o lixo" de 5 a 60 se mantém, porque é a faixa da palavra *lixo*.

**Onde calcula:** o app calcula a faixa ao vivo enquanto a pessoa digita e marca os chips. O servidor **recalcula** a partir
dos lemas que o app manda e confere se cada lema aparece no título normalizado. Assim ninguém manda
"faxina" para uma tarefa chamada "tomar água". O banco ganha as tabelas `words` e `word_forms`, preenchidas por uma migração gerada
pelo `lexico.py`. Os modificadores escolhidos por chip não precisam estar no texto. Valem só os permitidos para a categoria.

## 4. Sorteio, valor oculto e multiplicador (C, D, E)

Tudo acontece em `create_task_at`, uma vez, na inserção. Também acontece a cada ocorrência de tarefa repetida, em `run_schedule`.

1. **Pontos:** uniforme na faixa, como na seção 3.
2. **Evento:** um único sorteio exclusivo de 0 a 99:
   - 0 a 4 (**5%**): **valor oculto**;
   - 5 a 14 (**10%**): **multiplicador**, com x1,5 (peso 60), x2 (peso 32) e x3 (peso 8);
   - o resto: normal.
   - O ganho médio é de cerca de 8% (calibrar).
3. **Empilhamento com o Rush:** multiplicativo, como o próprio Rush já é. Tarefa x2 concluída no Rush vale x4.
   O teto é 300 pontos por tarefa antes da divisão. A restrição `completions.awarded 1..200` sobe para 1..300.
4. **Sem *reroll*:** quem cancelar e recriar uma tarefa com os mesmos lemas na mesma lista em 24 h recebe o mesmo sorteio,
   guardado em `task_rolls`. Essa tabela também serve de auditoria.
5. **O valor oculto não pode vazar.** Hoje `tasks.points` é lido por todos, vai por Realtime e entra nos avisos. Por isso:
   - O valor real fica em `private.hidden_points`, uma tabela sem acesso pelo app.
   - `tasks.points` guarda o **piso da faixa**, e `tasks.hidden = true`.
   - O piso é o que vai a apps antigos, avisos e Realtime.
   - Ao concluir, o servidor usa o valor real com o decaimento do prazo e revela o número na resposta.
   - **Na perda**, o prejuízo é o piso da faixa: ninguém perde por um número que nunca viu.
6. **Multiplicador na perda:** o prejuízo continua sendo os pontos sem multiplicador, como hoje acontece com o Rush.

**No app:**
- O valor oculto aparece borrado. `Modifier.blur` só existe a partir do Android 12, então no 8 a 11 aparece "??" com um véu.
  A faixa aparece embaixo ("entre 12 e 28").
- O multiplicador ganha um selo no estilo do `SeloDobro`.
- Ao concluir, uma animação revela o valor. A conta aparece na confirmação: "18 × 2 (tarefa) × 2 (Rush) = 72".
- Em Ajustes, um texto curto informa as chances.

## 5. Remoção das IAs (F)

- **Saem:**
  - `ia/Gemma.kt`, `ia/Nano.kt`, `ia/ModeloLocal.kt` e o `Prompt` de `Avaliador.kt`;
  - `CartaoIa`, `ConviteIa`, `FaixaIa` e a preferência `convidarIa`;
  - as dependências `litertlm` e `genai-prompt`;
  - os dois `uses-native-library` do manifest;
  - os testes e as prévias que citam essas peças;
  - `docs/ia/avaliar.py`. O `gold.py` fica, porque continua sendo o teste do dicionário.
- **Entra:** `ia/Detector.kt` (porte do `lexico.py`), com `assets/lexico.json`. A pasta `ia` passa a se chamar `palavras`.
- **Limpeza no aparelho:** na primeira abertura da 0.6, o app **apaga o Gemma baixado (2,6 GB)**.
- **Banco:** o domínio `ai_engine` mantém `litert` e `gemini_nano`, porque os apps 0.4 e 0.5 instalados continuam mandando esses valores.
  Entram `palavras` e `sorte`. Este último vale para a faixa 1..100 sem palavras.
- **Compatibilidade:** as colunas `effort`, `duration` e `unpleasant` continuam obrigatórias, por causa dos apps antigos.
  A 0.6 grava notas aproximadas, derivadas do valor sorteado.

## 6. Tarefas Bônus (G a K)

**Ajuste "Sugestão de tarefas":** a sugestão é feita no servidor, então o switch fica no banco (`groups.suggestions`, ligado por padrão).
Ele aparece em Ajustes para o grupo atual, e qualquer membro pode mudar.

**Rodada diária**, uma etapa nova e isolada do `tick` (`private.process_suggestions`):

1. **Grupos elegíveis:**
   - têm `suggestions` ligado;
   - foram criados há 21 dias ou mais;
   - estão com a hora local **entre 07:00 e 11:00**.
   - O grupo não tem fuso, então vale o fuso do perfil do dono.
2. **Uma vez por dia:** `insert into suggestion_runs (group_id, local_date) on conflict do nothing returning`.
   Se não voltar linha, o grupo já rodou hoje.
3. **Cota:** na primeira rodada da semana (domingo), `Q = 1 + floor(random()*3)`, gravado em `suggestion_weeks`.
4. **Chance do dia:** `p = min(1, 0,7ⁿ · R / D)`.
   - `n` é o número de tarefas do grupo para hoje: abertas com prazo hoje mais ocorrências de agenda de hoje.
   - `R` é o que resta da cota e `D` os dias que restam na semana, contando hoje.
   - Se `random() < p`, sai uma sugestão. Isso é o seu "0 ou 1" com a chance caindo a cada tarefa do dia.
   - A parte `R/D` espalha a cota pela semana, para ela não estourar na segunda-feira.
   - A média é de 2 por semana em grupo folgado e de cerca de 1,2 em grupo sempre cheio (calibrar o 0,7).
5. **Candidatas:** toda tarefa já criada pelo grupo, agrupada por chave. A chave são os lemas do núcleo, ou o título normalizado para tarefas antigas.
   Para entrar, a candidata precisa ter **3 ou mais ocorrências em dias diferentes**. Ela é descartada se:
   - está aberta agora;
   - foi feita há menos de 60% do intervalo típico dela (mediana);
   - foi sugerida nos últimos `max(14, intervalo)` dias;
   - foi dispensada nos últimos 28 dias.
6. **Nota:** `S = √F · Reg · Atraso · Abandono · Raridade` (todos os números são para calibrar).
   - `F = Σ 2^(−idade/28 dias)`: frequência com decaimento, o "faziam muito".
   - `Reg`: regularidade, combinando o dia da semana preferido com a constância dos intervalos. Uma quarta-feira fixa sobe a nota.
   - `Atraso = min(1, dias desde a última / intervalo típico)`.
   - `Abandono = 1,5` quando o atraso fica entre 2 e 6 vezes o intervalo e havia 4 ou mais ocorrências: o "faziam e pararam".
   - `Raridade = 1/(1 + vezes sugerida em 60 dias)`.
   - A escolha é um sorteio ponderado pela nota (Efraimidis-Spirakis), não sempre a maior. Em 10% das vezes a escolha é uniforme, para variar.
7. **A tarefa criada:**
   - título mais usado da chave, sem dono (`created_by` nulo) e sem responsável;
   - `origin = 'bonus'`;
   - prazo às 23:59 local do mesmo dia, então os pontos caem até zerar à meia-noite;
   - pontos pelo dicionário, com a mesma chance de oculto ou multiplicador;
   - aviso novo do tipo `bonus` para o grupo.
8. **Sem prejuízo:** `close_as_lost` pula `apply_karma` e os títulos quando `origin = 'bonus'`. O texto de prejuízo no app some.
9. **Dispensar:** qualquer membro pode dispensar uma Bônus. Hoje ninguém consegue cancelar tarefa com `created_by` nulo, então isso também precisa mudar.
   A dispensa vira `dispensada` em `suggestion_runs` e tira a chave das sugestões por 28 dias.
10. **Auditoria:** cada rodada grava `n`, `p`, o número sorteado, as candidatas com as notas e a escolhida.

## 7. Entrega

| Parte | Arquivos |
|---|---|
| Migração 15 | `words`, `word_forms`, colunas novas em `tasks` e `task_schedules` (`points_min`, `points_max`, `multiplier`, `hidden`, `origin`, `word_key`), `task_rolls`, `private.hidden_points`, checks 1..100 e 1..300, sorteio em `create_task_at` e `run_schedule`, parâmetros novos com `default` em `create_task` e `create_schedule`, revelação em `complete_task_at`, perda sem prejuízo para Bônus e piso para o oculto |
| Migração 16 | `groups.suggestions`, `suggestion_weeks`, `suggestion_runs`, `process_suggestions` no `tick`, dispensa de Bônus |
| Testes do servidor | Sorteio com números injetados (como `plan_rush(p_r1, p_r2)`), faixa 1..100, oculto sem vazar pelo `select`, Rush × multiplicador, Bônus sem prejuízo, rodada idempotente, cota, chance com carga, porta de candidatas, nota |
| App | `palavras/Detector.kt` + `assets/lexico.json`, `NovaTarefa` com faixa ao vivo e chips (sem o botão "Avaliar"), cartão com borrão, selo de multiplicador e etiqueta Bônus, revelação ao concluir, switch em Ajustes, remoção das IAs, limpeza do Gemma |
| Testes do app | Detector com as 60 frases do `gold.py` e casos de erro de digitação, telas com valor oculto, multiplicador e Bônus |
| Versão | 0.6.0. Apps 0.4 e 0.5 continuam funcionando porque os parâmetros novos têm `default` |

Ordem: migração 15 e testes → app 0.6 parte 1 (dicionário, sorteio, remoção das IAs) → migração 16 e testes →
app parte 2 (Bônus e switch). Cada etapa termina com os testes passando.

## 8. Decisões tomadas (2026-12-02)

1. **Rush com multiplicador:** multiplicativo (x2 com Rush dá x4), com teto de 300 pontos por tarefa.
2. **Perda de tarefa oculta:** cobra o piso da faixa. Ao concluir ou perder, o valor aparece com um efeito de revelação na tela.
3. **Switch de sugestão:** por grupo, qualquer membro liga e desliga. Desligar cancela as Bônus abertas.
4. **Chance diária:** `0,7ⁿ · R / D`.
5. **Só modificador:** base de 5 a 40 com os adjetivos aplicados.
6. **Chances:** 5% oculto e 10% multiplicador, com x1,5, x2 e x3. A interface não mostra as chances.

Pedidos que vieram depois:

- **Repetição:** palavra ou adjetivo repetido conta uma vez, com o grau mais forte. Vale no app e no servidor.
- **Temporadas:** cada mês é uma temporada ("Temporada de Dezembro"), no horário de São Paulo.
  - O placar do grupo soma o karma positivo das conclusões e o negativo das perdas de tarefas do grupo no mês.
  - Coroa para quem mais ganhou (empate não tem coroa) e chifres para quem perdeu mais do que ganhou.
  - Mostra quantos dias faltam para a próxima temporada.
  - O reset zera só o placar: o saldo de karma, os níveis e os títulos continuam (`public.season_board`, migração 17).
