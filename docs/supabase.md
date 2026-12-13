# Supabase do Karma

- Projeto `karma`, referência `qsjrvbwmveeivnequmxj`, organização PurpleLuna, São Paulo, plano grátis.
- Migrações em `supabase/migrations`, aplicadas em ordem. Nenhum segredo fica neste repositório.
- Testes locais, sem Docker: `cd supabase/tests && npm ci && npm test` (Postgres 17 real e descartável).

## Estado: publicado até a migração 21 (2026-12-13)

As 21 migrações estão aplicadas e o esquema é idêntico ao testado. Conta nova só nasce por login Google (ver o fim
deste arquivo). As duas contas de teste foram criadas pelo administrador e as senhas ficam só em
`.local/contas-de-teste.txt`, fora do Git. A tabela a seguir é o histórico das migrações 1 a 9.

Avisos de segurança esperados: só `rls_enabled_no_policy`, nível INFO, em `private.invite_quota`,
`public.device_tokens` e `public.schedule_runs`, que o cliente não lê de propósito.

SQL com comandos de exclusão pede confirmação de uma pessoa quando vai pelo MCP. Para conferir o esquema:
`supabase/tests/fingerprint.sql`.

| kind | n | md5 |
|---|---|---|
| acessos | 13 | `63ba453f33eae34080b79b3b3269b532` |
| colunas | 129 | `3efc2edc9bbbb494a8f9cce63e76a417` |
| execucao | 46 | `701818c28ffbb64d111355bdcef99bf4` |
| funcoes | 84 | `26935aeb24efee7433e06a186859d3f0` |
| gatilhos | 3 | `944fdcccfb51a2c26ae5912abe4361bb` |
| indices | 46 | `cd8a808a3750968e926b47dba2d1e02d` |
| politicas | 14 | `97307420e7515a917cd2a3f6b70c55b2` |
| restricoes | 83 | `6ddba5aaaead1ee02574d84b9be05511` |
| titulos | 20 | `fa6184ad7e77165ea71ec0f8891fe993` |

## Migrações 10 e 11: aplicadas em 2026-11-29

Aplicadas pelo editor SQL, em uma transação. Esquema igual ao testado em 9 de 9 impressões digitais:

| kind | n | md5 |
|---|---|---|
| acessos | 14 | `23a48700870dc398f3f20e2ef1ea6c04` |
| colunas | 134 | `853af1a974f514765b6fee8415781003` |
| execucao | 52 | `433f225c0b7bb0f6e6c0edbeda7de724` |
| funcoes | 95 | `a67c6421893797916e756a7cc7e0e05d` |
| gatilhos | 3 | `944fdcccfb51a2c26ae5912abe4361bb` |
| indices | 49 | `11dbb0431f4661d39a21f32ae6421dd6` |
| politicas | 15 | `02f5025f1368be804574a72ed3ee4cf4` |
| restricoes | 88 | `cc2f2faa1958bfd6319c17c5b7066b1a` |
| titulos | 20 | `fa6184ad7e77165ea71ec0f8891fe993` |

## Migrações 12 e 13: aplicadas em 2026-11-30

Aplicadas pelo editor SQL, em uma transação. Esquema igual ao testado em 9 de 9 impressões digitais. O app 0.3.0 continua
funcionando; o 0.4.0 exige as duas.

| kind | n | md5 |
|---|---|---|
| acessos | 14 | `23a48700870dc398f3f20e2ef1ea6c04` |
| colunas | 136 | `93d8845afda6e9c722aaaa918c14b5d3` |
| execucao | 54 | `5d63e9bae35a7e48cb434b83c79de603` |
| funcoes | 98 | `fd5fc65fd645bf2544eb147be85c48f1` |
| gatilhos | 3 | `944fdcccfb51a2c26ae5912abe4361bb` |
| indices | 49 | `11dbb0431f4661d39a21f32ae6421dd6` |
| politicas | 15 | `02f5025f1368be804574a72ed3ee4cf4` |
| restricoes | 90 | `53e92fb9363c88c89c27e7bc94fa4ace` |
| titulos | 47 | `398587ef3b96e822a7dd45693215d59e` |

## Migração 14: aplicada em 2026-11-30

