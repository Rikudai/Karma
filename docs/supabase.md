# Supabase do Karma

- Projeto `karma`, referência `qsjrvbwmveeivnequmxj`, organização PurpleLuna, São Paulo, plano grátis.
- Migrações em `supabase/migrations`, aplicadas em ordem. Nenhum segredo fica neste repositório.
- Testes locais, sem Docker: `cd supabase/tests && npm ci && npm test` (Postgres 17 real e descartável).

## Estado em 2026-11-29: publicado

As 9 migrações estão aplicadas e o esquema é idêntico ao testado (tabela abaixo). Cadastro público por
e-mail está **desligado** (`disable_signup`); as duas contas de teste foram criadas pelo administrador e as
senhas ficam só em `.local/contas-de-teste.txt`, fora do Git. Ao ligar o login Google, reabrir o cadastro.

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

## Migração 10: pendente de aplicação

`20261129000010_responsavel.sql` (responsável, perdida e foto) passou nos testes locais e **ainda não está no
servidor**. O app 0.2.0 depende dela; o 0.1.0 continua funcionando depois dela. Para aplicar sem token: abrir o
[editor SQL do projeto](https://supabase.com/dashboard/project/qsjrvbwmveeivnequmxj/sql/new), colar o arquivo inteiro
e clicar em Run. Depois, `fingerprint.sql` deve dar:

| kind | n | md5 |
|---|---|---|
| acessos | 14 | `23a48700870dc398f3f20e2ef1ea6c04` |
| colunas | 134 | `853af1a974f514765b6fee8415781003` |
| execucao | 52 | `433f225c0b7bb0f6e6c0edbeda7de724` |
| funcoes | 94 | `b674c64254fc269738fd594b1755c034` |
| gatilhos | 3 | `944fdcccfb51a2c26ae5912abe4361bb` |
| indices | 49 | `11dbb0431f4661d39a21f32ae6421dd6` |
| politicas | 15 | `02f5025f1368be804574a72ed3ee4cf4` |
| restricoes | 88 | `cc2f2faa1958bfd6319c17c5b7066b1a` |
| titulos | 20 | `fa6184ad7e77165ea71ec0f8891fe993` |
