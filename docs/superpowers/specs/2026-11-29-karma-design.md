# Karma: design da primeira versão

Data: 2026-11-29. Estado: aprovado em 2026-11-29. Agendamento (3.8) acrescentado a
pedido do usuário no mesmo dia.

Legenda: **[U]** pedido ou escolhido pelo usuário. **[P]** proposto e apresentado sem objeção.
**[C]** decisão minha neste documento, a conferir na leitura.

## 1. Intenção

App Android nativo que transforma as tarefas de um casal em jogo de reputação [U]. Fazer tarefas
constrói karma positivo. Deixar prazos vencerem gera karma negativo para todos do grupo. A
inspiração é a ideia de perfil de reputação do GTA VI, sem usar nomes, ícones, cores ou arte do jogo.

**Objetivos**
- As duas pessoas veem as mesmas listas e sabem quem fez o quê.
- O esforço de cada tarefa é avaliado por uma IA no celular, sem discussão sobre quanto ela vale.
- Prazos têm consequência, e sempre há como se recuperar.

**Não objetivos da v1:** iOS, chat, loja de recompensas, ranking público, uso
sem internet para criar ou concluir, confirmação por outra pessoa, desfazer conclusão, edição de tarefa.

**Seria um fracasso se:** os saldos divergissem entre celulares; a mesma tarefa pontuasse para duas
pessoas; as notificações fossem tantas que alguém as desligasse; ou a pontuação parecesse arbitrária.

## 2. Abordagens consideradas

| Abordagem | Prós | Contras |
|---|---|---|
| 1. Supabase como juiz, IA baixada (LiteRT-LM) | Funciona em mais aparelhos | Download e uso de RAM |
| 2. Supabase como juiz, Gemini Nano | Sem modelo próprio | Poucos aparelhos, API beta |
| 3. Celular calcula, Supabase guarda | Menos servidor | Prazos atrasam, saldos divergem |

**Escolhida [U]:** híbrido. A 2 em aparelhos compatíveis e a 1 nos demais. As duas têm o mesmo servidor.

## 3. Regras de karma

Tudo nesta seção roda no servidor, com a hora do servidor. O app só exibe.

### 3.1 Pontos da tarefa
A IA devolve quatro campos, nunca um número de pontos [P]:
- `tipo`: limpeza, cozinha, lavanderia, compras, organização, manutenção, animais e plantas, família,
  finanças e burocracia, saúde, estudo e trabalho, outros [C]
- `esforco` 1 a 5, `duracao` 1 a 5 (até 5, 15, 30, 60, mais de 60 min), `desagrado` 1 a 5 [C]

O servidor calcula [C]:

    x = (0,4·(esforco−1) + 0,4·(duracao−1) + 0,2·(desagrado−1)) / 4
    pontos = arredonda(5 + 95·x²)        resultado de 5 a 100

| Exemplo | e, d, u | Pontos |
|---|---|---|
| Tirar o lixo | 1, 1, 3 | 6 |
| Lavar a louça | 2, 3, 3 | 20 |
| Limpar o banheiro | 3, 3, 5 | 39 |
| Mercado do mês | 3, 5, 2 | 45 |
| Faxina completa | 4, 5, 4 | 74 |

A pessoa pode corrigir o tipo e a duração antes de salvar, mas não os pontos diretamente [U].

### 3.2 Tarefa com prazo
- Prazo opcional [U], de 1 h [P] a 30 dias [C].
- Valor atual = teto(pontos · tempo restante / tempo total), caindo em linha reta até zero [U].
- No vencimento sem conclusão, a tarefa fica **perdida** e ninguém mais pode concluí-la [U].
- O prejuízo é sempre o valor original completo, tanto ao zerar quanto ao marcar como perdida [U].
- **Com responsável, só essa pessoa** recebe o karma negativo [U]. Vale quem é responsável na hora da perda.
- **Sem responsável, o grupo todo** recebe [U]: cada pessoa que estava no grupo quando a tarefa foi
  criada e ainda está, inclusive quem a criou [recorte P].