Quem fez a tarefa e Bonus Rush. Aplicada pelo editor SQL, em uma transação, depois de ensaiada em um banco local na 13 com
dados. Esquema igual ao testado em 9 de 9 impressões digitais, com dados e saldos preservados. O app 0.4.0 continua
funcionando (`complete_task`); o 0.5.0 exige a 14 (`complete_task_by` e `bonus_rushes`). O editor avisa de operação
destrutiva porque ela recria uma função e duas restrições.

| kind | n | md5 |
|---|---|---|
| acessos | 15 | `cffef534b51a80f66ccb599d1a7551ea` |
| colunas | 140 | `1321dcea587790ee769459cebbf245bb` |
| execucao | 56 | `d6e9bc883425e3518ebb63cc1b7c18d4` |
| funcoes | 104 | `92928ae1dd1bb4f3b04951f883764968` |
| gatilhos | 3 | `944fdcccfb51a2c26ae5912abe4361bb` |
| indices | 50 | `4bbf037f8e5e452291f87fe15b155e72` |
| politicas | 16 | `72eb62d21b09a1fbb303aa557969f6c4` |
| restricoes | 92 | `92ad06957b2e8e47681d40f51bcf570c` |
| titulos | 47 | `398587ef3b96e822a7dd45693215d59e` |

## Migrações 15, 16 e 17: aplicadas em 2026-12-02

São três mudanças, aplicadas pelo CLI (`supabase db query --remote -f`) numa transação só:
- banco de palavras;
- pontos sorteados no servidor, com valor oculto e multiplicador;
- tarefas Bônus e temporadas.

O esquema bate com o testado em 9 de 9 impressões digitais, e as tarefas e os saldos foram preservados. Em modo somente
leitura, o CLI não enxerga os acessos de outros papéis em `information_schema`. Por isso a impressão `acessos` foi
conferida com `aclexplode` sobre `pg_class`, que dá a mesma contagem e o mesmo md5.

Os apps 0.4.0 e 0.5.0 continuam funcionando, com pontos pela fórmula antiga. A 0.6.0 exige as três migrações.

| kind | n | md5 |
|---|---|---|
| acessos | 15 | `cffef534b51a80f66ccb599d1a7551ea` |
| colunas | 176 | `3f54ab0ddd0e5ee9ce9b63c11fd1fd7f` |
| execucao | 62 | `5f6a08a9cdbd94914327693ab5960ea0` |
| funcoes | 122 | `4c76bb6dad18516e30f3d1e21ddbe331` |
| gatilhos | 3 | `944fdcccfb51a2c26ae5912abe4361bb` |
| indices | 56 | `e00fc8f9471817d2f1ff07a2382e470a` |
| politicas | 16 | `72eb62d21b09a1fbb303aa557969f6c4` |
| restricoes | 111 | `2c50b49db082d2b22e1da110bd9e1b95` |
| titulos | 47 | `398587ef3b96e822a7dd45693215d59e` |

Mudou o banco de palavras? Gere com `python docs/catalogo/lexico.py gerar` e publique o SQL como migração nova.

## Migração 18: aplicada em 2026-12-02

Tarefa perdida ou zerada sem responsável divide o valor cheio por igual entre quem estava nela e ainda está no grupo, como
a conclusão. Com responsável, nada muda. O aviso `tarefa_perdida` leva em `points` a parte de cada um (arredondada) e
ganha `total` e `people`, então o app 0.6.0 continua mostrando o número certo. Aplicada pelo CLI
(`supabase db query --remote -f`). Esquema igual ao testado em 8 de 9 impressões digitais; `acessos` não aparece em
modo somente leitura, e a 18 não muda acessos.

| kind | n | md5 |
|---|---|---|
| colunas | 176 | `3f54ab0ddd0e5ee9ce9b63c11fd1fd7f` |
| execucao | 62 | `5f6a08a9cdbd94914327693ab5960ea0` |
| funcoes | 122 | `c9065ca4569c7bb5256313e19e840b03` |
| gatilhos | 3 | `944fdcccfb51a2c26ae5912abe4361bb` |
| indices | 56 | `e00fc8f9471817d2f1ff07a2382e470a` |
| politicas | 16 | `72eb62d21b09a1fbb303aa557969f6c4` |
| restricoes | 111 | `2c50b49db082d2b22e1da110bd9e1b95` |
| titulos | 47 | `398587ef3b96e822a7dd45693215d59e` |

