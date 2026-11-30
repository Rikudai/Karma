# Supabase do Karma

- Projeto `karma`, referência `qsjrvbwmveeivnequmxj`, organização PurpleLuna, São Paulo, plano grátis.
- Migrações em `supabase/migrations`, aplicadas em ordem. Nenhum segredo fica neste repositório.
- Testes locais, sem Docker: `cd supabase/tests && npm ci && npm test` (Postgres 17 real e descartável).

## Estado em 2026-11-29: publicado

As 13 migrações estão aplicadas e o esquema é idêntico ao testado. Conta nova só nasce por login Google (ver o fim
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