- Qualquer pessoa do grupo pode marcar uma tarefa aberta como **perdida** [U], com confirmação [C].
- Tarefa sem prazo não perde valor. Só gera prejuízo se for marcada como perdida [C].
- Qualquer pessoa do grupo escolhe, troca ou tira o responsável, na criação, na agenda ou na lista [U].
  A foto aparece ao lado da tarefa [U]. Outra pessoa ainda pode concluir, e ganha os pontos [C].
- Quem sai do grupo deixa de ser responsável, e a tarefa volta a ser de todos [C].

### 3.3 Conclusão
- A primeira pessoa a concluir fica com a tarefa. A operação é atômica [P].
- Ela recebe o valor atual em karma positivo e seu saldo negativo cai 5% [P].
- A conclusão grava pessoa, data, pontos e tipo na caixa de realizadas [U].
- O botão abre uma confirmação ("Concluir e ganhar 16 pontos?"), pois não há desfazer [C].

### 3.4 Saldos e categorias
- Cada pessoa tem `positivo` e `negativo`, de 0 a 1500 cada [U], somando todos os grupos [C].
- Guardados com duas casas decimais e exibidos arredondados. A categoria usa o valor exato [C].
- `saldo = positivo − negativo`. Toda pessoa começa em zero, como Indiferente [U].

| Categoria | Saldo | Escuro | Claro | Ícone |
|---|---|---|---|---|
| Profissional | ≥ 550 para entrar; só cai < 500 [U] | #4FE0C0 | #00705C | estrela |
| Gente Boa | > 300 e < 550 (500 a 549,99 de quem já era Profissional fica Profissional) | #93D8A8 | #38753F | setas duplas para cima |
| Indiferente | ≥ −100 até 300 | #A3B1B0 | #556462 | traço |
| Amador | ≥ −300 e < −100 | #F2CF63 | #826000 | seta para baixo |
| Preguiçoso | ≥ −600 e < −300 | #FF9F5C | #A84A00 | setas duplas para baixo |
| Desleixado | < −600 | #FF6B6B | #B3261E | X |

Faixas fora do Profissional: [P]. Profissional com histerese desde a migração 21 [U]: o nível gravado em
`karma_balances.category` é a memória (antes era > 1000, sem memória).
Nenhuma categoria é permanente [P]. A menos de 50 pontos de cair de categoria, o perfil avisa [C].

### 3.5 Decaimento diário
À meia-noite do fuso de cada pessoa, quem não concluiu nada no dia encerrado perde 10 de positivo,
com mínimo zero [U]. O dia do cadastro não conta [C]. O negativo só cai ao concluir tarefas [U].
Se o servidor ficar parado, os dias pendentes são aplicados uma única vez cada ao voltar [C].

### 3.6 Cancelamento [C]
Quem criou a tarefa pode cancelá-la sem prejuízo: a qualquer momento se não tiver prazo, ou nos
primeiros 10 minutos se tiver. Para corrigir uma tarefa, cancela e cria outra.

### 3.7 Títulos
Cada pessoa escolhe um título desbloqueado para aparecer abaixo do nome [U]. Título não se perde [C].

"Mais de 10" significa a partir da 11ª tarefa [U]. Catálogo inicial [C, exceto Mestre da limpeza U]:

| Título | Condição |
|---|---|
| Mestre da limpeza | > 10 tarefas de limpeza |
| Chef da casa | > 10 de cozinha |
| Rei ou Rainha do varal (a pessoa escolhe a forma) | > 10 de lavanderia |
| Caçador de ofertas | > 10 de compras |
| Tudo no lugar | > 10 de organização |
| Faz-tudo | > 10 de manutenção |
| Melhor amigo | > 10 de animais e plantas |
| Coração da família | > 10 de família |
| Dono das contas | > 10 de finanças e burocracia |
| Corpo são | > 10 de saúde |
| Cabeça feita | > 10 de estudo e trabalho |
| Primeira de muitas | 1ª tarefa concluída |
| Cem por cento | 100 tarefas concluídas |
| Maratonista | 5 tarefas em um dia |
| Semana perfeita | 7 dias seguidos com tarefa |
| No último minuto | conclusão com menos de 5% do prazo |
| Peso pesado | tarefa de 80 pontos ou mais |
| Meio caminho | 500 pontos ganhos no total |
| Lenda | 5000 pontos ganhos no total |
| Volta por cima | de Desleixado a Gente Boa |