No mesmo dia, os 5 agendamentos de antes da 0.6 (`words` nulo, pontos fixos da IA) foram recalculados pelo método de
palavras: as palavras saíram do `nota()` do app, com a categoria de cada agendamento, e a faixa saiu de
`private.word_range` no servidor, como se cada um tivesse sido salvo de novo na 0.6. As tarefas que já tinham nascido
mantiveram o valor.

## Migração 19: aplicada em 2026-12-07 (para o app 0.7.0)

`public.my_title_progress()` devolve, para quem está logado, o progresso de cada título (`slug`, `current`, `goal`), com as
mesmas contas de `private.unlock_titles`, sem desbloquear nada. Condição de sim ou não vale 1 pedaço; sequência é a que
está viva (termina hoje ou ontem); título já ganho vem cheio. Só cria funções: nada muda em tabelas, e o app 0.6.1 segue
igual. O app 0.7.0 sem a 19 só mostra as medalhas sem anel. Aplicada pelo CLI (`supabase db query --remote -f`) numa
transação. Esquema igual ao testado em 8 de 9 impressões digitais; `acessos` não aparece em modo somente leitura, e a 19
não muda acessos.

| kind | n | md5 |
|---|---|---|
| acessos | 15 | `cffef534b51a80f66ccb599d1a7551ea` |
| colunas | 176 | `3f54ab0ddd0e5ee9ce9b63c11fd1fd7f` |
| execucao | 64 | `b4fa9fee664431f039990a043db8a3cf` |
| funcoes | 125 | `747b711dffffa55ad5ab397ab409b7f5` |
| gatilhos | 3 | `944fdcccfb51a2c26ae5912abe4361bb` |
| indices | 56 | `e00fc8f9471817d2f1ff07a2382e470a` |
| politicas | 16 | `72eb62d21b09a1fbb303aa557969f6c4` |
| restricoes | 111 | `2c50b49db082d2b22e1da110bd9e1b95` |
| titulos | 47 | `398587ef3b96e822a7dd45693215d59e` |

## Migração 20: aplicada em 2026-12-12 (para o app 0.8.0)

Histórico do grupo. `public.group_history(p_limit default 200, máx. 500)` devolve as últimas tarefas concluídas e perdidas
dos grupos de quem está logado, com `people`: quem ganhou (concluída) ou perdeu (perdida) pontos, quanto, e os títulos
que a tarefa desbloqueou para cada um. Bônus perdida vem com `people` vazio. `user_titles` ganha `task_id`, preenchido
por gatilho (`private.title_task`) a partir do evento de karma da pessoa no mesmo instante. Os títulos já ganhos são
ligados pelo instante quando uma única tarefa da pessoa fechou nele; os de tarefas vencidas juntas ficam sem tarefa.
Só acrescenta: o app 0.7.0 segue igual, e o app 0.8.0 sem a 20 mostra "Dos grupos" como antes.

Aplicada numa transação com o conteúdo exato do arquivo, sem registro em `supabase_migrations`, como a 12 a 19. Desta
vez foi pelo MCP do Supabase (`execute_sql` com `begin`/`commit`), porque o token do CLI fica no Gerenciador de
Credenciais do Windows, que a sessão SSH não enxerga. Antes, o remoto batia em 9 de 9 com a tabela da 19. Depois, o
esquema bateu com o testado em 9 de 9 impressões digitais. Pelo MCP, `acessos` aparece normalmente, e a 20 não muda
acessos. Os 12 títulos já ganhos ficaram ligados a uma tarefa. Esperado: `fingerprint.sql` no banco do harness com as 20
migrações, onde os 291 testes passam.

Os testes do banco não rodam em sessão com privilégio de administrador (o Postgres recusa). Pela SSH, rode por uma tarefa
agendada na sessão do console com `/IT /RL LIMITED`.

| kind | n | md5 |
|---|---|---|
| acessos | 15 | `cffef534b51a80f66ccb599d1a7551ea` |
| colunas | 177 | `cb8111ffc0108c56737093f3017d7062` |
| execucao | 66 | `99c223d15ea188685fa2277ca935d324` |
| funcoes | 129 | `d8e96b9d402ad33f28036693245c9468` |
| gatilhos | 3 | `944fdcccfb51a2c26ae5912abe4361bb` |
| indices | 58 | `593442443757b7117858e79229c06c76` |
| politicas | 16 | `72eb62d21b09a1fbb303aa557969f6c4` |
| restricoes | 112 | `bb0c4d93616f918901c20c8d000f7d7e` |
| titulos | 47 | `398587ef3b96e822a7dd45693215d59e` |

