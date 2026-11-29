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