Desde a 0.4.0 [U] são 47 títulos em três níveis: 19 clássicos, 17 zoeiros e 11 lendários (a lista está na migração 12). Cada um
tem medalha própria, e o título em uso aparece ao lado do nome na lista de tarefas. Perder tarefa também pode dar título.

### 3.7.1 Divisão dos pontos [U]
Desde a 0.5.0, ao concluir o app pergunta quem fez: uma, várias ou todas as pessoas do grupo [U]. O valor do momento se
divide por igual entre quem fez, cortado no centavo [U]. Cada uma registra a realizada, abate 5% do próprio negativo e conta o
dia [U]. Quem aperta o botão não precisa estar entre quem fez [C]. O responsável já vem marcado; sem responsável, a pessoa
precisa responder; sozinha no grupo, só confirma [C]. A 0.4.0 continua na regra dela: sem responsável, divide entre todos.

### 3.7.2 Bonus Rush [U]
Todo fim de semana há um período em que concluir vale o dobro [U], com duração sorteada [U] de 2 a 12 horas inteiras [C].
Ele cai entre sábado às 8h e a meia-noite de domingo, no horário de São Paulo, igual para todos os grupos [C]. O servidor
sorteia no primeiro minuto de sábado, e o horário é segredo até começar (RLS) [C]. Quem tem grupo recebe um aviso no início,
que se desliga em Ajustes [C]. Vale a hora da conclusão, não a da criação. Dobra primeiro e divide depois. Perder não dobra [C].
Se o servidor voltar no meio do fim de semana, sorteia dali em diante; com menos de 2 horas restantes, não há rush [C].

Na tela [U]: abertura de menos de 2 s uma vez por rush, faixa com contagem, fundo com riscos e faíscas, borda de luz, cartões
com contorno vivo e festa a cada conclusão. A agitação vem de movimento, sem clarões na tela inteira, e para com as animações
do Android desligadas [C]. Só a aba Tarefas anima (`ui/Rush.kt`).

### 3.8 Tarefas agendadas e recorrentes [U]
Exemplo: toda terça de manhã nasce "Tirar o lixo", que vale até as 23:59 daquele dia.

- Um **agendamento** guarda título, lista, notas da IA, regra de repetição, hora de início, término e
  fuso de quem criou. A IA avalia uma vez, ao criar, e cada ocorrência usa essas notas [C].
- Repetição: uma vez em data marcada, todo dia, dias da semana escolhidos, ou dia do mês. Mês sem o dia
  31, 30 ou 29 usa o último dia [C]. Data final opcional [C].
- Início: manhã 8h, tarde 13h, noite 19h ou hora exata [C].
- Término: hora do mesmo dia (23:59 sugerido), N horas após o início, ou sem prazo. Com prazo, o mínimo
  segue 1 h e o máximo 30 dias. "23:59" vale até 23:59:59 [C].
- No início, o servidor cria uma tarefa comum: entra na lista, avisa todos menos quem agendou [U],
  e segue as seções 3.2 a 3.5. Os pontos caem a partir do início, não da criação do agendamento.
- Cada ocorrência leva o responsável do agendamento. Sem responsável, perde quem estava no grupo quando ela nasceu.
- Cada ocorrência nasce uma única vez, por chave única (agendamento, data). Se o servidor atrasar, ela
  nasce ao voltar, com queda contada desse momento. Se o término já passou ou falta menos de 1 h, ela é
  pulada, sem prejuízo [C].