## Migração 21: aplicada em 2026-12-13 (para o app 0.8.2)

`20261213000021_profissional_550.sql`. Profissional com histerese: entra com saldo de 550 ou mais e só cai abaixo de 500;
entre 500 e 549,99 fica o nível que a pessoa já tinha. A memória é a coluna que já existia, `karma_balances.category`:
`private.category(net, prev)` (nova) decide com o nível gravado, e `private.apply_karma`, o único lugar que muda
saldos, passa a chamá-la. `private.category(net)` vira o nível sem memória (Profissional com 550 ou mais). Os outros
limites não mudam. Nenhuma tabela ou coluna nova.

Ao aplicar, quem tem saldo de 550 ou mais vira Profissional na hora, sem aviso no celular. Quem está entre 500 e
549,99 nunca entrou pela regra nova (antes era preciso passar de 1000) e continua Gente Boa até chegar a 550. O
título Fênix (fundo do poço e depois Profissional) fica mais fácil e sai na próxima conclusão de quem já se encaixa.
Apps até a 0.8.1 mostram o nível que o servidor grava, mas a tela Ranking ainda traz as faixas antigas ("Mais de
1000") até sair um app novo; o 0.8.2 já mostra "550 ou mais". Testes: `supabase/tests/profissional.test.mjs`.

Aplicada pelo MCP do Supabase (`execute_sql` com `begin`/`commit`), com o conteúdo exato do arquivo e sem registro em
`supabase_migrations`, como a 12 a 20. Antes, o remoto batia em 9 de 9 com a tabela da 20. Depois, bateu em 9 de 9
com `fingerprint.sql` no banco do harness com as 21 migrações (rodado por tarefa agendada `/IT /RL LIMITED`). Só
`funcoes` muda. Os 2 saldos com 550 ou mais (eram Gente Boa) viraram Profissional, sem aviso; ninguém estava entre
500 e 549,99.

| kind | n | md5 |
|---|---|---|
| acessos | 15 | `cffef534b51a80f66ccb599d1a7551ea` |
| colunas | 177 | `cb8111ffc0108c56737093f3017d7062` |
| execucao | 66 | `99c223d15ea188685fa2277ca935d324` |
| funcoes | 130 | `7d285a206b6d4cc34313b824c7a357cd` |
| gatilhos | 3 | `944fdcccfb51a2c26ae5912abe4361bb` |
| indices | 58 | `593442443757b7117858e79229c06c76` |
| politicas | 16 | `72eb62d21b09a1fbb303aa557969f6c4` |
| restricoes | 112 | `bb0c4d93616f918901c20c8d000f7d7e` |
| titulos | 47 | `398587ef3b96e822a7dd45693215d59e` |

## Login com Google

- **Google Cloud:** projeto `karma-516223`, gratuito e sem faturamento. Cliente Web "Karma servidor (Supabase)" e cliente
  Android "Karma Android (chave deste PC)", com `com.rikudai.karma` e o SHA-1 da chave de depuração deste PC.
  Outra chave de assinatura (Play Store, outro PC) exige **outro** cliente Android com o SHA-1 dela.
- **Supabase:** provedor Google ligado, só com o ID do cliente Web. Sem chave secreta e com checagem de nonce ligada.
- **Cadastro:** aberto, mas o gancho *Before User Created* (`private.before_user_created`, migração 11) só deixa nascer
  conta por Google. **Nunca desligar o gancho com o cadastro aberto.** As contas de teste por e-mail continuam entrando.
- **Estado da tela de consentimento:** em produção desde 2026-11-29. Qualquer conta Google entra, sem lista de usuários
  de teste. Só escopos básicos, então o Google não exige verificação e o limite de 100 não se aplica. A marca (nome e
  logotipo) não foi verificada e pode não aparecer na tela do Google. Não subir logotipo sem passar pela verificação.
- **Site público:** https://rikudai.github.io/karma-site/ (repositório público `Rikudai/karma-site`, sem código do app), com
  a política de privacidade. Mudou o dado que o app coleta, com quem compartilha ou por quanto tempo guarda: atualize-a
  junto. Ela promete atender pedidos de exclusão em até 15 dias após confirmar a conta; os pedidos chegam nos Issues.
- Nunca pôr a chave secreta do cliente (`GOCSPX…`) no app ou no Git. O login nativo não usa.
