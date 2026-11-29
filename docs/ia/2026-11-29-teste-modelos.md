# Teste da IA local em português (2026-11-29)

Rodado no PC (Ryzen 5 5600GT, CPU, LiteRT-LM 0.20.0, JSON forçado por esquema). Mede acerto, não
velocidade em celular. 20 tarefas para ajuste e 40 de prova, com o mesmo prompt com 10 exemplos.
Meta da spec: tipo >= 85% e cada nota a no máximo 1 ponto da referência em >= 80%.
As referências abaixo são propostas do agente e ainda não foram revisadas pelo usuário.

| Modelo | Arquivo | Conjunto | Tipo | Esforço | Duração | Desagrado | Erro médio |
|---|---|---|---|---|---|---|---|
| Qwen3 0.6B INT4 | 343 MB | ajuste (20) | 10% | 35% | 55% | 60% | 37,9 |
| Qwen3 0.6B INT8 | 614 MB | ajuste (20) | 10% | 75% | 80% | 60% | 16,7 |
| Qwen3.5 0.8B INT8 | 791 MB | ajuste (20) | 60% | 75% | 55% | 85% | 19,6 |
| Qwen2.5 1.5B INT8 | 1,6 GB | ajuste (20) | 60% | 85% | 70% | 90% | 13,7 |
| Qwen3 1.7B INT8 | 1,75 GB | ajuste (20) | 75% | 85% | 80% | 100% | 14,2 |
| Qwen3 1.7B INT8 | 1,75 GB | **prova (40)** | 90% | 78% | 60% | 88% | 19,3 |
| Gemma 4 E2B | 2,59 GB | ajuste (20) | 80% | 95% | 90% | 95% | 8,8 |
| Gemma 4 E2B | 2,59 GB | **prova (40)** | 92% | 92% | 75% | 90% | 13,4 |

O Qwen3 0.6B INT4 respondeu "M" para a capital da França neste PC, o que pode ser defeito do arquivo em
CPU x86. O INT8 respondeu certo e ainda assim reprovou.

Revisão do Gemma 4 E2B: `2e12bfd869b2962984f97a1f2a26807316d534cc`, SHA-256
`181938105e0eefd105961417e8da75903eacda102c4fce9ce90f50b97139a63c`, Apache 2.0.

## Referências

| Tarefa | Tipo | E | D | U | Conjunto |
|---|---|---|---|---|---|
| lavar a louça do jantar | cozinha | 2 | 3 | 3 | ajuste |
| tirar o lixo | limpeza | 1 | 1 | 3 | prova |
| varrer a sala | limpeza | 2 | 2 | 2 | prova |
| passar pano na casa toda | limpeza | 3 | 4 | 3 | ajuste |
| limpar o banheiro | limpeza | 3 | 3 | 5 | prova |
| lavar o quintal | limpeza | 4 | 4 | 3 | prova |
| aspirar o sofá | limpeza | 2 | 2 | 2 | ajuste |
| limpar os vidros das janelas | limpeza | 3 | 4 | 3 | prova |
| faxina completa no apartamento | limpeza | 5 | 5 | 4 | prova |
| limpar a geladeira por dentro | cozinha | 3 | 4 | 4 | ajuste |
| fazer o almoço de domingo | cozinha | 3 | 5 | 2 | prova |
| fazer café | cozinha | 1 | 2 | 1 | prova |
| preparar marmitas da semana | cozinha | 3 | 5 | 2 | ajuste |
| descongelar a carne | cozinha | 1 | 1 | 1 | prova |
| limpar o fogão | cozinha | 3 | 3 | 4 | prova |
| guardar a louça | cozinha | 1 | 2 | 2 | ajuste |
| colocar roupa na máquina | lavanderia | 1 | 1 | 1 | prova |
| estender a roupa no varal | lavanderia | 2 | 2 | 2 | prova |
| passar as camisas | lavanderia | 3 | 4 | 4 | ajuste |
| dobrar e guardar as roupas | lavanderia | 2 | 3 | 2 | prova |
| lavar os tênis na mão | lavanderia | 3 | 3 | 3 | prova |
| trocar a roupa de cama | lavanderia | 2 | 2 | 2 | ajuste |
| fazer as compras do mês no mercado | compras | 3 | 5 | 3 | prova |
| comprar pão | compras | 1 | 2 | 1 | prova |
| comprar ração na loja | compras | 2 | 3 | 1 | ajuste |
| passar na farmácia e comprar remédio | compras | 1 | 3 | 2 | prova |
| comprar presente de aniversário da mãe | compras | 2 | 4 | 2 | prova |
| arrumar a cama | organizacao | 1 | 1 | 1 | ajuste |
| organizar o guarda-roupa | organizacao | 3 | 5 | 3 | prova |
| arrumar a despensa | organizacao | 3 | 4 | 2 | prova |
| separar roupas para doação | organizacao | 2 | 4 | 2 | ajuste |
| organizar a mesa do escritório | organizacao | 2 | 3 | 2 | prova |
| trocar a lâmpada do quarto | manutencao | 2 | 2 | 2 | prova |
| consertar a torneira pingando | manutencao | 3 | 4 | 3 | ajuste |
| pintar a parede da sala | manutencao | 5 | 5 | 3 | prova |
| desentupir o ralo do banheiro | manutencao | 3 | 3 | 5 | prova |
| montar a estante nova | manutencao | 4 | 5 | 3 | ajuste |
| trocar o botijão de gás | manutencao | 3 | 2 | 3 | prova |
| calibrar os pneus do carro | manutencao | 1 | 2 | 2 | prova |
| passear com o cachorro | animais | 2 | 3 | 1 | ajuste |
| dar banho no cachorro | animais | 4 | 4 | 3 | prova |
| limpar a caixa de areia do gato | animais | 1 | 2 | 5 | prova |
| regar as plantas | animais | 1 | 2 | 1 | ajuste |
| levar o gato ao veterinário | animais | 3 | 5 | 3 | prova |
| colocar comida para os gatos | animais | 1 | 1 | 1 | prova |
| buscar as crianças na escola | familia | 2 | 3 | 1 | ajuste |
| ajudar o filho com a lição de casa | familia | 3 | 4 | 2 | prova |
| ligar para a avó | familia | 1 | 2 | 1 | prova |
| planejar o jantar de aniversário de namoro | familia | 2 | 4 | 1 | ajuste |
| pagar a conta de luz | financas | 1 | 1 | 2 | prova |
| declarar o imposto de renda | financas | 4 | 5 | 5 | prova |
| renovar a carteira de motorista | financas | 3 | 5 | 4 | ajuste |
| fazer a planilha de gastos do mês | financas | 3 | 4 | 3 | prova |
| marcar consulta no dentista | saude | 1 | 2 | 2 | prova |
| ir à academia | saude | 4 | 4 | 3 | ajuste |
| tomar o remédio da noite | saude | 1 | 1 | 1 | prova |
| fazer exame de sangue | saude | 2 | 4 | 4 | prova |
| estudar inglês por 1 hora | estudo | 3 | 4 | 2 | ajuste |
| terminar o relatório do trabalho | estudo | 4 | 5 | 3 | prova |
| ler 20 páginas do livro | estudo | 2 | 3 | 1 | prova |