- Sem prazo e com a ocorrência anterior ainda aberta, a nova é pulada, para não acumular [C].
- Quem criou e o dono do grupo podem pausar, pular a próxima, editar ou excluir o agendamento. Só vale
  para ocorrências futuras [C]. Quem criou o agendamento conta como criador de cada ocorrência.
- Se quem criou sair do grupo, o agendamento fica pausado até o dono reativá-lo [C].

## 4. Grupos e convites
- Qualquer pessoa cria grupos. Um grupo tem várias listas, e todo membro vê todas [U].
- Quem cria o grupo é o dono: convida, remove membros e exclui o grupo. Membros criam listas e
  tarefas e podem sair [C]. Excluir o grupo não gera prejuízo, e o histórico das pessoas fica [C].
- O dono digita um e-mail e o app envia o convite [U]. Validade de 7 dias, até 20 por dia por dono [C].
- O convite vale só para aquele e-mail, comparado com o da conta Google verificada [P].
- Quem ainda não tem conta entra no grupo automaticamente no primeiro login [U].
- Quem já tem conta entra ao tocar no link do e-mail, ou aceita o cartão de convite dentro do app [C].
- O link usa um site gratuito do Firebase Hosting com App Links. Sem o app, a página mostra como
  instalar. Não exige comprar domínio [C].

## 5. Notificações
- Tarefa nova: todos do grupo, menos quem criou [U].
- Tarefa com prazo: a cada 30 min desde a criação, com pontos e tempo restantes [U]. É sempre a mesma
  notificação, atualizada em silêncio. Toca som a 50%, a 25% e nos últimos 30 min [P].
- Também: tarefa concluída por outra pessoa, tarefa perdida, mudança de categoria, título novo e
  convite recebido [C].
- Horário de silêncio padrão das 22h às 7h: chegam sem som [C]. Canais separados por tipo.
- O Android pode atrasar avisos silenciosos em modo Soneca. Os com som usam prioridade alta.

- Resumo das tarefas abertas de manhã (8h) e à tardinha (18h), com horário ajustável; sem tarefa aberta, não avisa [U].
- Cada pessoa liga e desliga cada tipo de aviso em Ajustes, por aparelho. Quem cria a tarefa não é avisado dela [U].

## 5.1 Atualização
A versão do GitHub procura a publicação mais nova ao abrir (`releases/latest`), confere SHA-256, pacote, assinatura e número,
e pede a instalação ao Android [U]. A versão `release` (Play Store) não tem isso. Para publicar: subir `versionCode` e
`versionName`, acrescentar a entrada em `NOVIDADES`, e criar a publicação `vX.Y.Z` (sem pré-lançamento) com
`karma-X.Y.Z-teste.apk`, assinado com a mesma chave.

## 6. IA local
Ordem em cada aparelho [U, com detalhes C]:
1. **Gemini Nano** (ML Kit Prompt API, beta, API 26+): se `checkStatus` indicar disponível ou baixável.
2. **Gemma 4 E2B** no LiteRT-LM 0.20+ [U]: 2,59 GB, licença Apache 2.0, sem login. Download com
   consentimento e só em Wi-Fi por padrão, com 4 GB livres, revisão fixa
   `2e12bfd869b2962984f97a1f2a26807316d534cc` e SHA-256
   `181938105e0eefd105961417e8da75903eacda102c4fce9ce90f50b97139a63c`. Aparelho com 6 GB de RAM ou
   mais, limite a confirmar em aparelho real. O motor é descarregado após o uso.
3. **Regras por palavras-chave**: enquanto o modelo baixa, em celular fraco, após erro ou 20 s.
   A tarefa mostra "estimado por regras".

Os três implementam a mesma interface `AvaliadorDeTarefa`. A IA só roda com o app aberto, ao criar a
tarefa. O texto da tarefa é dado, nunca instrução. Resposta fora do formato é descartada.

A pessoa vê a **duração** sugerida e pode corrigi-la antes de salvar, porque foi a nota que o modelo
mais errou (75% na prova). Esforço e desagrado não são editáveis [U].

**Teste inicial, antes de construir a tela:** 60 tarefas em português com referência revisada pelo
usuário. Aprovação: tipo certo em 85% e cada nota a no máximo 1 ponto da referência em 80%. Se um motor
reprovar, volto ao usuário antes de seguir.

## 7. Arquitetura

    Compose > ViewModel > Repository > supabase-kt      Supabase
                              |                          Auth (Google)
                              +-- Room (cache leitura)   Postgres: RLS + funções
                              +-- AvaliadorDeTarefa      pg_cron 1/min: prazos, agenda, avisos, dias
                                                         Edge Functions: convite, push, excluir conta
                                                              |             |
                                                         Gmail SMTP 465   Firebase FCM

**App:** Kotlin, Compose, Material 3, Navigation 3, MVVM, módulo único, minSdk 26, targetSdk 36.
Português do Brasil. ID `com.rikudai.karma` [C]. Login por Credential Manager com nonce.

**Servidor:** projeto Supabase próprio chamado `karma`, região São Paulo, plano grátis [C].
Migrações versionadas em `supabase/`.

| Tabela | Conteúdo |
|---|---|
| `profiles` | nome, foto, fuso, título ativo, horário de silêncio |
| `karma_balances` | positivo, negativo, último dia processado |
| `karma_events` | extrato imutável de cada ganho, perda e decaimento |
| `groups`, `group_members`, `group_invites` | grupos, papéis e convites |
| `task_lists`, `tasks` | listas; tarefa com notas da IA, motor usado, pontos, prazo e estado |
| `task_schedules` | regra, início, término, fuso, notas da IA, pausado, pular próxima |
| `task_members` | quem estava no grupo na criação |
| `completions` | caixa de realizadas, com cópia do título da tarefa |
| `titles`, `user_titles` | catálogo e desbloqueios |
| `bonus_rushes` | um Bonus Rush por fim de semana |
| `device_tokens`, `notification_outbox` | aparelhos e fila de envio |

**Segurança**
- RLS em todas as tabelas. O cliente lê; pontos, saldos e estados só mudam por funções do banco.
- Funções privilegiadas ficam em esquema privado e conferem `auth.uid()`.
- Concluir e vencer travam a linha da tarefa. Cada evento de karma tem chave única contra repetição.
- Membros veem perfil e realizadas uns dos outros só nos grupos em comum.
- Nenhuma chave secreta no APK ou no Git. Credenciais de Gmail e Firebase em segredos do Supabase.
- Excluir a conta dentro do app apaga dados pessoais (exigência da Play Store).

**Limites aceitos:** quem modificar o app pode falsear as notas da IA, mas o servidor limita a 100
pontos. No plano grátis o Supabase pausa após 1 semana sem uso e há 2 projetos ativos por conta.

## 8. Telas e visual
Paleta B, Balança [U]: base neutra. Desde a 0.2 a cor vem do karma **e do tipo da tarefa** [U]: cada tipo tem
ícone (Material Symbols Rounded) e cor próprios, escolhidos entre o verde-água e o vermelho da escala de karma
(`ui/Tema.kt`, `ui/Visual.kt`). Títulos e números usam Bricolage Grotesque [C]. Licenças em `docs/licencas`.

**Interface 0.2 [U]:** o app abre dentro do grupo padrão, que a pessoa marca com a estrela na lista do topo; as
realizadas ficam dentro do Perfil; a IA é oferecida ao abrir enquanto não estiver ligada; a lista tem botões
pequenos de Concluir e Perdida e a foto do responsável. A foto é um JPEG de até 30 KB em `member_photos` [C].

| Token | Escuro | Claro |
|---|---|---|
| Fundo | #101415 | #F6F8F7 |
| Superfície | #1A2021 | #E8EDEB |
| Texto | #EEF3F2 | #14201F |
| Texto secundário | #A3B1B0 | #556462 |
| Linha | #303A3B | #D3DCD9 |
| Principal, e texto sobre ela | #EEF3F2, #101415 | #14201F, #FFFFFF |

Segue o tema do sistema. Cor nunca aparece sozinha: sempre com ícone e nome.

    Entrar ─ Grupos ─ Grupo ─ Lista ─ Nova tarefa       Barra: Grupos | Realizadas | Perfil
                        └ Membros e convites
    ┌──────────────────────────────┐   ┌──────────────────────────────┐
    │ Casa                         │   │ Marina ☆                     │
    │ Marina ☆ +1130  Beto ︿ +420  │   │ Mestre da limpeza            │
    │ Hoje                         │   │ Profissional          +1130  │
    │  Lavar a louça          16   │   │ −130 ▐█|███████████▌  +1260  │
    │  zera em 1h20   [Concluir]   │   │ Títulos (4 de 20)            │
    │  Trocar lâmpada         12   │   │ Extrato de karma             │
    │                  [+ Tarefa]  │   │ Avisos, IA e conta           │
    └──────────────────────────────┘   └──────────────────────────────┘

Nova tarefa tem três opções de quando: **Agora**, **Agendar** e **Repetir**. A tela do grupo tem a aba
**Agenda**, com as próximas ocorrências e os agendamentos.

    Quando?  ( Agora ) ( Agendar ) (•Repetir )
    Dias     S [T] Q  Q  S  S  D
    Começa   [Manhã 8:00 v]     Termina  [23:59 do mesmo dia v]
    Próxima: terça, 1 de dezembro, das 8:00 às 23:59

Toda tela tem estados de carregando, vazio, erro e sem internet. Suporta fonte em 200% e TalkBack.

## 9. Ordem de construção
É um projeto grande, dividido em etapas que terminam funcionando:

0. **Testes de risco:** envio por Gmail na porta 465 (25 e 587 são bloqueadas); IA em português;
   se o Gmail falhar, uma API de e-mail por HTTPS sem domínio próprio.
1. **Fundação:** projeto Android, Supabase, login Google, tema.
2. **Grupos e convites.**
3. **Tarefas, karma e agendamento:** banco testado primeiro, depois telas.
4. **IA local.**
5. **Notificações.**
6. **Títulos, realizadas e perfil.**
7. **Qualidade e entrega** por Firebase App Distribution.

**Testes mínimos:** concorrência de duas conclusões; conclusão no segundo do vencimento; limites de
cada categoria; tetos de 1500; 5%; virada de dia e fuso; ocorrência única,
atrasada, pulada e no dia 31; RLS entre grupos; convite com e-mail errado.

## 10. O que depende do usuário
- Projeto no Google Cloud/Firebase (login, FCM, Hosting, App Distribution).
- Conta Gmail só do Karma, com verificação em duas etapas e senha de app.
- Um aparelho Android real para testar a IA e as notificações.

## 11. Livre para quem constrói
Organização interna do código, bibliotecas auxiliares, textos finais, animações, formato das consultas
e desenho fino das telas, desde que respeitem as regras acima.

## 12. Desenvolvimento sem Google e Firebase [U]
> **Atualização 0.3:** o login Google está feito (Credential Manager com nonce). Detalhes em `docs/supabase.md`.
> A foto da conta Google vira a primeira foto da pessoa, uma vez só. Firebase, e-mail e push continuam para depois.

Por decisão do usuário, as contas Google e Firebase ficam para depois e os testes usam emulador.
- **Login:** a versão de depuração tem duas pessoas de teste (e-mail e senha do Supabase). Esse código
  fica só em `src/debug` e não existe na versão final.
- **Convite:** gravado normalmente e aceito pelo cartão no app. O e-mail fica na fila.
- **Notificações:** com o app aberto, vêm da `notification_outbox`. O envio por Firebase entra depois.
- **Bloqueado até lá:** login Google, e-mail real, link do convite, push com o app fechado, distribuição.
- O emulador não prova desempenho da IA nem o Gemini Nano. Isso exige um aparelho real.
